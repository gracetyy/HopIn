package hk.hku.hopin.ui.components

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import hk.hku.hopin.R
import hk.hku.hopin.domain.Place
import hk.hku.hopin.ui.theme.*
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun BrandHeader(date: LocalDate, title: String = stringResource(R.string.app_name), onWorkspace: (() -> Unit)? = null) {
    val actions = LocalAppActions.current
    val workspaceLabel = stringResource(R.string.profile)
    val profileAction = onWorkspace ?: actions.onProfile
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Box {
                Text(title, style = MaterialTheme.typography.headlineLarge)
                if (title == stringResource(R.string.app_name)) Canvas(Modifier.matchParentSize()) {
                    drawLine(ActiveGold, Offset(size.width - 3.dp.toPx(), 0f), Offset(size.width, -7.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
                    drawLine(Golden, Offset(size.width + 5.dp.toPx(), 2.dp.toPx()), Offset(size.width + 10.dp.toPx(), -3.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
                }
            }
            Text(dateLabel(date), color = MutedPurple, fontSize = 16.sp, lineHeight = 20.sp)
        }
        IconButton(onClick = actions.onNotifications) {
            Box(Modifier.size(27.dp)) {
                Icon(Icons.Outlined.Notifications, stringResource(R.string.notifications), Modifier.fillMaxSize(), tint = Plum)
                if (actions.hasUnread) Box(Modifier.align(Alignment.TopEnd).size(7.dp).background(Golden, CircleShape))
            }
        }
        Spacer(Modifier.width(16.dp))
        Box(Modifier.size(50.dp).clip(CircleShape).background(Color(0xFFFFF1E6))
            .clickable(onClickLabel = workspaceLabel, onClick = profileAction).semantics { contentDescription = workspaceLabel },
            contentAlignment = Alignment.BottomCenter) { Bunny(Modifier.size(43.dp)) }
    }
}

@Composable
fun CompanionBanner(text: String, modifier: Modifier = Modifier, mascotWidth: Dp = 136.dp, mascotInset: Dp = 0.dp, textSize: TextUnit = 17.sp) {
    Row(modifier.fillMaxWidth().height(70.dp), verticalAlignment = Alignment.CenterVertically) {
        Bunny(Modifier.width(mascotWidth).height(70.dp).padding(start = mascotInset))
        Surface(shape = RoundedCornerShape(24.dp), color = Color(0xFFE9DFFF), modifier = Modifier.weight(1f)) {
            Text(text, Modifier.padding(horizontal = 12.dp, vertical = 10.dp), color = Plum,
                fontSize = textSize, lineHeight = 22.sp, fontStyle = FontStyle.Italic)
        }
    }
}

@Composable
fun PeekingBunny(modifier: Modifier) {
    Canvas(modifier) {
        val sx = size.width / 126f
        val sy = size.height / 78f
        withTransform({ scale(sx, sy, pivot = Offset.Zero) }) {
            val ink = Color(0xFF2D123F)
            rotate(-24f, Offset(42f, 25f)) { drawOval(ink, Offset(30f, 4f), Size(22f, 43f)) }
            rotate(8f, Offset(76f, 20f)) { drawOval(ink, Offset(66f, 0f), Size(23f, 44f)) }
            drawOval(ink, Offset(20f, 25f), Size(83f, 56f))
            drawOval(Color(0xFFFCFAFF), Offset(37f, 40f), Size(53f, 33f))
            drawOval(ink, Offset(49f, 52f), Size(5f, 7f))
            drawOval(ink, Offset(73f, 49f), Size(5f, 7f))
            drawOval(ink, Offset(17f, 64f), Size(25f, 14f))
            drawOval(ink, Offset(89f, 64f), Size(25f, 14f))
            drawLine(ActiveGold, Offset(108f, 8f), Offset(104f, 23f), 6f, StrokeCap.Round)
            drawLine(ActiveGold, Offset(121f, 17f), Offset(113f, 29f), 6f, StrokeCap.Round)
        }
    }
}

@Composable
fun rememberOpenPlace(place: Place): () -> Unit {
    val context = LocalContext.current
    return { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,
        Uri.parse("geo:${place.latitude},${place.longitude}?q=${place.latitude},${place.longitude}(${Uri.encode(place.name)})"))) } }
}

@Composable
fun PhotoImage(path: String?, modifier: Modifier, categoryIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.PhotoCamera) {
    val width = LocalResources.current.displayMetrics.widthPixels
    val app = LocalContext.current.applicationContext as hk.hku.hopin.HopInApplication
    val image by produceState<android.graphics.Bitmap?>(null, path) {
        value = if (path == null) null else withContext(Dispatchers.IO) {
            try {
            val bytes = if (path.startsWith("cloud:")) app.auth.readPhoto(path.removePrefix("cloud:")) else null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (bytes == null) BitmapFactory.decodeFile(path, bounds) else BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= width) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            if (bytes == null) BitmapFactory.decodeFile(path, options) else BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                null
            }
        }
    }
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(SoftPurple), contentAlignment = Alignment.Center) {
        image?.let { Image(it.asImageBitmap(), stringResource(R.string.photo_ready), Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
            ?: Icon(categoryIcon, null, Modifier.size(30.dp), tint = MutedPurple)
    }
}
