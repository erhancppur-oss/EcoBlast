package com.maximasoft.ecoblast

import android.app.Activity
import android.app.Application
import com.maximasoft.ecoblast.feedback.Music
import com.maximasoft.ecoblast.kit.Pix
import com.maximasoft.ecoblast.kit.RemoveAds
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
    lateinit var music: Music
        private set
    lateinit var haptics: Haptics
        private set
    lateinit var feedback: DeviceFeedback
        private set
    lateinit var ads: AdManager
        private set

    override fun onCreate() {
        super.onCreate()
        Pix.init(this)
        RemoveAds.init(this)
        store = ProgressStore(this)
        levels = LevelRepository(this)
        sound = SoundManager(this).also { it.enabled = store.soundOn }
        music = Music(this).also { it.enabled = store.musicOn }
        haptics = Haptics(this).also { it.enabled = store.vibrationOn }
        feedback = DeviceFeedback(sound, haptics)
        ads = AdManager(this, store)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var shown = 0
            override fun onActivityStarted(a: Activity) { shown++; music.visible = true }
            override fun onActivityStopped(a: Activity) { shown--; if (shown <= 0) { shown = 0; music.visible = false } }
            override fun onActivityCreated(a: Activity, b: android.os.Bundle?) = Unit
            override fun onActivityResumed(a: Activity) {
                music.play(if (a.javaClass.simpleName == "GameActivity") "m_game" else "m_menu")
            }
            override fun onActivityPaused(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, b: android.os.Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })
    }
}

val Context.eco: EcoBlastApp get() = applicationContext as EcoBlastApp
