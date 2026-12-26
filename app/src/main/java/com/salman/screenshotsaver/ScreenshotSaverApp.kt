package com.salman.screenshotsaver

import android.app.Application
import com.salman.screenshotsaver.data.CardRepository

class ScreenshotSaverApp : Application() {
    lateinit var repository: CardRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = CardRepository(this)
    }
}
