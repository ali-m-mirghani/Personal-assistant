package com.personal.assistant.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/** Arabic and English text out of pictures, on the phone. The language files are put in the APK by the build. */
object Ocr {
    private val languages = listOf("ara", "eng")
    private const val MAX_SIDE = 2500

    fun available(context: Context): Boolean =
        runCatching { context.assets.list("tessdata").orEmpty().toSet() }.getOrDefault(emptySet())
            .containsAll(languages.map { "$it.traineddata" })

    /** Tesseract reads real files only, so the language files are copied out of the APK once. */
    private fun dataDir(context: Context): File {
        val root = File(context.noBackupFilesDir, "ocr")
        val folder = File(root, "tessdata").apply { mkdirs() }
        for (language in languages) {
            val target = File(folder, "$language.traineddata")
            if (target.exists()) continue
            val part = File(folder, target.name + ".part")
            context.assets.open("tessdata/" + target.name).use { input -> part.outputStream().use { input.copyTo(it) } }
            check(part.renameTo(target))
        }
        return root
    }

    /** Runs [block] with one engine, which is freed afterwards. */
    fun <T> session(context: Context, block: ((Bitmap) -> String) -> T): T {
        val engine = TessBaseAPI()
        try {
            check(engine.init(dataDir(context).absolutePath, languages.joinToString("+")))
            engine.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
            return block { picture ->
                engine.setImage(picture)
                engine.getUTF8Text().orEmpty()
            }
        } finally {
            engine.recycle()
        }
    }

    /** The picture, made smaller if huge and turned the way the camera held it; null when it is not one. */
    fun decode(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0) return null
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > MAX_SIDE) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        options.inPreferredConfig = Bitmap.Config.ARGB_8888
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val turn = runCatching {
            when (ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (turn == 0f) return picture
        return Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { postRotate(turn) }, true)
    }
}
