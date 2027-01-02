@file:Suppress("DEPRECATION")
package com.example.ai_agenda_widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.net.Uri
import android.provider.CalendarContract.*
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

fun Context.settings() = getSharedPreferences("agenda", Context.MODE_PRIVATE)

fun Context.calendars(): List<Map<String, Any>> = buildList {
    contentResolver.query(Calendars.CONTENT_URI, arrayOf("_id", "calendar_displayName",
        "account_name", "calendar_color", Calendars.CALENDAR_ACCESS_LEVEL), null, null, "calendar_displayName")?.use { c ->
        while (c.moveToNext()) add(mapOf("id" to c.getString(0),
            "name" to (c.getString(1) ?: "Kalender"), "account" to (c.getString(2) ?: ""),
            "writable" to (c.getInt(4) >= Calendars.CAL_ACCESS_CONTRIBUTOR),
            "color" to c.getInt(3)))
    }
}

fun newEventChooser(): Intent = Intent.createChooser(
    Intent(Intent.ACTION_INSERT, Events.CONTENT_URI), "Kalender-App auswählen"
)

private fun JSONObject.calendarIds(): Set<String> {
    val selected = getJSONArray("ids")
    return (0 until selected.length()).map { selected.getString(it) }.toSet()
}

private fun Context.canAddEvent(id: Int): Boolean {
    val config = settings().getString(id.toString(), null) ?: return false
    return try {
        val ids = JSONObject(config).calendarIds()
        calendars().any { it["id"] in ids && it["writable"] == true }
    } catch (e: Exception) {
        android.util.Log.w("Agenda", "Could not read calendar access levels", e)
        false
    }
}

fun Context.agenda(config: JSONObject): List<Map<String, Any>> = buildList {
    val ids = config.calendarIds()
    val now = System.currentTimeMillis()
    val today = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val start = today.timeInMillis
    today.add(Calendar.DATE, config.getInt("days"))
    val limit = today.timeInMillis
    val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    val time = SimpleDateFormat("HH:mm", Locale.ROOT)
    val zone = TimeZone.getDefault()
    fun local(utc: Long) = utc - zone.getOffset(utc - zone.getOffset(utc))
    // All-day dates in CalendarContract are UTC midnights.
    val uri = Instances.CONTENT_URI.buildUpon().apply {
        ContentUris.appendId(this, start - 86400000L)
        ContentUris.appendId(this, limit + 86400000L)
    }.build()
    contentResolver.query(uri, arrayOf("calendar_id","begin","end","allDay","title",
        "calendar_color","eventStatus","selfAttendeeStatus", Instances.EVENT_ID), null,null,"begin ASC")?.use { c ->
        while (c.moveToNext()) {
            if (c.getString(0) !in ids || c.getInt(6) == Events.STATUS_CANCELED ||
                c.getInt(7) == Attendees.ATTENDEE_STATUS_DECLINED) continue
            val all = c.getInt(3) != 0
            val from = if (all) local(c.getLong(1)) else c.getLong(1)
            val until = maxOf(from + 1, if (all) local(c.getLong(2)) else c.getLong(2))
            if (until <= now || from >= limit) continue
            add(mapOf("eventId" to c.getLong(8), "begin" to c.getLong(1), "end" to c.getLong(2),
                "from" to day.format(Date(from)), "to" to day.format(Date(until-1)),
                "time" to if (all) "Ganztägig" else time.format(Date(from)),
                "title" to (c.getString(4)?.takeIf { it.isNotBlank() } ?: "Ohne Titel"),
                "color" to (c.getInt(5) or 0xff000000.toInt())))
        }
    }
}

private const val MIDNIGHT = "com.example.ai_agenda_widget.MIDNIGHT"

private fun Context.agendaIds() = AppWidgetManager.getInstance(this)
    .getAppWidgetIds(ComponentName(this, AgendaWidget::class.java))

private fun Context.staleIds(): IntArray {
    val day = dayKey()
    val prefs = settings()
    return agendaIds().filter {
        prefs.contains(it.toString()) && prefs.getString("loadedDay$it", null) != day
    }.toIntArray()
}

private fun Context.midnightIntent() = PendingIntent.getBroadcast(
    this, 0, Intent(this, AgendaWidget::class.java).setAction(MIDNIGHT),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
)

internal fun Context.scheduleMidnight() {
    getSystemService(AlarmManager::class.java)!!.setAndAllowWhileIdle(
        AlarmManager.RTC_WAKEUP, nextMidnight(Calendar.getInstance()), midnightIntent()
    )
}

internal fun Context.refreshStaleWidgets() {
    val ids = staleIds()
    if (ids.isNotEmpty()) sendBroadcast(Intent(this, AgendaWidget::class.java)
        .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
}

class AgendaWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            MIDNIGHT, Intent.ACTION_DATE_CHANGED, Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val ids = context.agendaIds()
                if (ids.isNotEmpty()) {
                    context.scheduleMidnight()
                    schedule(context, ids)
                }
            }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onEnabled(context: Context) = context.scheduleMidnight()

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java)!!.cancel(context.midnightIntent())
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { context.settings().edit().remove(it.toString()).remove("section$it").remove("loadedDay$it").apply() }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        schedule(context, (ids + context.staleIds()).distinct().toIntArray())
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager,
                                           id: Int, options: android.os.Bundle) {
        schedule(context, intArrayOf(id))
    }

    private fun schedule(context: Context, ids: IntArray) {
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                for (id in ids) {
                    try { updateAgenda(app, id) }
                    catch (e: Exception) { android.util.Log.e("Agenda", "Widget update failed", e) }
                }
            } finally { pending.finish() }
        }.start()
    }
}

private fun Context.loadRows(id: Int, markLoaded: Boolean = false): List<Row> {
    return try {
        val config = JSONObject(settings().getString(id.toString(), null)
            ?: return listOf(Row("Bitte VibeAgenda einrichten")))
        val today = Calendar.getInstance()
        val rows = agendaRows(agenda(config), config.getInt("days"), today)
        // The size probe also queries rows. Only the actual adapter counts as loaded.
        if (markLoaded) settings().edit().putString("loadedDay$id", dayKey(today)).apply()
        rows
    } catch (e: Exception) {
        android.util.Log.e("Agenda", "Calendar query failed", e)
        listOf(Row("Bitte VibeAgenda öffnen und Einstellungen prüfen"))
    }
}

// Serialize refreshes so an earlier update cannot overwrite a saved edit.
@Synchronized
internal fun updateAgenda(app: Context, id: Int) {
    val manager = AppWidgetManager.getInstance(app)
    val options = manager.getAppWidgetOptions(id)
    val palette = app.widgetTheme(id)
    val writable = app.canAddEvent(id)
    fun layout(width: Float) = agendaLayout(app, id, palette, writable, width)

    // A native text layout wraps in the host and needs only one adapter for
    // all sizes. Avoid splitting Android's collection budget across variants.
    if (android.os.Build.VERSION.SDK_INT >= 35 && app.loadRows(id).needsCompactText()) {
        manager.updateAppWidget(id, layout(0f))
        return
    }

    // The launcher selects the matching layout, including after a rotation.
    if (android.os.Build.VERSION.SDK_INT >= 31) {
        val sizes = options.getParcelableArrayList<android.util.SizeF>(
            AppWidgetManager.OPTION_APPWIDGET_SIZES
        ).orEmpty().filter { it.width > 0 && it.height > 0 }.distinct()
        if (sizes.size in 1..16) {
            val views = if (sizes.size == 1) layout(sizes.single().width)
                        else RemoteViews(sizes.associateWith { layout(it.width) })
            manager.updateAppWidget(id, views)
            return
        }
    }
    val min = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
    val max = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
    val portrait = min.takeIf { it > 0 } ?: max.takeIf { it > 0 } ?: 250
    val landscape = max.takeIf { it > 0 } ?: portrait
    val views = if (portrait == landscape) layout(portrait.toFloat())
                else RemoteViews(layout(landscape.toFloat()), layout(portrait.toFloat()))
    manager.updateAppWidget(id, views)
}

private fun agendaLayout(app: Context, id: Int, palette: WidgetTheme,
                         writable: Boolean, widthDp: Float): RemoteViews {
    val views = RemoteViews(app.packageName, R.layout.agenda)
    views.setInt(R.id.panel, "setBackgroundResource", palette.panel)
    views.setInt(R.id.add_event, "setBackgroundResource", palette.button)
    views.setImageViewResource(R.id.add_event, palette.plus)
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    // Only the explicit list template needs mutable extras for per-row clicks.
    val open = Intent(app, WidgetClickActivity::class.java).putExtra("agendaId", id)
    val mutable = if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
    views.setPendingIntentTemplate(R.id.events, PendingIntent.getActivity(app, id, open,
        PendingIntent.FLAG_UPDATE_CURRENT or mutable))
    views.setViewVisibility(R.id.add_event, if (writable) View.VISIBLE else View.GONE)
    val clearance = if (writable && android.os.Build.VERSION.SDK_INT < 31) (60 * app.resources.displayMetrics.density).toInt() else 0
    views.setViewPadding(R.id.events, 0, 0, 0, clearance)
    if (writable) {
        val add = PendingIntent.getActivity(app, id, newEventChooser(), flags)
        views.setOnClickPendingIntent(R.id.add_event, add)
    }
    // Request rows on demand instead of putting every text bitmap into one update.
    val service = Intent(app, AgendaService::class.java).apply {
        putExtra("writable", writable)
        putExtra("widthDp", widthDp)
        data = Uri.parse("agenda://list/$id?revision=${UUID.randomUUID()}")
    }
    views.setRemoteAdapter(R.id.events, service)
    return views
}

private fun Context.entry(row: Row, palette: WidgetTheme, text: WidgetText?, besideButton: Boolean): RemoteViews {
    return RemoteViews(packageName, if (text == null) R.layout.entry_text else R.layout.entry).apply {
        val background = if (row.occurrence == null) 0 else when (row.position) {
            Position.SINGLE -> R.drawable.segment_single
            Position.FIRST -> R.drawable.segment_first
            Position.MIDDLE -> R.drawable.segment_middle
            Position.LAST -> R.drawable.segment_last
        }
        setInt(R.id.segment, "setBackgroundResource", background)
        // Reset the decoration too when a recycled heading becomes an event.
        setInt(R.id.title, "setBackgroundResource", if (row.heading) palette.pill else 0)
        val density = resources.displayMetrics.density
        // Only event cards need the offset for the calendar stripe and text inset.
        val event = row.occurrence != null
        setViewPadding(R.id.segment_inset, if (event) (5 * density + .5f).toInt() else 0, 0, 0, 0)
        setViewPadding(R.id.segment, if (event) (11 * density + .5f).toInt() else 0,
            0, (10 * density + .5f).toInt(), 0)
        val x = if (row.heading) (12 * density).toInt() else 0
        val y = if (row.heading) (4 * density).toInt() else 0
        setViewPadding(R.id.title, x, y, x, y)
        val reserve = if (besideButton && android.os.Build.VERSION.SDK_INT >= 31) 60 else 0
        if (text == null) {
            setViewPadding(R.id.details, 0, 0, (reserve * resources.displayMetrics.density).toInt(), 0)
            setTextViewText(R.id.title, row.title)
            setTextViewText(R.id.time, row.time)
            setTextViewText(R.id.range, row.range)
            setViewVisibility(R.id.time, if (row.time.isEmpty()) View.GONE else View.VISIBLE)
            setViewVisibility(R.id.range, if (row.range.isEmpty()) View.GONE else View.VISIBLE)
        } else {
            text.bind(this, row, reserve)
        }
        setOnClickFillInIntent(R.id.line, Intent().apply {
            row.occurrence?.let {
                putExtra("eventId", it.id)
                putExtra("begin", it.begin)
                putExtra("end", it.end)
            }
        })
        if (row.occurrence != null) {
            // Fixed arcs match the segment radii. Only the straight part stretches.
            val first = row.position == Position.FIRST || row.position == Position.SINGLE
            val last = row.position == Position.LAST || row.position == Position.SINGLE
            setImageViewResource(R.id.edge_top, if (first) R.drawable.edge_outer else R.drawable.edge_inner)
            setImageViewResource(R.id.edge_bottom, if (last) R.drawable.edge_outer else R.drawable.edge_inner)
            setInt(R.id.edge_top, "setColorFilter", row.color)
            setInt(R.id.edge_bottom, "setColorFilter", row.color)
            setInt(R.id.edge_center, "setBackgroundColor", row.color)
        }
        palette.styleRow(this@entry, this, row, nativeText = text == null)
        setViewVisibility(R.id.stripe, if (row.occurrence == null) View.GONE else View.VISIBLE)
    }
}

class AgendaService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent) = object : RemoteViewsFactory {
        private var rows = listOf<Row>()
        private val id = intent.data!!.lastPathSegment!!.toInt()
        private var palette = WidgetTheme.SYSTEM
        private var text: WidgetText? = null
        override fun onDataSetChanged() {

            palette = applicationContext.widgetTheme(id)
            rows = applicationContext.loadRows(id, markLoaded = true)
            val width = intent.getFloatExtra("widthDp", 250f)
            text = if (width <= 0f || rows.needsCompactText()) null
                   else WidgetText(applicationContext, width)
        }
        override fun getViewAt(position: Int) = rows.getOrNull(position)?.let {
            entry(it, palette, text, intent.getBooleanExtra("writable", false) && position >= rows.size - 2)
        }
        override fun getCount() = rows.size
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 2
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = false
        override fun onCreate() {}
        override fun onDestroy() {}
    }
}

internal fun Occurrence.chooser(): Intent {
    val view = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(Events.CONTENT_URI, id))
        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, end)
    return Intent.createChooser(view, "Öffnen mit")
}

class WidgetClickActivity : android.app.Activity() {
    override fun onCreate(state: android.os.Bundle?) {
        super.onCreate(state)
        val id = intent.getLongExtra("eventId", -1)
        val target = if (id >= 0) {
            Occurrence(id, intent.getLongExtra("begin", 0), intent.getLongExtra("end", 0)).chooser()
        } else {
            Intent(this, MainActivity::class.java).putExtra("agendaId", intent.getIntExtra("agendaId", 0))
        }
        startActivity(target)
        finish()
    }
}
