package com.example.photowidgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class PhotoWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(ctx, mgr, it) }
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, newOptions: Bundle) {
        update(ctx, mgr, id) // перерисовать под новый размер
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

        fun schedule(ctx: Context, id: Int) {
            cancel(ctx, id)
            val minutes = Store.interval(ctx, id)
            if (minutes <= 0) return
            val ms = minutes * 60_000L
            ctx.getSystemService(AlarmManager::class.java).setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + ms, ms, autoPi(ctx, id))
        }

        fun update(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val v = RemoteViews(ctx.packageName, R.layout.widget_photo)
            val photos = Store.photos(ctx, id)
            var shown = false

            if (photos.isNotEmpty()) {
                val name = photos[Store.index(ctx, id) % photos.size]
                BitmapFactory.decodeFile(File(Store.dir(ctx), name).path)?.let { src ->
                    val (w, h) = targetSize(ctx, mgr, id)
                    v.setImageViewBitmap(R.id.img, render(src, w, h, Store.shape(ctx, id), Store.fill(ctx, id)))
                    shown = true
                }
            }
            v.setViewVisibility(R.id.img, if (shown) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.empty, if (shown) View.GONE else View.VISIBLE)

            val cap = Store.caption(ctx, id)
            v.setViewVisibility(R.id.caption, if (cap.isBlank() || !shown) View.GONE else View.VISIBLE)
            v.setTextViewText(R.id.caption, cap)

            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            val next = Intent(ctx, PhotoWidget::class.java).apply {
                action = ACTION_NEXT
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                data = Uri.parse("widget://next/$id")
            }
            val nextPi = PendingIntent.getBroadcast(ctx, id, next, flags)
            v.setOnClickPendingIntent(R.id.img, nextPi)
            v.setOnClickPendingIntent(R.id.caption, nextPi)

            val cfg = Intent(ctx, MainActivity::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                data = Uri.parse("widget://config/$id")
            }
            val cfgPi = PendingIntent.getActivity(ctx, id, cfg, flags)
            v.setOnClickPendingIntent(R.id.gear, cfgPi)
            v.setOnClickPendingIntent(R.id.empty, cfgPi)

            mgr.updateAppWidget(id, v)
        }

        /** Реальный размер виджета на экране в пикселях (с ограничением по памяти). */
        private fun targetSize(ctx: Context, mgr: AppWidgetManager, id: Int): Pair<Int, Int> {
            val o = mgr.getAppWidgetOptions(id)
            val land = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            var wDp = o.getInt(if (land) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            var hDp = o.getInt(if (land) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            if (wDp <= 0 || hDp <= 0) { wDp = 250; hDp = 250 }
            val d = ctx.resources.displayMetrics.density
            var w = (wDp * d).toInt()
            var h = (hDp * d).toInt()
            val px = w.toFloat() * h
            val cap = 1_500_000f
            if (px > cap) { val s = sqrt(cap / px); w = (w * s).toInt(); h = (h * s).toInt() }
            return w.coerceAtLeast(1) to h.coerceAtLeast(1)
        }

        private fun render(src: Bitmap, wIn: Int, hIn: Int, shape: Int, fill: Boolean): Bitmap {
            var w = wIn
            var h = hIn
            if (shape == 2) { val s = min(w, h); w = s; h = s }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
            val r = min(w, h) * 0.07f
            when (shape) {
                2 -> c.drawOval(rect, p)
                1 -> c.drawRoundRect(rect, r, r, p)
                else -> c.drawRect(rect, p)
            }
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            val sx = w.toFloat() / src.width
            val sy = h.toFloat() / src.height
            val scale = if (fill) max(sx, sy) else min(sx, sy)
            val dw = src.width * scale
            val dh = src.height * scale
            val l = (w - dw) / 2f
            val t = (h - dh) / 2f
            c.drawBitmap(src, null, RectF(l, t, l + dw, t + dh), p)
            return out
        }
    }
}
