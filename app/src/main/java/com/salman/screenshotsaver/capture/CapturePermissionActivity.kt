package com.salman.screenshotsaver.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * Tiny transparent activity launched from the floating overlay when Android
 * revoked MediaProjection on screen lock. Lets the user resume capture in one
 * tap right over their current app without bringing MainActivity to the front.
 */
class CapturePermissionActivity : ComponentActivity() {

    private var pendingCapture = false
    private var pendingStartNewCard = false
    private var launched = false

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val startIntent = Intent(this, CaptureService::class.java).apply {
                action = CaptureService.ACTION_START
                putExtra(CaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(CaptureService.EXTRA_RESULT_DATA, result.data)
                putExtra(CaptureService.EXTRA_RESUME_SESSION, true)
                putExtra(CaptureService.EXTRA_PENDING_CAPTURE, pendingCapture)
                putExtra(CaptureService.EXTRA_PENDING_START_NEW_CARD, pendingStartNewCard)
            }
            ContextCompat.startForegroundService(this, startIntent)
        }
        finishNoAnim()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }

        pendingCapture = intent.getBooleanExtra(EXTRA_PENDING_CAPTURE, false)
        pendingStartNewCard = intent.getBooleanExtra(EXTRA_PENDING_START_NEW_CARD, false)

        if (savedInstanceState == null && !launched) {
            launched = true
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            captureLauncher.launch(manager.createScreenCaptureIntent())
        }
    }

    private fun finishNoAnim() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val EXTRA_PENDING_CAPTURE = "extra_pending_capture"
        const val EXTRA_PENDING_START_NEW_CARD = "extra_pending_start_new_card"

        fun createIntent(
            context: Context,
            pendingCapture: Boolean,
            pendingStartNewCard: Boolean
        ): Intent = Intent(context, CapturePermissionActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_NO_ANIMATION or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            putExtra(EXTRA_PENDING_CAPTURE, pendingCapture)
            putExtra(EXTRA_PENDING_START_NEW_CARD, pendingStartNewCard)
        }
    }
}
