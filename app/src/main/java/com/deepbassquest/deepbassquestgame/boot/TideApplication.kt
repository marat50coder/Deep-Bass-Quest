package com.deepbassquest.deepbassquestgame.boot

import android.app.Application
import com.deepbassquest.deepbassquestgame.BuildConfig
import com.deepbassquest.deepbassquestgame.keel.Beacon
import com.deepbassquest.deepbassquestgame.tide.AttributionMate
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/*
 * Deep-Bass-Quest process root. Two chores land here before the first activity
 * is drawn: bring Firebase online on a best-effort basis, and hook the
 * AppsFlyer SDK into the process. Only hooking — never igniting; moving the
 * spark into the router costs roughly half a minute of attribution.
 */
class TideApplication : Application() {

    lateinit var crew: AttributionMate
        private set

    override fun onCreate() {
        super.onCreate()

        runCatching {
            FirebaseApp.initializeApp(this)
            val checker =
                if (BuildConfig.DEBUG) DebugAppCheckProviderFactory.getInstance()
                else PlayIntegrityAppCheckProviderFactory.getInstance()
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(checker)
        }.onFailure { throwable ->
            Beacon.warn(TAG, "Firebase bootstrap skipped — the config request still fires", throwable)
        }

        crew = AttributionMate(this).also { it.wireUp() }
    }

    private companion object { const val TAG = "TideApplication" }
}
