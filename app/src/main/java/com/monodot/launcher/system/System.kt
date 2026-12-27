package com.monodot.launcher.system

import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Current time in millis, ticking every second while the launcher is visible. */
@Composable
fun rememberNow(): State<Long> {
    val owner = LocalLifecycleOwner.current
    return produceState(System.currentTimeMillis(), owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(1000L - value % 1000L)
            }
        }
    }
}

data class BatteryState(val percent: Int, val charging: Boolean)

@Composable
fun rememberBattery(): BatteryState? {
    val context = LocalContext.current
    var state by remember { mutableStateOf<BatteryState?>(null) }
    DisposableEffect(context) {
        fun parse(intent: Intent): BatteryState? {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) return null
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            return BatteryState(level * 100 / scale, charging)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                parse(intent)?.let { state = it }
            }
        }
        val sticky = ContextCompat.registerReceiver(
            context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        sticky?.let { parse(it) }?.let { state = it }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return state
}

object HomeRole {
    fun isDefault(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val res = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return res?.activityInfo?.packageName == context.packageName
    }

    /** The system "Set as default home app" dialog where available, otherwise the settings page. */
    fun requestIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                return rm.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return settingsIntent()
    }

    fun settingsIntent(): Intent = Intent(Settings.ACTION_HOME_SETTINGS)
}

object StatusBar {
    /** Pulls down the notification shade (a hidden API that launchers commonly use). */
    fun expandNotifications(context: Context) = call(context, "expandNotificationsPanel")

    /** Pulls down quick settings. */
    fun expandQuickSettings(context: Context) = call(context, "expandSettingsPanel")

    /**
     * Tirai (id.tirai) replaces the phone's panel, and Android then drops the call below without a word.
     * Tirai opens its own panel on this instead. When it is off or not installed nobody listens,
     * and the phone's panel opens as before.
     */
    private fun askTirai(context: Context) {
        runCatching {
            context.sendBroadcast(
                Intent("id.tirai.OPEN_PANEL").setPackage("id.tirai").addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            )
        }
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun call(context: Context, method: String) {
        askTirai(context)
        runCatching {
            val service = context.getSystemService("statusbar") ?: return
            Class.forName("android.app.StatusBarManager").getMethod(method).invoke(service)
        }
    }
}

fun Context.startSafely(intent: Intent): Boolean = runCatching {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
}.getOrElse { false }

/** The phone's flashlight. */
class Torch(context: Context) {
    private val cm = context.getSystemService(CameraManager::class.java)
    val cameraId: String? = runCatching {
        cm?.cameraIdList?.firstOrNull { id ->
            val c = cm.getCameraCharacteristics(id)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm?.cameraIdList?.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    }.getOrNull()

    var on by mutableStateOf(false)
        private set

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) {
            if (id == cameraId) on = enabled
        }
        override fun onTorchModeUnavailable(id: String) {
            if (id == cameraId) on = false
        }
    }

    fun start() { runCatching { cm?.registerTorchCallback(callback, Handler(Looper.getMainLooper())) } }
    fun stop() { runCatching { cm?.unregisterTorchCallback(callback) } }

    fun toggle(context: Context) {
        val id = cameraId
        if (cm == null || id == null) {
            Toast.makeText(context, com.monodot.launcher.ui.tr("No flashlight found"), Toast.LENGTH_SHORT).show(); return
        }
        runCatching { cm.setTorchMode(id, !on) }.onFailure {
            Toast.makeText(context, com.monodot.launcher.ui.tr("The flashlight is busy"), Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
fun rememberTorch(): Torch {
    val context = LocalContext.current
    val torch = remember { Torch(context.applicationContext) }
    DisposableEffect(torch) {
        torch.start()
        onDispose { torch.stop() }
    }
    return torch
}

/** The system auto-rotate switch. Changing it needs the "Modify system settings" permission. */
object AutoRotate {
    fun isOn(context: Context): Boolean =
        Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1

    fun toggle(context: Context) {
        if (!Settings.System.canWrite(context)) {
            Toast.makeText(context, com.monodot.launcher.ui.tr("Allow Monodot to modify system settings to use this switch"), Toast.LENGTH_LONG).show()
            context.startSafely(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
            )
            return
        }
        runCatching {
            Settings.System.putInt(
                context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (isOn(context)) 0 else 1
            )
        }
    }
}

@Composable
fun rememberAutoRotate(): State<Boolean> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(AutoRotate.isOn(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                state.value = AutoRotate.isOn(context)
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, observer
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return state
}

data class StorageInfo(val usedBytes: Long, val totalBytes: Long) {
    val fraction: Float get() = if (totalBytes <= 0) 0f else usedBytes.toFloat() / totalBytes
}

fun readStorage(): StorageInfo = runCatching {
    val s = StatFs(Environment.getDataDirectory().path)
    val total = s.totalBytes
    StorageInfo(total - s.availableBytes, total)
}.getOrDefault(StorageInfo(0, 0))

/** Short "used of total" text like "81/128 GB". */
fun StorageInfo.shortText(): String {
    val gb = 1_000_000_000.0
    val total = totalBytes / gb
    val nice = listOf(16, 32, 64, 128, 256, 512, 1024, 2048).firstOrNull { it >= total * 0.92 } ?: total.toInt()
    return "${(usedBytes / gb).toInt()}/${nice} GB"
}
