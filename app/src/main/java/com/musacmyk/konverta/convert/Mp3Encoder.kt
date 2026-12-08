package com.musacmyk.konverta.convert

import java.io.Closeable
import java.io.IOException
import java.io.OutputStream

/** LAME, compiled from app/src/main/cpp. Takes 16-bit PCM (interleaved when stereo). */
class Mp3Encoder(sampleRate: Int, private val channels: Int, bitrateKbps: Int) : Closeable {
    private var handle: Long = nativeOpen(sampleRate, channels, bitrateKbps)
    private var buffer = ByteArray(32 * 1024)

    init {
        if (handle == 0L) throw IOException("Encoder MP3 tidak bisa dimulai ($sampleRate Hz, $channels kanal)")
    }

    fun encode(pcm: ShortArray, frames: Int, sink: OutputStream) {
        if (frames <= 0) return
        val need = (frames * 1.25 + 7200).toInt()
        if (buffer.size < need) buffer = ByteArray(need)
        val n = nativeEncode(handle, pcm, frames, channels, buffer)
        if (n < 0) throw IOException("Encoder MP3 error ($n)")
        sink.write(buffer, 0, n)
    }

    fun flush(sink: OutputStream) {
        val n = nativeFlush(handle, buffer)
        if (n > 0) sink.write(buffer, 0, n)
    }

    override fun close() {
        if (handle != 0L) {
            nativeClose(handle)
            handle = 0L
        }
    }

    companion object {
        init {
            System.loadLibrary("mp3lame")
        }

        @JvmStatic
        external fun nativeOpen(sampleRate: Int, channels: Int, bitrate: Int): Long

        @JvmStatic
        external fun nativeEncode(handle: Long, pcm: ShortArray, frames: Int, channels: Int, out: ByteArray): Int

        @JvmStatic
        external fun nativeFlush(handle: Long, out: ByteArray): Int

        @JvmStatic
        external fun nativeClose(handle: Long)
    }
}
