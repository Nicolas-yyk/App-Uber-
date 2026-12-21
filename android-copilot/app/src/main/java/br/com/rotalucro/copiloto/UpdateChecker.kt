package br.com.rotalucro.copiloto

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionTag: String,
    val downloadUrl: String,
    val releaseNotes: String,
    val releasePageUrl: String
)

object UpdateChecker {
    // Repositório público onde o GitHub Actions publica os releases do APK
    const val REPO_OWNER = "Nicolas-yyk"
    const val REPO_NAME = "App-Uber-"
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val VERSION_NUM_REGEX = Regex("""(\d+)\.(\d+)(?:\.(\d+))?""")

    fun checkAsync(currentVersionName: String, onResult: (UpdateInfo?, Boolean) -> Unit) {
        Thread {
            var failed = false
            val info = try {
                fetchLatestUpdate(currentVersionName)
            } catch (_: Exception) {
                failed = true
                null
            }
            mainHandler.post { onResult(info, failed) }
        }.start()
    }

    private fun fetchLatestUpdate(currentVersionName: String): UpdateInfo? {
        val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 5000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "RotaLucro-Android/$currentVersionName")
        }
        return try {
            val code = conn.responseCode
            if (code == 404) return null
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parseReleaseJson(body, currentVersionName)
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseReleaseJson(jsonText: String, currentVersionName: String): UpdateInfo? {
        val obj = JSONObject(jsonText)
        if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) {
            return null
        }
        val tag = obj.optString("tag_name", "").trim()
        if (!isNewerVersion(tag, currentVersionName)) return null

        val pageUrl = obj.optString("html_url", "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest")
        var apkUrl = ""
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val url = asset.optString("browser_download_url", "")
                val name = asset.optString("name", "")
                if (url.startsWith("https://") && (name.endsWith(".apk", ignoreCase = true) || url.endsWith(".apk", ignoreCase = true))) {
                    apkUrl = url
                    break
                }
            }
        }
        val notes = obj.optString("body", "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(180)
        val safeDownload = apkUrl.ifEmpty { pageUrl }
        if (!safeDownload.startsWith("https://")) return null

        return UpdateInfo(
            versionTag = if (tag.startsWith("v", ignoreCase = true)) tag else "v$tag",
            downloadUrl = safeDownload,
            releaseNotes = notes,
            releasePageUrl = pageUrl
        )
    }

    fun isNewerVersion(remoteTag: String, currentVersionName: String): Boolean {
        val rMatch = VERSION_NUM_REGEX.find(remoteTag) ?: return false
        val cMatch = VERSION_NUM_REGEX.find(currentVersionName) ?: return false

        val rParts = listOf(
            rMatch.groupValues[1].toIntOrNull() ?: 0,
            rMatch.groupValues[2].toIntOrNull() ?: 0,
            rMatch.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
        )
        val cParts = listOf(
            cMatch.groupValues[1].toIntOrNull() ?: 0,
            cMatch.groupValues[2].toIntOrNull() ?: 0,
            cMatch.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
        )
        for (i in 0..2) {
            if (rParts[i] != cParts[i]) return rParts[i] > cParts[i]
        }
        return false
    }
}
