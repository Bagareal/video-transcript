package app.videotranscript

import android.net.Uri
import androidx.core.text.HtmlCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class TranscriptResult(
    val title: String,
    val language: String,
    val text: String,
)

class TranscriptException(message: String) : Exception(message)

/**
 * Downloads the caption track of a YouTube video straight from the device,
 * using the same internal player API the official mobile clients use.
 */
object TranscriptFetcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val idRegex = Regex("^[A-Za-z0-9_-]{11}$")
    private val urlRegex = Regex("https?://\\S+")

    /** Finds the first link inside a piece of shared text. */
    fun extractUrl(text: String): String? =
        urlRegex.find(text)?.value?.trimEnd('.', ',', ')', ']')

    fun extractVideoId(input: String): String? {
        val raw = input.trim()
        if (idRegex.matches(raw)) return raw
        val link = extractUrl(raw) ?: return null
        val uri = Uri.parse(link)
        val host = (uri.host ?: return null).lowercase()
        val segments = uri.pathSegments
        val candidate = when {
            host == "youtu.be" || host.endsWith(".youtu.be") -> segments.firstOrNull()
            host.contains("youtube.com") || host.contains("youtube-nocookie.com") -> {
                val first = segments.firstOrNull()
                when {
                    first == "watch" -> uri.getQueryParameter("v")
                    first in listOf("shorts", "embed", "live", "v", "e") -> segments.getOrNull(1)
                    else -> uri.getQueryParameter("v")
                }
            }
            else -> null
        }
        return candidate?.takeIf { idRegex.matches(it) }
    }

    private class PlayerClient(
        val name: String,
        val nameId: String,
        val version: String,
        val userAgent: String,
        val extraClientFields: Map<String, Any>,
        val embed: Boolean = false,
    )

    private val clients = listOf(
        PlayerClient(
            name = "ANDROID",
            nameId = "3",
            version = "20.10.38",
            userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip",
            extraClientFields = mapOf(
                "androidSdkVersion" to 30,
                "osName" to "Android",
                "osVersion" to "11",
            ),
        ),
        PlayerClient(
            name = "IOS",
            nameId = "5",
            version = "20.10.4",
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            extraClientFields = mapOf(
                "deviceMake" to "Apple",
                "deviceModel" to "iPhone16,2",
                "osName" to "iPhone",
                "osVersion" to "18.3.2.22D82",
            ),
        ),
        PlayerClient(
            name = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            nameId = "85",
            version = "2.0",
            userAgent = "Mozilla/5.0 (PlayStation; PlayStation 4/12.00) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.4 Safari/605.1.15",
            extraClientFields = emptyMap(),
            embed = true,
        ),
    )

    private class Track(
        val url: String,
        val languageCode: String,
        val label: String,
        val isAuto: Boolean,
    )

    private class PlayerData(
        val title: String,
        val tracks: List<Track>,
        val defaultIndex: Int,
        val failReason: String?,
    )

    suspend fun fetch(input: String): TranscriptResult = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(input)
            ?: throw TranscriptException("This does not look like a YouTube link.")

        var lastReason: String? = null
        var data: PlayerData? = null
        for (c in clients) {
            val attempt: PlayerData? = try {
                requestPlayer(videoId, c)
            } catch (e: java.io.IOException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (attempt == null) continue
            if (attempt.tracks.isNotEmpty()) {
                data = attempt
                break
            }
            if (attempt.failReason != null) lastReason = attempt.failReason
        }

        val found = data ?: throw TranscriptException(
            lastReason ?: "No captions are available for this video."
        )

        val track = pickTrack(found)
        val body = download(track.url)
        val text = parseCaptions(body)
        if (text.isBlank()) throw TranscriptException("The caption track came back empty.")

        val language = buildString {
            append(track.label.ifBlank { track.languageCode })
            if (track.isAuto && !track.label.contains("auto", ignoreCase = true)) append(" (auto-generated)")
        }
        TranscriptResult(title = found.title, language = language, text = text)
    }

    private fun requestPlayer(videoId: String, c: PlayerClient): PlayerData? {
        val clientJson = JSONObject().apply {
            put("clientName", c.name)
            put("clientVersion", c.version)
            put("hl", "en")
            put("gl", "US")
            put("utcOffsetMinutes", 0)
            for ((k, v) in c.extraClientFields) put(k, v)
        }
        val context = JSONObject().put("client", clientJson)
        if (c.embed) {
            context.put("thirdParty", JSONObject().put("embedUrl", "https://www.youtube.com/watch?v=$videoId"))
        }
        val payload = JSONObject().apply {
            put("context", context)
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", c.userAgent)
            .header("X-YouTube-Client-Name", c.nameId)
            .header("X-YouTube-Client-Version", c.version)
            .header("Origin", "https://www.youtube.com")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (raw.isBlank()) return null
            val root = JSONObject(raw)

            val status = root.optJSONObject("playabilityStatus")
            val reason = status?.optString("reason")?.takeIf { it.isNotBlank() }
            val title = root.optJSONObject("videoDetails")?.optString("title").orEmpty()

            val renderer = root.optJSONObject("captions")
                ?.optJSONObject("playerCaptionsTracklistRenderer")
            val arr: JSONArray? = renderer?.optJSONArray("captionTracks")
            val tracks = mutableListOf<Track>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i) ?: continue
                    val url = t.optString("baseUrl")
                    if (url.isBlank()) continue
                    val label = t.optJSONObject("name")?.optString("simpleText").orEmpty()
                    tracks += Track(
                        url = url,
                        languageCode = t.optString("languageCode"),
                        label = label,
                        isAuto = t.optString("kind") == "asr",
                    )
                }
            }
            val defaultIndex = renderer?.optJSONArray("audioTracks")
                ?.optJSONObject(0)
                ?.optInt("defaultCaptionTrackIndex", -1) ?: -1

            return PlayerData(title, tracks, defaultIndex, reason)
        }
    }

    private fun pickTrack(data: PlayerData): Track {
        data.tracks.getOrNull(data.defaultIndex)?.let { return it }
        return data.tracks.firstOrNull { !it.isAuto } ?: data.tracks.first()
    }

    private fun download(baseUrl: String): String {
        val url = if (baseUrl.contains("fmt=")) baseUrl else "$baseUrl&fmt=json3"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", clients.first().userAgent)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw TranscriptException("YouTube refused the caption download (HTTP ${response.code}).")
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun parseCaptions(body: String): String {
        val trimmed = body.trimStart()
        return when {
            trimmed.startsWith("{") -> parseJson3(trimmed)
            trimmed.startsWith("<") -> parseXml(trimmed)
            else -> ""
        }
    }

    private fun parseJson3(body: String): String {
        val events = JSONObject(body).optJSONArray("events") ?: return ""
        val out = StringBuilder()
        var previousEnd = -1L
        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            val segs = event.optJSONArray("segs") ?: continue
            val line = buildString {
                for (j in 0 until segs.length()) append(segs.optJSONObject(j)?.optString("utf8").orEmpty())
            }.replace('\n', ' ').trim()
            if (line.isEmpty()) continue

            val start = event.optLong("tStartMs", 0L)
            if (out.isNotEmpty()) {
                if (previousEnd >= 0 && start - previousEnd > 3000) out.append("\n\n") else out.append(' ')
            }
            out.append(line)
            previousEnd = start + event.optLong("dDurationMs", 0L)
        }
        return out.toString().replace(Regex("[ \\t]{2,}"), " ").trim()
    }

    private fun parseXml(body: String): String {
        val block = Regex("<(?:text|p)\\b[^>]*>(.*?)</(?:text|p)>", RegexOption.DOT_MATCHES_ALL)
        val tag = Regex("<[^>]+>")
        val lines = block.findAll(body).map { m ->
            var s = tag.replace(m.groupValues[1], "")
            repeat(2) { s = HtmlCompat.fromHtml(s, HtmlCompat.FROM_HTML_MODE_LEGACY).toString() }
            s.replace('\n', ' ').trim()
        }.filter { it.isNotEmpty() }
        return lines.joinToString(" ").replace(Regex("\\s{2,}"), " ").trim()
    }
}
