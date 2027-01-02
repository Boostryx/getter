package com.getter.search

import com.getter.search.SearchSourceId.ARCHIVE_TORRENTS
import com.getter.search.SearchSourceId.ARCHIVE_VIDEOS
import com.getter.search.SearchSourceId.FOSS_TORRENTS
import com.getter.search.SearchSourceId.YOUTUBE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFiltersTest {
    private val gb = 1024L * 1024 * 1024
    private val torrents = listOf(
        result(ARCHIVE_TORRENTS, "small", "b").copy(sizeBytes = gb / 2, seeders = 3, contents = SearchCategory.BOOKS, site = "Site A"),
        result(ARCHIVE_TORRENTS, "silent", "C"),
        result(FOSS_TORRENTS, "big", "a").copy(sizeBytes = 8 * gb, seeders = 250, year = 2026, site = "Site B"),
        result(FOSS_TORRENTS, "dead", "d").copy(sizeBytes = 2 * gb, seeders = 0, year = 1999, site = "Site B")
    )

    private fun SearchFilter.keys(results: List<SearchResult> = torrents) = apply(results, 2027).map { it.sourceKey }
    private fun SearchFilter.counts(kind: FilterKind, results: List<SearchResult> = torrents) = optionsOf(kind, results, 2027).toMap()

    @Test
    fun withoutAChoiceNothingChanges() {
        assertEquals(torrents, SearchFilter().apply(torrents, 2027))
    }

    @Test
    fun whatASourceDoesNotSayGoesToTheEnd() {
        assertEquals(listOf("big", "small", "dead", "silent"), SearchFilter(SearchOrder.MOST_SEEDERS).keys())
        assertEquals(listOf("small", "dead", "big", "silent"), SearchFilter(SearchOrder.SMALLEST).keys())
        assertEquals(listOf("dead", "big", "small", "silent"), SearchFilter(SearchOrder.OLDEST).keys())
        assertEquals(listOf("big", "small", "silent", "dead"), SearchFilter(SearchOrder.NAME).keys())
    }

    @Test
    fun filtersWorkTogetherAndCanBeTakenBack() {
        val seeded = SearchFilter().toggled(SeederRange.ANY)
        assertEquals(listOf("small", "big"), seeded.keys())
        assertEquals(listOf("big"), seeded.toggled(SizeRange.OVER_5_GB).keys())
        assertEquals(listOf("big"), seeded.toggled(SeederRange.HUNDRED).keys())
        assertEquals(SearchFilter(), seeded.toggled(SeederRange.ANY))
        assertEquals(listOf("big", "dead"), SearchFilter().toggled(SourceOption("Site B")).keys())
        assertEquals(listOf("small"), SearchFilter().toggled(ContentsOption(SearchCategory.BOOKS)).keys())
        assertEquals(listOf("dead"), SearchFilter().toggled(YearRange.BEFORE_2000).keys())
        assertEquals(listOf("big"), SearchFilter().toggled(YearRange.LAST_3_YEARS).keys())
    }

    @Test
    fun optionsSayHowManyAreLeft() {
        assertEquals(mapOf(SizeRange.UNDER_1_GB to 1, SizeRange.UNDER_5_GB to 1, SizeRange.OVER_5_GB to 1), SearchFilter().counts(FilterKind.SIZE))
        assertEquals(mapOf(SizeRange.OVER_5_GB to 1), SearchFilter().toggled(YearRange.LAST_3_YEARS).toggled(SeederRange.ANY).toggled(SizeRange.OVER_5_GB).counts(FilterKind.SIZE))
        assertEquals(setOf("Internet Archive", "Site A", "Site B"), SearchFilter().counts(FilterKind.SOURCE).keys.map { (it as SourceOption).name }.toSet())
    }

    @Test
    fun aChosenOptionStaysEvenWithNoResultLeft() {
        val filter = SearchFilter().toggled(SizeRange.UNDER_100_MB)
        assertEquals(emptyList<String>(), filter.keys())
        assertEquals(0, filter.counts(FilterKind.SIZE)[SizeRange.UNDER_100_MB])
    }

    @Test
    fun onlyWhatTellsResultsApartIsOffered() {
        val videos = listOf(
            result(YOUTUBE, "short", "a").copy(durationSeconds = 239),
            result(YOUTUBE, "middle", "b").copy(durationSeconds = 1_200),
            result(YOUTUBE, "long", "c").copy(durationSeconds = 1_201)
        )
        val offered = FilterKind.entries.filter { SearchFilter().counts(it, videos).isNotEmpty() }
        assertEquals(listOf(FilterKind.LENGTH), offered)
        assertEquals(mapOf(LengthRange.SHORT to 1, LengthRange.MEDIUM to 1, LengthRange.LONG to 1), SearchFilter().counts(FilterKind.LENGTH, videos))
        assertEquals(listOf(SearchOrder.BEST, SearchOrder.LONGEST, SearchOrder.SHORTEST, SearchOrder.NAME), SearchFilter().ordersFor(videos))
    }

    @Test
    fun theSizeOfAWholeArchiveItemIsNoSizeOfAFilm() {
        val films = listOf(result(ARCHIVE_VIDEOS, "a", "a").copy(sizeBytes = gb), result(ARCHIVE_VIDEOS, "b", "b").copy(sizeBytes = 9 * gb))
        assertTrue(SearchFilter().counts(FilterKind.SIZE, films).isEmpty())
        assertTrue(SearchOrder.LARGEST !in SearchFilter().ordersFor(films))
    }
}
