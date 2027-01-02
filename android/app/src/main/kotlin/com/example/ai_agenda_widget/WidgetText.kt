package com.example.ai_agenda_widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import java.io.ByteArrayOutputStream
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.roundToInt

// The launcher inflates RemoteViews in its own process. Draw the glyphs here
// and let the launcher tint their alpha masks using the current widget theme.
internal class WidgetText(context: Context, private val widthDp: Float) {
    private val metrics = android.util.DisplayMetrics().apply { setTo(context.resources.displayMetrics) }
    private val regular: Typeface
    private val semibold: Typeface

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            fun font(weight: Int) = Typeface.Builder(context.assets, FONT)
                .setFontVariationSettings("'wght' $weight").build()
                ?: Typeface.createFromAsset(context.assets, FONT)
            regular = font(400)
            semibold = font(600)
        } else {
            regular = Typeface.createFromAsset(context.assets, FONT)
            semibold = Typeface.create(regular, Typeface.BOLD)
        }
    }

    fun bind(views: RemoteViews, row: Row, reserveDp: Int) {
        // Round each margin separately, just as Android's XML inflater does.
        fun px(dp: Int) = (dp * metrics.density).roundToInt()
        val panel = if (Build.VERSION.SDK_INT < 31) 2 * px(6) else 0
        val inset = panel + 2 * px(8) + px(10) + if (row.occurrence != null) px(5) + px(11) else 0
        val width = ((widthDp * metrics.density).roundToInt() - inset).coerceAtLeast(1)
        val wrapWidth = (width - px(reserveDp) - if (row.heading) 2 * px(12) else 0).coerceAtLeast(1)
        views.setContentDescription(R.id.line,
            listOf(row.time, row.title, row.range).filter { it.isNotBlank() }.joinToString(", "))

        // Bind all three slots on every reuse, including absent fields.
        fun field(id: Int, label: String, sp: Int, face: Typeface) {
            val icon = if (label.isEmpty()) null else render(label, sp, face, width, wrapWidth, row.heading)
            views.setImageViewIcon(id, icon)
            views.setViewVisibility(id, if (icon == null) View.GONE else View.VISIBLE)
        }
        field(R.id.title, row.title, 16, semibold)
        field(R.id.time, row.time, 12, semibold)
        field(R.id.range, row.range, 14, regular)
    }

    private fun render(text: String, sp: Int, font: Typeface, width: Int, wrapWidth: Int, heading: Boolean): Icon {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = font
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), metrics)
        }
        // Use the entire content width so short labels keep their natural size.
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, wrapWidth)
            .setMaxLines((1024 / paint.fontSpacing).toInt().coerceAtLeast(1))
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .setIncludePad(true)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .build()
        // A data icon carries its own pixels across process boundaries instead
        // of referring to an index in the shared RemoteViews bitmap cache.
        val imageWidth = if (heading) {
            kotlin.math.ceil(Layout.getDesiredWidth(text, paint)).toInt().coerceIn(1, wrapWidth)
        } else width
        val bitmap = Bitmap.createBitmap(imageWidth, layout.height, Bitmap.Config.ARGB_8888)
        return try {
            layout.draw(Canvas(bitmap))
            val output = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
            val bytes = output.toByteArray()
            Icon.createWithData(bytes, 0, bytes.size)
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val FONT = "flutter_assets/assets/fonts/NunitoSans.ttf"
    }
}
