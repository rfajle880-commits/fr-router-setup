package com.frroutersetup.admin

import android.content.Context
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Properties

data class InstallResult(
    val ok: Boolean,
    val routerEntry: RouterEntry?,
    val log: String
)

object SshInstaller {

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun randomToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return "adm_" + bytes.joinToString("") { "%02x".format(it) }
    }

    private fun execCmd(session: Session, command: String, onProgress: (String) -> Unit): Int {
        val channel = session.openChannel("exec") as ChannelExec
        channel.setCommand(command)
        channel.inputStream = null
        val stdout = BufferedReader(InputStreamReader(channel.inputStream))
        val stderr = BufferedReader(InputStreamReader(channel.errStream))
        channel.connect(15000)

        var line: String?
        while (stdout.readLine().also { line = it } != null) {
            onProgress(line!!)
        }
        while (stderr.readLine().also { line = it } != null) {
            onProgress("[ERR] $line")
        }
        while (!channel.isClosed) {
            Thread.sleep(100)
        }
        val code = channel.exitStatus
        channel.disconnect()
        return code
    }

    private fun uploadAssetDir(
        context: Context,
        sftp: ChannelSftp,
        assetSubPath: String,
        remoteDir: String,
        onProgress: (String) -> Unit
    ) {
        val am = context.assets
        val items = am.list(assetSubPath) ?: return
        runCatching { sftp.mkdir(remoteDir) }
        for (name in items) {
            val childAsset = "$assetSubPath/$name"
            val children = am.list(childAsset)
            if (children != null && children.isNotEmpty()) {
                uploadAssetDir(context, sftp, childAsset, "$remoteDir/$name", onProgress)
            } else {
                am.open(childAsset).use { input ->
                    sftp.put(input, "$remoteDir/$name", ChannelSftp.OVERWRITE)
                }
                onProgress("Uploaded: $remoteDir/$name")
            }
        }
    }

    suspend fun installRouter(
        context: Context,
        routerName: String,
        hostIp: String,
        sshPort: Int = 22,
        sshUser: String = "root",
        sshPassword: String,
        adminUsername: String,
        adminPassword: String,
        onProgress: (String) -> Unit
    ): InstallResult = withContext(Dispatchers.IO) {
        val logBuf = StringBuilder()
        fun emit(msg: String) {
            logBuf.appendLine(msg)
            onProgress(msg)
        }

        var session: Session? = null
        try {
            emit("Connecting via SSH to $sshUser@$hostIp:$sshPort ...")
            val jsch = JSch()
            session = jsch.getSession(sshUser, hostIp, sshPort)
            session.setPassword(sshPassword)
            val cfg = Properties()
            cfg["StrictHostKeyChecking"] = "no"
            session.setConfig(cfg)
            session.connect(15000)
            emit("SSH Connected! Preparing directories...")

            val mkCode = execCmd(
                session,
                "mkdir -p /etc/fr-router/db /etc/fr-router/scripts /etc/fr-router/api /etc/fr-router/uci_backup /www/fr-portal /www/api",
                ::emit
            )
            if (mkCode != 0) error("Failed to create directories on router (exit=$mkCode)")

            emit("Uploading FR Router Setup bundle via SFTP...")
            val sftp = session.openChannel("sftp") as ChannelSftp
            sftp.connect(15000)
            try {
                uploadAssetDir(context, sftp, "router_bundle/db", "/etc/fr-router/db", ::emit)
                uploadAssetDir(context, sftp, "router_bundle/scripts", "/etc/fr-router/scripts", ::emit)
                uploadAssetDir(context, sftp, "router_bundle/api", "/etc/fr-router/api", ::emit)
                uploadAssetDir(context, sftp, "router_bundle/portal", "/www/fr-portal", ::emit)
                uploadAssetDir(context, sftp, "router_bundle/www_api", "/www/api", ::emit)
                // Upload bundled User APK if available in assets
                runCatching {
                    context.assets.open("FR-Router-Setup-User.apk").use { apkStream ->
                        sftp.put(apkStream, "/www/fr-portal/FR-Router-Setup-User.apk", ChannelSftp.OVERWRITE)
                        emit("Uploaded User App APK -> /www/fr-portal/FR-Router-Setup-User.apk")
                    }
                }
            } finally {
                sftp.disconnect()
            }

            val passHash = sha256Hex(adminPassword)
            val token = randomToken()
            val safeName = routerName.replace("'", "'\\''")
            val safeUser = adminUsername.replace("'", "'\\''")

            emit("Running OpenWrt Auto-Installer (install.sh)...")
            val installCmd = "chmod 755 /etc/fr-router/scripts/*.sh /www/api/v1 && " +
                "/etc/fr-router/scripts/install.sh '$safeName' '$safeUser' '$passHash' '$token'"
            val exitCode = execCmd(session, installCmd, ::emit)
            if (exitCode != 0) {
                error("install.sh failed with exit code $exitCode")
            }

            val entry = RouterEntry(
                id = "r_" + System.currentTimeMillis(),
                name = routerName,
                baseUrl = "http://$hostIp:8080/api/v1",
                sshHost = hostIp,
                apiToken = token
            )
            emit("SUCCESS: Router registered at ${entry.baseUrl}")
            InstallResult(ok = true, routerEntry = entry, log = logBuf.toString())
        } catch (e: Exception) {
            emit("ERROR: ${e.message}")
            InstallResult(ok = false, routerEntry = null, log = logBuf.toString())
        } finally {
            session?.disconnect()
        }
    }
}
