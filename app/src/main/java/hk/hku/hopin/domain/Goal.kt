package hk.hku.hopin.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlin.math.*

data class Place(val name: String, val latitude: Double, val longitude: Double, val radiusMeters: Int = GoalDefaults.RADIUS_METERS) {
    init {
        require(name.isNotBlank())
        require(latitude.isFinite() && latitude in -90.0..90.0)
        require(longitude.isFinite() && longitude in -180.0..180.0)
        require(radiusMeters > 0)
    }

    fun distanceMeters(latitude: Double, longitude: Double): Double {
        val lat = Math.toRadians(latitude - this.latitude)
        val lon = Math.toRadians(longitude - this.longitude)
        val a = sin(lat / 2).pow(2) + cos(Math.toRadians(this.latitude)) *
            cos(Math.toRadians(latitude)) * sin(lon / 2).pow(2)
        return 6_371_000 * 2 * atan2(sqrt(a.coerceIn(0.0, 1.0)), sqrt((1 - a).coerceIn(0.0, 1.0)))
    }
}

data class GoalCategory(val id: String, val name: String, val iconKey: String = "star") {
    init { require(id.isNotBlank()); require(name.isNotBlank()) }
    companion object {
        val STUDY = GoalCategory("STUDY", "Study", "study")
        val FITNESS = GoalCategory("FITNESS", "Fitness", "fitness")
        val WORK = GoalCategory("WORK", "Work", "work")
        val PERSONAL = GoalCategory("PERSONAL", "Personal", "star")
        val entries = listOf(STUDY, FITNESS, WORK, PERSONAL)
        fun valueOf(id: String): GoalCategory = entries.first { it.id == id }
    }
}

data class SavedPlace(val id: String = UUID.randomUUID().toString(), val place: Place)

data class Goal(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val category: GoalCategory,
    val place: Place,
    val startDate: LocalDate,
    val time: LocalTime,
    val zoneId: ZoneId = ZoneId.systemDefault(),
    val weekdays: Set<DayOfWeek> = emptySet(),
    val minutesBefore: Int = GoalDefaults.MINUTES_BEFORE,
    val minutesAfter: Int = GoalDefaults.MINUTES_AFTER,
    val requirePhoto: Boolean = false,
    val requireAi: Boolean = false,
    val paused: Boolean = false,
) {
    init {
        require(title.isNotBlank())
        require(minutesBefore >= 0 && minutesAfter >= 0 && minutesBefore.toLong() + minutesAfter > 0)
        require(!requireAi || requirePhoto)
    }

    fun occursOn(date: LocalDate): Boolean = !paused && !date.isBefore(startDate) &&
        if (weekdays.isEmpty()) date == startDate else date.dayOfWeek in weekdays

    fun occurrence(date: LocalDate): Occurrence {
        require(occursOn(date))
        val scheduled = date.atTime(time).atZone(zoneId).toInstant()
        return Occurrence("$id:$date", this, date, scheduled,
            scheduled.minusSeconds(minutesBefore.toLong() * 60),
            scheduled.plusSeconds(minutesAfter.toLong() * 60))
    }
}

data class Occurrence(
    val id: String,
    val goal: Goal,
    val date: LocalDate,
    val scheduledAt: Instant,
    val opensAt: Instant,
    val closesAt: Instant,
) {
    fun status(now: Instant, completed: Boolean): OccurrenceStatus = when {
        completed -> OccurrenceStatus.COMPLETED
        now.isBefore(opensAt) -> OccurrenceStatus.UPCOMING
        !now.isBefore(closesAt) -> OccurrenceStatus.MISSED
        else -> OccurrenceStatus.AVAILABLE
    }
}

enum class OccurrenceStatus { UPCOMING, AVAILABLE, COMPLETED, MISSED }

data class LocationEvidence(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val measuredAt: Instant,
)

enum class PhotoVerdict { NOT_REQUIRED, PENDING, ACCEPTED, REJECTED, UNAVAILABLE }

data class CheckInEvidence(
    val capturedAt: Instant,
    val location: LocationEvidence?,
    val photoPath: String? = null,
    val photoVerdict: PhotoVerdict = PhotoVerdict.NOT_REQUIRED,
)

enum class CheckInIssue {
    TOO_EARLY, WINDOW_CLOSED, LOCATION_REQUIRED, LOCATION_STALE, LOCATION_INACCURATE,
    OUTSIDE_RADIUS, PHOTO_REQUIRED, AI_PENDING, AI_REJECTED, AI_UNAVAILABLE,
}

data class Eligibility(val issues: List<CheckInIssue>, val distanceMeters: Double? = null) {
    val accepted: Boolean get() = issues.isEmpty()
}

object CheckInPolicy {
    fun evaluate(occurrence: Occurrence, evidence: CheckInEvidence): Eligibility {
        val issues = mutableListOf<CheckInIssue>()
        if (evidence.capturedAt.isBefore(occurrence.opensAt)) issues += CheckInIssue.TOO_EARLY
        if (!evidence.capturedAt.isBefore(occurrence.closesAt)) issues += CheckInIssue.WINDOW_CLOSED
        val location = evidence.location
        var distance: Double? = null
        if (location == null) {
            issues += CheckInIssue.LOCATION_REQUIRED
        } else if (!location.latitude.isFinite() || !location.longitude.isFinite() ||
            location.latitude !in -90.0..90.0 || location.longitude !in -180.0..180.0 ||
            !location.accuracyMeters.isFinite() || location.accuracyMeters < 0) {
            issues += CheckInIssue.LOCATION_INACCURATE
        } else {
            if (location.measuredAt.isAfter(evidence.capturedAt)) issues += CheckInIssue.LOCATION_STALE
            if (location.accuracyMeters > occurrence.goal.place.radiusMeters) issues += CheckInIssue.LOCATION_INACCURATE
            distance = occurrence.goal.place.distanceMeters(location.latitude, location.longitude)
            if (distance > occurrence.goal.place.radiusMeters) issues += CheckInIssue.OUTSIDE_RADIUS
        }
        if (occurrence.goal.requirePhoto && evidence.photoPath.isNullOrBlank()) issues += CheckInIssue.PHOTO_REQUIRED
        if (occurrence.goal.requireAi) when (evidence.photoVerdict) {
            PhotoVerdict.ACCEPTED -> Unit
            PhotoVerdict.REJECTED -> issues += CheckInIssue.AI_REJECTED
            PhotoVerdict.UNAVAILABLE -> issues += CheckInIssue.AI_UNAVAILABLE
            else -> issues += CheckInIssue.AI_PENDING
        }
        return Eligibility(issues, distance)
    }
}
