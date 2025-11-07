package com.ai.talktobotar.core.realtime

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ghi âm PCM16 MONO chunk theo chu kỳ cố định, tối ưu cho thoại realtime.
 * - Trả về mức âm **dBFS** (âm) qua onLevel để UI/VM tự chuẩn hoá.
 * - Bật AEC/NS/AGC nếu phần cứng hỗ trợ (VOICE_COMMUNICATION ưu tiên).
 */
class AudioIn(
    /** Ưu tiên 16k cho Realtime */
    private val preferredSampleRate: Int = 16000,
    /** Cỡ chunk mong muốn (ms) */
    private val chunkMs: Int = 100,
    /** Nguồn ghi âm – tối ưu cho thoại */
    private val audioSource: Int = MediaRecorder.AudioSource.VOICE_COMMUNICATION,
    private val channelConfig: Int = AudioFormat.CHANNEL_IN_MONO,
    private val audioFormat: Int = AudioFormat.ENCODING_PCM_16BIT,
    /** Bật các hiệu ứng nếu phần cứng hỗ trợ */
    private val enableAec: Boolean = true,
    private val enableNs: Boolean = true,
    private val enableAgc: Boolean = true,
) {
    private var record: AudioRecord? = null
    private var job: Job? = null
    private val running = AtomicBoolean(false)

    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    @Volatile
    var actualSampleRate: Int = preferredSampleRate
        private set

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

    fun isRunning(): Boolean = running.get()

    /**
     * Bắt đầu ghi.
     * @param onLevel dBFS âm [-45..0] (đã clamp), dùng để hiển thị meter/butterfly.
     */
    fun start(
        scope: CoroutineScope,
        context: Context,
        onChunk: (ByteArray) -> Unit,
        onLevel: ((Float) -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        if (running.get()) return

        // ⛔ Không có quyền → không tạo AudioRecord
        if (!hasPermission(context)) {
            onError?.invoke("mic_permission_missing")
            return
        }

        // Chọn sample rate hợp lệ & khởi tạo AudioRecord an toàn
        val tryRates = listOf(preferredSampleRate, 16000, 24000, 8000, 44100).distinct()
        var rec: AudioRecord? = null
        var chosenRate = preferredSampleRate

        fun tryBuild(rate: Int, src: Int): AudioRecord? {
            val minBuf = AudioRecord.getMinBufferSize(rate, channelConfig, audioFormat)
            if (minBuf <= 0) return null
            // buffer ≥ min, nới thêm để tránh underrun (x4)
            val bufSize = max(minBuf, rate * 4)
            return try {
                val r = AudioRecord(src, rate, channelConfig, audioFormat, bufSize)
                if (r.state == AudioRecord.STATE_INITIALIZED) r else {
                    runCatching { r.release() }
                    null
                }
            } catch (_: SecurityException) {
                null
            } catch (_: Throwable) {
                null
            }
        }

        loop@ for (rate in tryRates) {
            // Ưu tiên VOICE_COMMUNICATION
            tryBuild(rate, audioSource)?.let { r ->
                rec = r; chosenRate = rate; break@loop
            }
            // Fallback MIC
            tryBuild(rate, MediaRecorder.AudioSource.MIC)?.let { r ->
                rec = r; chosenRate = rate; break@loop
            }
        }

        if (rec == null) {
            onError?.invoke("audio_record_init_failed")
            return
        }

        record = rec
        actualSampleRate = chosenRate

        // Bật AEC/NS/AGC nếu phần cứng hỗ trợ (không crash nếu không có)
        try {
            if (enableAec && AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
            }
        } catch (_: Throwable) {}
        try {
            if (enableNs && NoiseSuppressor.isAvailable()) {
                ns = NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true }
            }
        } catch (_: Throwable) {}
        try {
            if (enableAgc && AutomaticGainControl.isAvailable()) {
                agc = AutomaticGainControl.create(rec.audioSessionId)?.apply { enabled = true }
            }
        } catch (_: Throwable) {}

        // Tính kích thước frame (PCM16 mono => 2 bytes/sample)
        // clamp tối thiểu ~10ms@16k & tối đa ~2 * 1s-frame để tránh chunk quá lớn
        val frameBytes = min(
            max((chosenRate * 2 * chunkMs) / 1000, 320),
            chosenRate * 2 * 2
        )
        // đảm bảo chẵn bội 2 (mẫu 16-bit)
        val safeFrame = if (frameBytes % 2 == 0) frameBytes else frameBytes + 1
        val buf = ByteArray(safeFrame)

        // Bắt đầu ghi
        try {
            rec.startRecording()
        } catch (_: SecurityException) {
            onError?.invoke("security_exception_no_permission")
            stop()
            return
        } catch (t: Throwable) {
            onError?.invoke("start_recording_failed:${t.message}")
            stop()
            return
        }

        running.set(true)
        job = scope.launch(Dispatchers.IO) {
            var warmupLeft = 1 // bỏ 1 chunk đầu cho êm
            try {
                while (isActive && running.get()) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n > 0) {
                        if (warmupLeft > 0) {
                            warmupLeft--
                            continue
                        }
                        onChunk(if (n == buf.size) buf else buf.copyOf(n))
                        onLevel?.invoke(levelDb(buf, n)) // dBFS âm [-45..0]
                    } else if (n == AudioRecord.ERROR_INVALID_OPERATION || n == AudioRecord.ERROR_BAD_VALUE) {
                        onError?.invoke("audio_read_error:$n")
                        break
                    }
                }
            } catch (t: Throwable) {
                onError?.invoke("audio_loop_crash:${t.message}")
            } finally {
                stop()
            }
        }
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        job?.cancel(); job = null
        runCatching { record?.stop() }
        runCatching { aec?.enabled = false; aec?.release(); aec = null }
        runCatching { ns?.enabled = false;  ns?.release();  ns  = null }
        runCatching { agc?.enabled = false; agc?.release(); agc = null }
        runCatching { record?.release() }
        record = null
    }

    /**
     * Tính dBFS (âm). Clamp về [-45..0] để UI mượt và hợp với ngưỡng barge-in.
     */
    private fun levelDb(pcm: ByteArray, len: Int): Float {
        if (len <= 1) return -45f
        var i = 0
        var sum = 0.0
        var samples = 0
        while (i + 1 < len) {
            val s = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xff)).toShort().toInt()
            sum += (s * s).toDouble()
            samples++
            i += 2
        }
        if (samples == 0) return -45f
        val rms = sqrt(sum / samples)
        // tránh log(0)
        val db = 20.0 * log10((rms / 32768.0).coerceAtLeast(1e-6))
        return db.toFloat().coerceIn(-45f, 0f)
    }
}
