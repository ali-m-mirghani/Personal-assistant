package com.personal.assistant.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/**
 * Reads phone contacts from ContactsContract.CommonDataKinds.Phone. Everything stays on the device:
 * the list is read when a command needs it, matched in memory, and never sent anywhere.
 */
class ContactResolver(context: Context) : ContactSource {
    private val app = context.applicationContext

    override fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    override fun loadAll(): List<ContactEntry> {
        if (!hasPermission()) return emptyList()
        val phone = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL
        )
        val out = ArrayList<ContactEntry>()
        try {
            app.contentResolver.query(phone, projection, null, null, null)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(projection[0])
                val nameCol = c.getColumnIndexOrThrow(projection[1])
                val numberCol = c.getColumnIndexOrThrow(projection[2])
                val typeCol = c.getColumnIndexOrThrow(projection[3])
                val labelCol = c.getColumnIndexOrThrow(projection[4])
                while (c.moveToNext()) {
                    val name = c.getString(nameCol) ?: continue
                    val number = c.getString(numberCol) ?: continue
                    val label = ContactsContract.CommonDataKinds.Phone
                        .getTypeLabel(app.resources, c.getInt(typeCol), c.getString(labelCol)).toString()
                    out.add(ContactEntry(c.getLong(idCol), name, number, label))
                }
            }
        } catch (e: SecurityException) {
            return emptyList()
        } catch (e: RuntimeException) {
            return emptyList()
        }
        return out
    }
}
