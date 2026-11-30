package com.example.bac1

import android.content.ContentValues
import android.content.Context
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Surface
import java.io.File

// بيسجّل السبورة (BoardView) كفيديو، بصوت من المايك أو من غير
class BoardRecorder(private val ctx: Context, private val board: BoardView) {

    private var recorder: MediaRecorder? = null
    private var surface: Surface? = null
    private var vw = 0
    private var vh = 0
    private val handler = Handler(Looper.getMainLooper())

    var recording = false
        private set
    var paused = false
        private set

    private var startMs = 0L
    private var pausedTotal = 0L
    private var pauseStart = 0L

    private val frameTask = object : Runnable {
        override fun run() {
            if (!recording || paused) return
            val s = surface
            if (s != null && s.isValid) {
                try {
                    val c = s.lockHardwareCanvas()
                    try {
                        board.drawFrame(c, vw, vh)
                    } finally {
                        s.unlockCanvasAndPost(c)
                    }
                } catch (e: Exception) {
                }
            }
            handler.postDelayed(this, 33)
        }
    }

    private fun even(n: Int): Int = maxOf(2, (n / 2) * 2)

    @Suppress("DEPRECATION")
    private fun newRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()

    // بيرجّع null لو نجح، أو رسالة الخطأ
    fun start(withAudio: Boolean, longSide: Int, bitrate: Int): String? {
        if (recording) return null
        val w = board.width
        val h = board.height
        if (w <= 0 || h <= 0) return "السبورة لسه ما اتفتحتش"
        val sc = longSide.toFloat() / maxOf(w, h)
        vw = even((w * sc).toInt())
        vh = even((h * sc).toInt())

        val f = File(ctx.cacheDir, "rec_${System.currentTimeMillis()}.mp4")
        val r = newRecorder()
        try {
            if (withAudio) r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setOutputFile(f.absolutePath)
            r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            r.setVideoSize(vw, vh)
            r.setVideoFrameRate(30)
            r.setVideoEncodingBitRate(bitrate)
            if (withAudio) {
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(128000)
                r.setAudioSamplingRate(44100)
            }
            r.prepare()
            surface = r.surface
            r.start()
        } catch (e: Exception) {
            try { r.release() } catch (x: Exception) { }
            f.delete()
            return if (withAudio) "تعذّر بدء التسجيل. اتأكد إن المايك مش مستخدم في تطبيق تاني، أو جرّب جودة 720p"
            else "تعذّر بدء التسجيل. جرّب جودة 720p"
        }
        recorder = r
        recording = true
        paused = false
        startMs = SystemClock.elapsedRealtime()
        pausedTotal = 0L
        currentFile = f
        handler.post(frameTask)
        return null
    }

    private var currentFile: File? = null

    fun elapsedMs(): Long {
        if (!recording) return 0L
        val now = if (paused) pauseStart else SystemClock.elapsedRealtime()
        return (now - startMs - pausedTotal).coerceAtLeast(0L)
    }

    fun pause() {
        if (!recording || paused) return
        try {
            recorder?.pause()
            paused = true
            pauseStart = SystemClock.elapsedRealtime()
            handler.removeCallbacks(frameTask)
        } catch (e: Exception) {
        }
    }

    fun resume() {
        if (!recording || !paused) return
        try {
            recorder?.resume()
            pausedTotal += SystemClock.elapsedRealtime() - pauseStart
            paused = false
            handler.post(frameTask)
        } catch (e: Exception) {
        }
    }

    // بيوقف ويرجّع الملف المؤقت، أو null لو التسجيل قصير جدًا أو فشل
    fun stop(): File? {
        if (!recording) return null
        recording = false
        paused = false
        handler.removeCallbacks(frameTask)
        val r = recorder
        val f = currentFile
        var ok = true
        try { r?.stop() } catch (e: RuntimeException) { ok = false }
        try { r?.release() } catch (e: Exception) { }
        try { surface?.release() } catch (e: Exception) { }
        recorder = null
        surface = null
        currentFile = null
        if (!ok) {
            f?.delete()
            return null
        }
        return f
    }

    // بيحفظ الفيديو في المعرض (Movies/1Bac). أندرويد 10 أو أحدث. لازم يتندهي من Thread
    fun saveToGallery(src: File): Uri? {
        if (Build.VERSION.SDK_INT < 29) return null
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "1Bac_board_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/1Bac")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val cr = ctx.contentResolver
        val uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            val out = cr.openOutputStream(uri) ?: throw Exception("no stream")
            out.use { o -> src.inputStream().use { it.copyTo(o) } }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            cr.update(uri, values, null, null)
            src.delete()
            uri
        } catch (e: Exception) {
            try { cr.delete(uri, null, null) } catch (x: Exception) { }
            null
        }
    }
}
