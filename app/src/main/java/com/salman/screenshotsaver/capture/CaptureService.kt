package com.salman.screenshotsaver.capture

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.salman.screenshotsaver.MainActivity
import com.salman.screenshotsaver.R
import com.salman.screenshotsaver.ScreenshotSaverApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class CaptureService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var repository: com.salman.screenshotsaver.data.CardRepository

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private var captureWidth = 0
    private var captureHeight = 0
    private var captureDensityDpi = 0

    private val isCapturing = AtomicBoolean(false)
    private val frameLock = Any()
    private var captureActive = false
    private var captureStartMs = 0L
    private var deliverImmediately = false
    private var pendingCleanBitmap: Bitmap? = null
    private var pendingFallbackBitmap: Bitmap? = null
    private var frameCallback: ((Bitmap?) -> Unit)? = null
    private var frameTimeoutRunnable: Runnable? = null

    // Overlay views
    private var overlayRoot: FrameLayout? = null
    private var expandedPanel: LinearLayout? = null
    private var collapsedBubble: FrameLayout? = null
    private var statusBadge: TextView? = null
    private var bubbleText: TextView? = null
    private var undoButton: ImageView? = null
    private var currentCardButton: FrameLayout? = null
    private var newCardButton: FrameLayout? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var isCollapsed = false

    private var isStopped = false
    private var isUserStopping = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post {
                if (!isStopped && !isUserStopping) {
                    pauseSessionForRelock()
                }
            }
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            if (width > 0 && height > 0 && (width != captureWidth || height != captureHeight)) {
                mainHandler.post {
                    if (!isStopped && mediaProjection != null) {
                        setupVirtualDisplay(width, height, getDisplayDensity())
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        repository = (application as ScreenshotSaverApp).repository
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isUserStopping = true
                stopSession(showToast = false)
                return START_NOT_STICKY
            }

            ACTION_SET_ACTIVE_CARD -> {
                val cardId = intent.getLongExtra(EXTRA_CARD_ID, -1L)
                if (cardId > 0L && CaptureStateHolder.state.value.isRunning) {
                    serviceScope.launch {
                        val summary = repository.getCardSummary(cardId)
                        if (summary != null) {
                            CaptureStateHolder.update {
                                it.copy(
                                    activeCardId = cardId,
                                    activeCardNumber = summary.first,
                                    activeImageCount = summary.second,
                                    lastImageId = null
                                )
                            }
                            updateOverlayLabels()
                            showFeedback("کارت #${summary.first} فعال شد", isError = false)
                        }
                    }
                }
                return START_STICKY
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (!Settings.canDrawOverlays(this)) {
                    Toast.makeText(this, "لطفاً دسترسی نمایش روی اپ‌های دیگر را فعال کنید", Toast.LENGTH_LONG).show()
                    stopSelf()
                    return START_NOT_STICKY
                }

                val resumeSession = intent.getBooleanExtra(EXTRA_RESUME_SESSION, false)
                val pendingCapture = intent.getBooleanExtra(EXTRA_PENDING_CAPTURE, false)
                val pendingStartNewCard = intent.getBooleanExtra(EXTRA_PENDING_START_NEW_CARD, false)

                isStopped = false
                isUserStopping = false
                startForegroundProjectionCompat()
                startProjection(
                    resultCode = resultCode,
                    data = resultData,
                    resumeSession = resumeSession,
                    pendingCapture = pendingCapture,
                    pendingStartNewCard = pendingStartNewCard
                )
                return START_NOT_STICKY
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun startForegroundProjectionCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startForegroundPausedCompat() {
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {
            updateNotification()
        }
    }

    private fun pauseSessionForRelock() {
        if (isStopped || isUserStopping) return
        cleanupProjection()
        CaptureStateHolder.update {
            it.copy(
                isRunning = true,
                isPausedNeedsPermission = true
            )
        }
        startForegroundPausedCompat()
        if (overlayRoot == null && Settings.canDrawOverlays(this)) {
            showOverlay()
        } else {
            updateOverlayLabels()
        }
        updateNotification()
    }

    private fun startProjection(
        resultCode: Int,
        data: Intent,
        resumeSession: Boolean,
        pendingCapture: Boolean,
        pendingStartNewCard: Boolean
    ) {
        try {
            cleanupProjection()
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = manager.getMediaProjection(resultCode, data)
            if (projection == null) {
                stopSession(showToast = true, toastMessage = "شروع ضبط صفحه ناموفق بود")
                return
            }

            mediaProjection = projection
            projection.registerCallback(projectionCallback, mainHandler)

            ensureCaptureThread()
            val (w, h) = getRealScreenSize()
            setupVirtualDisplay(w, h, getDisplayDensity())

            if (resumeSession) {
                CaptureStateHolder.update {
                    it.copy(
                        isRunning = true,
                        isPausedNeedsPermission = false,
                        lastError = null
                    )
                }
            } else {
                CaptureStateHolder.update {
                    CaptureSessionState(
                        isRunning = true,
                        isPausedNeedsPermission = false,
                        activeCardId = null,
                        activeCardNumber = null,
                        activeImageCount = 0,
                        sessionCaptures = 0,
                        lastImageId = null,
                        lastError = null
                    )
                }
            }

            if (overlayRoot == null) {
                showOverlay()
            } else {
                updateOverlayLabels()
            }
            updateNotification()

            if (pendingCapture) {
                mainHandler.postDelayed({
                    if (!isStopped && mediaProjection != null && !CaptureStateHolder.state.value.isPausedNeedsPermission) {
                        requestCapture(startNewCard = pendingStartNewCard)
                    }
                }, 420L)
            }
        } catch (t: Throwable) {
            CaptureStateHolder.update { it.copy(isRunning = false, lastError = t.message) }
            stopSession(showToast = true, toastMessage = "خطا در شروع ضبط صفحه")
        }
    }

    private fun ensureCaptureThread() {
        if (captureThread == null) {
            captureThread = HandlerThread("ScreenCaptureThread").also {
                it.start()
                captureHandler = Handler(it.looper)
            }
        }
    }

    @SuppressLint("WrongConstant")
    private fun setupVirtualDisplay(width: Int, height: Int, densityDpi: Int) {
        val projection = mediaProjection ?: return
        val handler = captureHandler ?: return

        captureWidth = width.coerceAtLeast(1)
        captureHeight = height.coerceAtLeast(1)
        captureDensityDpi = densityDpi.coerceAtLeast(120)

        val newReader = ImageReader.newInstance(
            captureWidth,
            captureHeight,
            PixelFormat.RGBA_8888,
            2
        )
        newReader.setOnImageAvailableListener({ reader ->
            val image = try {
                reader.acquireLatestImage()
            } catch (_: Throwable) {
                null
            } ?: return@setOnImageAvailableListener

            val now = SystemClock.elapsedRealtime()
            var mode = 0 // 0=idle, 1=store fallback, 2=store clean, 3=deliver now
            synchronized(frameLock) {
                if (captureActive) {
                    val elapsed = now - captureStartMs
                    mode = when {
                        deliverImmediately -> {
                            captureActive = false
                            deliverImmediately = false
                            3
                        }
                        elapsed >= CLEAN_FRAME_DELAY_MS -> 2
                        else -> 1
                    }
                }
            }

            if (mode == 0) {
                image.close()
                return@setOnImageAvailableListener
            }

            val bitmap = imageToBitmap(image)
            image.close()

            if (mode == 3) {
                clearPendingBitmaps()
                deliverCapturedBitmap(bitmap)
            } else if (bitmap != null) {
                var deliverNow = false
                synchronized(frameLock) {
                    if (!captureActive) {
                        bitmap.recycle()
                    } else if (deliverImmediately) {
                        captureActive = false
                        deliverImmediately = false
                        deliverNow = true
                    } else if (mode == 2) {
                        pendingCleanBitmap?.recycle()
                        pendingCleanBitmap = bitmap
                    } else {
                        pendingFallbackBitmap?.recycle()
                        pendingFallbackBitmap = bitmap
                    }
                }
                if (deliverNow) {
                    clearPendingBitmaps()
                    deliverCapturedBitmap(bitmap)
                }
            }
        }, handler)

        val oldDisplay = virtualDisplay
        val oldReader = imageReader

        imageReader = newReader
        if (oldDisplay != null) {
            oldDisplay.resize(captureWidth, captureHeight, captureDensityDpi)
            oldDisplay.surface = newReader.surface
        } else {
            virtualDisplay = projection.createVirtualDisplay(
                "ScreenshotSaverDisplay",
                captureWidth,
                captureHeight,
                captureDensityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                newReader.surface,
                null,
                handler
            )
        }

        oldReader?.close()
    }

    private fun requestCapture(startNewCard: Boolean) {
        if (isStopped) return
        if (mediaProjection == null || CaptureStateHolder.state.value.isPausedNeedsPermission) {
            // Android revoked MediaProjection on screen lock; ask once right over the current app
            // and automatically take the requested screenshot right after approval.
            try {
                startActivity(
                    CapturePermissionActivity.createIntent(
                        context = this,
                        pendingCapture = true,
                        pendingStartNewCard = startNewCard
                    )
                )
            } catch (_: Throwable) {
                Toast.makeText(this, "برای ادامه، اپ را باز کنید و روی ادامه بزنید", Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (!isCapturing.compareAndSet(false, true)) return

        val handler = captureHandler
        if (handler == null) {
            isCapturing.set(false)
            return
        }

        val timeout = Runnable {
            var timedOut = false
            var fallback: Bitmap? = null
            synchronized(frameLock) {
                if (captureActive) {
                    captureActive = false
                    deliverImmediately = false
                    fallback = pendingCleanBitmap ?: pendingFallbackBitmap
                    pendingCleanBitmap = null
                    pendingFallbackBitmap = null
                    if (fallback == null) timedOut = true
                }
            }
            if (timedOut) {
                restoreOverlayAfterCapture()
                isCapturing.set(false)
                showFeedback("فریم جدید دریافت نشد، دوباره بزنید", isError = true)
            } else if (fallback != null) {
                deliverCapturedBitmap(fallback)
            }
        }

        synchronized(frameLock) {
            pendingCleanBitmap?.recycle()
            pendingCleanBitmap = null
            pendingFallbackBitmap?.recycle()
            pendingFallbackBitmap = null

            captureStartMs = SystemClock.elapsedRealtime()
            captureActive = true
            deliverImmediately = false
            frameTimeoutRunnable = timeout
            frameCallback = { bitmap ->
                frameTimeoutRunnable?.let { handler.removeCallbacks(it) }
                frameTimeoutRunnable = null

                // Show overlay again immediately before compressing & saving.
                restoreOverlayAfterCapture()

                if (bitmap == null) {
                    isCapturing.set(false)
                    showFeedback("ذخیره تصویر ناموفق بود", isError = true)
                } else {
                    saveCapturedBitmap(bitmap, startNewCard)
                }
            }
        }

        // Hide overlay so buttons never appear inside the captured screenshot.
        overlayRoot?.visibility = View.INVISIBLE

        // After giving SurfaceFlinger time to composite without the overlay,
        // deliver the cleanest captured frame immediately (or wait for the next one).
        handler.postDelayed({
            if (isStopped || mediaProjection == null) {
                clearPendingBitmaps()
                synchronized(frameLock) {
                    captureActive = false
                    deliverImmediately = false
                    frameCallback = null
                }
                restoreOverlayAfterCapture()
                isCapturing.set(false)
                return@postDelayed
            }

            var readyBitmap: Bitmap? = null
            var staleToRecycle: Bitmap? = null
            synchronized(frameLock) {
                if (captureActive) {
                    val chosen = pendingCleanBitmap ?: pendingFallbackBitmap
                    if (chosen != null) {
                        readyBitmap = chosen
                        staleToRecycle = if (chosen === pendingCleanBitmap) pendingFallbackBitmap else pendingCleanBitmap
                        pendingCleanBitmap = null
                        pendingFallbackBitmap = null
                        captureActive = false
                        deliverImmediately = false
                    } else {
                        deliverImmediately = true
                    }
                }
            }
            staleToRecycle?.recycle()

            if (readyBitmap != null) {
                deliverCapturedBitmap(readyBitmap)
            } else {
                // Still waiting for a frame on a very slow device; try latest image once too.
                val reader = imageReader
                val immediateImage = try {
                    reader?.acquireLatestImage()
                } catch (_: Throwable) {
                    null
                }
                if (immediateImage != null) {
                    var shouldDeliver = false
                    synchronized(frameLock) {
                        if (captureActive && deliverImmediately) {
                            captureActive = false
                            deliverImmediately = false
                            shouldDeliver = true
                        }
                    }
                    if (shouldDeliver) {
                        val bmp = imageToBitmap(immediateImage)
                        immediateImage.close()
                        deliverCapturedBitmap(bmp)
                    } else {
                        immediateImage.close()
                    }
                }
            }
        }, CAPTURE_WAIT_MS)

        handler.postDelayed(timeout, CAPTURE_TIMEOUT_MS)
    }

    private fun clearPendingBitmaps() {
        var b1: Bitmap? = null
        var b2: Bitmap? = null
        synchronized(frameLock) {
            b1 = pendingCleanBitmap
            b2 = pendingFallbackBitmap
            pendingCleanBitmap = null
            pendingFallbackBitmap = null
        }
        b1?.recycle()
        b2?.recycle()
    }

    private fun deliverCapturedBitmap(bitmap: Bitmap?) {
        val cb = synchronized(frameLock) {
            val current = frameCallback
            frameCallback = null
            current
        }
        cb?.invoke(bitmap)
    }

    private fun restoreOverlayAfterCapture() {
        mainHandler.post {
            overlayRoot?.visibility = View.VISIBLE
        }
    }

    private fun saveCapturedBitmap(bitmap: Bitmap, startNewCard: Boolean) {
        val activeCardId = CaptureStateHolder.state.value.activeCardId
        serviceScope.launch {
            try {
                val result = repository.saveScreenshot(
                    bitmap = bitmap,
                    startNewCard = startNewCard,
                    activeCardId = activeCardId
                )
                withContext(Dispatchers.Main.immediate) {
                    CaptureStateHolder.update {
                        it.copy(
                            activeCardId = result.cardId,
                            activeCardNumber = result.cardNumber,
                            activeImageCount = result.imageCount,
                            sessionCaptures = it.sessionCaptures + 1,
                            lastImageId = result.imageId,
                            lastError = null
                        )
                    }
                    vibrateShort()
                    updateOverlayLabels()
                    updateNotification()
                    val msg = if (startNewCard || activeCardId == null) {
                        "کارت #${result.cardNumber} ساخته شد"
                    } else {
                        "عکس ${result.imageCount} ذخیره شد"
                    }
                    showFeedback(msg, isError = false)
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main.immediate) {
                    showFeedback("خطا در ذخیره: ${t.message ?: ""}", isError = true)
                }
            } finally {
                bitmap.recycle()
                isCapturing.set(false)
            }
        }
    }

    private fun undoLastCapture() {
        val lastId = CaptureStateHolder.state.value.lastImageId ?: return
        val activeId = CaptureStateHolder.state.value.activeCardId
        serviceScope.launch {
            val cardStillExists = repository.deleteImage(lastId)
            val newSummary = if (cardStillExists && activeId != null) {
                repository.getCardSummary(activeId)
            } else {
                null
            }
            withContext(Dispatchers.Main.immediate) {
                CaptureStateHolder.update {
                    it.copy(
                        activeCardId = if (newSummary != null) activeId else null,
                        activeCardNumber = newSummary?.first,
                        activeImageCount = newSummary?.second ?: 0,
                        sessionCaptures = (it.sessionCaptures - 1).coerceAtLeast(0),
                        lastImageId = null
                    )
                }
                vibrateShort()
                updateOverlayLabels()
                updateNotification()
                showFeedback("آخرین عکس حذف شد", isError = false)
            }
        }
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val paddedWidth = image.width + if (pixelStride > 0) rowPadding / pixelStride else 0
            val temp = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
            buffer.rewind()
            temp.copyPixelsFromBuffer(buffer)
            if (paddedWidth == image.width) {
                temp
            } else {
                val cropped = Bitmap.createBitmap(temp, 0, 0, image.width, image.height)
                temp.recycle()
                cropped
            }
        } catch (_: Throwable) {
            null
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!isStopped && mediaProjection != null) {
            val (w, h) = getRealScreenSize()
            if (w != captureWidth || h != captureHeight) {
                setupVirtualDisplay(w, h, getDisplayDensity())
            }
            clampOverlayPosition()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOverlay() {
        removeOverlay()

        val root = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        // === Ultra-compact single-row icon-only floating pill ===
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = panelBg(BORDER_NORMAL)
            setPadding(dp(5), dp(4), dp(5), dp(4))
            elevation = dp(8).toFloat()
        }

        // Compact badge (drag to move, tap to collapse to tiny bubble)
        val badge = TextView(this).apply {
            text = "•"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = dp(24)
            setPadding(dp(5), dp(2), dp(5), dp(2))
            background = roundedBg(Color.parseColor("#2A3A50"), dp(10).toFloat())
        }
        statusBadge = badge
        panel.addView(
            badge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(30)
            ).apply { marginEnd = dp(5) }
        )

        // Icon-only button: Add screenshot to current card (Blue)
        val currentBtn = makeIconCaptureButton(
            iconRes = R.drawable.ic_camera_add,
            contentDesc = "همین کارت",
            bgHex = "#2563EB"
        ) {
            requestCapture(startNewCard = false)
        }
        currentCardButton = currentBtn
        panel.addView(
            currentBtn,
            LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(5) }
        )

        // Icon-only button: New card + screenshot (Green)
        val newBtn = makeIconCaptureButton(
            iconRes = R.drawable.ic_new_card,
            contentDesc = "کارت جدید",
            bgHex = "#16A34A"
        ) {
            requestCapture(startNewCard = true)
        }
        newCardButton = newBtn
        panel.addView(
            newBtn,
            LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(4) }
        )

        // Tiny Undo icon (visible only right after a capture)
        val undoBtn = makeMiniIconButton(R.drawable.ic_undo, "لغو آخرین عکس") {
            undoLastCapture()
        }.apply {
            visibility = View.GONE
        }
        undoButton = undoBtn
        panel.addView(
            undoBtn,
            LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(3) }
        )

        // Tiny Close icon
        val closeBtn = makeMiniIconButton(R.drawable.ic_close, "بستن") {
            isUserStopping = true
            stopSession(showToast = false)
        }
        panel.addView(closeBtn, LinearLayout.LayoutParams(dp(24), dp(24)))

        // === Collapsed tiny bubble ===
        val bubble = FrameLayout(this).apply {
            background = roundedBg(
                Color.parseColor("#E60F4C81"),
                dp(21).toFloat(),
                Color.parseColor("#88FFFFFF"),
                dp(1).coerceAtLeast(1)
            )
            elevation = dp(8).toFloat()
            visibility = View.GONE
        }
        val bText = TextView(this).apply {
            text = "•"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        bubbleText = bText
        bubble.addView(
            bText,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        root.addView(
            panel,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(bubble, FrameLayout.LayoutParams(dp(42), dp(42)))

        expandedPanel = panel
        collapsedBubble = bubble
        overlayRoot = root

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(140)
        }
        overlayParams = params

        // Drag from badge or panel background; tap badge to collapse.
        attachDragListener(badge, params, onTap = { setCollapsed(true) })
        attachDragListener(panel, params, onTap = null)
        attachDragListener(bubble, params, onTap = { setCollapsed(false) })

        updateOverlayLabels()
        try {
            windowManager.addView(root, params)
        } catch (_: Throwable) {
            stopSession(showToast = true, toastMessage = "نمایش ویجت شناور مجاز نیست")
        }
    }

    private fun panelBg(borderColor: Int): GradientDrawable =
        roundedBg(Color.parseColor("#E6111827"), dp(22).toFloat(), borderColor, dp(2))

    private fun makeMiniIconButton(iconRes: Int, contentDesc: String, onClick: () -> Unit): ImageView {
        return ImageView(this).apply {
            setImageResource(iconRes)
            contentDescription = contentDesc
            setColorFilter(Color.parseColor("#CBD5E1"))
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = roundedBg(Color.parseColor("#24FFFFFF"), dp(12).toFloat())
            setOnClickListener { onClick() }
        }
    }

    private fun makeIconCaptureButton(
        iconRes: Int,
        contentDesc: String,
        bgHex: String,
        onClick: () -> Unit
    ): FrameLayout {
        return FrameLayout(this).apply {
            contentDescription = contentDesc
            background = roundedBg(Color.parseColor(bgHex), dp(18).toFloat())
            isClickable = true
            isFocusable = true

            val icon = ImageView(this@CaptureService).apply {
                setImageResource(iconRes)
                setColorFilter(Color.WHITE)
            }
            addView(
                icon,
                FrameLayout.LayoutParams(dp(20), dp(20)).apply {
                    gravity = Gravity.CENTER
                }
            )
            setOnClickListener { onClick() }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragListener(
        view: View,
        params: WindowManager.LayoutParams,
        onTap: (() -> Unit)?
    ) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var downRawX = 0f
        var downRawY = 0f
        var dragging = false

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    if (dragging) {
                        params.x = startX + dx
                        params.y = startY + dy
                        clampOverlayPosition()
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        onTap?.invoke()
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun clampOverlayPosition() {
        val root = overlayRoot ?: return
        val params = overlayParams ?: return
        val (sw, sh) = getRealScreenSize()
        val vw = root.width.coerceAtLeast(dp(52))
        val vh = root.height.coerceAtLeast(dp(52))
        params.x = params.x.coerceIn(0, (sw - vw).coerceAtLeast(0))
        params.y = params.y.coerceIn(dp(24), (sh - vh - dp(24)).coerceAtLeast(dp(24)))
        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: Throwable) {
            // View might already be detached.
        }
    }

    private fun setCollapsed(collapsed: Boolean) {
        isCollapsed = collapsed
        expandedPanel?.visibility = if (collapsed) View.GONE else View.VISIBLE
        collapsedBubble?.visibility = if (collapsed) View.VISIBLE else View.GONE
        overlayRoot?.post { clampOverlayPosition() }
    }

    private fun updateOverlayLabels() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { updateOverlayLabels() }
            return
        }
        val s = CaptureStateHolder.state.value
        val paused = s.isPausedNeedsPermission
        val prefix = if (paused) "↻" else ""
        if (s.activeCardNumber == null) {
            statusBadge?.text = if (paused) "↻" else "•"
            bubbleText?.text = if (paused) "↻" else "•"
        } else {
            statusBadge?.text = "$prefix${s.activeCardNumber}·${s.activeImageCount}"
            bubbleText?.text = "$prefix${s.activeCardNumber}"
        }
        expandedPanel?.background = panelBg(if (paused) BORDER_PAUSED else BORDER_NORMAL)
        collapsedBubble?.background = roundedBg(
            Color.parseColor(if (paused) "#E6D97706" else "#E60F4C81"),
            dp(21).toFloat(),
            Color.parseColor("#88FFFFFF"),
            dp(1).coerceAtLeast(1)
        )
        undoButton?.visibility = if (s.lastImageId != null) View.VISIBLE else View.GONE
        overlayRoot?.post { clampOverlayPosition() }
    }

    private val resetFlashRunnable = Runnable {
        val paused = CaptureStateHolder.state.value.isPausedNeedsPermission
        expandedPanel?.background = panelBg(if (paused) BORDER_PAUSED else BORDER_NORMAL)
    }

    private fun showFeedback(message: String, isError: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { showFeedback(message, isError) }
            return
        }
        mainHandler.removeCallbacks(resetFlashRunnable)
        expandedPanel?.background = panelBg(
            if (isError) BORDER_ERROR else BORDER_SUCCESS
        )
        mainHandler.postDelayed(resetFlashRunnable, 450L)
        if (isError) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun vibrateShort() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createOneShot(35L, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Throwable) {
            // Ignore vibration failures.
        }
    }

    private fun removeOverlay() {
        val root = overlayRoot ?: return
        try {
            windowManager.removeView(root)
        } catch (_: Throwable) {
            // Already removed.
        }
        overlayRoot = null
        expandedPanel = null
        collapsedBubble = null
        statusBadge = null
        bubbleText = null
        undoButton = null
        currentCardButton = null
        newCardButton = null
    }

    private fun cleanupProjection() {
        synchronized(frameLock) {
            captureActive = false
            deliverImmediately = false
            frameCallback = null
            frameTimeoutRunnable?.let { captureHandler?.removeCallbacks(it) }
            frameTimeoutRunnable = null
        }
        clearPendingBitmaps()

        try {
            virtualDisplay?.release()
        } catch (_: Throwable) {
        }
        virtualDisplay = null

        try {
            imageReader?.close()
        } catch (_: Throwable) {
        }
        imageReader = null

        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Throwable) {
        }
        mediaProjection = null
    }

    private fun stopSession(showToast: Boolean, toastMessage: String? = null) {
        if (isStopped) return
        isStopped = true
        mainHandler.removeCallbacks(resetFlashRunnable)
        removeOverlay()
        cleanupProjection()
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
        CaptureStateHolder.reset()
        if (showToast && toastMessage != null) {
            Toast.makeText(this, toastMessage, Toast.LENGTH_LONG).show()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        if (!isStopped) {
            isStopped = true
            removeOverlay()
            cleanupProjection()
            captureThread?.quitSafely()
            captureThread = null
            captureHandler = null
            CaptureStateHolder.reset()
        }
        super.onDestroy()
    }

    private fun getRealScreenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    private fun getDisplayDensity(): Int {
        return resources.displayMetrics.densityDpi
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "ضبط اسکرین‌شات سوالات",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "نمایش وضعیت دکمه شناور ضبط سوالات"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val s = CaptureStateHolder.state.value
        val title = if (s.isPausedNeedsPermission) {
            "دکمه شناور آماده ادامه است"
        } else {
            "مرور سوالات فعال است"
        }
        val contentText = when {
            s.isPausedNeedsPermission ->
                "پس از قفل صفحه، روی دکمه شناور بزنید تا ضبط ادامه یابد"
            s.activeCardNumber == null ->
                "دکمه شناور فعال است — روی «کارت جدید» یا «همین کارت» بزنید"
            else ->
                "کارت #${s.activeCardNumber} (${s.activeImageCount} عکس) · مجموع: ${s.sessionCaptures}"
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, CaptureService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_capture)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(R.drawable.ic_stop, "توقف", stopIntent)
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun roundedBg(
        fillColor: Int,
        radiusPx: Float,
        strokeColor: Int? = null,
        strokeWidthPx: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
            if (strokeColor != null && strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    companion object {
        const val ACTION_START = "com.salman.screenshotsaver.action.START"
        const val ACTION_STOP = "com.salman.screenshotsaver.action.STOP"
        const val ACTION_SET_ACTIVE_CARD = "com.salman.screenshotsaver.action.SET_ACTIVE_CARD"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_CARD_ID = "extra_card_id"
        const val EXTRA_RESUME_SESSION = "extra_resume_session"
        const val EXTRA_PENDING_CAPTURE = "extra_pending_capture"
        const val EXTRA_PENDING_START_NEW_CARD = "extra_pending_start_new_card"

        private const val CHANNEL_ID = "capture_session_channel"
        private const val NOTIFICATION_ID = 1001

        private const val CLEAN_FRAME_DELAY_MS = 70L
        private const val CAPTURE_WAIT_MS = 220L
        private const val CAPTURE_TIMEOUT_MS = 1200L

        private val BORDER_NORMAL = Color.parseColor("#44FFFFFF")
        private val BORDER_PAUSED = Color.parseColor("#FFF59E0B")
        private val BORDER_SUCCESS = Color.parseColor("#FF22C55E")
        private val BORDER_ERROR = Color.parseColor("#FFEF4444")
    }
}
