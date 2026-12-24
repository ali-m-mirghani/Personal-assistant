package com.personal.assistant.features

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/** Hands a text file to the share sheet; the user picks where it goes. */
fun shareTextFile(context: Context, name: String, content: String): Boolean = runCatching {
    val dir = File(context.cacheDir, "export")
    dir.deleteRecursively()
    dir.mkdirs()
    val file = File(dir, name)
    file.writeText(content, Charsets.UTF_8)
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(if (name.endsWith(".csv")) "text/csv" else "text/plain").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri("", uri)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)
