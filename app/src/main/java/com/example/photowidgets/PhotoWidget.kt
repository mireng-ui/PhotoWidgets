package com.example.photowidgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.os.SystemClock
import android.content.ComponentName
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import java.io.File

class PhotoWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(ctx, mgr, it) }
    }

    override fun onDeleted(ctx: Context, ids: IntArray) {
        ids.forEach { cancel(ctx, it); Store.delete(ctx, it) }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val mgr = AppWidgetManager.getInstance(ctx)
            mgr.getAppWidgetIds(ComponentName(ctx, PhotoWidget::class.java)).forEach { schedule(ctx, it) }
            return
        }
        if (intent.action == ACTION_NEXT || intent.action == ACTION_AUTO) {
            val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                Store.setIndex(ctx, id, Store.index(ctx, id) + 1)
                update(ctx, AppWidgetManager.getInstance(ctx), id)
            }
        }
    }

    companion object {
        const val ACTION_NEXT = "com.example.photowidgets.NEXT"
        const val ACTION_AUTO = "com.example.photowidgets.AUTO"

        private fun autoPi(ctx: Context, id: Int): PendingIntent {
            val i = Intent(ctx, PhotoWidget::class.java).apply {
                action = ACTION_AUTO
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                data = Uri.parse("widget://auto/$id")
            }
            return PendingIntent.getBroadcast(ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        fun cancel(ctx: Context, id: Int) {
            ctx.getSystemService(AlarmManager::class.java).cancel(autoPi(ctx, id))
        }

        /** Запускает/останавливает автосмену по интервалу, выбранному в настройках. */
        fun schedule(ctx: Context, id: Int) {
            cancel(ctx, id)
            val min = Store.interval(ctx, id)
            if (min <= 0) return
            val ms = min * 60_000L
            ctx.getSystemService(AlarmManager::class.java).setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + ms, ms, autoPi(ctx, id))
        }

        fun update(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val v = RemoteViews(ctx.packageName, R.layout.widget_photo)
            val photos = Store.photos(ctx, id)
            var shown = false

            if (photos.isNotEmpty()) {
                val name = photos[Store.index(ctx, id) % photos.size]
                BitmapFactory.decodeFile(File(Store.dir(ctx), name).path)?.let { bmp ->
                    v.setImageViewBitmap(R.id.img, if (Store.rounded(ctx, id)) round(bmp) else bmp)
                    shown = true
                }
            }
            v.setViewVisibility(R.id.img, if (shown) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.empty, if (shown) View.GONE else View.VISIBLE)

            val cap = Store.caption(ctx, id)
            v.setViewVisibility(R.id.caption, if (cap.isBlank() || !shown) View.GONE else View.VISIBLE)
            v.setTextViewText(R.id.caption, cap)

            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            // Тап по фото — следующее фото
            val next = Intent(ctx, PhotoWidget::class.java).apply {
                action = ACTION_NEXT
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                data = Uri.parse("widget://next/$id")
            }
            val nextPi = PendingIntent.getBroadcast(ctx, id, next, flags)
            v.setOnClickPendingIntent(R.id.img, nextPi)
            v.setOnClickPendingIntent(R.id.caption, nextPi)

            // Шестерёнка — настройки этого виджета
            val cfg = Intent(ctx, MainActivity::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                data = Uri.parse("widget://config/$id")
            }
            val cfgPi = PendingIntent.getActivity(ctx, id, cfg, flags)
            v.setOnClickPendingIntent(R.id.gear, cfgPi)
            v.setOnClickPendingIntent(R.id.empty, cfgPi)

            mgr.updateAppWidget(id, v)
        }

        private fun round(src: Bitmap): Bitmap {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val r = minOf(src.width, src.height) * 0.08f
            c.drawRoundRect(RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()), r, r, p)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            c.drawBitmap(src, 0f, 0f, p)
            return out
        }
    }
}
