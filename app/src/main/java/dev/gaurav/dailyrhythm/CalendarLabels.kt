package dev.gaurav.dailyrhythm

internal data class CalendarLabel(val title: String, val detail: String? = null)

private val calendarWhitespace = Regex("[\\s\\p{Z}]+")

private fun String.cleanCalendarLabel() = replace(calendarWhitespace, " ").trim()

internal fun CalendarTarget.displayLabel(): CalendarLabel {
    val accountName = account.cleanCalendarLabel()
    val title = name.cleanCalendarLabel().ifEmpty { accountName.ifEmpty { "Calendar" } }
    val detail = accountName.takeIf { it.isNotEmpty() && !it.equals(title, ignoreCase = true) }
    return CalendarLabel(title, detail)
}

private fun CalendarLabel.comparisonKey() = title.lowercase() to detail.orEmpty().lowercase()

private fun CalendarTarget.providerLabel() = when (type.trim().lowercase()) {
    "com.google" -> "Google"
    "com.android.exchange", "com.microsoft.exchange" -> "Exchange"
    "com.microsoft.office.outlook" -> "Outlook"
    "local" -> "On this device"
    else -> null
}

private fun CalendarLabel.withDetail(extra: String?): CalendarLabel {
    if (extra == null || extra.equals(title, ignoreCase = true) || extra.equals(detail, ignoreCase = true)) return this
    return copy(detail = listOfNotNull(detail, extra).joinToString(" · "))
}

internal fun calendarPickerLabels(calendars: List<CalendarTarget>): List<CalendarLabel> {
    val labels = calendars.map(CalendarTarget::displayLabel).toMutableList()
    val duplicates = calendars.indices.groupBy { labels[it].comparisonKey() }.values.filter { it.size > 1 }
    for (group in duplicates) {
        for (index in group) labels[index] = labels[index].withDetail(calendars[index].providerLabel())
    }
    val labelGroups = calendars.indices.groupBy { labels[it].comparisonKey() }
    val unresolved = labelGroups.values.filter { it.size > 1 }
    val usedLabels = labelGroups.keys.toMutableSet()
    for (group in unresolved) {
        var number = 1
        for (index in group.sortedBy { calendars[it].id }) {
            var numbered: CalendarLabel
            do {
                numbered = labels[index].withDetail("Calendar ${number++}")
            } while (!usedLabels.add(numbered.comparisonKey()))
            labels[index] = numbered
        }
    }
    return labels
}
