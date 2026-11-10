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

data class GoalCategory(val id: String, val name: String, val iconKey: String = "star", val colorHex: Long = 0xFF806091) {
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

enum class Recurrence { ONCE, DAILY, WEEKLY, MONTHLY, YEARLY }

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
    val recurrence: Recurrence = if (weekdays.isEmpty()) Recurrence.ONCE else Recurrence.WEEKLY,
    val repeatInterval: Int = 1,
    val endDate: LocalDate? = null,
    val reminderEnabled: Boolean = true,
    val reminderMinutesBefore: Int = minutesBefore,
    val pledge: String = "",
    val shareCheckInPhoto: Boolean = false,
) {
    init {
        require(title.isNotBlank())
        require(minutesBefore >= 0 && minutesAfter >= 0 && minutesBefore.toLong() + minutesAfter > 0)
        require(repeatInterval > 0)
        require(endDate == null || !endDate.isBefore(startDate))
        require(reminderMinutesBefore >= 0)
        require(recurrence != Recurrence.WEEKLY || weekdays.isNotEmpty())
        require(!requireAi || requirePhoto)
    }

    fun occursOn(date: LocalDate): Boolean {
        if (paused || date.isBefore(startDate) || endDate?.let { date.isAfter(it) } == true) return false
        return when (recurrence) {
            Recurrence.ONCE -> date == startDate
            Recurrence.DAILY -> java.time.temporal.ChronoUnit.DAYS.between(startDate, date) % repeatInterval == 0L
            Recurrence.WEEKLY -> date.dayOfWeek in weekdays && java.time.temporal.ChronoUnit.WEEKS.between(
                startDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
                date.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))) % repeatInterval == 0L
            Recurrence.MONTHLY -> date.dayOfMonth == startDate.dayOfMonth && java.time.temporal.ChronoUnit.MONTHS.between(
                startDate.withDayOfMonth(1), date.withDayOfMonth(1)) % repeatInterval == 0L
            Recurrence.YEARLY -> date.month == startDate.month && date.dayOfMonth == startDate.dayOfMonth &&
                (date.year - startDate.year) % repeatInterval == 0
        }
    }

    fun nextDate(onOrAfter: LocalDate): LocalDate? {
        if (paused) return null
        val first = maxOf(startDate, onOrAfter)
        if (endDate?.let { first.isAfter(it) } == true) return null
        val next = when (recurrence) {
            Recurrence.ONCE -> startDate.takeIf { !it.isBefore(first) }
            Recurrence.DAILY -> {
                val elapsed = java.time.temporal.ChronoUnit.DAYS.between(startDate, first)
                startDate.plusDays(((elapsed + repeatInterval - 1) / repeatInterval) * repeatInterval)
            }
            Recurrence.WEEKLY -> {
                val week = startDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val elapsed = java.time.temporal.ChronoUnit.WEEKS.between(week, first.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
                val cycle = elapsed / repeatInterval
                sequenceOf(cycle, cycle + 1).flatMap { value ->
                    weekdays.sortedBy { it.value }.asSequence().map { week.plusWeeks(value * repeatInterval).plusDays((it.value - 1).toLong()) }
                }.firstOrNull { !it.isBefore(first) }
            }
            Recurrence.MONTHLY -> {
                val elapsed = java.time.temporal.ChronoUnit.MONTHS.between(startDate.withDayOfMonth(1), first.withDayOfMonth(1))
                generateSequence(elapsed / repeatInterval) { it + 1 }.map { startDate.withDayOfMonth(1).plusMonths(it * repeatInterval) }
                    .mapNotNull { month -> startDate.dayOfMonth.takeIf { it <= month.lengthOfMonth() }?.let(month::withDayOfMonth) }
                    .first { !it.isBefore(first) }
            }
            Recurrence.YEARLY -> {
                val elapsed = (first.year - startDate.year).toLong()
                generateSequence(elapsed / repeatInterval) { it + 1 }.map { startDate.year + it * repeatInterval }
                    .mapNotNull { year -> runCatching { LocalDate.of(year.toInt(), startDate.month, startDate.dayOfMonth) }.getOrNull() }
                    .first { !it.isBefore(first) }
            }
        }
        return next?.takeIf { endDate == null || !it.isAfter(endDate) }
    }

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
    const val ACCURACY_LIMIT_METERS = 200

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
            distance = occurrence.goal.place.distanceMeters(location.latitude, location.longitude)
            if (location.accuracyMeters > ACCURACY_LIMIT_METERS) issues += CheckInIssue.LOCATION_INACCURATE
            else if (distance > occurrence.goal.place.radiusMeters + location.accuracyMeters) issues += CheckInIssue.OUTSIDE_RADIUS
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
