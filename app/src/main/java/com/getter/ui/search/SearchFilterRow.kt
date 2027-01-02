package com.getter.ui.search

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.tr
import com.getter.search.ContentsOption
import com.getter.search.FilterKind
import com.getter.search.FilterOption
import com.getter.search.LengthRange
import com.getter.search.SearchFilter
import com.getter.search.SearchOrder
import com.getter.search.SearchResult
import com.getter.search.SeederRange
import com.getter.search.SizeRange
import com.getter.search.SourceOption
import com.getter.search.YearRange

private fun FilterKind.label(): String = when (this) {
    FilterKind.SIZE -> tr("Size")
    FilterKind.SEEDERS -> tr("Seeders")
    FilterKind.LENGTH -> tr("Length")
    FilterKind.YEAR -> tr("Year")
    FilterKind.CONTENTS -> tr("Type")
    FilterKind.SOURCE -> tr("Source")
}

private fun FilterOption.label(): String = when (this) {
    SizeRange.UNDER_100_MB -> tr("Under {0}", "100 MB")
    SizeRange.UNDER_1_GB -> "100 MB – 1 GB"
    SizeRange.UNDER_5_GB -> "1 – 5 GB"
    SizeRange.OVER_5_GB -> tr("Over {0}", "5 GB")
    SeederRange.ANY -> tr("With seeders")
    is SeederRange -> tr("{0} or more", least)
    LengthRange.SHORT -> tr("Under {0} min", 4)
    LengthRange.MEDIUM -> tr("{0} to {1} min", 4, 20)
    LengthRange.LONG -> tr("Over {0} min", 20)
    YearRange.LAST_3_YEARS -> tr("Last {0} years", 3)
    YearRange.LAST_10_YEARS -> tr("Last {0} years", 10)
    YearRange.SINCE_2000 -> tr("Since {0}", 2000)
    YearRange.BEFORE_2000 -> tr("Before {0}", 2000)
    is ContentsOption -> contents.label()
    is SourceOption -> name
}

private fun SearchOrder.label(): String = when (this) {
    SearchOrder.BEST -> tr("Best match")
    SearchOrder.MOST_SEEDERS -> tr("Most seeders")
    SearchOrder.NEWEST -> tr("Newest first")
    SearchOrder.OLDEST -> tr("Oldest first")
    SearchOrder.LARGEST -> tr("Largest first")
    SearchOrder.SMALLEST -> tr("Smallest first")
    SearchOrder.LONGEST -> tr("Longest first")
    SearchOrder.SHORTEST -> tr("Shortest first")
    SearchOrder.NAME -> tr("Name")
}

/** Puts [results] in order and narrows them down. Only offers what their sources tell. */
@Composable
internal fun SearchFilterRow(filter: SearchFilter, results: List<SearchResult>, thisYear: Int, padding: PaddingValues, modifier: Modifier = Modifier, onChange: (SearchFilter) -> Unit) {
    if (results.size < 2 && filter.chosen.isEmpty()) return
    val orders = remember(results, filter.order) { filter.ordersFor(results) }
    val kinds = remember(results, filter.chosen, thisYear) {
        FilterKind.entries.map { it to filter.optionsOf(it, results, thisYear) }.filter { it.second.isNotEmpty() }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.horizontalScroll(rememberScrollState()).padding(padding)
    ) {
        if (filter.chosen.isNotEmpty()) {
            IconButton(onClick = { onChange(filter.copy(chosen = emptyMap())) }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.FilterAltOff, contentDescription = tr("Remove filters"), tint = MaterialTheme.colorScheme.primary)
            }
        }
        MenuChip(filter.order.label(), isOn = filter.order != SearchOrder.BEST, isOrder = true) { close ->
            orders.forEach { order ->
                MenuChoice(order.label(), count = null, isChosen = order == filter.order) {
                    close()
                    onChange(filter.copy(order = order))
                }
            }
        }
        kinds.forEach { (kind, options) ->
            val chosen = filter.chosen[kind]
            MenuChip(chosen?.label() ?: kind.label(), isOn = chosen != null) { close ->
                MenuChoice(tr("All"), count = null, isChosen = chosen == null) {
                    close()
                    onChange(filter.without(kind))
                }
                options.forEach { (option, count) ->
                    MenuChoice(option.label(), count, isChosen = option == chosen) {
                        close()
                        onChange(filter.toggled(option))
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuChip(label: String, isOn: Boolean, isOrder: Boolean = false, menu: @Composable (close: () -> Unit) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = isOn,
            onClick = { isOpen = true },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp)) },
            leadingIcon = if (isOrder) {
                { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = tr("Sort"), modifier = Modifier.size(18.dp)) }
            } else null,
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp)) }
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }, modifier = Modifier.heightIn(max = 420.dp)) {
            Column { menu { isOpen = false } }
        }
    }
}

@Composable
private fun MenuChoice(label: String, count: Int?, isChosen: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        trailingIcon = {
            if (isChosen) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            else if (count != null) Text("$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        onClick = onClick
    )
}

/** Says that filters hide something, so nobody believes the search found less. */
@Composable
internal fun HiddenByFilters(shown: Int, hidden: Int, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    if (hidden <= 0) return
    Column(modifier = modifier) {
        if (shown == 0) Text(tr("No results fit your filters"), style = MaterialTheme.typography.titleMedium)
        Quiet(tr("Hidden by your filters: {0}", hidden), Modifier.padding(top = 4.dp), maxLines = 2)
        TextButton(onClick = onRemove) { Text(tr("Remove filters")) }
    }
}
