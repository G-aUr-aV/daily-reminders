package dev.gaurav.dailyrhythm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

internal class ReminderOrder(private val storage: KeyValue) {
    private fun boards() = runCatching { JSONObject(storage.get("reminder.order.v1").orEmpty()) }.getOrDefault(JSONObject())
    fun read(board: String): List<String> {
        val ids = boards().optJSONArray(board) ?: return emptyList()
        return List(ids.length()) { ids.getString(it) }
    }
    fun save(board: String, ids: List<String>) {
        val boards = boards()
        boards.put(board, JSONArray(ids))
        val dates = boards.keys().asSequence().filter { it.startsWith("today/") }.sorted().toList()
        dates.dropLast(120).forEach(boards::remove)
        storage.put("reminder.order.v1", boards.toString())
    }
}

internal fun orderTiles(visible: List<String>, saved: List<String>): List<String> {
    val included = visible.toHashSet()
    val ordered = saved.filter { it in included }.distinct()
    val orderedSet = ordered.toHashSet()
    return ordered + visible.filterNot { it in orderedSet }
}

internal data class TileAction(val label: String, val destructive: Boolean = false, val run: () -> Unit)
internal data class ReminderTile(
    val id: String, val title: String, val time: String?, val caption: String?,
    val primary: TileAction?, val secondary: TileAction?, val onOpen: () -> Unit, val category: ReminderCategory? = null,
    val onClone: (() -> Unit)? = null, val format: ReminderFormat = ReminderFormat.SIMPLE
)

@Composable
internal fun ReminderBoard(tiles: List<ReminderTile>, board: String, store: ReminderOrder,
                           scroll: ScrollState, viewport: Rect, allowReorder: Boolean = true,
                           library: Boolean = false, onError: () -> Unit) {
    val explicitReorder = library && allowReorder
    var saved by remember(board) { mutableStateOf(store.read(board)) }
    var preview by remember(board) { mutableStateOf<List<String>?>(null) }
    var dragging by remember(board) { mutableStateOf<String?>(null) }
    var revealed by remember(board, explicitReorder) { mutableStateOf<Pair<String, Boolean>?>(null) }
    var top by remember(board) { mutableFloatStateOf(0f) }
    val bounds = remember(board) { mutableStateMapOf<String, Rect>() }
    val byId = tiles.associateBy(ReminderTile::id)
    val ids = orderTiles(tiles.map(ReminderTile::id), preview ?: saved)
    val visible by rememberUpdatedState(ids)
    val viewportNow by rememberUpdatedState(viewport)
    val haptic = LocalHapticFeedback.current

    fun save(order: List<String>) {
        val persisted = order + saved.filterNot(order.toHashSet()::contains)
        runCatching { store.save(board, persisted) }.onSuccess { saved = persisted }.onFailure { onError() }
    }
    fun move(id: String, index: Int): List<String> =
        visible.toMutableList().apply { remove(id); add(index.coerceIn(0, size), id) }
    fun updateDrag() {
        val id = dragging ?: return
        val index = visible.indexOf(id)
        val card = bounds[id] ?: return
        val center = top + card.height / 2f
        val next = visible.count { it != id && (bounds[it]?.center?.y ?: Float.POSITIVE_INFINITY) < center }
        if (index >= 0 && next != index) preview = move(id, next)
    }

    LaunchedEffect(dragging, board) {
        while (dragging != null) {
            val id = dragging ?: break
            val card = bounds[id]
            val edge = 68f
            if (card != null) {
                val fromStart = top + card.height / 2f - viewportNow.top
                val fromEnd = viewportNow.bottom - (top + card.height / 2f)
                val amount = when {
                    fromStart < edge -> -(edge - fromStart).coerceIn(0f, 24f)
                    fromEnd < edge -> (edge - fromEnd).coerceIn(0f, 24f)
                    else -> 0f
                }
                if (amount != 0f && scroll.scrollBy(amount) != 0f) updateDrag()
            }
            delay(16)
        }
    }

    val colors = MaterialTheme.colorScheme
    val listShape = MaterialTheme.shapes.large
    val listColor = colors.surfaceContainerLow
    val largeText = LocalDensity.current.fontScale >= 1.35f
    val wide = LocalConfiguration.current.screenWidthDp >= 370 && LocalDensity.current.fontScale <= 1.15f
    val showEmblem = library && !explicitReorder && !largeText
    val timeColumn = showEmblem && wide
    val actionWidth = if (largeText) 132.dp else 112.dp
    if (explicitReorder && saved.isNotEmpty()) {
        TextButton(onClick = {
            runCatching { store.save(board, emptyList()) }
                .onSuccess { saved = emptyList() }.onFailure { onError() }
        }) { Text("Sort by time") }
    }
    Column(Modifier.fillMaxWidth().clip(listShape).background(listColor)) {
        ids.forEachIndexed { index, id -> key(id) {
            val tile = byId.getValue(id)
            val first = tile.primary.takeUnless { explicitReorder }
            val second = tile.secondary.takeUnless { explicitReorder }
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val direction = if (rtl) -1f else 1f
            val density = LocalDensity.current
            val travel = with(density) { actionWidth.toPx() }
            val threshold = with(density) { 28.dp.toPx() }
            val side = revealed?.takeIf { it.first == id && !explicitReorder }?.second
            val settled = when (side) { true -> travel; false -> -travel; null -> 0f }
            var tracking by remember { mutableStateOf<Float?>(null) }
            val animated by animateFloatAsState(settled, label = "Swipe actions")
            val offset = tracking ?: animated
            val action = if (offset > 0) first else second
            val gesture = rememberDraggableState { delta ->
                val current = tracking ?: settled
                tracking = (current + delta * direction).coerceIn(
                    if (second == null) 0f else -travel, if (first == null) 0f else travel
                )
            }
            Box(Modifier.fillMaxWidth()
                .onGloballyPositioned { coordinates ->
                    val point = coordinates.positionInRoot()
                    bounds[id] = Rect(point.x, point.y, point.x + coordinates.size.width, point.y + coordinates.size.height)
                }
                .zIndex(if (dragging == id) 1f else 0f)
                .graphicsLayer {
                    translationY = if (dragging == id) top - (bounds[id]?.top ?: top) else 0f
                }
                .draggable(gesture, Orientation.Horizontal, enabled = dragging == null && (first != null || second != null),
                    onDragStarted = {
                        if (revealed?.first != id) revealed = null
                        tracking = settled
                    },
                    onDragStopped = {
                        val distance = tracking ?: 0f
                        revealed = when {
                            distance >= threshold && first != null -> id to true
                            distance <= -threshold && second != null -> id to false
                            else -> null
                        }
                        tracking = null
                    })) {
                if (action != null && offset != 0f) {
                    val background = if (action.destructive) colors.errorContainer else colors.primaryContainer
                    Surface(Modifier.matchParentSize(), color = background) {
                        Box(contentAlignment = if (offset > 0) Alignment.CenterStart else Alignment.CenterEnd) {
                            if (side == (offset > 0) && tracking == null) TextButton(
                                onClick = { revealed = null; action.run() },
                                modifier = Modifier.width(actionWidth).fillMaxHeight(),
                                colors = ButtonDefaults.textButtonColors(contentColor = if (action.destructive)
                                    colors.onErrorContainer else colors.onPrimaryContainer)
                            ) { Text(action.label) }
                        }
                    }
                }
                Surface(modifier = Modifier.absoluteOffset { IntOffset((offset * direction).roundToInt(), 0) },
                    shape = if (dragging == id) MaterialTheme.shapes.medium else RectangleShape,
                    color = if (dragging == id) colors.surfaceContainerHighest else listColor) {
                    val open = if (explicitReorder) Modifier else Modifier.clickable(
                        onClickLabel = if (revealed?.first == id) "Hide actions" else "Open reminder"
                    ) {
                        if (revealed?.first == id) revealed = null else { revealed = null; tile.onOpen() }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = if (library) 77.dp else 68.dp)
                        .pointerInput(id, board, allowReorder) {
                            if (!allowReorder) return@pointerInput
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    val origin = bounds[id]
                                    if (origin != null) {
                                        revealed = null
                                        top = origin.top
                                        preview = visible
                                        dragging = id
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDrag = { change, delta ->
                                    if (dragging == id) {
                                        change.consume()
                                        top += delta.y
                                        updateDrag()
                                    }
                                },
                                onDragEnd = {
                                    if (dragging == id) preview?.let(::save)
                                    dragging = null
                                    preview = null
                                },
                                onDragCancel = { dragging = null; preview = null }
                            )
                        }
                        .then(open)
                        .semantics {
                            customActions = buildList {
                                if (allowReorder && !explicitReorder && index > 0) {
                                    add(CustomAccessibilityAction("Move up") { save(move(id, index - 1)); true })
                                }
                                if (allowReorder && !explicitReorder && index < ids.lastIndex) {
                                    add(CustomAccessibilityAction("Move down") { save(move(id, index + 1)); true })
                                }
                                first?.let { add(CustomAccessibilityAction(it.label) { it.run(); true }) }
                                second?.let { add(CustomAccessibilityAction(it.label) { it.run(); true }) }
                            }
                        }
                        .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (explicitReorder && !largeText) {
                            Text((index + 1).toString(), style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurfaceVariant, modifier = Modifier.padding(end = 10.dp))
                        }
                        if (timeColumn) {
                            Box(Modifier.width(52.dp)) { tile.time?.let { AgendaRowTime(it) } }
                        }
                        if (showEmblem) {
                            ReminderEmblem(tile.title, tile.category, tile.format == ReminderFormat.READING,
                                tile.format == ReminderFormat.CHECKLIST, size = 38.dp)
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(tile.title, style = MaterialTheme.typography.titleMedium)
                            val context = listOfNotNull(
                                tile.time.takeIf { !explicitReorder && !timeColumn && (largeText || library) },
                                tile.caption?.takeIf { !explicitReorder && it.isNotBlank() },
                                tile.category?.label?.takeUnless { explicitReorder }
                            ).joinToString(" · ")
                            if (context.isNotEmpty()) {
                                Text(context, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        if (!largeText && !library) tile.time?.let {
                            Text(it, Modifier.widthIn(max = 84.dp), style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurfaceVariant, textAlign = TextAlign.End)
                        }
                        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                            if (explicitReorder) {
                                IconButton(onClick = { save(move(id, index - 1)) }, enabled = index > 0,
                                    modifier = Modifier.semantics { contentDescription = "Move ${tile.title} up" }) {
                                    ReminderIcon(ReminderGlyph.EXPAND, Modifier.size(20.dp).rotate(180f))
                                }
                                IconButton(onClick = { save(move(id, index + 1)) }, enabled = index < ids.lastIndex,
                                    modifier = Modifier.semantics { contentDescription = "Move ${tile.title} down" }) {
                                    ReminderIcon(ReminderGlyph.EXPAND, Modifier.size(20.dp))
                                }
                            } else if (tile.onClone != null) {
                                var showActions by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { revealed = null; showActions = true },
                                        modifier = Modifier.semantics { contentDescription = "Actions for ${tile.title}" }) {
                                        ReminderIcon(ReminderGlyph.MORE, Modifier.size(20.dp))
                                    }
                                    DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                                        DropdownMenuItem(text = { Text("Clone reminder") }, onClick = {
                                            showActions = false
                                            tile.onClone()
                                        })
                                        listOfNotNull(first, second).forEach { item ->
                                            DropdownMenuItem(text = { Text(item.label) }, onClick = {
                                                showActions = false
                                                item.run()
                                            })
                                        }
                                    }
                                }
                            } else ReminderIcon(if (allowReorder && ids.size > 1) ReminderGlyph.DRAG else ReminderGlyph.NEXT)
                        }
                    }
                }
            }
            if (index < ids.lastIndex) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
            }
        } }
    }
}
