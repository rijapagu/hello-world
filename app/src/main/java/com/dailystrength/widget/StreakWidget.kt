package com.dailystrength.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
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
import com.dailystrength.R
import com.dailystrength.domain.model.ExerciseCategory

/**
 * The home-screen streak widget — the app's most important surface, styled like Duolingo's:
 * a big flame + streak count on a color that tells the state at a glance
 * (red = "save your streak", orange = done today). Tapping it deep-links into the start flow.
 */
class StreakWidget : GlanceAppWidget() {

    /** Lets the user resize from a tiny 1×1 flame up to the full card. */
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, COMPACT, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = loadStreakWidgetData(context)
        provideContent { WidgetContent(data) }
    }

    @Composable
    private fun WidgetContent(data: StreakWidgetData) {
        val startIntent = Intent(Intent.ACTION_VIEW, Uri.parse("dailystrength://start"))
            .setPackage("com.dailystrength")

        val background = when {
            data.isCompletedToday -> Done
            data.currentStreak > 0 -> AtRisk
            else -> Idle
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(24.dp)
                .background(background)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clickable(actionStartActivity(startIntent)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val size = LocalSize.current
            val tiny = size.width < 100.dp
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(R.drawable.ic_flame_white),
                    contentDescription = null,
                    modifier = GlanceModifier.size(if (tiny) 22.dp else 30.dp),
                )
                Spacer(GlanceModifier.width(4.dp))
                Text(
                    text = "${data.currentStreak}",
                    style = TextStyle(color = White, fontSize = if (tiny) 22.sp else 30.sp, fontWeight = FontWeight.Bold),
                )
            }
            if (!tiny) {
                Spacer(GlanceModifier.height(2.dp))
                Text(
                    text = headline(data),
                    style = TextStyle(color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                )
            }
            if (size.height >= 100.dp) {
                Text(
                    text = detail(data),
                    style = TextStyle(color = WhiteSoft, fontSize = 11.sp, textAlign = TextAlign.Center),
                )
            }
        }
    }

    private fun headline(data: StreakWidgetData): String = when {
        data.isCompletedToday -> "¡Racha salvada hoy!"
        data.currentStreak > 0 -> "¡Salva tu racha!"
        else -> "Empieza tu racha"
    }

    private fun detail(data: StreakWidgetData): String {
        if (data.isCompletedToday) return "Vuelve mañana 💪"
        val category = data.todayCategory?.let(::categoryLabel)
        val mins = data.durationMinutes?.let { " · $it min" } ?: ""
        return if (category != null) "$category$mins · toca para empezar" else "Toca para entrenar"
    }

    private fun categoryLabel(category: ExerciseCategory): String = when (category) {
        ExerciseCategory.PULL -> "Tirón"
        ExerciseCategory.PUSH -> "Empuje"
        ExerciseCategory.LEGS -> "Piernas"
        ExerciseCategory.CORE -> "Core"
        ExerciseCategory.MOBILITY -> "Movilidad"
        ExerciseCategory.RECOVERY -> "Recuperación"
    }

    private companion object {
        val SMALL = DpSize(60.dp, 60.dp)
        val COMPACT = DpSize(130.dp, 60.dp)
        val LARGE = DpSize(130.dp, 110.dp)
        val Done = ColorProvider(Color(0xFFFF6A2C))
        val AtRisk = ColorProvider(Color(0xFFC81E3A))
        val Idle = ColorProvider(Color(0xFF16161D))
        val White = ColorProvider(Color(0xFFFFFFFF))
        val WhiteSoft = ColorProvider(Color(0xDDFFFFFF))
    }
}
