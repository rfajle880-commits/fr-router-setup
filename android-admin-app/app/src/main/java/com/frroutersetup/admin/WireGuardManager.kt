package com.frroutersetup.admin

import android.content.Context
import android.content.Intent
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.StringReader

data class WgGeneratedKeys(
    val privateKey: String,
    val publicKey: String
)

class WireGuardManager(private val context: Context) {

    private val backend: GoBackend by lazy { GoBackend(context.applicationContext) }

    private val tunnel = object : Tunnel {
        override fun getName(): String = "fr_router_wg"
        override fun onStateChange(newState: Tunnel.State) {}
    }

    fun generateKeyPair(): WgGeneratedKeys {
        val kp = KeyPair()
        return WgGeneratedKeys(
            privateKey = kp.privateKey.toBase64(),
            publicKey = kp.publicKey.toBase64()
        )
    }

    fun parseIniProfile(confText: String): WgAdminProfile? {
        var priv = ""
        var addr = ""
        var hubPub = ""
        var endpoint = ""
        for (rawLine in confText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("[")) continue
            val idx = line.indexOf('=')
            if (idx <= 0) continue
            val k = line.substring(0, idx).trim().lowercase()
            val v = line.substring(idx + 1).trim()
            when (k) {
                "privatekey" -> priv = v
                "address" -> addr = v.substringBefore(",").trim()
                "publickey" -> hubPub = v
                "endpoint" -> endpoint = v
            }
        }
        if (priv.isBlank() || hubPub.isBlank() || endpoint.isBlank()) return null
        val kp = runCatching { KeyPair(com.wireguard.crypto.Key.fromBase64(priv)) }.getOrNull() ?: return null
        return WgAdminProfile(
            privateKey = priv,
            publicKey = kp.publicKey.toBase64(),
            assignedIpCidr = if (addr.isNotBlank()) addr else "10.8.0.2/32",
            hubPublicKey = hubPub,
            hubEndpoint = endpoint
        )
    }

    fun buildClientConfigText(profile: WgAdminProfile): String {
        val addr = if (profile.assignedIpCidr.contains("/")) profile.assignedIpCidr else "${profile.assignedIpCidr}/32"
        return buildString {
            appendLine("[Interface]")
            appendLine("PrivateKey = ${profile.privateKey}")
            appendLine("Address = $addr")
            appendLine("DNS = 1.1.1.1")
            appendLine()
            appendLine("[Peer]")
            appendLine("PublicKey = ${profile.hubPublicKey}")
            appendLine("Endpoint = ${profile.hubEndpoint}")
            appendLine("AllowedIPs = 10.8.0.0/24")
            appendLine("PersistentKeepalive = 25")
        }
    }

    fun nextAvailableIpCidr(existingCidrs: List<String>): String {
        val usedLastOctets = existingCidrs.mapNotNull { cidr ->
            val ip = cidr.substringBefore("/")
            val parts = ip.split(".")
            if (parts.size == 4 && parts[0] == "10" && parts[1] == "8" && parts[2] == "0") {
                parts[3].toIntOrNull()
            } else null
        }.toSet()

        for (octet in 2..254) {
            if (octet !in usedLastOctets) {
                return "10.8.0.$octet/32"
            }
        }
        return "10.8.0.250/32"
    }

    fun prepareVpnPermission(): Intent? {
        return GoBackend.VpnService.prepare(context)
    }

    fun isTunnelUp(): Boolean {
        return runCatching { backend.getState(tunnel) == Tunnel.State.UP }.getOrDefault(false)
    }

    suspend fun connect(profile: WgAdminProfile): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val confStr = buildClientConfigText(profile)
            val cfg = Config.parse(BufferedReader(StringReader(confStr)))
            backend.setState(tunnel, Tunnel.State.UP, cfg)
            true
        }
    }

    suspend fun disconnect(): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            backend.setState(tunnel, Tunnel.State.DOWN, null)
            false
        }
    }
}
