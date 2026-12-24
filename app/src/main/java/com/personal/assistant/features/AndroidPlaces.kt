package com.personal.assistant.features

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import com.personal.assistant.R
import com.personal.assistant.notify.NotificationKind

@SuppressLint("MissingPermission")
object AndroidPlaces {
    private const val RADIUS = 150f

    private fun granted(c: Context, p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun allowed(c: Context) = granted(c, Manifest.permission.ACCESS_FINE_LOCATION) &&
        (Build.VERSION.SDK_INT < 29 || granted(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION))

    private fun manager(c: Context) = c.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private fun alert(c: Context, id: Int): PendingIntent {
        val intent = Intent(c, PlaceReceiver::class.java).setAction("anvo.place.$id").putExtra("id", id)
        val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(c, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
    }

    fun current(c: Context, done: (Location?) -> Unit) {
        if (!granted(c, Manifest.permission.ACCESS_FINE_LOCATION)) return done(null)
        val m = manager(c)
        val provider = if (m.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
        if (Build.VERSION.SDK_INT >= 30) {
            m.getCurrentLocation(provider, null, c.mainExecutor) { done(it) }
        } else {
            done(m.getLastKnownLocation(provider)?.takeIf { System.currentTimeMillis() - it.time < 600_000 })
        }
    }

    fun schedule(c: Context) {
        if (!allowed(c)) return
        val places = Places(c.filesDir)
        val known = places.places().associateBy { it.name }
        places.reminders().forEach { r ->
            val p = known[r.place] ?: return@forEach
            manager(c).addProximityAlert(p.lat, p.lon, RADIUS, -1, alert(c, r.id))
        }
    }

    fun cancel(c: Context, ids: Collection<Int>) = ids.forEach { manager(c).removeProximityAlert(alert(c, it)) }

    fun fire(c: Context, id: Int) {
        val places = Places(c.filesDir)
        val r = places.reminders().firstOrNull { it.id == id } ?: return
        val manager = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        NotificationKind.PLACES.ensure(c, manager)
        manager.notify(
            "place", id,
            android.app.Notification.Builder(c, NotificationKind.PLACES.channel)
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle(c.getString(R.string.channel_places) + ": " + r.place)
                .setContentText(r.text)
                .setVisibility(android.app.Notification.VISIBILITY_PRIVATE)
                .build()
        )
        places.remove(setOf(id))
        cancel(c, listOf(id))
    }
}

class PlaceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action?.startsWith("anvo.place.") == true) {
            if (intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false)) {
                AndroidPlaces.fire(context, intent.getIntExtra("id", 0))
            }
        } else {
            AndroidPlaces.schedule(context)
        }
    }
}
