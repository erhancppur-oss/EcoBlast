package com.maximasoft.ecoblast.game.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import com.maximasoft.ecoblast.kit.Pix

/** Ground pictures. The picture covers 4 x 4 cells and is mirrored at its borders, so the land has no seams. */
class TerrainArt {
    companion object {
        private val names = arrayOf("e_dry", "e_wet", "e_forest")

        fun tree(size: Int): Bitmap {
            val s = size.coerceAtLeast(8)
            val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            Pix.get("e_tree", s, s, 0)?.let { Canvas(b).drawBitmap(it, 0f, 0f, null) }
            return b
        }
    }

    private var cell = 0
    private val tiles = Array(3) { arrayOfNulls<Bitmap>(64) }
    var treeBitmap: Bitmap? = null
        private set

    fun build(size: Int) {
        if (size == cell || size <= 0) return
        cell = size
        for (a in tiles) for (i in a.indices) { a[i]?.recycle(); a[i] = null }
        treeBitmap?.recycle()
        treeBitmap = tree((size * 0.66f).toInt())
    }

    fun tile(type: Int, r: Int, c: Int): Bitmap? {
        val rr = r and 7
        val cc = c and 7
        tiles[type][rr * 8 + cc]?.let { return it }
        val src = Pix.get(names[type]) ?: return null
        val u = src.width / 4f
        val my = rr > 3
        val mx = cc > 3
        val sx = (if (mx) 7 - cc else cc) * u
        val sy = (if (my) 7 - rr else rr) * u
        val out = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
        val m = Matrix()
        m.setTranslate(-sx, -sy)
        m.postScale(cell / u, cell / u)
        m.postScale(if (mx) -1f else 1f, if (my) -1f else 1f, cell / 2f, cell / 2f)
        Canvas(out).drawBitmap(src, m, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        tiles[type][rr * 8 + cc] = out
        return out
    }
}
