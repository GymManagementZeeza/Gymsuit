package ca.zeezaglobal.gymsuitapp.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Stairs
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.zeezaglobal.gymsuitapp.data.HealthConnectManager
import java.time.LocalDate
import java.util.Locale

/**
 * Dot trend strip: one dot per day, higher dot = higher value, grey dot =
 * a day with no data. The rightmost dot is the latest day. The strip only
 * renders when at least one day has data — callers hide it otherwise.
 */
@Composable
fun FloorsTrendStrip(values: List<Double?>, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFF1F5F9))
    ) {
        val count = values.size
        if (count == 0) return@Canvas
        val present = values.filterNotNull()
        val min = present.minOrNull() ?: 0.0
        val max = present.maxOrNull() ?: 0.0
        val range = max - min
        val leftPad = size.width * 0.09f
        val usableWidth = size.width - leftPad * 2
        val topPad = 14.dp.toPx()
        val usableHeight = size.height - topPad * 2
        values.forEachIndexed { index, value ->
            val x = leftPad + usableWidth * (if (count > 1) index.toFloat() / (count - 1) else 0.5f)
            val fraction =
                if (value == null || range <= 0.0) 0.5f
                else ((value - min) / range).toFloat()
            val y = topPad + usableHeight * (1f - fraction)
            val isLast = index == count - 1
            val radius = (if (isLast) 9.dp else 7.dp).toPx()
            val dotColor =
                if (value == null) Color(0xFFCBD5E1) else Color(0xFF0062FF)
            drawCircle(color = dotColor, radius = radius, center = Offset(x, y))
            drawCircle(color = Color.White, radius = 3.dp.toPx(), center = Offset(x, y))
        }
    }
}

fun formatFloors(value: Double?): String =
    if (value == null) "—" else String.format(Locale.US, "%d", Math.round(value))

/**
 * Home card for floors climbed, sitting in the left column beside the Steps
 * card. The big number is the selected day's total and the strip plots the
 * last 5 days (rightmost dot = the selected day). A day with no Health
 * Connect floors data shows "—" and no strip, never a made-up number.
 * Tapping the card opens the floors detail page.
 */
@Composable
fun FloorsWidget(
    selectedDate: LocalDate = LocalDate.now(),
    syncTrigger: Int = 0,
    onClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val healthConnectManager = remember { HealthConnectManager(context) }
    var floorsToday by remember { mutableStateOf<Double?>(null) }
    var stripValues by remember { mutableStateOf<List<Double?>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(selectedDate, syncTrigger) {
        loaded = false
        val days = (4 downTo 0).map { selectedDate.minusDays(it.toLong()) }
        stripValues = days.map { healthConnectManager.readFloorsClimbedForDate(it) }
        floorsToday = stripValues.lastOrNull()
        loaded = true
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Stairs,
                    contentDescription = "Floors climbed",
                    tint = Color(0xFF0062FF),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Floors",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF111827),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "Open floors details",
                    tint = Color(0xFF94A3B8),
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = formatFloors(floorsToday),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF111827),
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "floors",
                    fontSize = 13.sp,
                    color = Color(0xFF6B7280),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!loaded) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFF1F5F9))
                )
            } else if (stripValues.any { it != null }) {
                FloorsTrendStrip(stripValues)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Last 5 days",
                    fontSize = 11.sp,
                    color = Color(0xFF9CA3AF),
                    maxLines = 1,
                    softWrap = false
                )
            } else {
                Text(
                    text = "No data yet",
                    fontSize = 13.sp,
                    color = Color(0xFF9CA3AF),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }
    }
}
