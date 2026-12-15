package com.dropprompt.bfaim

import android.graphics.Bitmap
import kotlin.math.abs

object FrameAnalyzer {

    data class Target(val x: Int, val y: Int, val dx: Int, val dy: Int)

    fun findTarget(bmp: Bitmap, rgb: Int, thr: Int, fov: Int): Target? {
        val w = bmp.width
        val h = bmp.height
        val cx = w / 2
        val cy = h / 2
        val tr = (rgb shr 16) and 0xFF
        val tg = (rgb shr 8) and 0xFF
        val tb = rgb and 0xFF

        var best: Target? = null
        var bestD2 = fov * fov
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val c = bmp.getPixel(x, y)
                val d = abs(((c shr 16) and 0xFF) - tr) +
                        abs(((c shr 8) and 0xFF) - tg) +
                        abs((c and 0xFF) - tb)
                if (d <= thr) {
                    val dx = x - cx
                    val dy = y - cy
                    val d2 = dx * dx + dy * dy
                    if (d2 < bestD2) {
                        bestD2 = d2
                        best = Target(x, y, dx, dy)
                    }
                }
                x += 6
            }
            y += 6
        }
        return best
    }
}
