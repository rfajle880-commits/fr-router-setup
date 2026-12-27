package com.frroutersetup.admin

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.json.JSONObject

object QrUtils {

    fun generateQrBitmap(content: String, sizePx: Int = 600): Bitmap {
        val matrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
            }
        }
        return bmp
    }

    fun encodeAdminSharePayload(router: RouterEntry, sharedToken: String, sharedUser: String): String {
        return JSONObject()
            .put("type", "fr_admin_share")
            .put("name", router.name)
            .put("baseUrl", router.baseUrl)
            .put("sshHost", router.sshHost)
            .put("wgIp", router.wgIp)
            .put("token", sharedToken)
            .put("username", sharedUser)
            .toString()
    }

    fun decodeAdminSharePayload(raw: String): RouterEntry? {
        return runCatching {
            val o = JSONObject(raw)
            if (o.optString("type") != "fr_admin_share") return null
            val url = o.getString("baseUrl")
            val token = o.getString("token")
            RouterEntry(
                id = "r_" + System.currentTimeMillis(),
                name = o.optString("name", "Shared FR Router"),
                baseUrl = url,
                sshHost = o.optString("sshHost", ""),
                apiToken = token,
                wgIp = o.optString("wgIp", "")
            )
        }.getOrNull()
    }
}
