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
    val workspaceLabel = stringResource(R.string.more)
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
        Box(Modifier.size(27.dp)) {
            Icon(Icons.Outlined.Notifications, null, Modifier.fillMaxSize(), tint = Plum)
            Box(Modifier.align(Alignment.TopEnd).size(7.dp).background(Golden, CircleShape))
        }
        Spacer(Modifier.width(16.dp))
        Box(Modifier.size(50.dp).clip(CircleShape).background(Color(0xFFFFF1E6))
            .then(if (onWorkspace != null) Modifier.clickable(onClickLabel = workspaceLabel, onClick = onWorkspace).semantics { contentDescription = workspaceLabel } else Modifier),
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
fun MapPreview(modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val description = stringResource(R.string.location_preview)
    Box(modifier.clip(RoundedCornerShape(15.dp)).background(Color(0xFFEBE8F5))
        .clickable(onClickLabel = stringResource(R.string.open_map), onClick = onOpen)
        .semantics { contentDescription = description }) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(Color(0xFFD7E7CC), Offset(size.width * .3f, 0f), Size(size.width * .18f, size.height * .7f))
            drawRect(Color(0xFFD7E7CC), Offset(size.width * .72f, size.height * .3f), Size(size.width * .19f, size.height * .8f))
            val gap = size.width / 5
            for (i in -2..7) {
                drawLine(Color.White.copy(alpha = .8f), Offset(i * gap, -20f), Offset(i * gap - size.height * .6f, size.height + 20), gap * .10f)
                drawLine(Color.White.copy(alpha = .65f), Offset(0f, i * gap * .4f), Offset(size.width, i * gap * .4f + size.width * .45f), gap * .045f)
            }
            drawCircle(Golden.copy(alpha = .33f), size.height * .43f, center)
            drawCircle(Color.White.copy(alpha = .8f), size.height * .43f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        Icon(Icons.Rounded.LocationOn, null, Modifier.align(Alignment.Center).size(46.dp), tint = ActiveGold)
        Surface(Modifier.align(Alignment.BottomEnd).padding(9.dp), shape = CircleShape, color = Color.White, shadowElevation = 3.dp) {
            Icon(Icons.Rounded.MyLocation, null, Modifier.padding(10.dp).size(22.dp), tint = Plum)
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
    val image by produceState<android.graphics.Bitmap?>(null, path) {
        value = if (path == null) null else withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= width) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(SoftPurple), contentAlignment = Alignment.Center) {
        image?.let { Image(it.asImageBitmap(), stringResource(R.string.photo_ready), Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
            ?: Icon(categoryIcon, null, Modifier.size(30.dp), tint = MutedPurple)
    }
}
