package com.local.videodownloader

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

object YtDlpBridge {

    @Volatile
    private var initialized = false

    interface ProgressListener {
        fun onProgress(progress: Float, etaSeconds: Long, line: String)
    }

    data class ExtractedOption(
        val title: String,
        val label: String,
        val type: String,
        val previewVideoUrl: String,
        val previewAudioUrl: String,
        val sourceUrl: String,
        val formatSelector: String,
        val thumbnailUrl: String,
        val durationMs: Long,
        val fileSizeBytes: Long,
        val resolution: String,
        val referer: String,
        val userAgent: String,
        val cookie: String
    )

    @Synchronized
    @Throws(Exception::class)
    fun ensureInitialized(context: Context): String {
        if (!initialized) {
            val appCtx = context.applicationContext
            YoutubeDL.getInstance().init(appCtx)
            try {
                FFmpeg.getInstance().init(appCtx)
            } catch (_: Exception) {
            }
            initialized = true
        }
        return YoutubeDL.getInstance().version(context.applicationContext) ?: "ready"
    }

    @Throws(Exception::class)
    fun updateEngine(context: Context): String {
        ensureInitialized(context)
        val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext)
        val ver = YoutubeDL.getInstance().version(context.applicationContext) ?: ""
        return "${status?.name ?: "UPDATED"} ($ver)".trim()
    }

    @Throws(Exception::class)
    fun extractOptions(
        context: Context,
        url: String,
        referer: String,
        cookie: String,
        userAgent: String
    ): List<ExtractedOption> {
        ensureInitialized(context)

        val request = YoutubeDLRequest(url)
        request.addOption("-J")
        request.addOption("--no-playlist")
        request.addOption("--no-warnings")
        request.addOption("--socket-timeout", "20")
        if (referer.isNotEmpty()) {
            request.addOption("--referer", referer)
        }
        if (cookie.isNotEmpty()) {
            request.addOption("--add-header", "Cookie:$cookie")
        }

        val resp = YoutubeDL.getInstance().execute(request)
        val raw = (resp.out ?: "").trim()
        val jsonStart = raw.indexOf('{')
        if (jsonStart < 0) {
            throw Exception("No video metadata returned")
        }
        val root = JSONObject(raw.substring(jsonStart))

        // If playlist-like wrapper with entries, pick first entry
        val info = if (root.has("entries")) {
            val entries = root.optJSONArray("entries")
            if (entries != null && entries.length() > 0) entries.optJSONObject(0) ?: root else root
        } else {
            root
        }

        val title = info.optString("title", "Video").trim().ifEmpty { "Video" }
        val thumb = pickThumbnail(info)
        val durMs = (info.optDouble("duration", -1.0) * 1000.0).toLong().let { if (it > 0) it else -1L }
        val reqHeaders = info.optJSONObject("http_headers")
        val hdrRef = referer.ifEmpty { reqHeaders?.optString("Referer", "") ?: "" }
        val hdrUa = reqHeaders?.optString("User-Agent", "")?.ifEmpty { userAgent } ?: userAgent

        val formats = info.optJSONArray("formats")
        val results = ArrayList<ExtractedOption>()

        if (formats != null && formats.length() > 0) {
            val allFormats = ArrayList<JSONObject>()
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val fUrl = f.optString("url", "")
                if (!fUrl.startsWith("http://") && !fUrl.startsWith("https://")) continue
                val protocol = f.optString("protocol", "").lowercase(Locale.US)
                if (protocol.contains("mhtml") || protocol == "storyboard") continue
                allFormats.add(f)
            }

            // Pick best audio-only stream (prefer m4a/aac for ExoPlayer & MP4 merging)
            val bestAudio = allFormats
                .filter { f ->
                    val vc = f.optString("vcodec", "none")
                    val ac = f.optString("acodec", "none")
                    (vc == "none" || vc.isEmpty()) && ac != "none" && ac.isNotEmpty()
                }
                .maxByOrNull { f ->
                    val ext = f.optString("ext", "").lowercase(Locale.US)
                    val ac = f.optString("acodec", "").lowercase(Locale.US)
                    val abr = f.optDouble("abr", f.optDouble("tbr", 0.0))
                    val bonus = if (ext == "m4a" || ac.contains("mp4a")) 10000.0 else 0.0
                    bonus + abr
                }

            val bestAudioUrl = bestAudio?.optString("url", "") ?: ""
            val bestAudioId = bestAudio?.optString("format_id", "") ?: ""
            val bestAudioSize = bestAudio?.let { getSizeBytes(it) } ?: -1L

            // Collect muxed (video + audio) and video-only formats grouped by height
            val muxedByHeight = LinkedHashMap<Int, JSONObject>()
            val videoOnlyByHeight = LinkedHashMap<Int, JSONObject>()

            for (f in allFormats) {
                val vc = f.optString("vcodec", "")
                val ac = f.optString("acodec", "")
                if (vc == "none") continue

                val height = f.optInt("height", 0)
                val hasAudio = ac.isNotEmpty() && ac != "none"
                val hasVideo = vc.isNotEmpty() && vc != "none"
                val isMuxed = hasVideo && hasAudio || (vc.isEmpty() && ac.isEmpty())

                if (isMuxed) {
                    val prev = muxedByHeight[height]
                    if (prev == null || scoreFormat(f) > scoreFormat(prev)) {
                        muxedByHeight[height] = f
                    }
                } else if (hasVideo) {
                    val prev = videoOnlyByHeight[height]
                    if (prev == null || scoreFormat(f) > scoreFormat(prev)) {
                        videoOnlyByHeight[height] = f
                    }
                }
            }

            // Build top quality options (highest resolution first, max 5 clean options)
            val allHeights = (muxedByHeight.keys + videoOnlyByHeight.keys).distinct().sortedDescending()
            val chosenHeights = ArrayList<Int>()
            for (h in allHeights) {
                if (chosenHeights.size >= 5) break
                if (h == 0 && allHeights.size > 1) continue
                chosenHeights.add(h)
            }
            if (chosenHeights.isEmpty() && allHeights.isNotEmpty()) {
                chosenHeights.add(allHeights.first())
            }

            for (h in chosenHeights) {
                val mux = muxedByHeight[h]
                val vidOnly = videoOnlyByHeight[h]

                // Prefer muxed if available at same resolution, else videoOnly + bestAudio
                val chosen = mux ?: vidOnly ?: continue
                val useSplitAudio = (mux == null && bestAudioUrl.isNotEmpty())

                val fmtId = chosen.optString("format_id", "")
                val vUrl = chosen.optString("url", "")
                val w = chosen.optInt("width", 0)
                val resText = if (w > 0 && h > 0) "${w}x${h}" else if (h > 0) "${h}p" else ""
                val proto = chosen.optString("protocol", "").lowercase(Locale.US)
                val isHls = proto.contains("m3u8") || vUrl.lowercase(Locale.US).contains(".m3u8")
                val typeStr = if (isHls) "HLS" else "MP4"

                val fHdrs = chosen.optJSONObject("http_headers")
                val fRef = referer.ifEmpty { fHdrs?.optString("Referer", "")?.ifEmpty { hdrRef } ?: hdrRef }
                val fUa = fHdrs?.optString("User-Agent", "")?.ifEmpty { hdrUa } ?: hdrUa

                val selector = when {
                    useSplitAudio && fmtId.isNotEmpty() && bestAudioId.isNotEmpty() -> "$fmtId+$bestAudioId"
                    fmtId.isNotEmpty() -> fmtId
                    h > 0 -> "bestvideo[height<=$h]+bestaudio/best[height<=$h]/best"
                    else -> "bestvideo+bestaudio/best"
                }

                val vSize = getSizeBytes(chosen)
                val estSize = if (vSize > 0 && useSplitAudio && bestAudioSize > 0) vSize + bestAudioSize else vSize
                val qualityLabel = if (h > 0) "${h}p" else (chosen.optString("format_note", "").ifEmpty { "Best" })

                results.add(
                    ExtractedOption(
                        title = title,
                        label = qualityLabel,
                        type = typeStr,
                        previewVideoUrl = vUrl,
                        previewAudioUrl = if (useSplitAudio) bestAudioUrl else "",
                        sourceUrl = url,
                        formatSelector = selector,
                        thumbnailUrl = thumb,
                        durationMs = durMs,
                        fileSizeBytes = estSize,
                        resolution = resText,
                        referer = fRef,
                        userAgent = fUa,
                        cookie = cookie
                    )
                )
            }
        }

        // Fallback to top-level url if formats list yielded nothing
        if (results.isEmpty()) {
            val topUrl = info.optString("url", "")
            if (topUrl.startsWith("http://") || topUrl.startsWith("https://")) {
                val isHls = topUrl.lowercase(Locale.US).contains(".m3u8")
                results.add(
                    ExtractedOption(
                        title = title,
                        label = "Best",
                        type = if (isHls) "HLS" else "MP4",
                        previewVideoUrl = topUrl,
                        previewAudioUrl = "",
                        sourceUrl = url,
                        formatSelector = "bestvideo+bestaudio/best",
                        thumbnailUrl = thumb,
                        durationMs = durMs,
                        fileSizeBytes = -1L,
                        resolution = "",
                        referer = hdrRef,
                        userAgent = hdrUa,
                        cookie = cookie
                    )
                )
            }
        }

        return results
    }

    @Throws(Exception::class)
    fun downloadVideo(
        context: Context,
        url: String,
        formatSelector: String,
        referer: String,
        cookie: String,
        userAgent: String,
        workDir: File,
        baseName: String,
        processId: String,
        listener: ProgressListener
    ): File {
        ensureInitialized(context)

        val outTemplate = File(workDir, "$baseName.%(ext)s").absolutePath
        val request = YoutubeDLRequest(url)
        request.addOption("--no-playlist")
        request.addOption("--no-warnings")
        request.addOption("--retries", "5")
        request.addOption("--fragment-retries", "5")
        request.addOption("--concurrent-fragments", "4")
        request.addOption("--merge-output-format", "mp4")
        if (formatSelector.isNotEmpty()) {
            request.addOption("-f", formatSelector)
        }
        if (referer.isNotEmpty()) {
            request.addOption("--referer", referer)
        }
        if (userAgent.isNotEmpty()) {
            request.addOption("--user-agent", userAgent)
        }
        if (cookie.isNotEmpty()) {
            request.addOption("--add-header", "Cookie:$cookie")
        }
        request.addOption("-o", outTemplate)

        YoutubeDL.getInstance().execute(request, processId) { progress, eta, line ->
            listener.onProgress(progress, eta, line)
        }

        val candidates = workDir.listFiles { f ->
            f.isFile && f.name.startsWith("$baseName.")
                    && !f.name.endsWith(".part")
                    && !f.name.endsWith(".ytdl")
                    && !f.name.endsWith(".temp")
        }
        if (candidates != null && candidates.isNotEmpty()) {
            return candidates.maxByOrNull { it.length() }!!
        }
        throw Exception("Output file not created")
    }

    fun cancel(processId: String) {
        try {
            YoutubeDL.getInstance().destroyProcessById(processId)
        } catch (_: Exception) {
        }
    }

    private fun scoreFormat(f: JSONObject): Double {
        val ext = f.optString("ext", "").lowercase(Locale.US)
        val vc = f.optString("vcodec", "").lowercase(Locale.US)
        val proto = f.optString("protocol", "").lowercase(Locale.US)
        val tbr = f.optDouble("tbr", 0.0)
        var score = tbr
        if (ext == "mp4") score += 5000.0
        if (vc.contains("avc") || vc.contains("h264")) score += 4000.0
        if (proto == "https" || proto == "http") score += 2000.0
        if (vc.contains("av01")) score -= 1500.0 // prefer H264 for wider hardware playback
        return score
    }

    private fun getSizeBytes(f: JSONObject): Long {
        val s1 = f.optLong("filesize", -1L)
        if (s1 > 0) return s1
        return f.optLong("filesize_approx", -1L)
    }

    private fun pickThumbnail(info: JSONObject): String {
        val direct = info.optString("thumbnail", "")
        if (direct.startsWith("http")) return direct
        val arr: JSONArray? = info.optJSONArray("thumbnails")
        if (arr != null) {
            for (i in arr.length() - 1 downTo 0) {
                val u = arr.optJSONObject(i)?.optString("url", "") ?: ""
                if (u.startsWith("http")) return u
            }
        }
        return ""
    }
}
