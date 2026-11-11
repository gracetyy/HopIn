package hk.hku.hopin.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

internal fun parseSocialTime(value: String): Instant? {
    if (value.isBlank()) return null
    runCatching { return Instant.parse(value) }
    runCatching { return OffsetDateTime.parse(value).toInstant() }
    runCatching { return LocalDateTime.parse(value.replace(' ', 'T')).atZone(ZoneOffset.UTC).toInstant() }
    return null
}

internal fun socialLocalDate(value: String, zone: ZoneId): LocalDate? =
    parseSocialTime(value)?.atZone(zone)?.toLocalDate()
