package com.musacmyk.konverta.convert

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Part of a video or audio file to keep, from "Potong". [endMs] null = to the end. */
data class Clip(val startMs: Long, val endMs: Long?)

object MediaConvert {

    // ------------------------------------------------------------------ video/audio → MP3 (MediaCodec decode + LAME)

    suspend fun toMp3(
        context: Context,
        uri: Uri,
        bitrateKbps: Int,
        sink: OutputStream,
        clip: Clip? = null,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: Mp3Encoder? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("File ini tidak punya suara")
            extractor.selectTrack(track)
            val startUs = (clip?.startMs ?: 0L) * 1000L
            val endUs = clip?.endMs?.let { it * 1000L } ?: Long.MAX_VALUE
            if (startUs > 0) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L

            val codec = MediaCodec.createDecoderByType(mime)
            decoder = codec
            codec.configure(format, null, null, 0)
            codec.start()

            var inChannels = 0
            var outChannels = 0
            var isFloat = false
            var pcm = ShortArray(0)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            fun setup(f: MediaFormat) {
                inChannels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                val rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val encoding = if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                else AudioFormat.ENCODING_PCM_16BIT
                isFloat = when (encoding) {
                    AudioFormat.ENCODING_PCM_FLOAT -> true
                    AudioFormat.ENCODING_PCM_16BIT -> false
                    else -> throw IOException("Format suara ini belum didukung (PCM $encoding)")
                }
                if (encoder == null) {
                    outChannels = if (inChannels == 1) 1 else 2
                    encoder = Mp3Encoder(rate, outChannels, bitrateKbps)
                }
            }

            while (!outputDone) {
                ensureActive()
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buf = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0 || extractor.sampleTime > endUs) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    setup(codec.outputFormat)
                } else if (outIndex >= 0) {
                    val inRange = info.presentationTimeUs >= startUs && info.presentationTimeUs <= endUs
                    if (info.size > 0 && inRange) {
                        if (encoder == null) setup(codec.outputFormat)
                        val buf = codec.getOutputBuffer(outIndex)!!
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val ordered = buf.slice().order(ByteOrder.nativeOrder())
                        val samples: Int
                        val input = if (isFloat) {
                            val fb = ordered.asFloatBuffer()
                            samples = fb.remaining()
                            ShortArray(samples) { i -> (fb.get(i).coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
                        } else {
                            val sb = ordered.asShortBuffer()
                            samples = sb.remaining()
                            ShortArray(samples).also { sb.get(it) }
                        }
                        val frames = samples / inChannels
                        val needed = frames * outChannels
                        if (pcm.size < needed) pcm = ShortArray(needed)
                        downmix(input, frames, inChannels, outChannels, pcm)
                        encoder!!.encode(pcm, frames, sink)
                        val spanUs = (if (endUs == Long.MAX_VALUE) durationUs else min(endUs, durationUs)) - startUs
                        if (spanUs > 0) onProgress(((info.presentationTimeUs - startUs).toFloat() / spanUs).coerceIn(0f, 1f))
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            val enc = encoder ?: throw IOException("Tidak ada suara yang bisa dibaca dari file ini")
            enc.flush(sink)
            onProgress(1f)
        } finally {
            decoder?.let {
                runCatching { it.stop() }
                runCatching { it.release() }
            }
            extractor.release()
            encoder?.close()
        }
    }

    private fun downmix(input: ShortArray, frames: Int, inCh: Int, outCh: Int, out: ShortArray) {
        if (inCh == outCh) {
            System.arraycopy(input, 0, out, 0, frames * outCh)
            return
        }
        // More than two channels (e.g. 5.1: FL FR FC LFE BL BR): front pair plus some centre.
        for (f in 0 until frames) {
            val base = f * inCh
            val centre = if (inCh >= 3) input[base + 2] * 0.707f else 0f
            val l = input[base] + centre
            val r = input[base + 1] + centre
            out[f * 2] = l.toInt().coerceIn(-32768, 32767).toShort()
            out[f * 2 + 1] = r.toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    // ------------------------------------------------------------------ Media3 Transformer: M4A, MP4, 720p, compress

    data class VideoInfo(val width: Int, val height: Int, val durationMs: Long, val rotation: Int)

    fun videoInfo(context: Context, uri: Uri): VideoInfo {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            fun num(key: Int) = r.extractMetadata(key)?.toLongOrNull() ?: 0L
            return VideoInfo(
                width = num(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(),
                height = num(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt(),
                durationMs = num(MediaMetadataRetriever.METADATA_KEY_DURATION),
                rotation = num(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION).toInt(),
            )
        } finally {
            runCatching { r.release() }
        }
    }

    /**
     * Runs Media3 Transformer. [shortSide] scales the video down so its shorter side is at most that many pixels
     * (never up). [videoBitrate] in bits per second. [audioOnly] drops the picture and writes an AAC .m4a.
     */
    @OptIn(UnstableApi::class)
    suspend fun transform(
        context: Context,
        input: Uri,
        output: File,
        audioOnly: Boolean = false,
        removeAudio: Boolean = false,
        shortSide: Int? = null,
        videoBitrate: Int? = null,
        clip: Clip? = null,
        onProgress: (Float) -> Unit,
    ) {
        val effects: List<Effect> = if (!audioOnly && shortSide != null) {
            val info = withContext(Dispatchers.IO) { videoInfo(context, input) }
            // Size as the video is shown (portrait phone videos are stored landscape + rotation).
            var w = info.width
            var h = info.height
            if (info.rotation == 90 || info.rotation == 270) {
                val t = w
                w = h
                h = t
            }
            val short = min(w, h)
            if (short > shortSide) {
                val s = shortSide.toFloat() / short
                val outW = max(2, (w * s / 2).roundToInt() * 2)
                val outH = max(2, (h * s / 2).roundToInt() * 2)
                listOf(Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT))
            } else emptyList()
        } else emptyList()

        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Unit> { cont ->
                val builder = Transformer.Builder(context).setAudioMimeType(MimeTypes.AUDIO_AAC)
                if (!audioOnly) builder.setVideoMimeType(MimeTypes.VIDEO_H264)
                if (!audioOnly && videoBitrate != null) {
                    builder.setEncoderFactory(
                        DefaultEncoderFactory.Builder(context)
                            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(videoBitrate).build())
                            .build()
                    )
                }
                val handler = Handler(Looper.getMainLooper())
                builder.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        handler.removeCallbacksAndMessages(null)
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        handler.removeCallbacksAndMessages(null)
                        if (cont.isActive) {
                            cont.resumeWithException(IOException(exportException.message ?: "Konversi gagal", exportException))
                        }
                    }
                })
                val transformer = builder.build()
                val mediaItem = MediaItem.Builder().setUri(input).apply {
                    if (clip != null) {
                        setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(clip.startMs)
                                .apply { if (clip.endMs != null) setEndPositionMs(clip.endMs) }
                                .build()
                        )
                    }
                }.build()
                val item = EditedMediaItem.Builder(mediaItem)
                    .setRemoveVideo(audioOnly)
                    .setRemoveAudio(removeAudio && !audioOnly)
                    .setEffects(Effects(emptyList(), effects))
                    .build()
                transformer.start(item, output.absolutePath)

                val holder = ProgressHolder()
                val poll = object : Runnable {
                    override fun run() {
                        if (!cont.isActive) return
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgress(holder.progress / 100f)
                        }
                        handler.postDelayed(this, 400)
                    }
                }
                handler.post(poll)
                cont.invokeOnCancellation {
                    handler.post {
                        handler.removeCallbacksAndMessages(null)
                        transformer.cancel()
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ video → GIF

    const val GIF_FPS = 10
    const val GIF_MAX_SECONDS = 15
    private const val GIF_MAX_WIDTH = 480

    /** Longest GIF when the user picked a part of the video with "Potong". */
    const val GIF_MAX_CLIP_SECONDS = 30

    suspend fun toGif(context: Context, uri: Uri, sink: OutputStream, clip: Clip? = null, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.Default) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, uri)
                val durationMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    ?: throw IOException("Durasi video tidak terbaca")
                var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rotation = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (rotation == 90 || rotation == 270) {
                    val t = w; w = h; h = t
                }
                if (w <= 0 || h <= 0) throw IOException("Ukuran video tidak terbaca")
                val scale = min(1f, GIF_MAX_WIDTH.toFloat() / w)
                val outW = max(2, (w * scale).roundToInt())
                val outH = max(2, (h * scale).roundToInt())
                val startMs = (clip?.startMs ?: 0L).coerceIn(0L, max(0L, durationMs - 100))
                val lengthMs = if (clip != null) {
                    min((clip.endMs ?: durationMs) - startMs, GIF_MAX_CLIP_SECONDS * 1000L).coerceAtLeast(100L)
                } else min(durationMs, GIF_MAX_SECONDS * 1000L)
                val frames = max(1, (lengthMs * GIF_FPS / 1000).toInt())
                val pixels = IntArray(outW * outH)

                GifEncoder(sink, outW, outH, 100 / GIF_FPS).use { gif ->
                    for (i in 0 until frames) {
                        ensureActive()
                        val timeUs = startMs * 1000L + i * 1_000_000L / GIF_FPS
                        val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            r.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, outW, outH)
                        } else {
                            r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        } ?: continue
                        val sized = if (frame.width != outW || frame.height != outH) {
                            Bitmap.createScaledBitmap(frame, outW, outH, true)
                        } else frame
                        sized.getPixels(pixels, 0, outW, 0, 0, outW, outH)
                        gif.addFrame(pixels)
                        if (sized !== frame) sized.recycle()
                        frame.recycle()
                        onProgress((i + 1f) / frames)
                    }
                }
            } finally {
                runCatching { r.release() }
            }
        }
}
