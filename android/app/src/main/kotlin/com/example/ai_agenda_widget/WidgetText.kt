package com.example.ai_agenda_widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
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
    private val metrics = context.resources.displayMetrics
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
        val inset = panel + 2 * px(8) + px(5) + px(11) + px(10)
        val width = ((widthDp * metrics.density).roundToInt() - inset - px(reserveDp))
            .coerceAtLeast(1)
        views.setViewPadding(R.id.details, 0, 0, px(reserveDp), 0)
        views.setContentDescription(R.id.line,
            listOf(row.time, row.title, row.range).filter { it.isNotBlank() }.joinToString(", "))
        views.setImageViewBitmap(R.id.title, render(row.title, 16, semibold, width))
        if (row.time.isNotEmpty()) {
            views.setImageViewBitmap(R.id.time, render(row.time, 12, semibold, width))
        }
        views.setViewVisibility(R.id.range, if (row.range.isEmpty()) View.GONE else View.VISIBLE)
        if (row.range.isNotEmpty()) {
            views.setImageViewBitmap(R.id.range, render(row.range, 14, regular, width))
        }
    }

    private fun render(text: String, sp: Int, font: Typeface, width: Int): Bitmap {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = font
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), metrics)
        }
        // Use the entire content width so short labels keep their natural size.
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setMaxLines((1024 / paint.fontSpacing).toInt().coerceAtLeast(1))
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .setIncludePad(true)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .build()
        return Bitmap.createBitmap(metrics, width, layout.height, Bitmap.Config.ALPHA_8).also {
            layout.draw(Canvas(it))
        }
    }

    private companion object {
        const val FONT = "flutter_assets/assets/fonts/NunitoSans.ttf"
    }
}
