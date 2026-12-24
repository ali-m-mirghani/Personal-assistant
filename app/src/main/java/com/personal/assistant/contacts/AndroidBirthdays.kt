package com.personal.assistant.contacts

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.Settings
import com.personal.assistant.features.Birthday
import com.personal.assistant.features.BirthdaySource
import com.personal.assistant.features.Birthdays

/** Birthdays from the phone's contacts (READ_CONTACTS). They stay on the device. */
class AndroidBirthdays(context: Context) : BirthdaySource {
    private val app = context.applicationContext

    override fun hasAccess(): Boolean =
        app.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    override fun openAccessSettings() {
        try {
            app.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: RuntimeException) {
            // the message still tells the user what to allow
        }
    }

    override fun all(): List<Birthday> {
        if (!hasAccess()) return emptyList()
        val out = LinkedHashSet<Birthday>()
        try {
            app.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.DISPLAY_NAME, Event.START_DATE),
                "${ContactsContract.Data.MIMETYPE} = ? AND ${Event.TYPE} = ?",
                arrayOf(Event.CONTENT_ITEM_TYPE, Event.TYPE_BIRTHDAY.toString()),
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val date = c.getString(1)?.let { Birthdays.parse(it) } ?: continue
                    out.add(Birthday(name, date))
                }
            }
        } catch (e: RuntimeException) {
            return emptyList()
        }
        return out.toList()
    }
}
