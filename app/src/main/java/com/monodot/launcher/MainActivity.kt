package com.monodot.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.monodot.launcher.ui.LauncherApp
import com.monodot.launcher.ui.MonodotTheme
import kotlinx.coroutines.flow.MutableSharedFlow

class MainActivity : ComponentActivity() {

    /** Fires when the home button or home gesture is used while Monodot is already in front. */
    private val homePresses = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    /** Whether another app was in front, so a home press is a return rather than a press on home itself. */
    private var away = false

    /** Called with the result of an Android widget's own setup screen. */
    var onWidgetConfigured: ((Int) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            val vm: LauncherViewModel = viewModel()
            MonodotTheme(vm.prefs) {
                androidx.compose.runtime.CompositionLocalProvider(com.monodot.launcher.ui.LocalNewApps provides (if (vm.prefs.newMark) vm.prefs.newApps else emptySet())) {
                    LauncherApp(vm, homePresses)
                }
            }
        }
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        com.monodot.launcher.system.RefreshRate.touched(this)
        return super.dispatchTouchEvent(ev)
    }

    override fun onStop() {
        super.onStop()
        away = true
    }

    override fun onResume() {
        super.onResume()
        away = false
        // Coming back home is a moment of movement too.
        com.monodot.launcher.system.RefreshRate.touched(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            homePresses.tryEmit(away)
        }
    }

    @Deprecated("Widget setup screens report back through this.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_CONFIGURE) {
            onWidgetConfigured?.invoke(resultCode)
            onWidgetConfigured = null
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    companion object {
        const val REQUEST_CONFIGURE = 7301
    }
}
