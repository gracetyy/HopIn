package hk.hku.hopin.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hk.hku.hopin.R
import hk.hku.hopin.data.FriendPet
import hk.hku.hopin.data.GroupGoal
import hk.hku.hopin.data.GroupGoalKind
import hk.hku.hopin.data.groupGoalKind
import hk.hku.hopin.data.parseSocialTime
import hk.hku.hopin.domain.PetSpecies
import hk.hku.hopin.ui.components.Bunny
import hk.hku.hopin.ui.theme.Golden
import hk.hku.hopin.ui.theme.MutedPurple
import hk.hku.hopin.ui.theme.Plum
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal val SocialPurple = Color(0xFF6D4ADF)
internal val SocialPurpleSoft = Color(0xFFEDE7FF)
internal val SocialCream = Color(0xFFFFF6E4)
internal val SocialGreen = Color(0xFFE5F6E8)
internal val SocialGreenInk = Color(0xFF2E9B57)
internal val SocialAmber = Color(0xFFFFF1D6)
internal val SocialAmberInk = Color(0xFFC47B12)
internal val SocialRed = Color(0xFFFFE4E8)
internal val SocialRedInk = Color(0xFFE15B6A)
internal val SocialLine = Color(0xFFE6DCF5)

internal class SocialNavigator(
    val back: () -> Unit = {},
    val friend: (String) -> Unit = {},
    val find: () -> Unit = {},
    val requests: () -> Unit = {},
    val createGroup: () -> Unit = {},
    val joinGroup: () -> Unit = {},
    val group: (String) -> Unit = {},
    val feed: (String) -> Unit = {},
    val members: (String) -> Unit = {},
    val activity: (String) -> Unit = {},
    val goal: (String) -> Unit = {},
    val settings: (String) -> Unit = {},
    val invite: (String) -> Unit = {},
    val browse: () -> Unit = {},
)

internal fun sharePlainText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

internal fun CoroutineScope.launchSocial(
    context: Context,
    fallback: Int,
    setBusy: (Boolean) -> Unit,
    setMessage: (String?) -> Unit,
    success: String? = null,
    block: suspend () -> Unit,
) = launch {
    setBusy(true)
    try {
        block()
        setMessage(success)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        setMessage(friendsError(context, error, fallback))
    } finally {
        setBusy(false)
    }
}

internal fun petColor(pet: FriendPet?): Color = when (pet?.species) {
    PetSpecies.CAT -> Color(0xFFFFF1D8)
    PetSpecies.DOG -> Color(0xFFE7F8EA)
    PetSpecies.RABBIT -> Color(0xFFFFE4F0)
    null -> Color(0xFFF3EEFF)
}

internal fun GroupGoalKind.icon(): ImageVector = when (this) {
    GroupGoalKind.WEEK_TASKS -> Icons.Rounded.CalendarMonth
    GroupGoalKind.CHECK_IN -> Icons.Rounded.Place
    GroupGoalKind.STREAK -> Icons.Rounded.Star
}

@Composable
internal fun GroupGoal.bodyText(): String {
    val kind = groupGoalKind(kind)
    return when (kind) {
        GroupGoalKind.WEEK_TASKS -> stringResource(R.string.social_goal_week_body)
        GroupGoalKind.CHECK_IN -> stringResource(R.string.social_goal_place_body, target)
        GroupGoalKind.STREAK -> stringResource(R.string.social_goal_streak_body, target)
        null -> title
    }
}

@Composable
internal fun activeText(value: String, now: Instant = Instant.now()): String {
    val instant = parseSocialTime(value) ?: return ""
    val minutes = Duration.between(instant, now).toMinutes()
    return when {
        minutes < 1 -> stringResource(R.string.social_active_just)
        minutes < 60 -> stringResource(R.string.social_active_minutes, minutes)
        minutes < 60 * 24 -> stringResource(R.string.social_active_hours, minutes / 60)
        else -> stringResource(
            R.string.social_active_on,
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(instant),
        )
    }
}

@Composable
internal fun activityWhen(value: String): String {
    val instant = parseSocialTime(value) ?: return ""
    val zone = ZoneId.systemDefault()
    val time = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()).withZone(zone).format(instant)
    val date = instant.atZone(zone).toLocalDate()
    return if (date == LocalDate.now(zone)) stringResource(R.string.social_today_time, time)
    else DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault()).withZone(zone).format(instant)
}

internal fun sectionDate(date: LocalDate): String =
    DateTimeFormatter.ofPattern("MMM d (EEE)", Locale.getDefault()).format(date)

internal fun prettyClock(raw: String): String {
    if (raw.isBlank()) return ""
    val time = runCatching { LocalTime.parse(raw) }.getOrNull() ?: return raw
    return time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
}

@Composable
internal fun SocialHeader(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Plum, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 56.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), tint = Plum)
        }
        Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
    }
}

@Composable
internal fun SocialCard(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(28.dp),
        color = color,
        shadowElevation = 3.dp,
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
internal fun SocialButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    container: Color = SocialPurple,
    content: Color = Color.White,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        enabled = enabled,
        shape = RoundedCornerShape(26.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun PetFace(pet: FriendPet?, size: Dp, online: Boolean = false) {
    Box(Modifier.size(size)) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(petColor(pet)), contentAlignment = Alignment.Center) {
            if (pet?.species != null) PetAvatar(pet.species, pet.stage, false, Modifier.fillMaxSize().padding(size * 0.08f), animate = false)
            else Bunny(Modifier.fillMaxSize().padding(size * 0.06f))
        }
        if (online) {
            Box(Modifier.align(Alignment.BottomEnd).size(size * 0.28f).background(Color.White, CircleShape).padding(2.dp).background(Color(0xFF3DCF6E), CircleShape))
        }
    }
}

@Composable
internal fun PersonRow(
    name: String,
    detail: String,
    pet: FriendPet?,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PetFace(pet, 48.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, fontWeight = FontWeight.Bold, color = Plum, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) Text(detail, color = MutedPurple, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
internal fun PillButton(text: String, onClick: () -> Unit, enabled: Boolean = true, filled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        modifier = Modifier.height(34.dp),
        colors = if (filled) ButtonDefaults.buttonColors(containerColor = SocialPurple, contentColor = Color.White)
        else ButtonDefaults.buttonColors(containerColor = SocialPurpleSoft, contentColor = SocialPurple),
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
}

@Composable
internal fun StatusChip(status: String) {
    val style = when (status) {
        "completed" -> ChipStyle(R.string.social_done, SocialGreen, SocialGreenInk, Icons.Rounded.CheckCircle)
        "available" -> ChipStyle(R.string.social_in_progress, SocialAmber, SocialAmberInk, Icons.Rounded.Schedule)
        "missed" -> ChipStyle(R.string.social_missed, SocialRed, SocialRedInk, Icons.Rounded.Cancel)
        "upcoming" -> ChipStyle(R.string.social_later, SocialPurpleSoft, SocialPurple, Icons.Rounded.Schedule)
        else -> return
    }
    Surface(shape = CircleShape, color = style.background) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(style.icon, null, Modifier.size(14.dp), tint = style.ink)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(style.label), color = style.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private data class ChipStyle(val label: Int, val background: Color, val ink: Color, val icon: ImageVector)

@Composable
internal fun SocialProgress(completed: Int, target: Int, modifier: Modifier = Modifier, color: Color = Golden) {
    val fraction = if (target <= 0) 0f else (completed.toFloat() / target).coerceIn(0f, 1f)
    LinearProgressIndicator(
        progress = { fraction },
        modifier = modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
        color = color,
        trackColor = Color(0xFFF1E9FF),
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@Composable
internal fun SocialSearchField(value: String, onValueChange: (String) -> Unit, placeholder: String) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, color = MutedPurple) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = MutedPurple) },
        singleLine = true,
        shape = RoundedCornerShape(26.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.White,
            unfocusedContainerColor = Color.White,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = SocialPurple,
        ),
    )
}

@Composable
internal fun AvatarCluster(pets: List<FriendPet?>) {
    Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(Color(0xFFF4EEFF)))
        if (pets.isEmpty()) PetFace(null, 72.dp)
        else {
            PetFace(pets[0], 70.dp)
            if (pets.size > 1) Box(Modifier.align(Alignment.TopEnd)) { PetFace(pets[1], 40.dp) }
            if (pets.size > 2) Box(Modifier.align(Alignment.BottomStart)) { PetFace(pets[2], 38.dp) }
        }
    }
}

@Composable
internal fun ConfirmSocialDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = SocialRedInk) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun SocialMessage(message: String?) {
    if (!message.isNullOrBlank()) Text(message, color = MaterialTheme.colorScheme.error)
}

@Composable
internal fun SocialLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = SocialPurple) }
}

@Composable
internal fun ChoiceCard(title: String, detail: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val border = if (selected) SocialPurple else SocialLine
    val fill = if (selected) SocialPurpleSoft else Color.White
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(fill).border(1.5.dp, border, RoundedCornerShape(22.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = SocialPurple)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = Plum)
            Text(detail, color = MutedPurple, fontSize = 13.sp)
        }
        RadioButton(selected = selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = SocialPurple))
    }
}

@Composable
internal fun CoinPill(coins: Int) {
    if (coins <= 0) return
    Surface(shape = CircleShape, color = SocialAmber) {
        Text(stringResource(R.string.social_coin_gain, coins), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = SocialAmberInk, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

internal fun sharedPhotoPath(path: String): String? = path.takeIf { it.isNotBlank() }?.let { "shared:$it" }
