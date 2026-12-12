package dev.gaurav.dailyrhythm

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal enum class HistoryPane(val label: String) {
    ACTIVITY("Activity"), WEEK("Week"), JOURNAL("Journal")
}

@Composable
internal fun HistoryTabs(selected: HistoryPane, onSelect: (HistoryPane) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val rail = RoundedCornerShape(19.dp)
    val labelStyle = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    var viewportPx by remember { mutableIntStateOf(0) }

    // Keep the tabs in the regular composition so their selected semantics and the
    // indicator's animation react together, independently of a layout pass.
    Box(Modifier.fillMaxWidth().clip(rail).background(colors.surfaceContainerLow).padding(4.dp)
        .heightIn(min = 48.dp).onSizeChanged { viewportPx = it.width }) {
        if (viewportPx == 0) return@Box
        val viewportWidth = with(density) { viewportPx.toDp() }
        val labels = HistoryPane.entries
        val minimumWidths = remember(density, measurer, labelStyle) {
            labels.map { pane ->
                val textWidth = measurer.measure(pane.label, style = labelStyle, softWrap = false, maxLines = 1).size.width
                (with(density) { textWidth.toDp() } + 12.dp).coerceAtLeast(48.dp)
            }
        }
        val equalWidth = viewportWidth / labels.size
        val widths = if (minimumWidths.all { it <= equalWidth }) List(labels.size) { equalWidth } else {
            val spare = (viewportWidth - minimumWidths.fold(0.dp, Dp::plus)).coerceAtLeast(0.dp) / labels.size
            minimumWidths.map { it + spare }
        }
        val railWidth = widths.fold(0.dp, Dp::plus)
        val tabStart = widths.take(selected.ordinal).fold(0.dp, Dp::plus)
        val tabWidth = widths[selected.ordinal]
        val position = key(viewportWidth, widths) {
            animateDpAsState(tabStart, tween(230, easing = FastOutSlowInEasing), label = "History tab position")
        }
        val highlightWidth by key(viewportWidth, widths) {
            animateDpAsState(tabWidth, tween(230, easing = FastOutSlowInEasing), label = "History tab width")
        }

        LaunchedEffect(tabStart, tabWidth, viewportWidth) {
            with(density) {
                val firstVisible = (tabStart + tabWidth - viewportWidth).roundToPx().coerceAtLeast(0)
                val lastVisible = tabStart.roundToPx().coerceAtLeast(firstVisible)
                val reveal = scroll.value.coerceIn(firstVisible, lastVisible)
                if (reveal != scroll.value) scroll.animateScrollTo(reveal)
            }
        }

        Box(Modifier.horizontalScroll(scroll).width(railWidth)) {
            Box(Modifier.matchParentSize()) {
                Box(Modifier.offset { IntOffset(position.value.roundToPx(), 0) }.width(highlightWidth).fillMaxHeight()
                    .background(colors.primaryContainer, RoundedCornerShape(15.dp))
                    .testTag("history-tab-selection"))
            }
            Row(Modifier.width(railWidth).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                labels.forEachIndexed { index, pane ->
                    val active = pane == selected
                    Box(Modifier.width(widths[index]).heightIn(min = 48.dp).clip(RoundedCornerShape(15.dp))
                        .selectable(active, role = Role.Tab) { onSelect(pane) }
                        .padding(horizontal = 2.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(pane.label, Modifier.wrapContentSize(unbounded = true), style = labelStyle,
                            textAlign = TextAlign.Center, softWrap = false, maxLines = 1,
                            color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun HistoryPaneTransition(selected: HistoryPane, modifier: Modifier = Modifier, content: @Composable (HistoryPane) -> Unit) {
    val layoutSign = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    AnimatedContent(selected, modifier = modifier, transitionSpec = {
        val direction = if (targetState.ordinal > initialState.ordinal) layoutSign else -layoutSign
        val enter = fadeIn(tween(185, delayMillis = 25)) + slideInHorizontally(tween(210)) { direction * it / 18 }
        val exit = fadeOut(tween(105)) + slideOutHorizontally(tween(160)) { -direction * it / 24 }
        (enter togetherWith exit).using(null)
    }, label = "History pane", content = { content(it) })
}

@Composable
internal fun HistoryDateButton(date: LocalDate, onClick: () -> Unit) {
    val fullLabel = dayLabel(date)
    val label = if (date.year == LocalDate.now().year) shortDate(date)
        else date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    TextButton(onClick = onClick, shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(end = 6.dp, top = 4.dp, bottom = 4.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Choose date · $fullLabel" }) {
        Text(label, Modifier.weight(1f, fill = false).clearAndSetSemantics { text = AnnotatedString(fullLabel) },
            style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(6.dp))
        ReminderIcon(ReminderGlyph.EXPAND, Modifier.size(16.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryActivityControls(
    date: LocalDate, onDate: () -> Unit, filterLabel: String?, onFilters: () -> Unit,
    query: String, onQueryChange: (String) -> Unit, searchOpen: Boolean, onSearchOpenChange: (Boolean) -> Unit
) {
    val searchFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var focusSearch by remember { mutableStateOf(false) }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AnimatedVisibility(!searchOpen, modifier = Modifier.align(Alignment.CenterVertically),
            enter = expandVertically(tween(180)), exit = shrinkVertically(tween(150))) {
            HistoryDateButton(date, onDate)
        }
        Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { keyboard?.hide(); onFilters() }, shape = MaterialTheme.shapes.small,
                contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Filters")
            }
            TextButton(onClick = {
                if (searchOpen) {
                    keyboard?.hide()
                    focus.clearFocus()
                    onQueryChange("")
                }
                focusSearch = !searchOpen
                onSearchOpenChange(!searchOpen)
            }, shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (searchOpen) "Close search" else "Search")
            }
        }
    }
    AnimatedVisibility(searchOpen,
        enter = fadeIn(tween(150)) + expandVertically(tween(190)),
        exit = fadeOut(tween(90)) + shrinkVertically(tween(145))) {
        ReminderSearch(query, onQueryChange, "Search history", Modifier.padding(top = 8.dp).focusRequester(searchFocus))
        LaunchedEffect(focusSearch) {
            if (focusSearch) {
                searchFocus.requestFocus()
                keyboard?.show()
                focusSearch = false
            }
        }
    }
    filterLabel?.let {
        Text(it, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
