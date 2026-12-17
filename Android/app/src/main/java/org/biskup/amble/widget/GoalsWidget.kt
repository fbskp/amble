package org.biskup.amble.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.launch
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import org.biskup.amble.MainActivity
import org.biskup.amble.core.AnimalId
import org.biskup.amble.data.GoalsSnapshot
import org.biskup.amble.data.tr
import org.biskup.amble.ui.GoalMessage
import org.biskup.amble.ui.art.Rings

/** Home screen widget: this week's walks and minutes against the weekly goals. */
class GoalsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val saved = GoalsSnapshot.load(context)
        val snapshot = saved?.adjusted()
        val animal = AnimalId.fromId(snapshot?.companion) ?: AnimalId.Sloth
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        // The rings are an image, because a widget can only show views and bitmaps.
        val rings = snapshot?.let { ringsBitmap(it, animal, dark) } ?: ringsBitmap(GoalsSnapshot("2000-01-03", 0, 0, 3, 90, 0), animal, dark)
        provideContent { Content(context, snapshot, rings, dark) }
    }

    private fun ringsBitmap(s: GoalsSnapshot, animal: AnimalId, dark: Boolean): Bitmap {
        val px = 360
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val track = if (dark) 0x24FFFFFF else 0x16000000
        Rings.draw(Canvas(bmp), px.toFloat(), s.walkProgress, s.minuteProgress, animal, track)
        return bmp
    }

    @Composable
    private fun Content(context: Context, s: GoalsSnapshot?, rings: Bitmap, dark: Boolean) {
        val size = LocalSize.current
        val wide = size.width >= 200.dp
        val text = if (dark) Color(0xFFE6EDEA) else Color(0xFF1B2421)
        val muted = if (dark) Color(0xFFA6B3AE) else Color(0xFF5B6A65)
        val bg = if (dark) Color(0xFF141C1A) else Color(0xFFF1F7F4)
        val mint = Color(0.55f, 0.90f, 0.62f)
        val green = Color(0.30f, 0.78f, 0.45f)
        val accent = Color(0.10f, 0.60f, 0.48f)
        val ring = minOf(size.height - 16.dp, if (wide) 110.dp else size.width - 16.dp).coerceAtLeast(40.dp)
        val message = if (s != null) GoalMessage.text(context, s.walks, s.minutes, s.goalWalks, s.goalMinutes) else context.tr("Open Amble to see your week.")

        Box(
            GlanceModifier.fillMaxSize().background(bg).cornerRadius(24.dp)
                .clickable(actionStartActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))),
            contentAlignment = Alignment.Center,
        ) {
            if (!wide) {
                Column(GlanceModifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(rings), null, GlanceModifier.size(minOf(ring, size.height - 48.dp).coerceAtLeast(40.dp)))
                    if (s != null) {
                        Spacer(GlanceModifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Legend("${s.walks}/${s.goalWalks}", green, text, 13)
                            Spacer(GlanceModifier.width(10.dp))
                            Legend("${s.minutes}/${s.goalMinutes}", mint, text, 13)
                        }
                    } else Text(message, style = TextStyle(color = ColorProvider(muted), fontSize = 11.sp, textAlign = TextAlign.Center), maxLines = 2)
                }
            } else {
                Row(GlanceModifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(rings), null, GlanceModifier.size(ring))
                    Spacer(GlanceModifier.width(14.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(context.tr("This week"), style = TextStyle(color = ColorProvider(muted), fontSize = 12.sp, fontWeight = FontWeight.Medium))
                            if (s != null && s.streak > 0) {
                                Spacer(GlanceModifier.width(8.dp))
                                Text("🌿 ${s.streak}", style = TextStyle(color = ColorProvider(accent), fontSize = 12.sp, fontWeight = FontWeight.Medium))
                            }
                        }
                        if (s != null) {
                            Spacer(GlanceModifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) { Legend("${s.walks} / ${s.goalWalks}", green, text, 16); Text("  " + context.tr("Walks"), style = TextStyle(color = ColorProvider(muted), fontSize = 11.sp)) }
                            Spacer(GlanceModifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) { Legend("${s.minutes} / ${s.goalMinutes}", mint, text, 16); Text("  " + context.tr("Minutes"), style = TextStyle(color = ColorProvider(muted), fontSize = 11.sp)) }
                        }
                        Spacer(GlanceModifier.height(6.dp))
                        Text(message, style = TextStyle(color = ColorProvider(muted), fontSize = 12.sp), maxLines = 2)
                    }
                }
            }
        }
    }

    @Composable
    private fun Legend(value: String, dot: Color, text: Color, size: Int) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(8.dp).background(dot).cornerRadius(4.dp)) {}
            Spacer(GlanceModifier.width(5.dp))
            Text(value, style = TextStyle(color = ColorProvider(text), fontSize = size.sp, fontWeight = FontWeight.Medium))
        }
    }
}

class GoalsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GoalsWidget()
}

object GoalsWidgetUpdater {
    /** Redraws every placed widget; called when the week's numbers change. */
    fun update(context: Context) {
        val app = context.applicationContext as? org.biskup.amble.AmbleApp ?: return
        app.scope.launch {
            try { GoalsWidget().updateAll(context) } catch (e: Exception) { /* no widget placed */ }
        }
    }
}
