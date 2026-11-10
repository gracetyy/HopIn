package hk.hku.hopin.data

import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.domain.*
import java.io.File
import java.time.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class JsonSnapshotStoreTest {
    @Test fun versionOneDataLoadsCatalogDefaults() = runBlocking {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "catalog-legacy-test.json")
        try {
            file.writeText("""{"version":1,"goals":[],"occurrences":[],"completions":[],"through":{}}""")
            val snapshot = JsonSnapshotStore(file).read()!!
            assertEquals(GoalCategory.entries, snapshot.categories)
            assertTrue(snapshot.savedPlaces.isEmpty())
            assertEquals("HopBunny", snapshot.displayName)
        } finally { file.delete() }
    }

    @Test fun customCategoriesPlacesAndHistoryRoundTrip() = runBlocking {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "catalog-roundtrip-test.json")
        try {
            val category = GoalCategory("custom", "Music", "heart")
            val place = Place("Studio", 22.3, 114.1, 100)
            val goal = Goal("goal", "Practice", category, place, LocalDate.parse("2026-01-01"), LocalTime.of(9, 0), ZoneOffset.UTC,
                pledge = "Show up", shareCheckInPhoto = true)
            val occurrence = goal.occurrence(goal.startDate)
            val expected = GoalSnapshot(goals = listOf(goal), categories = listOf(category),
                savedPlaces = listOf(SavedPlace("studio", place)), displayName = "Grace",
                occurrences = listOf(occurrence), materializedThrough = mapOf(goal.id to goal.startDate))
            JsonSnapshotStore(file).write(expected)
            assertEquals(expected, JsonSnapshotStore(file).read())
        } finally { file.delete() }
    }
}
