package hk.hku.hopin.domain

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalPolicyTest {

    @Test
    fun occurrenceWindowAcceptsOpeningAndClosesAtClosingBoundary() {
        val goal = testGoal(
            startDate = LocalDate.of(2026, 1, 5),
            time = LocalTime.NOON,
            minutesBefore = 10,
            minutesAfter = 20,
        )
        val occurrence = goal.occurrence(goal.startDate)

        assertEquals(OccurrenceStatus.AVAILABLE, occurrence.status(occurrence.opensAt, completed = false))
        assertEquals(OccurrenceStatus.MISSED, occurrence.status(occurrence.closesAt, completed = false))

        val opening = CheckInPolicy.evaluate(occurrence, validEvidence(occurrence, occurrence.opensAt))
        assertTrue(opening.accepted)

        val closing = CheckInPolicy.evaluate(occurrence, validEvidence(occurrence, occurrence.closesAt))
        assertTrue(closing.issues.contains(CheckInIssue.WINDOW_CLOSED))
    }

    @Test
    fun eligibilityUsesCapturedAtAsTheCheckInTime() {
        val goal = testGoal(
            startDate = LocalDate.of(2000, 1, 3),
            time = LocalTime.NOON,
            minutesBefore = 0,
            minutesAfter = 60,
        )
        val occurrence = goal.occurrence(goal.startDate)

        val eligibility = CheckInPolicy.evaluate(
            occurrence,
            validEvidence(occurrence, capturedAt = occurrence.scheduledAt),
        )

        assertTrue(eligibility.accepted)
    }

    @Test
    fun oneTimeGoalOccursOnItsStartDateOnly() {
        val goal = testGoal(startDate = LocalDate.of(2026, 1, 5), weekdays = emptySet())

        assertFalse(goal.occursOn(goal.startDate.minusDays(1)))
        assertTrue(goal.occursOn(goal.startDate))
        assertFalse(goal.occursOn(goal.startDate.plusDays(1)))
    }

    @Test
    fun recurringGoalStartsOnStartDateAndFiltersByWeekday() {
        val startDate = LocalDate.of(2026, 1, 5) // Monday
        val goal = testGoal(
            startDate = startDate,
            weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY),
        )

        assertFalse(goal.occursOn(startDate.minusDays(7)))
        assertTrue(goal.occursOn(startDate))
        assertFalse(goal.occursOn(startDate.plusDays(1)))
        assertTrue(goal.occursOn(startDate.plusDays(2)))
    }

    @Test
    fun occurrenceUsesZoneRulesAcrossDaylightSavingTransition() {
        val zone = ZoneId.of("America/New_York")
        val goal = testGoal(
            startDate = LocalDate.of(2024, 3, 9),
            time = LocalTime.of(10, 0),
            zoneId = zone,
            weekdays = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
        )

        val beforeTransition = goal.occurrence(LocalDate.of(2024, 3, 9))
        val afterTransition = goal.occurrence(LocalDate.of(2024, 3, 10))

        assertEquals(Instant.parse("2024-03-09T15:00:00Z"), beforeTransition.scheduledAt)
        assertEquals(Instant.parse("2024-03-10T14:00:00Z"), afterTransition.scheduledAt)
        assertEquals(Duration.ofHours(23), Duration.between(beforeTransition.scheduledAt, afterTransition.scheduledAt))
    }

    @Test
    fun locationsInsideRadiusAreAcceptedAndOutsideRadiusIsReported() {
        val place = Place(
            "Library",
            latitude = 0.0,
            longitude = 0.0,
            radiusMeters = GoalDefaults.RADIUS_METERS,
        )
        val goal = testGoal(place = place)
        val occurrence = goal.occurrence(goal.startDate)

        val inside = CheckInPolicy.evaluate(
            occurrence,
            validEvidence(
                occurrence,
                location = LocationEvidence(
                    latitude = 0.0,
                    longitude = longitudeOffsetForMeters(place.radiusMeters - 1.0),
                    accuracyMeters = 1.0f,
                    measuredAt = occurrence.scheduledAt,
                ),
            ),
        )
        assertTrue(inside.accepted)
        assertNotNull(inside.distanceMeters)
        assertTrue(inside.distanceMeters!! < place.radiusMeters.toDouble())

        val outside = CheckInPolicy.evaluate(
            occurrence,
            validEvidence(
                occurrence,
                location = LocationEvidence(
                    latitude = 0.0,
                    longitude = longitudeOffsetForMeters(place.radiusMeters + 3.0),
                    accuracyMeters = 1.0f,
                    measuredAt = occurrence.scheduledAt,
                ),
            ),
        )
        assertFalse(outside.accepted)
        assertTrue(outside.issues.contains(CheckInIssue.OUTSIDE_RADIUS))
        assertTrue(outside.distanceMeters!! > place.radiusMeters.toDouble())
    }

    @Test
    fun nanLatitudeReportsInaccurateLocation() {
        val goal = testGoal()
        val occurrence = goal.occurrence(goal.startDate)
        val evidence = validEvidence(occurrence).copy(
            location = LocationEvidence(Double.NaN, 0.0, 1.0f, occurrence.scheduledAt),
        )

        val eligibility = CheckInPolicy.evaluate(occurrence, evidence)

        assertFalse(eligibility.accepted)
        assertTrue(eligibility.issues.contains(CheckInIssue.LOCATION_INACCURATE))
    }

    @Test
    fun infiniteLongitudeReportsInaccurateLocation() {
        val goal = testGoal()
        val occurrence = goal.occurrence(goal.startDate)
        val evidence = validEvidence(occurrence).copy(
            location = LocationEvidence(0.0, Double.POSITIVE_INFINITY, 1.0f, occurrence.scheduledAt),
        )

        val eligibility = CheckInPolicy.evaluate(occurrence, evidence)

        assertFalse(eligibility.accepted)
        assertTrue(eligibility.issues.contains(CheckInIssue.LOCATION_INACCURATE))
    }

    @Test
    fun nonFiniteAccuracyReportsInaccurateLocation() {
        val goal = testGoal()
        val occurrence = goal.occurrence(goal.startDate)
        val evidence = validEvidence(occurrence).copy(
            location = LocationEvidence(0.0, 0.0, Float.POSITIVE_INFINITY, occurrence.scheduledAt),
        )

        val eligibility = CheckInPolicy.evaluate(occurrence, evidence)

        assertFalse(eligibility.accepted)
        assertTrue(eligibility.issues.contains(CheckInIssue.LOCATION_INACCURATE))
    }

    @Test
    fun accuracyLimitAcceptsPinAndRadiusPlusAccuracy() {
        val place = Place("Library", latitude = 0.0, longitude = 0.0, radiusMeters = 100)
        val goal = testGoal(place = place)
        val occurrence = goal.occurrence(goal.startDate)
        fun at(meters: Double, accuracy: Float) = CheckInPolicy.evaluate(
            occurrence,
            validEvidence(
                occurrence,
                location = LocationEvidence(0.0, longitudeOffsetForMeters(meters), accuracy, occurrence.scheduledAt),
            ),
        )

        assertTrue(at(0.0, 0f).accepted)
        assertTrue(at(100.0, 0f).accepted)
        assertTrue(at(0.0, 120f).accepted)
        assertTrue(at(0.0, 200f).accepted)
        assertTrue(at(130.0, 40f).accepted)
        assertTrue(at(300.0, 200f).accepted)

        val negative = at(0.0, -1f)
        assertFalse(negative.accepted)
        assertTrue(negative.issues.contains(CheckInIssue.LOCATION_INACCURATE))
        assertFalse(negative.issues.contains(CheckInIssue.OUTSIDE_RADIUS))

        val outside = at(150.0, 40f)
        assertFalse(outside.accepted)
        assertTrue(outside.issues.contains(CheckInIssue.OUTSIDE_RADIUS))
        assertFalse(outside.issues.contains(CheckInIssue.LOCATION_INACCURATE))

        val coarse = at(0.0, 201f)
        assertFalse(coarse.accepted)
        assertTrue(coarse.issues.contains(CheckInIssue.LOCATION_INACCURATE))
        assertFalse(coarse.issues.contains(CheckInIssue.OUTSIDE_RADIUS))
    }

    @Test
    fun futureLocationMeasurementReportsStaleLocation() {
        val goal = testGoal()
        val occurrence = goal.occurrence(goal.startDate)
        val evidence = validEvidence(occurrence).copy(
            location = LocationEvidence(0.0, 0.0, 1.0f, occurrence.scheduledAt.plusSeconds(1)),
        )

        val eligibility = CheckInPolicy.evaluate(occurrence, evidence)

        assertFalse(eligibility.accepted)
        assertTrue(eligibility.issues.contains(CheckInIssue.LOCATION_STALE))
    }

    @Test
    fun optionalPhotoAllowsEvidenceWithoutPhotoPath() {
        val goal = testGoal(requirePhoto = false)
        val occurrence = goal.occurrence(goal.startDate)

        val eligibility = CheckInPolicy.evaluate(occurrence, validEvidence(occurrence))

        assertTrue(eligibility.accepted)
    }

    @Test
    fun requiredPhotoReportsMissingPhotoPath() {
        val goal = testGoal(requirePhoto = true)
        val occurrence = goal.occurrence(goal.startDate)

        val eligibility = CheckInPolicy.evaluate(occurrence, validEvidence(occurrence))

        assertFalse(eligibility.accepted)
        assertTrue(eligibility.issues.contains(CheckInIssue.PHOTO_REQUIRED))
    }

    @Test
    fun requiredPhotoAllowsEvidenceWithPhotoPath() {
        val goal = testGoal(requirePhoto = true)
        val occurrence = goal.occurrence(goal.startDate)

        val eligibility = CheckInPolicy.evaluate(
            occurrence,
            validEvidence(occurrence, photoPath = "check-in.jpg"),
        )

        assertTrue(eligibility.accepted)
    }

    @Test
    fun pendingAiAssessmentReportsPendingIssue() {
        assertAiAssessmentIssue(PhotoVerdict.PENDING, CheckInIssue.AI_PENDING)
    }

    @Test
    fun rejectedAiAssessmentReportsRejectedIssue() {
        assertAiAssessmentIssue(PhotoVerdict.REJECTED, CheckInIssue.AI_REJECTED)
    }

    @Test
    fun unavailableAiAssessmentReportsUnavailableIssue() {
        assertAiAssessmentIssue(PhotoVerdict.UNAVAILABLE, CheckInIssue.AI_UNAVAILABLE)
    }

    @Test
    fun acceptedAiAssessmentMakesEvidenceEligible() {
        val occurrence = aiOccurrence()
        val eligibility = CheckInPolicy.evaluate(
            occurrence,
            validEvidence(
                occurrence,
                photoPath = "check-in.jpg",
                photoVerdict = PhotoVerdict.ACCEPTED,
            ),
        )

        assertTrue(eligibility.accepted)
    }

    private fun assertAiAssessmentIssue(verdict: PhotoVerdict, issue: CheckInIssue) {
        val occurrence = aiOccurrence()
        val eligibility = CheckInPolicy.evaluate(
            occurrence,
            validEvidence(
                occurrence,
                photoPath = "check-in.jpg",
                photoVerdict = verdict,
            ),
        )

        assertFalse(eligibility.accepted)
        assertTrue(eligibility.issues.contains(issue))
    }

    private fun aiOccurrence(): Occurrence {
        val goal = testGoal(requirePhoto = true, requireAi = true)
        return goal.occurrence(goal.startDate)
    }

    private fun validEvidence(
        occurrence: Occurrence,
        capturedAt: Instant = occurrence.scheduledAt,
        location: LocationEvidence? = LocationEvidence(
            latitude = occurrence.goal.place.latitude,
            longitude = occurrence.goal.place.longitude,
            accuracyMeters = 1.0f,
            measuredAt = capturedAt,
        ),
        photoPath: String? = null,
        photoVerdict: PhotoVerdict = PhotoVerdict.NOT_REQUIRED,
    ): CheckInEvidence = CheckInEvidence(capturedAt, location, photoPath, photoVerdict)

    private fun testGoal(
        startDate: LocalDate = LocalDate.of(2026, 1, 5),
        time: LocalTime = LocalTime.NOON,
        zoneId: ZoneId = ZoneOffset.UTC,
        weekdays: Set<DayOfWeek> = emptySet(),
        minutesBefore: Int = 15,
        minutesAfter: Int = 30,
        place: Place = Place("Library", 0.0, 0.0, radiusMeters = GoalDefaults.RADIUS_METERS),
        requirePhoto: Boolean = false,
        requireAi: Boolean = false,
    ): Goal = Goal(
        title = "Read chapter",
        category = GoalCategory.STUDY,
        place = place,
        startDate = startDate,
        time = time,
        zoneId = zoneId,
        weekdays = weekdays,
        minutesBefore = minutesBefore,
        minutesAfter = minutesAfter,
        requirePhoto = requirePhoto,
        requireAi = requireAi,
    )

    private fun longitudeOffsetForMeters(meters: Double): Double =
        Math.toDegrees(meters / 6_371_000.0)
}
