package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.widget.RemoteViews
import com.example.R
import com.example.domain.WidgetConfig
import com.example.domain.WidgetPreferences
import com.example.ui.QuickEntryActivity

class QuickEntryWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val prefs = WidgetPreferences(context)
        val config = prefs.loadConfig()

        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId, config)
        }
    }

    companion object {
        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            config: WidgetConfig
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_floating_quick_entry)

            // Generate customized floating green button bitmap based on user preferences
            val bitmap = createWidgetButtonBitmap(config)
            views.setImageViewBitmap(R.id.widget_button_image, bitmap)

            // Setup intent to launch QuickEntryActivity directly without opening the full app
            val intent = Intent(context, QuickEntryActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("LAUNCH_SOURCE", "HOME_SCREEN_WIDGET")
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_container, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
            val thisWidget = ComponentName(context, QuickEntryWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget)
            val config = WidgetPreferences(context).loadConfig()

            for (appWidgetId in appWidgetIds) {
                updateAppWidget(context, appWidgetManager, appWidgetId, config)
            }
        }

        private fun createWidgetButtonBitmap(config: WidgetConfig): Bitmap {
            val size = 192
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            val cx = size / 2f
            val cy = size / 2f
            val radius = size / 2f - 14f

            // Shadow paint
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(60, 0, 0, 0)
                maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx, cy + 4f, radius, shadowPaint)

            // Base green color with user-configured transparency
            val baseColor = config.colorTheme.hexColor.toInt()
            val alpha = (config.transparencyPercent.coerceIn(20, 100) * 255 / 100)
            val colorWithAlpha = Color.argb(
                alpha,
                Color.red(baseColor),
                Color.green(baseColor),
                Color.blue(baseColor)
            )

            // Floating Button background
            val buttonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorWithAlpha
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy, radius, buttonPaint)

            // Subtle elevated rim ring
            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((alpha * 0.4f).toInt(), 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = 3f
            }
            canvas.drawCircle(cx, cy, radius - 1.5f, rimPaint)

            // Center icon paint
            val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 9f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            val iconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }

            // Draw icon based on selected icon ID
            when (config.selectedIconId.lowercase()) {
                "plus" -> {
                    val half = 26f
                    canvas.drawLine(cx - half, cy, cx + half, cy, iconPaint)
                    canvas.drawLine(cx, cy - half, cx, cy + half, iconPaint)
                }
                "paid", "money" -> {
                    // Currency dollar symbol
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
                "bank" -> {
                    // Pediment roof
                    val roof = Path().apply {
                        moveTo(cx - 28f, cy - 10f)
                        lineTo(cx, cy - 26f)
                        lineTo(cx + 28f, cy - 10f)
                        close()
                    }
                    canvas.drawPath(roof, iconFillPaint)
                    // Pillars
                    canvas.drawLine(cx - 18f, cy - 6f, cx - 18f, cy + 16f, iconPaint.apply { strokeWidth = 5f })
                    canvas.drawLine(cx, cy - 6f, cx, cy + 16f, iconPaint)
                    canvas.drawLine(cx + 18f, cy - 6f, cx + 18f, cy + 16f, iconPaint)
                    // Base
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
                    // Arrow head
                    canvas.drawLine(cx + 12f, cy - 12f, cx + 24f, cy - 12f, iconPaint)
                    canvas.drawLine(cx + 24f, cy, cx + 24f, cy - 12f, iconPaint)
                }
                "shopping", "grocery" -> {
                    val bag = RectF(cx - 22f, cy - 8f, cx + 22f, cy + 24f)
                    canvas.drawRoundRect(bag, 6f, 6f, iconPaint.apply { strokeWidth = 5f })
                    val handle = Path().apply {
                        moveTo(cx - 12f, cy - 8f)
                        quadTo(cx - 12f, cy - 24f, cx, cy - 24f)
                        quadTo(cx + 12f, cy - 24f, cx + 12f, cy - 8f)
                    }
                    canvas.drawPath(handle, iconPaint)
                }
                "dining", "restaurant" -> {
                    // Fork & Knife
                    canvas.drawLine(cx - 12f, cy - 22f, cx - 12f, cy + 22f, iconPaint.apply { strokeWidth = 5f })
                    canvas.drawLine(cx - 18f, cy - 22f, cx - 6f, cy - 22f, iconPaint.apply { strokeWidth = 3f })
                    canvas.drawLine(cx + 12f, cy - 22f, cx + 12f, cy + 22f, iconPaint.apply { strokeWidth = 5f })
                    val knifeBlade = Path().apply {
                        moveTo(cx + 12f, cy - 22f)
                        quadTo(cx + 20f, cy - 10f, cx + 12f, cy - 2f)
                    }
                    canvas.drawPath(knifeBlade, iconPaint.apply { strokeWidth = 3f })
                }
                "coffee" -> {
                    val cup = RectF(cx - 18f, cy - 12f, cx + 12f, cy + 18f)
                    canvas.drawRoundRect(cup, 6f, 6f, iconPaint.apply { strokeWidth = 5f })
                    // Handle
                    val handle = Path().apply {
                        moveTo(cx + 12f, cy - 6f)
                        quadTo(cx + 26f, cy, cx + 12f, cy + 10f)
                    }
                    canvas.drawPath(handle, iconPaint)
                    // Saucer
                    canvas.drawLine(cx - 22f, cy + 22f, cx + 18f, cy + 22f, iconPaint.apply { strokeWidth = 4f })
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
                    canvas.drawPath(path, iconPaint.apply { strokeWidth = 5f })
                    canvas.drawCircle(cx - 14f, cy + 12f, 6f, iconFillPaint)
                    canvas.drawCircle(cx + 14f, cy + 12f, 6f, iconFillPaint)
                }
                else -> {
                    // Default universal Plus
                    val half = 26f
                    canvas.drawLine(cx - half, cy, cx + half, cy, iconPaint)
                    canvas.drawLine(cx, cy - half, cx, cy + half, iconPaint)
                }
            }

            return bitmap
        }
    }
}
