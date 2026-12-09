package de.meinpanel.arena

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

object TargetImages {
    private val resources = emptyMap<String, Int>() // No private bundled photos in the public edition.

    fun load(context: Context, reference: String?, edge: Int = 512): Bitmap? {
        if (reference == null || reference == "res:creativity" || reference == "res:laziness") return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val resource = resources[reference]
        val file = if (resource == null) imageFile(context, reference) else null
        if (resource != null) BitmapFactory.decodeResource(context.resources, resource, options)
        else BitmapFactory.decodeFile(file?.path, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        var sample = 1
        while (maxOf(options.outWidth, options.outHeight) / (sample * 2) >= edge) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        return if (resource != null) BitmapFactory.decodeResource(context.resources, resource, options)
        else BitmapFactory.decodeFile(file?.path, options)
    }

    fun import(context: Context, uri: Uri): String {
        val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            require(info.mimeType in setOf("image/png", "image/jpeg", "image/webp")) {
                "Bitte ein statisches PNG-, JPEG- oder WebP-Bild auswählen."
            }
            val scale = minOf(1.0, 1024.0 / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize(maxOf(1, (info.size.width * scale).roundToInt()),
                maxOf(1, (info.size.height * scale).roundToInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setOnPartialImageListener { false }
        }
        require(drawable is BitmapDrawable) { "Animierte Bilder werden nicht unterstützt." }
        val reference = UUID.randomUUID().toString() + ".png"
        val file = imageFile(context, reference)
        file.parentFile?.mkdirs()
        try {
            file.outputStream().use { output ->
                check(drawable.bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "Bild konnte nicht gespeichert werden." }
            }
        } catch (exception: Exception) {
            file.delete()
            throw exception
        } finally {
            drawable.bitmap.recycle()
        }
        return reference
    }

    fun delete(context: Context, reference: String) {
        if (!reference.startsWith("res:")) imageFile(context, reference).delete()
    }

    private fun imageFile(context: Context, reference: String): File {
        require(reference.matches(Regex("[a-zA-Z0-9-]+\\.png"))) { "Ungültige Bildreferenz." }
        return File(File(context.filesDir, "target_images"), reference)
    }
}
