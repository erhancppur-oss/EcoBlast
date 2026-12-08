package com.maximasoft.ecoblast

import android.app.Application
import android.content.Context
import com.maximasoft.ecoblast.ads.AdManager
import com.maximasoft.ecoblast.data.LevelRepository
import com.maximasoft.ecoblast.data.ProgressStore
import com.maximasoft.ecoblast.feedback.DeviceFeedback
import com.maximasoft.ecoblast.feedback.Haptics
import com.maximasoft.ecoblast.feedback.SoundManager

/** Simple service locator: one instance of each app-wide service. */
class EcoBlastApp : Application() {
    lateinit var store: ProgressStore
        private set
    lateinit var levels: LevelRepository
        private set
    lateinit var sound: SoundManager
        private set
    lateinit var haptics: Haptics
        private set
    lateinit var feedback: DeviceFeedback
        private set
    lateinit var ads: AdManager
        private set

    override fun onCreate() {
        super.onCreate()
        store = ProgressStore(this)
        levels = LevelRepository(this)
        sound = SoundManager(this).also { it.enabled = store.soundOn }
        haptics = Haptics(this).also { it.enabled = store.vibrationOn }
        feedback = DeviceFeedback(sound, haptics)
        ads = AdManager(this, store)
    }
}

val Context.eco: EcoBlastApp get() = applicationContext as EcoBlastApp
