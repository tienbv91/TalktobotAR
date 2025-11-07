/*
package com.ai.talktobotar.feature.home

import android.R
import android.app.*
import android.content.ContentValues
import android.content.Intent
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import java.io.File

class HorrorCaptureService : Service() {

    companion object {
        const val ACTION_START = "com.ai.talktobotar.CAPTURE_START"
        const val ACTION_STOP  = "com.ai.talktobotar.CAPTURE_STOP"

        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_DATA_INTENT = "dataIntent"

        private const val NOTI_ID = 7771
        private const val CHANNEL_ID = "horror_capture"
        private const val CHANNEL_NAME = "Horror Capture"
    }

    private var projection: MediaProjection? = null
    private var recorder: MediaRecorder? = null
    private var vdisplay: VirtualDisplay? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startCapture(intent)
            ACTION_STOP  -> stopCaptureInternal("manual-stop")
        }
        return START_NOT_STICKY
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun startCapture(intent: Intent) {
        // BẮT BUỘC: foreground trước khi dùng MediaProjection
        startForeground(NOTI_ID, buildNotification("Đang ghi màn hình"))

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val data = intent.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java) ?: return

        val mpManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = mpManager.getMediaProjection(resultCode, data)

        // Dùng Handler để tương thích API cũ
        val handler = Handler(Looper.getMainLooper())
        proj?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopCaptureInternal("projection-onStop")
            }
        }, handler)

        projection = proj

        // Chuẩn bị đầu ra
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val density = metrics.densityDpi

        recorder = MediaRecorder().apply {
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setVideoEncodingBitRate(8_000_000)
            setVideoFrameRate(30)
            setVideoSize(w, h)
        }

        val name = "HorrorV7_${System.currentTimeMillis()}"
        if (Build.VERSION.SDK_INT >= 29) {
            // API 29+: MediaStore + RELATIVE_PATH
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/HorrorCam")
            }
            val resolver = contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: run {
                stopCaptureInternal("create-uri-failed"); return
            }
            val pfd = resolver.openFileDescriptor(uri, "w") ?: run {
                stopCaptureInternal("open-fd-failed"); return
            }
            recorder!!.setOutputFile(pfd.fileDescriptor)
        } else {
            // API 24–28: ghi thẳng ra đường dẫn public (cần WRITE_EXTERNAL_STORAGE)
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                "HorrorCam"
            )
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, "$name.mp4")
            recorder!!.setOutputFile(outFile.absolutePath)
        }

        // Chuẩn bị & tạo VirtualDisplay
        recorder!!.prepare()
        vdisplay = projection?.createVirtualDisplay(
            "HorrorCamV7",
            w, h, density,
            0,
            recorder!!.surface,
            null, null
        )

        recorder!!.start()
    }

    private fun stopCaptureInternal(reason: String) {
        runCatching { recorder?.stop() }
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null

        runCatching { vdisplay?.release() }
        vdisplay = null

        runCatching { projection?.stop() }
        projection = null

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val stopIntent = Intent(this, HorrorCaptureService::class.java).apply {
            action = ACTION_STOP
        }
        val pStop = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.presence_video_online)
            .setContentTitle("HorrorCam – đang ghi")
            .setContentText(text)
            .setOngoing(true)
            .addAction(0, "Dừng", pStop)
            .build()
    }
}
*/
