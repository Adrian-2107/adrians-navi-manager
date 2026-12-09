package de.meinpanel.arena.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.meinpanel.arena.TargetState
import de.meinpanel.arena.TargetStore
import kotlinx.coroutines.launch

internal fun TargetState.onlyVisible() = copy(targets = targets.filter { it.visibleInAuto })

internal fun CarContext.tileGridLimit(): Int = tileContentLimit(
    ConstraintManager.CONTENT_LIMIT_TYPE_GRID, androidx.car.app.R.integer.content_limit_grid)

private fun CarContext.tileListLimit(): Int = tileContentLimit(
    ConstraintManager.CONTENT_LIMIT_TYPE_LIST, androidx.car.app.R.integer.content_limit_list)
    .coerceAtMost(100) // ListTemplate 1.7.0 also has a 100-row library/binder bound.

private fun CarContext.tileContentLimit(type: Int, defaultResource: Int): Int {
    val fallback = resources.getInteger(defaultResource).coerceAtLeast(1)
    if (carAppApiLevel < 2) return fallback
    return getCarService(ConstraintManager::class.java).getContentLimit(type).takeIf { it > 0 } ?: fallback
}

internal fun tilePageCount(count: Int, capacity: Int) =
    if (count == 0) 0 else (count - 1) / capacity + 1

/** Root grid -> overview -> chosen grid; BACK returns to this same list, never to a sibling grid. */
internal class ArenaPagesScreen(carContext: CarContext) : Screen(carContext) {
    private val store = TargetStore.get(carContext)
    private val gridLimit by lazy { carContext.tileGridLimit() }
    private val listLimit by lazy { carContext.tileListLimit() }
    private var state = store.state.value.onlyVisible()

    init {
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                store.state.collect {
                    val updated = it.onlyVisible()
                    if (state != updated) {
                        state = updated
                        invalidate()
                    }
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val builder = ListTemplate.Builder().setTitle("Seiten").setHeaderAction(Action.BACK)
        if (state.loading) return builder.setLoading(true).build()
        val items = ItemList.Builder().setNoItemsMessage(
            state.error ?: "Keine Kacheln aktiviert. Am Handy aktivieren.")
        val count = tilePageCount(state.targets.size, gridLimit)
        // Reserve one row for direct number selection if even the page overview exceeds the host limit.
        val directCount = if (count <= listLimit) count else listLimit - 1
        repeat(directCount) { page ->
            items.addItem(pageRow(state.targets, gridLimit, page) {
                if (screenManager.top === this) openPage(page)
            })
        }
        if (directCount < count) {
            items.addItem(Row.Builder().setTitle("Weitere Seiten auswählen")
                .addText("Seitennummer 1 bis $count")
                .setOnClickListener {
                    if (screenManager.top === this) screenManager.push(ArenaPageNumberScreen(carContext))
                }.build())
        }
        return builder.setSingleList(items.build()).build()
    }

    private fun openPage(page: Int) {
        val count = tilePageCount(store.state.value.onlyVisible().targets.size, gridLimit)
        if (count > 0) screenManager.push(ArenaScreen(carContext, page.coerceIn(0, count - 1), false))
    }
}

private fun pageRow(targets: List<Destination>, capacity: Int, page: Int, click: () -> Unit): Row {
    val preview = targets.drop(page * capacity).take(capacity)
    val label = preview.take(3).joinToString(" · ") { it.name } + if (preview.size > 3) " …" else ""
    return Row.Builder().setTitle("Seite ${page + 1}").addText(label)
        .setOnClickListener(click).build()
}

/**
 * Only needed for exceptionally many pages. Actual page-number search avoids truncating the
 * catalogue or adding more and more nested groups. Maximum stack depth remains four templates.
 */
private class ArenaPageNumberScreen(carContext: CarContext) : Screen(carContext) {
    private val store = TargetStore.get(carContext)
    private val gridLimit by lazy { carContext.tileGridLimit() }
    private val listLimit by lazy { carContext.tileListLimit() }
    private var state = store.state.value.onlyVisible()
    private var query = ""

    init {
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                store.state.collect {
                    val updated = it.onlyVisible()
                    if (state != updated) {
                        state = updated
                        invalidate()
                    }
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val count = tilePageCount(state.targets.size, gridLimit)
        val items = ItemList.Builder().setNoItemsMessage(state.error ?: if (count == 0)
            "Keine Kacheln aktiviert. Am Handy aktivieren." else "Seitennummer 1 bis $count eingeben.")
        val exact = query.toIntOrNull()?.takeIf { it in 1..count }?.minus(1)
        val candidates = sequence {
            if (exact != null) yield(exact)
            yieldAll((0 until count).asSequence().filter {
                it != exact && (it + 1).toString().startsWith(query)
            })
        }
        candidates.take(listLimit).forEach { page ->
            items.addItem(pageRow(state.targets, gridLimit, page) { openPage(page) })
        }
        return SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) {
                val updated = searchText.trim()
                if (query != updated) {
                    query = updated
                    invalidate() // Genuine search results; no loading transitions or synthetic refreshes.
                }
            }
            override fun onSearchSubmitted(searchText: String) {
                val currentCount = tilePageCount(store.state.value.onlyVisible().targets.size, gridLimit)
                val number = searchText.trim().toIntOrNull()
                if (number != null && number in 1..currentCount) openPage(number - 1)
                else CarToast.makeText(carContext, "Bitte eine gültige Seitennummer eingeben.",
                    CarToast.LENGTH_SHORT).show()
            }
        }).setHeaderAction(Action.BACK)
            .setSearchHint("Seitennummer 1 bis $count")
            .setShowKeyboardByDefault(false)
            .setItemList(items.build()).build()
    }

    private fun openPage(page: Int) {
        if (screenManager.top !== this) return
        val count = tilePageCount(store.state.value.onlyVisible().targets.size, gridLimit)
        if (count > 0) screenManager.push(ArenaScreen(carContext, page.coerceIn(0, count - 1), false))
    }
}
