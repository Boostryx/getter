package com.getter.search

/** What results can be narrowed down by, in the order it is offered. */
enum class FilterKind { SIZE, SEEDERS, LENGTH, YEAR, CONTENTS, SOURCE }

/** One thing to choose, such as "1 to 5 GB". A result whose source doesn't say never fits. */
sealed interface FilterOption {
    val kind: FilterKind
    fun fits(result: SearchResult, thisYear: Int): Boolean
}

private const val MB = 1024L * 1024
private const val GB = 1024 * MB

enum class SizeRange(private val from: Long, private val until: Long) : FilterOption {
    UNDER_100_MB(1, 100 * MB), UNDER_1_GB(100 * MB, GB), UNDER_5_GB(GB, 5 * GB), OVER_5_GB(5 * GB, Long.MAX_VALUE);

    override val kind: FilterKind get() = FilterKind.SIZE
    override fun fits(result: SearchResult, thisYear: Int): Boolean = result.sizeBytes in from until until
}

enum class SeederRange(val least: Int) : FilterOption {
    ANY(1), TEN(10), HUNDRED(100);

    override val kind: FilterKind get() = FilterKind.SEEDERS
    override fun fits(result: SearchResult, thisYear: Int): Boolean = (result.seeders ?: 0) >= least
}

enum class LengthRange(private val seconds: IntRange) : FilterOption {
    SHORT(1..239), MEDIUM(240..1_200), LONG(1_201..Int.MAX_VALUE);

    override val kind: FilterKind get() = FilterKind.LENGTH
    override fun fits(result: SearchResult, thisYear: Int): Boolean = result.durationSeconds?.let { it in seconds } == true
}

enum class YearRange : FilterOption {
    LAST_3_YEARS, LAST_10_YEARS, SINCE_2000, BEFORE_2000;

    override val kind: FilterKind get() = FilterKind.YEAR
    override fun fits(result: SearchResult, thisYear: Int): Boolean {
        val year = result.year ?: return false
        return when (this) {
            LAST_3_YEARS -> year > thisYear - 3
            LAST_10_YEARS -> year > thisYear - 10
            SINCE_2000 -> year >= 2000
            BEFORE_2000 -> year < 2000
        }
    }
}

data class ContentsOption(val contents: SearchCategory) : FilterOption {
    override val kind: FilterKind get() = FilterKind.CONTENTS
    override fun fits(result: SearchResult, thisYear: Int): Boolean = result.contents == contents
}

data class SourceOption(val name: String) : FilterOption {
    override val kind: FilterKind get() = FilterKind.SOURCE
    override fun fits(result: SearchResult, thisYear: Int): Boolean = result.siteName == name
}

/** [needs] tells whether a result has what it is put in order by. */
enum class SearchOrder(val needs: (SearchResult) -> Boolean, internal val compare: Comparator<SearchResult>?) {
    BEST({ true }, null),
    MOST_SEEDERS({ it.seeders != null }, compareByDescending { it.seeders }),
    NEWEST({ it.year != null }, compareByDescending { it.year }),
    OLDEST({ it.year != null }, compareBy { it.year }),
    LARGEST({ it.hasSize }, compareByDescending { it.sizeBytes }),
    SMALLEST({ it.hasSize }, compareBy { it.sizeBytes }),
    LONGEST({ it.durationSeconds != null }, compareByDescending { it.durationSeconds }),
    SHORTEST({ it.durationSeconds != null }, compareBy { it.durationSeconds }),
    NAME({ true }, compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
}

/** The site a result is from, as it is shown. */
val SearchResult.siteName: String get() = site.ifEmpty { source.displayName }

/** The Internet Archive tells how big everything around a book or a film is, which says little about the file. */
private val SearchResult.hasSize: Boolean get() = category == SearchCategory.TORRENTS && sizeBytes > 0

/** How the results of one category are shown: at most one option of each kind, and an order. */
data class SearchFilter(val order: SearchOrder = SearchOrder.BEST, val chosen: Map<FilterKind, FilterOption> = emptyMap()) {
    /** Choosing the same again takes it back. */
    fun toggled(option: FilterOption): SearchFilter =
        if (chosen[option.kind] == option) without(option.kind) else copy(chosen = chosen + (option.kind to option))

    fun without(kind: FilterKind): SearchFilter = copy(chosen = chosen - kind)

    fun apply(results: List<SearchResult>, thisYear: Int): List<SearchResult> {
        val fitting = if (chosen.isEmpty()) results else results.filter { result -> chosen.values.all { it.fits(result, thisYear) } }
        val compare = order.compare ?: return fitting
        // Sorting is stable, so equal ones stay in the order of the best match. What isn't known goes to the end.
        val (known, unknown) = fitting.partition(order.needs)
        return known.sortedWith(compare) + unknown
    }

    /**
     * The options of [kind] with how many results each would leave, as the other filters stand. Empty when there is
     * nothing to tell apart.
     */
    fun optionsOf(kind: FilterKind, results: List<SearchResult>, thisYear: Int): List<Pair<FilterOption, Int>> {
        val current = chosen[kind]
        val others = without(kind).copy(order = SearchOrder.BEST).apply(results, thisYear)
        val options = candidatesOf(kind, results)
            .map { option -> option to others.count { option.fits(it, thisYear) } }
            .filter { (option, count) -> count > 0 || option == current }
        val tellsApart = options.any { (_, count) -> count < others.size }
        return if (current != null || tellsApart) options else emptyList()
    }

    private fun candidatesOf(kind: FilterKind, results: List<SearchResult>): List<FilterOption> = when (kind) {
        FilterKind.SIZE -> if (results.any { it.hasSize }) SizeRange.entries else emptyList()
        FilterKind.SEEDERS -> SeederRange.entries
        FilterKind.LENGTH -> LengthRange.entries
        FilterKind.YEAR -> YearRange.entries
        FilterKind.CONTENTS -> SearchCategory.entries.filter { kindOf -> results.any { it.contents == kindOf } }.map(::ContentsOption)
            .takeIf { results.any { it.category == SearchCategory.TORRENTS } }.orEmpty()
        FilterKind.SOURCE -> results.map { it.siteName }.distinct().sortedBy { it.lowercase() }.map(::SourceOption)
    }

    /** The orders that the data of [results] allows. */
    fun ordersFor(results: List<SearchResult>): List<SearchOrder> =
        SearchOrder.entries.filter { it == order || it == SearchOrder.BEST || results.count(it.needs) > 1 }
}
