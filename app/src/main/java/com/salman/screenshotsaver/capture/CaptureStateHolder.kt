package com.salman.screenshotsaver.capture

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CaptureSessionState(
    val isRunning: Boolean = false,
    val isPausedNeedsPermission: Boolean = false,
    val activeCardId: Long? = null,
    val activeCardNumber: Int? = null,
    val activeImageCount: Int = 0,
    val sessionCaptures: Int = 0,
    val lastImageId: Long? = null,
    val lastError: String? = null
)

object CaptureStateHolder {
    private val _state = MutableStateFlow(CaptureSessionState())
    val state: StateFlow<CaptureSessionState> = _state.asStateFlow()

    fun update(transform: (CaptureSessionState) -> CaptureSessionState) {
        _state.value = transform(_state.value)
    }

    fun reset() {
        _state.value = CaptureSessionState()
    }
}
