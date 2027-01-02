package io.solidping.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.annotation.ColorRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.solidping.app.MainActivity
import io.solidping.app.R
import io.solidping.app.Store
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Date

/** What the widgets draw. A flow, because Glance recomposes a live widget rather than reload it. */
object WidgetState {
    data class State(val signedIn: Boolean, val snapshot: Snapshot?)

    val flow = MutableStateFlow(State(signedIn = false, snapshot = null))

    fun load(context: Context) {
        val store = Store(context)
        val session = store.session
        flow.value = State(
            signedIn = session != null,
            snapshot = Snapshot.fromJson(store.snapshot)?.takeIf { it.org == session?.org },
        )
    }
}

/** Below it, [StatusRow] would cut its texts. */
private val ROW_MIN_WIDTH = 170.dp

/** Below it, [StatusTile] has no room for its word. */
private val WORD_MIN_WIDTH = 62.dp

/** Below it, [StatusTile] has no room for three lines. */
private val TILE_MIN_HEIGHT = 72.dp

/** Up or down, at a glance. */
class StatusWidget : GlanceAppWidget() {
    // The layout depends on the size the user gave it: one cell shows a single number.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        WidgetState.load(context)
        provideContent {
            val state by WidgetState.flow.collectAsState()
            val small = LocalSize.current.width < ROW_MIN_WIDTH
            val snapshot = state.snapshot
            Frame(page = snapshot?.page ?: "/d/", small = small) {
                when {
                    snapshot == null -> Placeholder(state.signedIn, small)
                    small -> StatusTile(snapshot)
                    else -> StatusRow(snapshot)
                }
            }
        }
    }
}

/** The open incidents and the other failing checks, each opening its page. */
class IncidentsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        WidgetState.load(context)
        provideContent {
            val state by WidgetState.flow.collectAsState()
            Frame(page = state.snapshot?.let { "/d/orgs/${it.org}/incidents" } ?: "/d/") {
                val snapshot = state.snapshot
                if (snapshot == null) {
                    Placeholder(state.signedIn)
                } else {
                    Column(GlanceModifier.fillMaxSize()) {
                        StatusRow(snapshot, names = false)
                        ProblemList(snapshot)
                    }
                }
            }
        }
    }
}

@Composable
private fun Frame(page: String, small: Boolean = false, content: @Composable () -> Unit) {
    Box(
        GlanceModifier.fillMaxSize().appWidgetBackground().background(color(R.color.surface)).cornerRadius(20.dp)
            .padding(horizontal = if (small) 4.dp else 14.dp, vertical = if (small) 4.dp else 8.dp)
            .clickable(actionStartActivity(MainActivity.open(LocalContext.current, page))),
        contentAlignment = if (small) Alignment.Center else Alignment.CenterStart,
    ) { content() }
}

@Composable
private fun Placeholder(signedIn: Boolean, small: Boolean = false) {
    val text = when {
        signedIn -> R.string.widget_loading
        small -> R.string.widget_sign_in
        else -> R.string.widget_signed_out
    }
    Text(LocalContext.current.getString(text), style = style(R.color.muted, 13))
}

/** The status in one or two cells: a color, a number and a word. */
@Composable
private fun StatusTile(snapshot: Snapshot) {
    val context = LocalContext.current
    val number = snapshot.figure.toString()
    val word = context.getString(
        when (snapshot.level) {
            Snapshot.Level.DOWN -> R.string.widget_word_down
            Snapshot.Level.DEGRADED -> R.string.widget_word_degraded
            Snapshot.Level.UP -> R.string.widget_word_up
            Snapshot.Level.EMPTY -> R.string.widget_word_checks
        },
    )
    val status = headline(context, snapshot)
    val description = GlanceModifier.semantics { contentDescription = status }
    if (LocalSize.current.height < TILE_MIN_HEIGHT) {
        Row(modifier = description, verticalAlignment = Alignment.CenterVertically) {
            Dot(snapshot.level.color)
            Spacer(GlanceModifier.width(6.dp))
            Text(number, style = style(R.color.on_surface, 18, FontWeight.Bold), maxLines = 1)
        }
        return
    }
    // On a narrow cell "degraded" would be cut: the color says it, and the description for TalkBack.
    val narrow = LocalSize.current.width < WORD_MIN_WIDTH
    Column(modifier = description, horizontalAlignment = Alignment.CenterHorizontally) {
        Dot(snapshot.level.color)
        Text(number, style = style(R.color.on_surface, if (narrow) 20 else 26, FontWeight.Bold), maxLines = 1)
        if (!narrow) Text(word, style = style(R.color.muted, 12), maxLines = 1)
    }
}

/** The status on two lines. With [names], the second one names the failing checks instead of counting the others. */
@Composable
private fun StatusRow(snapshot: Snapshot, names: Boolean = true) {
    val context = LocalContext.current
    val time = DateFormat.getTimeFormat(context).format(Date(snapshot.fetchedAt))
    val detail = if (names && snapshot.failing.isNotEmpty()) {
        // The names come first: on a narrow widget the time is what gets cut.
        context.getString(R.string.widget_failing, snapshot.failingNames, time)
    } else {
        context.getString(R.string.widget_counts, snapshot.up, time)
    }
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Dot(snapshot.level.color)
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(headline(context, snapshot), style = style(R.color.on_surface, 15, FontWeight.Bold), maxLines = 1)
            Text(detail, style = style(R.color.muted, 12), maxLines = 1)
        }
        Image(
            ImageProvider(R.drawable.ic_refresh),
            contentDescription = context.getString(R.string.refresh),
            modifier = GlanceModifier.size(36.dp).padding(8.dp).clickable(actionRunCallback<RefreshAction>()),
            colorFilter = ColorFilter.tint(color(R.color.muted)),
        )
    }
}

@Composable
private fun ProblemList(snapshot: Snapshot) {
    val context = LocalContext.current
    val checks = snapshot.failingWithoutIncident
    if (snapshot.incidents.isEmpty() && checks.isEmpty()) {
        Text(
            context.getString(R.string.widget_no_incidents),
            style = style(R.color.muted, 13),
            modifier = GlanceModifier.padding(top = 10.dp),
        )
        return
    }
    LazyColumn(GlanceModifier.fillMaxSize().padding(top = 6.dp)) {
        items(snapshot.incidents, itemId = { it.uid.hashCode().toLong() }) { incident ->
            Problem(
                // Grey once someone is on it: the red ones are those that wait.
                dot = if (incident.acknowledged) R.color.muted else R.color.down,
                title = incident.title,
                age = age(incident.startedAt, snapshot.fetchedAt),
                page = "/d/orgs/${snapshot.org}/incidents/${incident.uid}",
            )
        }
        items(checks, itemId = { it.uid.hashCode().toLong() }) { check ->
            Problem(
                dot = if (check.down) R.color.down else R.color.degraded,
                title = check.name,
                age = age(check.since, snapshot.fetchedAt),
                page = snapshot.checkPage(check),
            )
        }
    }
}

@Composable
private fun Problem(@ColorRes dot: Int, title: String, age: String, page: String) {
    Row(
        GlanceModifier.fillMaxWidth().padding(vertical = 7.dp)
            .clickable(actionStartActivity(MainActivity.open(LocalContext.current, page))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(dot)
        Spacer(GlanceModifier.width(10.dp))
        Text(title, style = style(R.color.on_surface, 14), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        Spacer(GlanceModifier.width(8.dp))
        Text(age, style = style(R.color.muted, 12), maxLines = 1)
    }
}

@Composable
private fun Dot(@ColorRes id: Int) {
    Image(
        ImageProvider(R.drawable.dot),
        contentDescription = null,
        modifier = GlanceModifier.size(12.dp),
        colorFilter = ColorFilter.tint(color(id)),
    )
}

internal val Snapshot.Level.color: Int
    get() = when (this) {
        Snapshot.Level.UP -> R.color.up
        Snapshot.Level.DEGRADED -> R.color.degraded
        Snapshot.Level.DOWN -> R.color.down
        Snapshot.Level.EMPTY -> R.color.muted
    }

internal fun headline(context: Context, snapshot: Snapshot): String = when (snapshot.level) {
    Snapshot.Level.DOWN -> context.getString(R.string.widget_down, snapshot.down)
    Snapshot.Level.DEGRADED -> context.getString(R.string.widget_degraded, snapshot.degraded)
    Snapshot.Level.EMPTY -> context.getString(R.string.widget_no_checks)
    Snapshot.Level.UP -> context.getString(R.string.widget_all_up)
}

private fun age(startedAt: Long, now: Long): String =
    DateUtils.getRelativeTimeSpanString(startedAt, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

/** A color of the app, light and dark: the launcher may not follow the app's own theme. */
@Composable
private fun color(@ColorRes id: Int): ColorProvider {
    val context = LocalContext.current
    return ColorProvider(
        day = context.color(id, Configuration.UI_MODE_NIGHT_NO),
        night = context.color(id, Configuration.UI_MODE_NIGHT_YES),
    )
}

private fun Context.color(@ColorRes id: Int, night: Int): Color {
    val mode = Configuration().apply { uiMode = night }
    return Color(createConfigurationContext(mode).getColor(id))
}

@Composable
private fun style(@ColorRes id: Int, size: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(color = color(id), fontSize = size.sp, fontWeight = weight)

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        RefreshWorker.now(context)
}

/** Keeps the periodic refresh running while a widget exists. */
abstract class WidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
        RefreshWorker.now(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        RefreshWorker.sync(context)
    }

    companion object {
        fun anyPlaced(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            return listOf(StatusWidgetReceiver::class.java, IncidentsWidgetReceiver::class.java)
                .any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
        }
    }
}

class StatusWidgetReceiver : WidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StatusWidget()
}

class IncidentsWidgetReceiver : WidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = IncidentsWidget()
}
