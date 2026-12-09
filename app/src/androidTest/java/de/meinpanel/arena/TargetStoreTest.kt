package de.meinpanel.arena

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import de.meinpanel.arena.car.Destination
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class TargetStoreTest {
    @Test
    fun migrationCrudOrderAndImagesSurviveReload() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val testName = "targets_test_" + UUID.randomUUID()
        val directory = File(base.cacheDir, testName).apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = directory
            override fun getSharedPreferences(name: String, mode: Int) =
                base.getSharedPreferences(testName, mode)
        }
        suspend fun loaded(store: TargetStore) = withTimeout(10000) { store.state.first { !it.loading } }
        try {
            val store = TargetStore(context)
            assertEquals(listOf("Beispiel: Museum", "Beispiel: Bahnhof", "Beispiel: Bibliothek", "Beispiel: Park", "Beispiel: Rathaus"),
                loaded(store).targets.map { it.name })
            assertEquals("Stadtbibliothek Stuttgart, Stuttgart, Deutschland", store.state.value.targets[2].address)
            val plain = Destination("plain", "Test", "Freier Adresstext")
            store.save(plain, null)
            val source = File(directory, "source.png")
            val bitmap = Bitmap.createBitmap(2048, 1024, Bitmap.Config.ARGB_8888)
            bitmap.setPixel(100, 100, android.graphics.Color.RED)
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            store.save(Destination("picture", "Bild", "Testadresse"), Uri.fromFile(source))
            val picture = store.state.value.targets.last()
            assertNotNull(picture.image)
            assertTrue(source.delete())
            val decoded = TargetImages.load(context, picture.image, 1024)!!
            assertEquals(1024, decoded.width)
            assertEquals(512, decoded.height)
            assertTrue(decoded.hasAlpha())
            decoded.recycle()
            store.move("picture", -1)
            assertEquals("plain", store.state.value.targets.last().id)
            store.save(plain.copy(name = "Geändert", address = "Andere Adresse"), null)
            try {
                store.save(picture.copy(name = "Nicht übernehmen"), Uri.fromFile(File(directory, "missing.png")))
                fail("Defektes Bild muss abgelehnt werden")
            } catch (_: java.io.IOException) {
                assertEquals(picture, store.state.value.targets.first { it.id == "picture" })
            }
            var restored = TargetStore(context)
            assertEquals(store.state.value.targets, loaded(restored).targets)
            assertNotNull(TargetImages.load(context, picture.image))
            val replacementSource = File(directory, "replacement.jpg")
            val replacementBitmap = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
            replacementBitmap.eraseColor(android.graphics.Color.BLUE)
            replacementSource.outputStream().use { replacementBitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            replacementBitmap.recycle()
            restored.save(picture, Uri.fromFile(replacementSource))
            val replaced = restored.state.value.targets.first { it.id == "picture" }
            assertNotEquals(picture.image, replaced.image)
            assertFalse(File(directory, "target_images/" + picture.image).exists())
            val webpSource = File(directory, "replacement.webp")
            val webpBitmap = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888)
            webpSource.outputStream().use { webpBitmap.compress(Bitmap.CompressFormat.WEBP, 100, it) }
            webpBitmap.recycle()
            restored.save(replaced, Uri.fromFile(webpSource))
            val webpTarget = restored.state.value.targets.first { it.id == "picture" }
            assertNotEquals(replaced.image, webpTarget.image)
            assertFalse(File(directory, "target_images/" + replaced.image).exists())
            restored.save(webpTarget.copy(image = null), null)
            assertNull(restored.state.value.targets.first { it.id == "picture" }.image)
            assertFalse(File(directory, "target_images/" + picture.image).exists())
            restored.state.value.targets.forEach { restored.delete(it.id) }
            restored = TargetStore(context)
            assertTrue(loaded(restored).targets.isEmpty())
        } finally {
            base.deleteSharedPreferences(testName)
            directory.deleteRecursively()
        }
    }
}
