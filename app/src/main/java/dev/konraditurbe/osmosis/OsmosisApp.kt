package dev.konraditurbe.osmosis

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate

/**
 * TesserSync runs dark-first using the fixed **Cinema Slate + Action Amber** palette so outdoor and
 * low-light camera offloading stays consistent across devices (Material You dynamic color override
 * is intentionally disabled).
 */
class OsmosisApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        dev.konraditurbe.osmosis.net.ImageLoader.trimMemory(level)
    }
}
