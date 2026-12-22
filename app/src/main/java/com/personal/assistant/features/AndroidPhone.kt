package com.personal.assistant.features

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun Context.tryStart(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: RuntimeException) {
    false
}

class AndroidPhone(context: Context) : Phone {
    private val app = context.applicationContext
    private val audio get() = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    override fun perform(control: Control): Boolean = try {
        when (control) {
            Control.TORCH_ON -> torch(true)
            Control.TORCH_OFF -> torch(false)
            Control.PLAY -> key(KeyEvent.KEYCODE_MEDIA_PLAY)
            Control.PAUSE -> key(KeyEvent.KEYCODE_MEDIA_PAUSE)
            Control.NEXT -> key(KeyEvent.KEYCODE_MEDIA_NEXT)
            Control.PREVIOUS -> key(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            Control.VOLUME_UP -> volume(AudioManager.ADJUST_RAISE)
            Control.VOLUME_DOWN -> volume(AudioManager.ADJUST_LOWER)
            Control.MUTE -> volume(AudioManager.ADJUST_MUTE)
            Control.UNMUTE -> volume(AudioManager.ADJUST_UNMUTE)
            Control.CAMERA -> app.tryStart(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            Control.BLUETOOTH_SETTINGS -> app.tryStart(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            Control.DND_SETTINGS -> app.tryStart(Intent("android.settings.ZEN_MODE_SETTINGS")) ||
                app.tryStart(Intent(Settings.ACTION_SOUND_SETTINGS))
        }
    } catch (e: Exception) {
        false
    }

    private fun torch(on: Boolean): Boolean {
        val cameras = app.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return false
        cameras.setTorchMode(id, on)
        return true
    }

    private fun key(code: Int): Boolean {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return true
    }

    private fun volume(direction: Int): Boolean {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return true
    }

    override fun batteryPercent(): Int? =
        (app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }

    override fun storage(): Pair<Long, Long>? = try {
        val s = StatFs(Environment.getDataDirectory().path)
        s.availableBytes to s.totalBytes
    } catch (e: RuntimeException) {
        null
    }
}

class AndroidCalendarSource(context: Context) : CalendarSource {
    private val app = context.applicationContext

    override fun hasAccess(): Boolean =
        app.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    override fun openAccessSettings() {
        app.tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
    }

    override fun events(fromMillis: Long, toMillis: Long): List<CalendarEntry> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, fromMillis)
            ContentUris.appendId(it, toMillis)
        }.build()
        val columns = arrayOf(
            CalendarContract.Instances.BEGIN, CalendarContract.Instances.TITLE, CalendarContract.Instances.ALL_DAY
        )
        val format = SimpleDateFormat("HH:mm", Locale.US)
        val out = ArrayList<CalendarEntry>()
        app.contentResolver.query(uri, columns, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
            while (c.moveToNext() && out.size < 30) {
                val time = if (c.getInt(2) == 1) "—" else format.format(Date(c.getLong(0)))
                out.add(CalendarEntry(time, c.getString(1).orEmpty()))
            }
        }
        return out
    }
}
