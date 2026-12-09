package de.meinpanel.arena.car

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.annotations.ExperimentalCarApi
import androidx.car.app.model.*
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.meinpanel.arena.R
import de.meinpanel.arena.TargetImages
import de.meinpanel.arena.TargetState
import de.meinpanel.arena.TargetStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCarApi::class)
class ArenaScreen(
    carContext: CarContext,
    private var page: Int = 0,
    private val isRoot: Boolean = true
) : Screen(carContext) {
    private val store = TargetStore.get(carContext)
    private val capacity by lazy { carContext.tileGridLimit() }
    private var state = store.state.value.onlyVisible()
    private var observed: TargetState? = null
    private var renderJob: Job? = null
    private data class Image(val reference: String?, val speechKey: String?, val icon: CarIcon)
    private var images: Map<String, Image> = emptyMap()

    init {
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                store.state.collect { refresh(it.onlyVisible()) }
            }
        }
    }

    private fun refresh(updated: TargetState) {
        // STARTED is entered again when returning from a child. Equal data is not a refresh request.
        if (observed == updated) return
        observed = updated
        state = updated
        page = page.coerceIn(0, maxOf(0, tilePageCount(state.targets.size, capacity) - 1))
        renderJob?.cancel()
        invalidate()
        val targets = pageTargets()
        if (targets.all { images[it.id]?.let { image ->
                image.reference == it.image && image.speechKey == it.speechKey
            } == true }) return
        val previous = images
        renderJob = lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                targets.associate { target ->
                    val cached = previous[target.id]?.takeIf {
                        it.reference == target.image && it.speechKey == target.speechKey
                    }
                    val image = cached ?: run {
                        val bitmap = runCatching { TargetImages.load(carContext, target.image) }.getOrNull()
                        val icon = bitmap?.let(IconCompat::createWithBitmap) ?: fallbackIcon(target)
                        Image(target.image, target.speechKey, CarIcon.Builder(icon).build())
                    }
                    target.id to image
                }
            }
            images = loaded
            // Only images change: count, titles and template type remain stable.
            invalidate()
        }
    }

    private fun pageTargets(): List<Destination> {
        page = page.coerceIn(0, maxOf(0, tilePageCount(state.targets.size, capacity) - 1))
        return state.targets.drop(page * capacity).take(capacity)
    }

    private fun fallbackIcon(target: Destination): IconCompat =
        IconCompat.createWithResource(carContext, when (target.speechKey) {
            "creativity" -> R.drawable.ic_creativity
            "laziness" -> R.drawable.ic_laziness
            else -> R.drawable.ic_place
        })

    override fun onGetTemplate(): Template {
        val startAction = if (isRoot) Action.APP_ICON else Action.BACK
        val header = Header.Builder().setStartHeaderAction(startAction)
        val pagesAction = if (isRoot && tilePageCount(state.targets.size, capacity) > 1) {
            Action.Builder().setTitle("Seiten").setOnClickListener {
                if (screenManager.top === this) screenManager.push(ArenaPagesScreen(carContext))
            }.build()
        } else null
        val builder = GridTemplate.Builder()
        if (carContext.carAppApiLevel >= 7) {
            pagesAction?.let(header::addEndHeaderAction)
            builder.setHeader(header.build())
        } else {
            builder.setHeaderAction(startAction)
            pagesAction?.let { builder.setActionStrip(ActionStrip.Builder().addAction(it).build()) }
        }
        if (carContext.carAppApiLevel >= 8) builder.setItemSize(GridTemplate.ITEM_SIZE_LARGE)
        // Only genuine initial store I/O may load; icon decoding never hides local tile contents.
        if (state.loading) return builder.setLoading(true).build()
        val items = ItemList.Builder().setNoItemsMessage(
            state.error ?: "Keine Kacheln aktiviert. Am Handy aktivieren.")
        pageTargets().forEach { target ->
            val image = images[target.id]?.takeIf {
                it.reference == target.image && it.speechKey == target.speechKey
            }?.icon ?: CarIcon.Builder(fallbackIcon(target)).build()
            items.addItem(GridItem.Builder().setTitle(target.name)
                .setImage(image, GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener {
                    startNavigation(target)
                }.build())
        }
        return builder.setSingleList(items.build()).build()
    }

    private fun startNavigation(target: Destination) {
        val geoUriString = target.navigation.coordinates?.let { "geo:$it" }
            ?: ("geo:0,0?q=" + Uri.encode(target.address))
        val intent = Intent(CarContext.ACTION_NAVIGATE, Uri.parse(geoUriString))

        try {
            carContext.startCarApp(intent)
        } catch (e: ActivityNotFoundException) {
            CarToast.makeText(
                carContext,
                carContext.getString(R.string.car_toast_no_nav_app),
                CarToast.LENGTH_LONG
            ).show()
        } catch (e: SecurityException) {
            CarToast.makeText(
                carContext,
                carContext.getString(R.string.car_toast_nav_error),
                CarToast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            CarToast.makeText(
                carContext,
                carContext.getString(R.string.car_toast_nav_error),
                CarToast.LENGTH_LONG
            ).show()
        }
    }
}
