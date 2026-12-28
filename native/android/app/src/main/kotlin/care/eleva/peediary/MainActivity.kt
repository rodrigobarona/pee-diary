package care.eleva.peediary

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.app.RootScreen
import care.eleva.peediary.core.storage.Diary

class MainActivity : ComponentActivity() {
    private lateinit var app: AppModel

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        app = (application as ElevaDiaryApp).model(intent.takeIf { savedInstanceState == null })
        if (savedInstanceState == null) app.started() else app.restore(savedInstanceState.getStringArrayList(PLACE))
        splash.setKeepOnScreenCondition { app.diary.phase == Diary.Phase.Loading }
        followScreenSize()
        // The app has only a light look
        val clear = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        // Back, Home and Recents must stand out from the text under them. New
        // versions do that themselves, and only for buttons, not for gestures.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            enableEdgeToEdge(clear, clear)
            window.isNavigationBarContrastEnforced = true
        } else {
            val veil = Color.argb(230, 248, 250, 252)
            enableEdgeToEdge(clear, SystemBarStyle.light(veil, veil))
        }
        setContent { RootScreen(app) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(PLACE, ArrayList(app.place()))
    }

    override fun onStart() {
        super.onStart()
        app.refresh()
        val changes = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(this, clock, changes, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(clock)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        followScreenSize()
        app.refresh()
    }

    /**
     * Phones stay upright, as in version 1. Tablets turn freely, and so do
     * foldables, folded or open: Android up to 15 keeps an upright app in a
     * narrow box with black sides when the phone opens, and never tells it that
     * the screen grew.
     */
    @SuppressLint("SourceLockedOrientationActivity", "InlinedApi")
    private fun followScreenSize() {
        val folds = packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)
        val isPhone = !folds && resources.configuration.smallestScreenWidthDp < 600
        requestedOrientation = if (isPhone) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private val clock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = app.refresh()
    }

    private companion object { const val PLACE = "place" }
}
