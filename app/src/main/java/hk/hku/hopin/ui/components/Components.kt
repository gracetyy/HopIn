package hk.hku.hopin.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.AppError
import hk.hku.hopin.ui.theme.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import androidx.compose.ui.platform.LocalConfiguration

@Composable fun currentLocale(): Locale = LocalConfiguration.current.locales[0]
@Composable fun timeLabel(time: LocalTime): String = time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(currentLocale()))
@Composable fun timeLabel(instant: Instant, zone: ZoneId): String = timeLabel(instant.atZone(zone).toLocalTime())
@Composable fun dateLabel(date: LocalDate): String {
    val locale = currentLocale()
    return date.format(DateTimeFormatter.ofPattern(if (locale.language == "zh") "M月d日 EEE" else "EEE, MMM d", locale))
}

@Composable
fun HopCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(22.dp), color = Color.White,
        shadowElevation = 0.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun PrimaryAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    icon: ImageVector? = null) {
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = enabled,
        shape = RoundedCornerShape(17.dp), colors = ButtonDefaults.buttonColors(
            containerColor = Golden, contentColor = Plum)) {
        if (icon != null) { Icon(icon, null); Spacer(Modifier.width(10.dp)) }
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun Bunny(modifier: Modifier = Modifier) {
    PeekingBunny(modifier.size(88.dp))
}

@Composable
fun PageHeading(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) Text(subtitle, color = MutedPurple, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

fun GoalCategory.icon(): ImageVector = categoryIcon(iconKey)

fun GoalCategory.tint(): Color = Color(colorHex)

fun GoalCategory.label(): Int = when (id) {
    "STUDY" -> R.string.study
    "FITNESS" -> R.string.fitness
    "WORK" -> R.string.work
    else -> R.string.personal
}

@Composable
fun GoalCategory.displayName(): String = if (GoalCategory.entries.any { it.id == id && it.name == name }) stringResource(label()) else name

fun OccurrenceStatus.label(): Int = when (this) {
    OccurrenceStatus.UPCOMING -> R.string.upcoming
    OccurrenceStatus.AVAILABLE -> R.string.available
    OccurrenceStatus.COMPLETED -> R.string.completed
    OccurrenceStatus.MISSED -> R.string.missed
}

@Composable
fun StatusPill(status: OccurrenceStatus) {
    val background = when (status) {
        OccurrenceStatus.COMPLETED, OccurrenceStatus.AVAILABLE -> SoftGreen
        OccurrenceStatus.MISSED -> SoftRose
        else -> SoftPurple
    }
    val foreground = when (status) {
        OccurrenceStatus.COMPLETED, OccurrenceStatus.AVAILABLE -> GoodGreen
        OccurrenceStatus.MISSED -> MaterialTheme.colorScheme.error
        else -> MutedPurple
    }
    Surface(color = background, shape = CircleShape) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(when(status) { OccurrenceStatus.COMPLETED -> Icons.Rounded.Check; OccurrenceStatus.MISSED -> Icons.Rounded.Close;
                OccurrenceStatus.AVAILABLE -> Icons.Rounded.FitnessCenter; else -> Icons.Rounded.Schedule }, null, Modifier.size(16.dp), tint = foreground)
            Text(stringResource(status.label()), style = MaterialTheme.typography.labelLarge, color = foreground, maxLines = 1)
        }
    }
}

@Composable
fun GoalRow(occurrence: Occurrence, status: OccurrenceStatus, photoPath: String? = null, onClick: (() -> Unit)? = null,
    showLocation: Boolean = true) {
    val row: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().heightIn(min = 94.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (photoPath != null) PhotoImage(photoPath, Modifier.width(94.dp).height(70.dp), occurrence.goal.category.icon())
            else Box(Modifier.width(94.dp).height(70.dp).clip(RoundedCornerShape(12.dp))
                .background(occurrence.goal.category.tint().copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                Icon(occurrence.goal.category.icon(), null, Modifier.size(34.dp), tint = occurrence.goal.category.tint())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(occurrence.goal.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(timeLabel(occurrence.scheduledAt, occurrence.goal.zoneId), color = MutedPurple, fontSize = 12.sp)
                if (showLocation) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.Place, null, Modifier.size(14.dp), tint = Plum)
                    Text(occurrence.goal.place.name, color = MutedPurple, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                StatusPill(status)
            }
            if (onClick != null) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(19.dp), tint = Plum)
        }
    }
    if (onClick == null) Surface(shape = RoundedCornerShape(17.dp), color = Color.White, content = row)
    else Surface(onClick = onClick, shape = RoundedCornerShape(17.dp), color = Color.White, content = row)
}

@Composable
fun EmptyState(title: String, description: String, icon: ImageVector = Icons.Rounded.AutoAwesome) {
    HopCard(Modifier.fillMaxWidth()) {
        Icon(icon, null, Modifier.size(36.dp), tint = MutedPurple)
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(description, color = MutedPurple)
    }
}

fun AppError.label(): Int = when (this) {
    AppError.LOAD -> R.string.error_loading
    AppError.PET_LOAD -> R.string.error_loading
    AppError.SAVE -> R.string.error_storage
    AppError.LOCATION -> R.string.error_location
    AppError.PERMISSION -> R.string.error_permission
    AppError.CAMERA -> R.string.error_camera
    AppError.MISSING -> R.string.error_missing
}

fun CheckInIssue.label(): Int = when (this) {
    CheckInIssue.TOO_EARLY -> R.string.issue_too_early
    CheckInIssue.WINDOW_CLOSED -> R.string.issue_closed
    CheckInIssue.LOCATION_REQUIRED -> R.string.issue_location
    CheckInIssue.LOCATION_STALE -> R.string.issue_location_stale
    CheckInIssue.LOCATION_INACCURATE -> R.string.issue_accuracy
    CheckInIssue.OUTSIDE_RADIUS -> R.string.issue_distance
    CheckInIssue.PHOTO_REQUIRED -> R.string.issue_photo
    CheckInIssue.AI_PENDING -> R.string.issue_ai_pending
    CheckInIssue.AI_REJECTED -> R.string.issue_ai_rejected
    CheckInIssue.AI_UNAVAILABLE -> R.string.issue_ai_unavailable
}

@Composable
fun Notice(text: String, error: Boolean = false) {
    Surface(shape = RoundedCornerShape(18.dp), color = if (error) SoftRose else SoftPurple) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(if (error) Icons.Rounded.Info else Icons.Rounded.AutoAwesome, null, tint = MutedPurple)
            Text(text, color = Plum, modifier = Modifier.weight(1f))
        }
    }
}
