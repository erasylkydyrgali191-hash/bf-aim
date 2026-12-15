package com.dropprompt.bfaim

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import kotlin.math.abs

class ScreenCaptureService : Service() {

    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data"
        private const val CHANNEL_ID = "bfaim_capture"

        @Volatile var isRunning = false
        @Volatile var targetRgb = 0xFF3030
        @Volatile var threshold = 30
        @Volatile var fov = 200
        @Volatile var smooth = 5f
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, -1) ?: -1
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)
        if (resultCode < 0 || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundNotification()
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(resultCode, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, Handler(Looper.getMainLooper()))

        val dm = resources.displayMetrics
        imageReader = ImageReader.newInstance(
            dm.widthPixels, dm.heightPixels, PixelFormat.RGBA_8888, 2
        )
        virtualDisplay = projection?.createVirtualDisplay(
            "bfaim", dm.widthPixels, dm.heightPixels, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, Handler(Looper.getMainLooper())
        )

        isRunning = true
        startLoop()
        return START_NOT_STICKY
    }

    private fun startLoop() {
        val worker = HandlerThread("bfaim-loop").also { it.start() }
        val h = Handler(worker.looper)
        val r = object : Runnable {
            override fun run() {
                if (!isRunning) return
                val image = imageReader?.acquireLatestImage()
                if (image != null) {
                    val bmp = Bitmap.createBitmap(
                        image.width, image.height, Bitmap.Config.ARGB_8888
                    )
                    bmp.copyPixelsFromBuffer(image.planes[0].buffer)
                    image.close()
                    process(bmp)
                }
                h.postDelayed(this, 30)
            }
        }
        h.post(r)
    }

    private fun process(bmp: Bitmap) {
        val t = FrameAnalyzer.findTarget(bmp, targetRgb, threshold, fov) ?: return
        val svc = AimAccessibilityService.instance ?: return
        val cx = bmp.width / 2f
        val cy = bmp.height / 2f
        val sx = t.dx / smooth
        val sy = t.dy / smooth
        if (abs(sx) < 3f && abs(sy) < 3f) {
            svc.tap(t.x.toFloat(), t.y.toFloat())
        } else {
            svc.swipe(cx, cy, cx + sx, cy + sy, 40)
        }
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, "BF Aim",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("BF Aim")
            .setContentText("Захват экрана активен")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                1, n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(1, n)
        }
    }

    override fun onDestroy() {
        isRunning = false
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
        super.onDestroy()
    }
}
