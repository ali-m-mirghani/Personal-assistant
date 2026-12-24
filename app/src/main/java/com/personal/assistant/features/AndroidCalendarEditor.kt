package com.personal.assistant.features

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances

class AndroidCalendarEditor(context: Context) : CalendarEditor {
    private val app = context.applicationContext
    private fun granted(p: String) = app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    override fun hasRead() = granted(Manifest.permission.READ_CALENDAR)
    override fun hasWrite() = granted(Manifest.permission.WRITE_CALENDAR)

    override fun find(fromMillis: Long, toMillis: Long): List<CalendarItem> {
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, fromMillis)
            ContentUris.appendId(it, toMillis)
        }.build()
        val columns = arrayOf(Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.RRULE)
        val out = ArrayList<CalendarItem>()
        app.contentResolver.query(uri, columns, null, null, Instances.BEGIN + " ASC")?.use { c ->
            while (c.moveToNext()) {
                out.add(CalendarItem(c.getLong(0), c.getString(1).orEmpty(), c.getLong(2), c.getLong(3), c.getInt(4) == 1, !c.getString(5).isNullOrEmpty()))
            }
        }
        return out
    }

    override fun delete(id: Long): Boolean = try {
        app.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null) > 0
    } catch (e: RuntimeException) {
        false
    }

    override fun move(id: Long, begin: Long, end: Long): Boolean = try {
        val values = ContentValues().apply {
            put(Events.DTSTART, begin)
            put(Events.DTEND, end)
        }
        app.contentResolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, id), values, null, null) > 0
    } catch (e: RuntimeException) {
        false
    }
}
