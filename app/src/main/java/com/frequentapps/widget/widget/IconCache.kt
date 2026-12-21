package com.frequentapps.widget.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import java.io.ByteArrayOutputStream

/**
 * Caches rendered 128x128 ARGB_8888 app icons and compact 84x84 PNG byte arrays
 * for both RemoteViewsFactory and static non-scrollable RemoteViews grids.
 */
object IconCache {

    private const val ICON_PX = 128
    private const val STATIC_ICON_PX = 84
    private val cache = LruCache<String, Bitmap>(64)
    private val pngCache = LruCache<String, ByteArray>(80)

    fun getIcon(context: Context, packageName: String): Bitmap {
        cache.get(packageName)?.let { return it }

        val drawable: Drawable = runCatching {
            context.packageManager.getApplicationIcon(packageName)
        }.getOrElse {
            context.packageManager.defaultActivityIcon
        }

        val bitmap = drawableToBitmap(drawable, ICON_PX)
        cache.put(packageName, bitmap)
        return bitmap
    }

    fun getIconPngBytes(context: Context, packageName: String): ByteArray {
        pngCache.get(packageName)?.let { return it }

        val full = getIcon(context, packageName)
        val scaled = if (full.width == STATIC_ICON_PX && full.height == STATIC_ICON_PX) {
            full
        } else {
            Bitmap.createScaledBitmap(full, STATIC_ICON_PX, STATIC_ICON_PX, true)
        }
        val out = ByteArrayOutputStream(2048)
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        scaled.compress(format, 85, out)
        val bytes = out.toByteArray()
        pngCache.put(packageName, bytes)
        return bytes
    }

    fun evict(packageName: String) {
        cache.remove(packageName)
        pngCache.remove(packageName)
    }

    fun clear() {
        cache.evictAll()
        pngCache.evictAll()
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val src = drawable.bitmap
            if (src.width == sizePx && src.height == sizePx) {
                return src
            }
            return Bitmap.createScaledBitmap(src, sizePx, sizePx, true)
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }
}
