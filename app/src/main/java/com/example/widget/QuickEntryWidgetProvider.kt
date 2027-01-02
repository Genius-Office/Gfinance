package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import com.example.R
import com.example.domain.LanguageService
import com.example.domain.WidgetConfig
import com.example.domain.WidgetPreferences
import com.example.ui.QuickEntryActivity

class QuickEntryWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val prefs = WidgetPreferences(context)
        val config = prefs.loadConfig()
        updateWidgetsWithSharedBitmap(context, appWidgetManager, appWidgetIds, config)
    }

    companion object {
        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            config: WidgetConfig
        ) {
            LanguageService.initialize(context)
            val bitmap = createWidgetButtonBitmap(config)
            try {
                updateAppWidgetWithBitmap(context, appWidgetManager, appWidgetId, bitmap)
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
            val thisWidget = ComponentName(context, QuickEntryWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget)
            if (appWidgetIds.isEmpty()) return
            val config = WidgetPreferences(context).loadConfig()
            updateWidgetsWithSharedBitmap(context, appWidgetManager, appWidgetIds, config)
        }

        private fun updateWidgetsWithSharedBitmap(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
            config: WidgetConfig
        ) {
            LanguageService.initialize(context)
            val bitmap = createWidgetButtonBitmap(config)
            try {
                for (appWidgetId in appWidgetIds) {
                    updateAppWidgetWithBitmap(context, appWidgetManager, appWidgetId, bitmap)
                }
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }

        private fun updateAppWidgetWithBitmap(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            bitmap: Bitmap
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_floating_quick_entry)
            views.setImageViewBitmap(R.id.widget_button_image, bitmap)
            views.setContentDescription(
                R.id.widget_button_image,
                LanguageService.getLocalizedString(context, R.string.widget_cd_open_quick_entry)
            )

            // Setup intent to launch QuickEntryActivity directly without opening the full app
            val intent = Intent(context, QuickEntryActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("LAUNCH_SOURCE", "HOME_SCREEN_WIDGET")
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_container, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun computeContrastingInk(baseColor: Int, bgAlpha: Int): Int {
            // Keep foreground icon clearly legible even when transparency is low
            val clampedIconAlpha = ((bgAlpha * 0.35f) + 175f).toInt().coerceIn(220, 255)
            // When background is very translucent, bright white with subtle shadow ensures wallpaper legibility
            if (bgAlpha < 115) {
                return Color.argb(clampedIconAlpha, 255, 255, 255)
            }
            val luminance = ColorUtils.calculateLuminance(baseColor)
            return if (luminance > 0.36) {
                // Dark slate ink on bright themes such as NEON_MINT (#00C853)
                Color.argb(clampedIconAlpha, 7, 18, 27)
            } else {
                Color.argb(clampedIconAlpha, 255, 255, 255)
            }
        }

        private fun createWidgetButtonBitmap(config: WidgetConfig): Bitmap {
            val size = 192
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            val cx = size / 2f
            val cy = size / 2f
            val radius = size / 2f - 14f

            // Base theme color (preset or custom) with user-configured transparency
            val baseColor = config.resolvedColorHex.toInt()
            val bgAlpha = (config.transparencyPercent.coerceIn(20, 100) * 255 / 100)

            // Shadow paint (clamped minimum so low-transparency widget still separates from wallpaper)
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((bgAlpha * 0.28f).toInt().coerceIn(36, 75), 0, 0, 0)
                maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx, cy + 4f, radius, shadowPaint)

            val colorWithAlpha = Color.argb(
                bgAlpha,
                Color.red(baseColor),
                Color.green(baseColor),
                Color.blue(baseColor)
            )

            // Floating button background
            val buttonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorWithAlpha
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy, radius, buttonPaint)

            val foregroundInk = computeContrastingInk(baseColor, bgAlpha)
            val isDarkInk = ColorUtils.calculateLuminance(foregroundInk) < 0.2

            // Elevated rim ring (clamped minimum visibility for low transparency)
            val rimAlpha = (bgAlpha * 0.55f).toInt().coerceIn(110, 180)
            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isDarkInk) {
                    Color.argb(rimAlpha, 7, 18, 27)
                } else {
                    Color.argb(rimAlpha, 255, 255, 255)
                }
                style = Paint.Style.STROKE
                strokeWidth = 3.2f
            }
            canvas.drawCircle(cx, cy, radius - 1.6f, rimPaint)

            // Center icon paints with contrasting ink
            val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = foregroundInk
                style = Paint.Style.STROKE
                strokeWidth = 8.5f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                if (!isDarkInk && bgAlpha < 140) {
                    setShadowLayer(4f, 0f, 1.5f, Color.argb(130, 0, 0, 0))
                }
            }

            val iconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = foregroundInk
                style = Paint.Style.FILL
                if (!isDarkInk && bgAlpha < 140) {
                    setShadowLayer(4f, 0f, 1.5f, Color.argb(130, 0, 0, 0))
                }
            }

            when (config.selectedIconId.lowercase()) {
                "plus" -> {
                    val half = 26f
                    canvas.drawLine(cx - half, cy, cx + half, cy, iconPaint)
                    canvas.drawLine(cx, cy - half, cx, cy + half, iconPaint)
                }
                "paid" -> {
                    iconPaint.strokeWidth = 6f
                    val path = Path().apply {
                        moveTo(cx + 14f, cy - 16f)
                        quadTo(cx - 16f, cy - 18f, cx - 14f, cy - 6f)
                        quadTo(cx - 12f, cy + 2f, cx + 12f, cy + 4f)
                        quadTo(cx + 16f, cy + 18f, cx - 14f, cy + 16f)
                    }
                    canvas.drawPath(path, iconPaint)
                    canvas.drawLine(cx, cy - 26f, cx, cy + 26f, iconPaint.apply { strokeWidth = 5f })
                }
                "money" -> {
                    // Coin circle with dollar emblem
                    canvas.drawCircle(cx, cy, 28f, iconPaint.apply { strokeWidth = 5.5f })
                    val sPath = Path().apply {
                        moveTo(cx + 9f, cy - 10f)
                        quadTo(cx - 10f, cy - 12f, cx - 9f, cy - 4f)
                        quadTo(cx - 8f, cy + 1f, cx + 8f, cy + 3f)
                        quadTo(cx + 10f, cy + 12f, cx - 9f, cy + 10f)
                    }
                    canvas.drawPath(sPath, iconPaint.apply { strokeWidth = 4.5f })
                    canvas.drawLine(cx, cy - 17f, cx, cy + 17f, iconPaint.apply { strokeWidth = 4f })
                }
                "wallet" -> {
                    val rect = RectF(cx - 28f, cy - 20f, cx + 28f, cy + 20f)
                    canvas.drawRoundRect(rect, 8f, 8f, iconPaint.apply { strokeWidth = 6f })
                    canvas.drawLine(cx - 28f, cy - 8f, cx + 28f, cy - 8f, iconPaint)
                    val latch = RectF(cx + 12f, cy - 4f, cx + 28f, cy + 8f)
                    canvas.drawRoundRect(latch, 4f, 4f, iconFillPaint)
                }
                "receipt" -> {
                    val path = Path().apply {
                        moveTo(cx - 20f, cy - 28f)
                        lineTo(cx + 20f, cy - 28f)
                        lineTo(cx + 20f, cy + 24f)
                        lineTo(cx + 10f, cy + 20f)
                        lineTo(cx, cy + 24f)
                        lineTo(cx - 10f, cy + 20f)
                        lineTo(cx - 20f, cy + 24f)
                        close()
                    }
                    canvas.drawPath(path, iconPaint.apply { strokeWidth = 5f })
                    canvas.drawLine(cx - 12f, cy - 14f, cx + 12f, cy - 14f, iconPaint.apply { strokeWidth = 4f })
                    canvas.drawLine(cx - 12f, cy - 4f, cx + 12f, cy - 4f, iconPaint)
                    canvas.drawLine(cx - 12f, cy + 6f, cx + 4f, cy + 6f, iconPaint)
                }
                "savings" -> {
                    // Piggy bank body + coin slot + snout + legs + ear
                    val body = RectF(cx - 24f, cy - 12f, cx + 20f, cy + 18f)
                    canvas.drawOval(body, iconPaint.apply { strokeWidth = 5.5f })
                    // Snout
                    val snout = RectF(cx + 18f, cy - 3f, cx + 28f, cy + 9f)
                    canvas.drawRoundRect(snout, 4f, 4f, iconPaint.apply { strokeWidth = 4.5f })
                    // Legs
                    canvas.drawLine(cx - 13f, cy + 16f, cx - 13f, cy + 25f, iconPaint.apply { strokeWidth = 5f })
                    canvas.drawLine(cx + 8f, cy + 16f, cx + 8f, cy + 25f, iconPaint)
                    // Coin above slot
                    canvas.drawCircle(cx - 2f, cy - 24f, 6f, iconFillPaint)
                    // Slot slit on top of back
                    canvas.drawLine(cx - 9f, cy - 11f, cx + 5f, cy - 11f, iconPaint.apply { strokeWidth = 4f })
                    // Eye dot
                    canvas.drawCircle(cx + 10f, cy - 2f, 2.5f, iconFillPaint)
                }
                "card" -> {
                    // Credit card rectangle + magnetic stripe + chip
                    val cardRect = RectF(cx - 30f, cy - 20f, cx + 30f, cy + 20f)
                    canvas.drawRoundRect(cardRect, 7f, 7f, iconPaint.apply { strokeWidth = 5.5f })
                    // Magnetic stripe
                    canvas.drawRect(cx - 29f, cy - 11f, cx + 29f, cy - 4f, iconFillPaint)
                    // Chip & digits indicator
                    val chipRect = RectF(cx - 21f, cy + 3f, cx - 9f, cy + 12f)
                    canvas.drawRoundRect(chipRect, 2.5f, 2.5f, iconFillPaint)
                    canvas.drawLine(cx + 2f, cy + 8f, cx + 21f, cy + 8f, iconPaint.apply { strokeWidth = 4.5f })
                }
                "bank" -> {
                    val roof = Path().apply {
                        moveTo(cx - 28f, cy - 10f)
                        lineTo(cx, cy - 26f)
                        lineTo(cx + 28f, cy - 10f)
                        close()
                    }
                    canvas.drawPath(roof, iconFillPaint)
                    canvas.drawLine(cx - 18f, cy - 6f, cx - 18f, cy + 16f, iconPaint.apply { strokeWidth = 5f })
                    canvas.drawLine(cx, cy - 6f, cx, cy + 16f, iconPaint)
                    canvas.drawLine(cx + 18f, cy - 6f, cx + 18f, cy + 16f, iconPaint)
                    canvas.drawLine(cx - 26f, cy + 18f, cx + 26f, cy + 18f, iconPaint.apply { strokeWidth = 6f })
                }
                "growth" -> {
                    val path = Path().apply {
                        moveTo(cx - 24f, cy + 16f)
                        lineTo(cx - 8f, cy + 4f)
                        lineTo(cx + 4f, cy + 12f)
                        lineTo(cx + 24f, cy - 12f)
                    }
                    canvas.drawPath(path, iconPaint.apply { strokeWidth = 6f })
                    canvas.drawLine(cx + 12f, cy - 12f, cx + 24f, cy - 12f, iconPaint)
                    canvas.drawLine(cx + 24f, cy, cx + 24f, cy - 12f, iconPaint)
                }
                "shopping" -> {
                    val bag = RectF(cx - 22f, cy - 8f, cx + 22f, cy + 24f)
                    canvas.drawRoundRect(bag, 6f, 6f, iconPaint.apply { strokeWidth = 5.5f })
                    val handle = Path().apply {
                        moveTo(cx - 12f, cy - 8f)
                        quadTo(cx - 12f, cy - 24f, cx, cy - 24f)
                        quadTo(cx + 12f, cy - 24f, cx + 12f, cy - 8f)
                    }
                    canvas.drawPath(handle, iconPaint)
                }
                "grocery" -> {
                    // Shopping cart
                    val cartPath = Path().apply {
                        moveTo(cx - 28f, cy - 20f)
                        lineTo(cx - 18f, cy - 20f)
                        lineTo(cx - 10f, cy + 10f)
                        lineTo(cx + 22f, cy + 10f)
                        lineTo(cx + 28f, cy - 12f)
                        lineTo(cx - 15f, cy - 12f)
                    }
                    canvas.drawPath(cartPath, iconPaint.apply { strokeWidth = 5.5f })
                    canvas.drawCircle(cx - 6f, cy + 22f, 5f, iconFillPaint)
                    canvas.drawCircle(cx + 17f, cy + 22f, 5f, iconFillPaint)
                }
                "dining", "restaurant" -> {
                    // Fork on left (handle + 3 tines)
                    canvas.drawLine(cx - 13f, cy - 4f, cx - 13f, cy + 24f, iconPaint.apply { strokeWidth = 5.5f })
                    canvas.drawLine(cx - 20f, cy - 24f, cx - 20f, cy - 6f, iconPaint.apply { strokeWidth = 4f })
                    canvas.drawLine(cx - 13f, cy - 24f, cx - 13f, cy - 6f, iconPaint)
                    canvas.drawLine(cx - 6f, cy - 24f, cx - 6f, cy - 6f, iconPaint)
                    canvas.drawLine(cx - 20f, cy - 6f, cx - 6f, cy - 6f, iconPaint)
                    // Knife on right
                    canvas.drawLine(cx + 13f, cy - 24f, cx + 13f, cy + 24f, iconPaint.apply { strokeWidth = 5.5f })
                    val blade = Path().apply {
                        moveTo(cx + 13f, cy - 24f)
                        quadTo(cx + 24f, cy - 14f, cx + 19f, cy - 1f)
                        lineTo(cx + 13f, cy - 1f)
                        close()
                    }
                    canvas.drawPath(blade, iconFillPaint)
                }
                "coffee" -> {
                    val cup = RectF(cx - 18f, cy - 12f, cx + 12f, cy + 18f)
                    canvas.drawRoundRect(cup, 6f, 6f, iconPaint.apply { strokeWidth = 5.5f })
                    val handle = Path().apply {
                        moveTo(cx + 12f, cy - 6f)
                        quadTo(cx + 26f, cy, cx + 12f, cy + 10f)
                    }
                    canvas.drawPath(handle, iconPaint)
                    canvas.drawLine(cx - 22f, cy + 22f, cx + 18f, cy + 22f, iconPaint.apply { strokeWidth = 4.5f })
                }
                "car" -> {
                    val path = Path().apply {
                        moveTo(cx - 24f, cy + 6f)
                        lineTo(cx - 18f, cy - 6f)
                        lineTo(cx - 8f, cy - 16f)
                        lineTo(cx + 12f, cy - 16f)
                        lineTo(cx + 22f, cy - 4f)
                        lineTo(cx + 26f, cy + 8f)
                        close()
                    }
                    canvas.drawPath(path, iconPaint.apply { strokeWidth = 5.5f })
                    canvas.drawCircle(cx - 14f, cy + 12f, 6f, iconFillPaint)
                    canvas.drawCircle(cx + 14f, cy + 12f, 6f, iconFillPaint)
                }
                "flight" -> {
                    // Airplane silhouette
                    val plane = Path().apply {
                        moveTo(cx, cy - 28f)
                        lineTo(cx + 5f, cy - 20f)
                        lineTo(cx + 5f, cy - 6f)
                        lineTo(cx + 28f, cy + 6f)
                        lineTo(cx + 28f, cy + 12f)
                        lineTo(cx + 5f, cy + 5f)
                        lineTo(cx + 5f, cy + 18f)
                        lineTo(cx + 13f, cy + 23f)
                        lineTo(cx + 13f, cy + 28f)
                        lineTo(cx, cy + 24f)
                        lineTo(cx - 13f, cy + 28f)
                        lineTo(cx - 13f, cy + 23f)
                        lineTo(cx - 5f, cy + 18f)
                        lineTo(cx - 5f, cy + 5f)
                        lineTo(cx - 28f, cy + 12f)
                        lineTo(cx - 28f, cy + 6f)
                        lineTo(cx - 5f, cy - 6f)
                        lineTo(cx - 5f, cy - 20f)
                        close()
                    }
                    canvas.drawPath(plane, iconFillPaint)
                }
                "fitness" -> {
                    // Dumbbell: center bar + inner/outer plates on both ends
                    canvas.drawLine(cx - 16f, cy, cx + 16f, cy, iconPaint.apply { strokeWidth = 6.5f })
                    // Left weight plates
                    canvas.drawRoundRect(RectF(cx - 23f, cy - 18f, cx - 15f, cy + 18f), 3f, 3f, iconFillPaint)
                    canvas.drawRoundRect(RectF(cx - 31f, cy - 12f, cx - 25f, cy + 12f), 3f, 3f, iconFillPaint)
                    // Right weight plates
                    canvas.drawRoundRect(RectF(cx + 15f, cy - 18f, cx + 23f, cy + 18f), 3f, 3f, iconFillPaint)
                    canvas.drawRoundRect(RectF(cx + 25f, cy - 12f, cx + 31f, cy + 12f), 3f, 3f, iconFillPaint)
                }
                "home" -> {
                    // Roof + house body + centered door
                    val roof = Path().apply {
                        moveTo(cx - 28f, cy - 2f)
                        lineTo(cx, cy - 26f)
                        lineTo(cx + 28f, cy - 2f)
                    }
                    canvas.drawPath(roof, iconPaint.apply { strokeWidth = 6.5f })
                    val walls = Path().apply {
                        moveTo(cx - 20f, cy - 6f)
                        lineTo(cx - 20f, cy + 22f)
                        lineTo(cx + 20f, cy + 22f)
                        lineTo(cx + 20f, cy - 6f)
                    }
                    canvas.drawPath(walls, iconPaint.apply { strokeWidth = 5.5f })
                    val door = RectF(cx - 7f, cy + 4f, cx + 7f, cy + 22f)
                    canvas.drawRoundRect(door, 3f, 3f, iconFillPaint)
                }
                "gaming" -> {
                    // Gamepad body + D-pad + action buttons
                    val pad = RectF(cx - 30f, cy - 14f, cx + 30f, cy + 16f)
                    canvas.drawRoundRect(pad, 15f, 15f, iconPaint.apply { strokeWidth = 5.5f })
                    // D-pad on left
                    canvas.drawLine(cx - 20f, cy + 1f, cx - 8f, cy + 1f, iconPaint.apply { strokeWidth = 4.5f })
                    canvas.drawLine(cx - 14f, cy - 5f, cx - 14f, cy + 7f, iconPaint)
                    // Action buttons on right
                    canvas.drawCircle(cx + 16f, cy - 3f, 3.8f, iconFillPaint)
                    canvas.drawCircle(cx + 10f, cy + 4f, 3.8f, iconFillPaint)
                    canvas.drawCircle(cx + 22f, cy + 4f, 3.8f, iconFillPaint)
                }
                "fastfood" -> {
                    // Burger: domed top bun, patty line, bottom bun
                    val topBun = RectF(cx - 24f, cy - 20f, cx + 24f, cy + 4f)
                    canvas.drawArc(topBun, 180f, 180f, true, iconFillPaint)
                    // Patty wave/bar
                    canvas.drawLine(cx - 26f, cy + 3f, cx + 26f, cy + 3f, iconPaint.apply { strokeWidth = 6f })
                    // Bottom bun
                    val bottomBun = RectF(cx - 23f, cy + 10f, cx + 23f, cy + 20f)
                    canvas.drawRoundRect(bottomBun, 5f, 5f, iconFillPaint)
                }
                else -> {
                    val half = 26f
                    canvas.drawLine(cx - half, cy, cx + half, cy, iconPaint)
                    canvas.drawLine(cx, cy - half, cx, cy + half, iconPaint)
                }
            }

            return bitmap
        }
    }
}
