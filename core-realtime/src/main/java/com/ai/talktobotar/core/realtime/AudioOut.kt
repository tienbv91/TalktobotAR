package com.ai.talktobotar.core.realtime

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.max

class AudioOut(
    private val sampleRate: Int = 16000,
    private val channelConfig: Int = AudioFormat.CHANNEL_OUT_MONO,
    private val audioFormat: Int = AudioFormat.ENCODING_PCM_16BIT,

    /** Kích thước queue (số chunk) */
    queueCapacity: Int = 64,

    /** Prebuffer trước khi phát (ms) để giảm lác/đứt tiếng) */
    private val prebufferMs: Int = 120
) {
    private var track: AudioTrack? = null
    private val running = AtomicBoolean(false)
    private var worker: Thread? = null

    private val queue = ArrayBlockingQueue<ByteArray>(queueCapacity)

    /** Tắt/mở drop-oldest khi queue đầy (true = bỏ chunk cũ để giữ độ trễ thấp) */
    var dropOldestOnOverflow: Boolean = true

    /** Volume 0f..1f (áp dụng sau khi start). */
    var volume: Float = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            track?.setVolume(field)
        }

    /** Nếu muốn chỉnh âm lượng bằng hàm, dùng tên khác để tránh clash với setter JVM. */
    fun setOutputVolume(v: Float) {
        volume = v // dùng setter của property
    }

    /** Bắt đầu phát */
    fun start() {
        if (running.get()) return

        val bytesPerSample = when (audioFormat) {
            AudioFormat.ENCODING_PCM_8BIT  -> 1
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            else                           -> 2
        }
        val channels = if (channelConfig == AudioFormat.CHANNEL_OUT_MONO) 1 else 2
        val bytesPerFrame = bytesPerSample * channels

        val attr = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val fmt = AudioFormat.Builder()
            .setEncoding(audioFormat)
            .setSampleRate(sampleRate)
            .setChannelMask(channelConfig)
            .build()

        val minBuf = AudioTrack.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        val bufferSize = roundUpToMultiple(
            max(minBuf, sampleRate * bytesPerFrame * 2 /*~200ms*/ ),
            bytesPerFrame
        )

        val t = AudioTrack(attr, fmt, bufferSize, AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE)
        if (t.state != AudioTrack.STATE_INITIALIZED) {
            Log.e(TAG, "AudioTrack not initialized (minBuf=$minBuf, bufferSize=$bufferSize)")
            t.release()
            return
        }

        t.setVolume(volume)
        t.play()
        if (t.playState != AudioTrack.PLAYSTATE_PLAYING) {
            Log.e(TAG, "AudioTrack failed to play")
            t.release()
            return
        }

        track = t
        running.set(true)

        // Worker phát audio
        worker = thread(name = "AudioOut-Worker", isDaemon = true) {
            try {
                // Prebuffer để tránh underflow ban đầu
                val preBytesTarget = max(bytesPerFrame, (sampleRate * bytesPerFrame * prebufferMs) / 1000)
                var preAccum = 0
                while (running.get() && preAccum < preBytesTarget) {
                    val chunk = queue.poll(50, TimeUnit.MILLISECONDS) ?: continue
                    writeBlocking(t, chunk)
                    preAccum += chunk.size
                }

                // Vòng phát chính
                while (running.get()) {
                    val data = queue.take() // block tới khi có chunk
                    writeBlocking(t, data)
                }
            } catch (ie: InterruptedException) {
                // normal stop
            } catch (th: Throwable) {
                Log.w(TAG, "AudioOut worker error", th)
            } finally {
                // drain & release
                try { t.stop() } catch (_: Throwable) {}
                try { t.release() } catch (_: Throwable) {}
                track = null
            }
        }
    }

    /** Đưa PCM 16-bit little-endian vào buffer phát */
    fun offerPcm(bytes: ByteArray) {
        if (!running.get()) return
        if (!queue.offer(bytes)) {
            if (dropOldestOnOverflow) {
                queue.poll() // drop oldest
                queue.offer(bytes)
            } else {
                // bỏ chunk mới
            }
        }
    }

    /** Xoá hết dữ liệu hàng đợi, giữ nguyên phát */
    fun flushQueue() {
        queue.clear()
        track?.flush()
    }

    /** Dừng phát & thu dọn */
    fun stop() {
        if (!running.get()) return
        running.set(false)

        // Đánh thức thread nếu nó đang block
        worker?.interrupt()
        queue.offer(ByteArray(0))

        // Chờ thread kết thúc nhanh
        try { worker?.join(300) } catch (_: Throwable) {}
        worker = null

        // Track sẽ được release trong worker finally, nhưng nếu cần chắc chắn:
        track?.let {
            try { it.stop() } catch (_: Throwable) {}
            try { it.release() } catch (_: Throwable) {}
        }
        track = null
        queue.clear()
    }

    private fun writeBlocking(t: AudioTrack, data: ByteArray) {
        var written = 0
        while (written < data.size && running.get()) {
            val n = t.write(data, written, data.size - written, AudioTrack.WRITE_BLOCKING)
            if (n <= 0) {
                Log.w(TAG, "AudioTrack.write returned $n")
                break
            }
            written += n
        }
    }

    private fun roundUpToMultiple(value: Int, multiple: Int): Int {
        if (multiple <= 0) return value
        val r = value % multiple
        return if (r == 0) value else value + (multiple - r)
    }

    companion object {
        private const val TAG = "AudioOut"
    }
}
