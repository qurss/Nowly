package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.LruCache
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

object MediaUtils {
    private const val MAX_PHOTO_DIM = 560
    private const val MAX_AVATAR_DIM = 220
    private const val MAX_PHOTO_BASE64_LEN = 420_000
    private const val MAX_AVATAR_BASE64_LEN = 160_000

    private val bitmapCache = LruCache<String, Bitmap>(24)

    fun createCameraCaptureUri(context: Context): Uri {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "nowly_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    suspend fun compressUriToBase64(
        context: Context,
        uri: Uri,
        maxDimension: Int = MAX_PHOTO_DIM,
        maxBase64Length: Int = MAX_PHOTO_BASE64_LEN,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val origW = boundsOpts.outWidth
            val origH = boundsOpts.outHeight
            if (origW <= 0 || origH <= 0) {
                return@withContext Result.failure(IllegalArgumentException("Could not decode image."))
            }
            var sampleSize = 1
            while (max(origW / sampleSize, origH / sampleSize) > maxDimension * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext Result.failure(IllegalArgumentException("Could not read image."))

            val scaled = scaleBitmapDown(decoded, maxDimension)
            var quality = 78
            var encoded = ""
            while (quality >= 25) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                if (encoded.length <= maxBase64Length) break
                quality -= 10
            }
            if (encoded.length > maxBase64Length) {
                val smaller = scaleBitmapDown(scaled, (maxDimension * 0.7f).toInt())
                val out = ByteArrayOutputStream()
                smaller.compress(Bitmap.CompressFormat.JPEG, 55, out)
                encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }
            if (encoded.length > maxBase64Length) {
                return@withContext Result.failure(IllegalArgumentException("Image is too large even after compression."))
            }
            Result.success(encoded)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun compressAvatarToBase64(context: Context, uri: Uri): Result<String> =
        compressUriToBase64(context, uri, MAX_AVATAR_DIM, MAX_AVATAR_BASE64_LEN)

    fun decodeBase64Bitmap(cacheKey: String, base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        bitmapCache.get(cacheKey)?.let { return it }
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            bitmapCache.put(cacheKey, bmp)
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleBitmapDown(source: Bitmap, maxDim: Int): Bitmap {
        val largest = max(source.width, source.height)
        if (largest <= maxDim) return source
        val scale = maxDim.toFloat() / largest.toFloat()
        val matrix = Matrix().apply { postScale(scale, scale) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun writeBase64AudioToTempFile(context: Context, cacheKey: String, base64: String): File? {
        return try {
            val dir = File(context.cacheDir, "voice").apply { mkdirs() }
            val safeKey = cacheKey.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val file = File(dir, "$safeKey.m4a")
            if (!file.exists() || file.length() == 0L) {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                FileOutputStream(file).use { it.write(bytes) }
            }
            file
        } catch (_: Exception) {
            null
        }
    }
}

class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startTimeMs: Long = 0L

    fun startRecording(): Result<Unit> = try {
        stopAndDiscard()
        val dir = File(context.cacheDir, "voice").apply { mkdirs() }
        val file = File(dir, "rec_${System.currentTimeMillis()}.m4a")
        outputFile = file
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        rec.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(32_000)
            setAudioSamplingRate(16_000)
            setMaxDuration(30_000)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = rec
        startTimeMs = System.currentTimeMillis()
        Result.success(Unit)
    } catch (e: Exception) {
        stopAndDiscard()
        Result.failure(e)
    }

    fun stopAndEncode(): Result<Pair<String, Long>> = try {
        val rec = recorder ?: return Result.failure(IllegalStateException("Not recording"))
        val durationMs = (System.currentTimeMillis() - startTimeMs).coerceIn(500L, 30_000L)
        rec.stop()
        rec.release()
        recorder = null
        val file = outputFile ?: return Result.failure(IllegalStateException("Missing audio file"))
        val bytes = file.readBytes()
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        file.delete()
        outputFile = null
        if (encoded.isBlank() || encoded.length > 440_000) {
            Result.failure(IllegalArgumentException("Voice note is empty or too large."))
        } else {
            Result.success(encoded to durationMs)
        }
    } catch (e: Exception) {
        stopAndDiscard()
        Result.failure(e)
    }

    fun stopAndDiscard() {
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        outputFile?.delete()
        outputFile = null
    }
}

class VoiceNotePlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    var activeMediaId: String? = null
        private set

    fun togglePlay(mediaId: String, base64: String, onFinished: () -> Unit): Result<Boolean> {
        if (activeMediaId == mediaId && player != null) {
            stop()
            return Result.success(false)
        }
        stop()
        val file = MediaUtils.writeBase64AudioToTempFile(context, mediaId, base64)
            ?: return Result.failure(IllegalStateException("Unable to decode voice note."))
        return try {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stop()
                    onFinished()
                }
                prepare()
                start()
            }
            player = mp
            activeMediaId = mediaId
            Result.success(true)
        } catch (e: Exception) {
            stop()
            Result.failure(e)
        }
    }

    fun stop() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        activeMediaId = null
    }
}
