package com.salman.screenshotsaver

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.salman.screenshotsaver.capture.CaptureService
import com.salman.screenshotsaver.capture.CaptureStateHolder
import com.salman.screenshotsaver.data.CardFolder
import com.salman.screenshotsaver.data.CardSortOrder
import com.salman.screenshotsaver.data.sortCards
import com.salman.screenshotsaver.ui.HomeScreen
import com.salman.screenshotsaver.ui.ReviewScreen
import com.salman.screenshotsaver.ui.theme.ScreenshotSaverTheme
import com.salman.screenshotsaver.update.UpdateDialog
import com.salman.screenshotsaver.update.Updater
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = (application as ScreenshotSaverApp).repository

        setContent {
            ScreenshotSaverTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val context = LocalContext.current
                    val lifecycleOwner = LocalLifecycleOwner.current
                    val scope = rememberCoroutineScope()

                    val allCards by repository.cards.collectAsState()
                    val captureState by CaptureStateHolder.state.collectAsState()
                    val updateState by Updater.state.collectAsState()

                    var selectedFolder by rememberSaveable { mutableStateOf<CardFolder?>(null) }
                    var activeReviewCardId by rememberSaveable { mutableStateOf<Long?>(null) }
                    var showUpdateDialog by remember { mutableStateOf(false) }

                    val prefs = remember(context) {
                        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    }
                    var sortOrder by remember {
                        mutableStateOf(CardSortOrder.fromPref(prefs.getString("sort_order", null)))
                    }

                    LaunchedEffect(Unit) {
                        Updater.checkSilently()
                    }

                    var hasOverlayPermission by remember {
                        mutableStateOf(Settings.canDrawOverlays(context))
                    }
                    var hasNotificationPermission by remember {
                        mutableStateOf(checkNotificationPermission(context))
                    }
                    var hasBatteryUnrestricted by remember {
                        mutableStateOf(isIgnoringBatteryOptimizations(context))
                    }

                    // Re-check permissions when returning from Android Settings.
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                hasOverlayPermission = Settings.canDrawOverlays(context)
                                hasNotificationPermission = checkNotificationPermission(context)
                                hasBatteryUnrestricted = isIgnoringBatteryOptimizations(context)
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }

                    val notificationLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        hasNotificationPermission = granted
                    }

                    val screenCaptureLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.StartActivityForResult()
                    ) { result ->
                        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                            val resume = CaptureStateHolder.state.value.isRunning &&
                                CaptureStateHolder.state.value.isPausedNeedsPermission
                            val startIntent = Intent(context, CaptureService::class.java).apply {
                                action = CaptureService.ACTION_START
                                putExtra(CaptureService.EXTRA_RESULT_CODE, result.resultCode)
                                putExtra(CaptureService.EXTRA_RESULT_DATA, result.data)
                                putExtra(CaptureService.EXTRA_RESUME_SESSION, resume)
                            }
                            ContextCompat.startForegroundService(context, startIntent)
                        } else {
                            Toast.makeText(
                                context,
                                "اجازه ضبط صفحه داده نشد",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }

                    val galleryLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.PickVisualMedia()
                    ) { uri ->
                        val targetCardId = activeReviewCardId
                        if (uri != null && targetCardId != null) {
                            scope.launch {
                                val ok = repository.importUriToCard(targetCardId, uri)
                                if (ok) {
                                    Toast.makeText(context, "عکس اضافه شد", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "افزودن عکس ناموفق بود", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }

                    val requestOverlayPermission = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    }

                    val requestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }

                    val requestBatteryUnrestricted = {
                        try {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        } catch (_: Throwable) {
                            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            context.startActivity(fallback)
                        }
                    }

                    val startCapture = {
                        if (!Settings.canDrawOverlays(context)) {
                            requestOverlayPermission()
                        } else {
                            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                                as MediaProjectionManager
                            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
                        }
                    }

                    val stopCapture = {
                        val stopIntent = Intent(context, CaptureService::class.java).apply {
                            action = CaptureService.ACTION_STOP
                        }
                        context.startService(stopIntent)
                        Unit
                    }

                    val visibleCards = remember(allCards, selectedFolder, sortOrder) {
                        val filtered = if (selectedFolder == null) allCards
                        else allCards.filter { it.folder == selectedFolder }
                        sortCards(filtered, sortOrder)
                    }

                    val reviewCard = remember(allCards, activeReviewCardId) {
                        activeReviewCardId?.let { id -> allCards.firstOrNull { it.id == id } }
                    }

                    if (reviewCard != null) {
                        BackHandler { activeReviewCardId = null }

                        val currentPos = visibleCards.indexOfFirst { it.id == reviewCard.id }
                        val canPrev = currentPos > 0
                        val canNext = currentPos >= 0 && currentPos < visibleCards.lastIndex

                        ReviewScreen(
                            card = reviewCard,
                            allCards = allCards,
                            canGoPrevious = canPrev,
                            canGoNext = canNext,
                            isCaptureRunning = captureState.isRunning,
                            isActiveInOverlay = captureState.isRunning &&
                                captureState.activeCardId == reviewCard.id,
                            onBack = { activeReviewCardId = null },
                            onPreviousCard = {
                                if (canPrev) activeReviewCardId = visibleCards[currentPos - 1].id
                            },
                            onNextCard = {
                                if (canNext) activeReviewCardId = visibleCards[currentPos + 1].id
                            },
                            onChangeFolder = { folder ->
                                scope.launch {
                                    repository.setCardFolder(reviewCard.id, folder)
                                }
                            },
                            onMarkReviewed = {
                                scope.launch {
                                    repository.incrementReviewCount(reviewCard.id)
                                }
                            },
                            onResetReview = {
                                scope.launch {
                                    repository.resetReviewCount(reviewCard.id)
                                    Toast.makeText(context, "تعداد مرور صفر شد", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onSaveNote = { note ->
                                scope.launch {
                                    repository.updateCardNote(reviewCard.id, note)
                                }
                            },
                            onDeleteCard = {
                                val nextAfterDelete = when {
                                    canNext -> visibleCards[currentPos + 1].id
                                    canPrev -> visibleCards[currentPos - 1].id
                                    else -> null
                                }
                                val deletedId = reviewCard.id
                                scope.launch {
                                    repository.deleteCard(deletedId)
                                    if (CaptureStateHolder.state.value.activeCardId == deletedId) {
                                        CaptureStateHolder.update {
                                            it.copy(
                                                activeCardId = null,
                                                activeCardNumber = null,
                                                activeImageCount = 0,
                                                lastImageId = null
                                            )
                                        }
                                    }
                                    activeReviewCardId = nextAfterDelete
                                }
                            },
                            onDeleteImage = { img ->
                                scope.launch {
                                    val stillExists = repository.deleteImage(img.id)
                                    if (!stillExists) {
                                        activeReviewCardId = null
                                    }
                                }
                            },
                            onMoveImageToCard = { imageId, targetCardId ->
                                scope.launch {
                                    val stillExists = repository.moveImageToCard(imageId, targetCardId)
                                    Toast.makeText(context, "عکس منتقل شد", Toast.LENGTH_SHORT).show()
                                    if (!stillExists) {
                                        activeReviewCardId = targetCardId
                                    }
                                }
                            },
                            onMergeIntoCard = { targetCardId ->
                                scope.launch {
                                    repository.mergeCards(
                                        sourceCardId = reviewCard.id,
                                        targetCardId = targetCardId
                                    )
                                    activeReviewCardId = targetCardId
                                    Toast.makeText(context, "کارت‌ها ادغام شدند", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onAddFromGallery = {
                                galleryLauncher.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly
                                    )
                                )
                            },
                            onActivateInOverlay = {
                                val intent = Intent(context, CaptureService::class.java).apply {
                                    action = CaptureService.ACTION_SET_ACTIVE_CARD
                                    putExtra(CaptureService.EXTRA_CARD_ID, reviewCard.id)
                                }
                                context.startService(intent)
                                Toast.makeText(
                                    context,
                                    "کارت #${reviewCard.number} روی دکمه شناور فعال شد",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                    } else {
                        HomeScreen(
                            allCards = allCards,
                            selectedFolder = selectedFolder,
                            onSelectFolder = { selectedFolder = it },
                            sortOrder = sortOrder,
                            onSelectSortOrder = { order ->
                                sortOrder = order
                                prefs.edit().putString("sort_order", order.prefValue).apply()
                            },
                            captureState = captureState,
                            hasOverlayPermission = hasOverlayPermission,
                            hasNotificationPermission = hasNotificationPermission,
                            hasBatteryUnrestricted = hasBatteryUnrestricted,
                            hasUpdateAvailable = updateState is Updater.State.Available,
                            onCheckUpdate = {
                                showUpdateDialog = true
                                if (updateState !is Updater.State.Available &&
                                    updateState !is Updater.State.Downloading
                                ) {
                                    Updater.startCheck(scope)
                                }
                            },
                            onRequestOverlayPermission = requestOverlayPermission,
                            onRequestNotificationPermission = requestNotificationPermission,
                            onRequestBatteryUnrestricted = requestBatteryUnrestricted,
                            onStartCapture = startCapture,
                            onResumeCapture = startCapture,
                            onStopCapture = stopCapture,
                            onOpenCard = { card -> activeReviewCardId = card.id },
                            onMarkReviewed = { cardId ->
                                scope.launch {
                                    repository.incrementReviewCount(cardId)
                                }
                            },
                            onResetAllReviews = {
                                scope.launch {
                                    repository.resetAllReviewCounts()
                                    Toast.makeText(context, "تعداد مرور تمام کارت‌ها صفر شد", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onMergeCards = { sourceIds, targetId ->
                                scope.launch {
                                    sourceIds.forEach { srcId ->
                                        repository.mergeCards(srcId, targetId)
                                    }
                                    Toast.makeText(context, "کارت‌ها ادغام شدند", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onDeleteCards = { cardIds ->
                                scope.launch {
                                    val activeId = CaptureStateHolder.state.value.activeCardId
                                    cardIds.forEach { id ->
                                        repository.deleteCard(id)
                                    }
                                    if (activeId != null && activeId in cardIds) {
                                        CaptureStateHolder.update {
                                            it.copy(
                                                activeCardId = null,
                                                activeCardNumber = null,
                                                activeImageCount = 0,
                                                lastImageId = null
                                            )
                                        }
                                    }
                                    val msg = if (cardIds.size == 1) "کارت حذف شد"
                                    else "${cardIds.size} کارت حذف شد"
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }

                    if (showUpdateDialog) {
                        UpdateDialog(onClose = { showUpdateDialog = false })
                    }
                }
            }
        }
    }

    private fun checkNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }
}
