package com.frequentapps.widget.drawer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache

/**
 * Renders Microsoft Launcher-style 2x2 mini-icon folder badges for drawer folders.
 */
object FolderIconRenderer {

    private val bitmapCache = LruCache<String, Bitmap>(32)

    fun clearCache() {
        bitmapCache.evictAll()
    }

    fun render(
        context: Context,
        memberApps: List<DrawerApp>,
        repo: AppDrawerRepository,
        sizePx: Int
    ): Drawable {
        val safeSize = sizePx.coerceAtLeast(48)
        val topApps = memberApps.take(4)
        val cacheKey = "$safeSize:${topApps.joinToString(",") { it.key }}"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x3DFFFFFF
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x33FFFFFF
            style = Paint.Style.STROKE
            strokeWidth = safeSize * 0.02f
        }

        val radius = safeSize * 0.24f
        val rect = RectF(1f, 1f, safeSize - 1f, safeSize - 1f)
        canvas.drawRoundRect(rect, radius, radius, bgPaint)
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        val pad = (safeSize * 0.16f).toInt()
        val gap = (safeSize * 0.08f).toInt()
        val miniSize = ((safeSize - pad * 2 - gap) / 2).coerceAtLeast(8)

        for (i in topApps.indices) {
            val col = i % 2
            val row = i / 2
            val left = pad + col * (miniSize + gap)
            val top = pad + row * (miniSize + gap)
            val icon = repo.getIcon(topApps[i])
            val copy = icon.constantState?.newDrawable(context.resources)?.mutate()
            if (copy != null) {
                copy.setBounds(left, top, left + miniSize, top + miniSize)
                copy.draw(canvas)
            } else {
                val prevBounds = Rect(icon.bounds)
                try {
                    icon.setBounds(left, top, left + miniSize, top + miniSize)
                    icon.draw(canvas)
                } finally {
                    icon.bounds = prevBounds
                }
            }
        }

        bitmapCache.put(cacheKey, bitmap)
        return BitmapDrawable(context.resources, bitmap)
    }
}
