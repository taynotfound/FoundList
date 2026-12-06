package de.taymaerz.foundlist.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.taymaerz.foundlist.MainActivity
import de.taymaerz.foundlist.R
import de.taymaerz.foundlist.data.TodoDatabase
import de.taymaerz.foundlist.data.TodoRepository

class TodoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodoWidget()
}

/** Called by the repository after every data change so the widget never goes stale. */
suspend fun refreshTodoWidget(context: Context) {
    TodoWidget().updateAll(context)
}

/** Parameter carrying which task a widget checkbox belongs to. */
internal val todoIdParam = ActionParameters.Key<Long>("todoId")

/** Tapping a task row opens that task: Glance 1.1 has no Intent overload for actions. */
class OpenTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[todoIdParam] ?: return
        context.startActivity(
            Intent(context, MainActivity::class.java)
                .putExtra("todoId", id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** Tapping a drawn checkbox ticks the task off without opening the app. */
class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[todoIdParam] ?: return
        val repo = TodoRepository(context)
        val todo = repo.byId(id) ?: return
        repo.setDone(todo, !todo.done)
        TodoWidget().updateAll(context)
    }
}

/**
 * Glance can't draw vectors, so the doodles are rendered to bitmaps:
 * a wobbly checkbox per row and a squiggle divider. Hand-drawn feel, real pixels.
 */
private fun doodleBox(color: Int, size: Int = 44): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val s = size / 24f
    val p = Paint().apply {
        this.color = color; style = Paint.Style.STROKE; strokeWidth = 2.4f * s
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; isAntiAlias = true
    }
    // saggy box
    val box = Path().apply {
        moveTo(4.6f * s, 5.4f * s)
        cubicTo(3.9f * s, 9.0f * s, 4.1f * s, 14.6f * s, 4.8f * s, 18.6f * s)
        cubicTo(9.0f * s, 19.5f * s, 14.6f * s, 19.3f * s, 18.8f * s, 18.5f * s)
        cubicTo(19.6f * s, 14.4f * s, 19.4f * s, 9.2f * s, 18.9f * s, 5.2f * s)
        cubicTo(14.4f * s, 4.4f * s, 8.6f * s, 4.6f * s, 4.6f * s, 5.4f * s)
        close()
    }
    c.drawPath(box, p)
    return bmp
}

private fun doodleSquiggle(color: Int, w: Int = 560, h: Int = 16): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint().apply {
        this.color = color; style = Paint.Style.STROKE; strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND; isAntiAlias = true
    }
    val path = Path().apply {
        moveTo(4f, h / 2f)
        var x = 4f
        while (x < w - 4) {
            val next = (x + 26f).coerceAtMost(w - 4f)
            quadTo(x + 13f, h / 2f + (if ((x / 26).toInt() % 2 == 0) -5f else 5f), next, h / 2f)
            x = next
        }
    }
    c.drawPath(path, p)
    return bmp
}

class TodoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val dao = TodoDatabase.get(context).todos()
        val tasks = dao.topOpen()
        // step counts for the visible rows, so the widget can show "2/4"
        val stepsByTodo = runCatching { dao.allSubtasks() }.getOrDefault(emptyList()).groupBy { it.todoId }

        // colours follow the system theme instead of a hardcoded dark card
        val inkIds = listOf(R.color.widget_ink_1, R.color.widget_ink_2, R.color.widget_ink_3)
        val inks = inkIds.map { ContextCompat.getColor(context, it) }
        val accent = ContextCompat.getColor(context, R.color.widget_accent)
        val squiggle = doodleSquiggle(ColorUtils.setAlphaComponent(accent, 153)) // 60% alpha
        val boxes = tasks.mapIndexed { i, _ -> doodleBox(inks[i % inks.size]) }
        val bg = ColorProvider(Color(ContextCompat.getColor(context, R.color.widget_bg)))
        val titleColor = ColorProvider(Color(ContextCompat.getColor(context, R.color.widget_text)))
        val muted = ColorProvider(Color(ContextCompat.getColor(context, R.color.widget_muted)))
        val accentColor = ColorProvider(Color(accent))

        provideContent {
            Column(
                modifier = GlanceModifier.fillMaxSize()
                    .background(bg)
                    .cornerRadius(24.dp)
                    .padding(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = GlanceModifier.fillMaxWidth().clickable(actionStartActivity<MainActivity>()),
                ) {
                    Text(
                        "today~",
                        style = TextStyle(color = accentColor, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    Text(
                        if (tasks.isEmpty()) "✧" else "${tasks.size} things",
                        style = TextStyle(color = muted, fontSize = 12.sp),
                    )
                }
                Image(ImageProvider(squiggle), null, GlanceModifier.fillMaxWidth().height(8.dp).padding(vertical = 0.dp))
                Spacer(GlanceModifier.height(6.dp))
                if (tasks.isEmpty()) {
                    Text(
                        "nothing to do.\nenjoy the quiet ✨",
                        style = TextStyle(color = titleColor, fontSize = 14.sp),
                    )
                } else {
                    tasks.forEachIndexed { i, t ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp),
                        ) {
                            Image(
                                ImageProvider(boxes[i]), "Tick task",
                                GlanceModifier.size(20.dp)
                                    .clickable(actionRunCallback<ToggleTaskAction>(actionParametersOf(todoIdParam to t.id))),
                            )
                            Spacer(GlanceModifier.width(10.dp))
                            val steps = stepsByTodo[t.id]
                            if (steps != null && steps.isNotEmpty()) {
                                Text(
                                    "${steps.count { it.done }}/${steps.size} ",
                                    style = TextStyle(color = muted, fontSize = 12.sp),
                                )
                            }
                            Text(
                                t.title,
                                maxLines = 1,
                                // tapping the task opens that task, not just the app
                                modifier = GlanceModifier.clickable(
                                    actionRunCallback<OpenTaskAction>(actionParametersOf(todoIdParam to t.id))
                                ),
                                style = TextStyle(color = titleColor, fontSize = 14.sp),
                            )
                        }
                    }
                }
            }
        }
    }
}
