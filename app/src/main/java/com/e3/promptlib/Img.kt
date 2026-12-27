package com.e3.promptlib

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

object Img {
    private val cache = object : LruCache<String, Bitmap>(40 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun cached(data: String): ImageBitmap? = cache.get(data)?.asImageBitmap()

    fun decode(data: String): ImageBitmap? {
        val hit = cache.get(data)
        if (hit != null) return hit.asImageBitmap()
        return try {
            val comma = data.indexOf(',')
            val raw = Base64.decode(if (comma >= 0) data.substring(comma + 1) else data, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
            if (bmp == null) null else {
                cache.put(data, bmp)
                bmp.asImageBitmap()
            }
        } catch (e: Exception) {
            null
        }
    }

    fun encode(b: Bitmap): String {
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, 82, out)
        return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** Carga una foto de la galería respetando la rotación EXIF y limitando su tamaño. */
    fun load(ctx: Context, uri: Uri, maxDim: Int = 1600): Bitmap? {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            var orientation = ExifInterface.ORIENTATION_NORMAL
            try {
                ctx.contentResolver.openInputStream(uri)?.use {
                    orientation = ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                }
            } catch (_: Exception) {
            }
            val m = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
                else -> return bmp
            }
            return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        } catch (e: Throwable) {
            return null
        }
    }

    /** Matriz que coloca la foto "cubriendo" el marco de salida, con zoom k y desplazamiento (ox, oy) en píxeles de salida. */
    fun cropMatrix(bw: Int, bh: Int, outW: Float, outH: Float, k: Float, ox: Float, oy: Float): Matrix {
        val s0 = maxOf(outW / bw, outH / bh)
        val m = Matrix()
        m.postTranslate(-bw / 2f, -bh / 2f)
        m.postScale(s0 * k, s0 * k)
        m.postTranslate(outW / 2f + ox, outH / 2f + oy)
        return m
    }

    fun renderCrop(bmp: Bitmap, outW: Int, outH: Int, k: Float, ox: Float, oy: Float): String {
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(android.graphics.Color.BLACK)
        c.drawBitmap(bmp, cropMatrix(bmp.width, bmp.height, outW.toFloat(), outH.toFloat(), k, ox, oy), Paint(Paint.FILTER_BITMAP_FLAG))
        return encode(out)
    }
}

/** Decodifica la foto fuera del hilo principal y la guarda en caché. */
@Composable
fun rememberImage(data: String): ImageBitmap? {
    if (data.isBlank()) return null
    val st = produceState<ImageBitmap?>(initialValue = Img.cached(data), key1 = data) {
        if (value == null) value = withContext(Dispatchers.Default) { Img.decode(data) }
    }
    return st.value
}
