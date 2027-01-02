@file:Suppress("DEPRECATION")
package com.example.ai_agenda_widget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.PackageManager
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import org.json.JSONObject

class MainActivity : FlutterActivity() {
    private val configuring get() = intent.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
    private val widgetId get() = intent.getIntExtra(if (configuring)
        AppWidgetManager.EXTRA_APPWIDGET_ID else "agendaId", 0)
    private var pending: MethodChannel.Result? = null
    private var export: String? = null
    private val permission = Manifest.permission.READ_CALENDAR

    override fun onResume() {
        super.onResume()
        applicationContext.refreshStaleWidgets()
    }

    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        // Android may still be binding the collection service after finish().
        val app = applicationContext
        val manager = AppWidgetManager.getInstance(app)
        fun valid() = widgetId > 0 && manager.getAppWidgetInfo(widgetId)?.provider ==
            ComponentName(this, AgendaWidget::class.java)
        MethodChannel(engine.dartExecutor.binaryMessenger,"agenda").setMethodCallHandler { call, result ->
            try {
                when (call.method) {
                    "init" -> {
                        require(widgetId == 0 && !configuring || valid())
                        result.success(mapOf("configure" to configuring, "widget" to valid(),
                            "palette" to systemPalette(),
                            "allowed" to (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED),
                            "config" to settings().getString(widgetId.toString(),null)))
                    }
                    "palette" -> result.success(systemPalette())
                    "permission" -> {
                        pending = result
                        requestPermissions(arrayOf(permission),100)
                    }
                    "openEvent" -> {
                        fun value(key: String) = requireNotNull(call.argument<Number>(key)).toLong()
                        startActivity(Occurrence(value("eventId"), value("begin"), value("end")).chooser())
                        result.success(null)
                    }
                    "addEvent" -> {
                        startActivity(newEventChooser())
                        result.success(null)
                    }
                    "calendars" -> background(result) { calendars() }
                    "events" -> background(result) { agenda(JSONObject(call.arguments as String)) }
                    "save" -> {
                        require(widgetId == 0 && !configuring || valid())
                        settings().edit().remove("section$widgetId").putString(widgetId.toString(),call.arguments as String).apply()
                        val id = widgetId
                        val close = configuring
                        background(result, onSuccess = {
                            if (close) {
                                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                                finish()
                            }
                        }) {
                            if (id > 0) updateAgenda(app, id)
                            true
                        }
                    }
                    "import","export" -> {
                        export = call.arguments as String?
                        pending = result
                        val file = Intent(if (export == null) Intent.ACTION_OPEN_DOCUMENT else Intent.ACTION_CREATE_DOCUMENT)
                        file.addCategory(Intent.CATEGORY_OPENABLE)
                        file.type = if (export == null) "*/*" else "application/json"
                        if (export != null) file.putExtra(Intent.EXTRA_TITLE,"VibeAgenda.json")
                        startActivityForResult(file,101)
                    }
                    "settings" -> {
                        startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:$packageName")))
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            } catch (e: Exception) { result.error("agenda",e.message,null) }
        }
    }

    private fun background(result: MethodChannel.Result, onSuccess: () -> Unit = {}, block: () -> Any) {
        Thread {
            try {
                val value = block()
                runOnUiThread {
                    result.success(value)
                    onSuccess()
                }
            } catch (e: Exception) { runOnUiThread { result.error("agenda",e.message,null) } }
        }.start()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if (code == 100) {
            pending?.success(results.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            pending = null
        }
    }

    override fun onActivityResult(code: Int, status: Int, data: Intent?) {
        super.onActivityResult(code,status,data)
        if (code != 101) return
        val result = pending ?: return
        pending = null
        val uri = data?.data
        val content = export
        if (status != RESULT_OK || uri == null) return result.success(null)
        background(result) {
            if (content == null) contentResolver.openInputStream(uri)!!.use { input ->
                val bytes = ByteArray(262145)
                var size = 0
                while (size < bytes.size) {
                    val count = input.read(bytes,size,bytes.size-size)
                    if (count < 0) break
                    size += count
                }
                require(size < bytes.size)
                String(bytes,0,size,Charsets.UTF_8)
            } else {
                contentResolver.openOutputStream(uri,"wt")!!.use { it.write(content.toByteArray()) }
                true
            }
        }
    }
}
