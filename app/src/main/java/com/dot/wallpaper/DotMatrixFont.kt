package com.dot.wallpaper

import android.graphics.Canvas
import android.graphics.Paint

/** Five-column, seven-row terminal glyphs. Each number encodes one row. */
object DotMatrixFont {
    private val glyphs = mapOf(
        'A' to intArrayOf(14,17,17,31,17,17,17),
        'B' to intArrayOf(30,17,17,30,17,17,30),
        'C' to intArrayOf(14,17,16,16,16,17,14),
        'D' to intArrayOf(30,17,17,17,17,17,30),
        'E' to intArrayOf(31,16,16,30,16,16,31),
        'F' to intArrayOf(31,16,16,30,16,16,16),
        'G' to intArrayOf(14,17,16,23,17,17,15),
        'H' to intArrayOf(17,17,17,31,17,17,17),
        'I' to intArrayOf(31,4,4,4,4,4,31),
        'J' to intArrayOf(7,2,2,2,18,18,12),
        'K' to intArrayOf(17,18,20,24,20,18,17),
        'L' to intArrayOf(16,16,16,16,16,16,31),
        'M' to intArrayOf(17,27,21,21,17,17,17),
        'N' to intArrayOf(17,25,21,19,17,17,17),
        'O' to intArrayOf(14,17,17,17,17,17,14),
        'P' to intArrayOf(30,17,17,30,16,16,16),
        'Q' to intArrayOf(14,17,17,17,21,18,13),
        'R' to intArrayOf(30,17,17,30,20,18,17),
        'S' to intArrayOf(15,16,16,14,1,1,30),
        'T' to intArrayOf(31,4,4,4,4,4,4),
        'U' to intArrayOf(17,17,17,17,17,17,14),
        'V' to intArrayOf(17,17,17,17,17,10,4),
        'W' to intArrayOf(17,17,17,21,21,27,17),
        'X' to intArrayOf(17,17,10,4,10,17,17),
        'Y' to intArrayOf(17,17,10,4,4,4,4),
        'Z' to intArrayOf(31,1,2,4,8,16,31),
        '0' to intArrayOf(14,17,19,21,25,17,14),
        '1' to intArrayOf(4,12,4,4,4,4,14),
        '2' to intArrayOf(14,17,1,2,4,8,31),
        '3' to intArrayOf(30,1,1,14,1,1,30),
        '4' to intArrayOf(2,6,10,18,31,2,2),
        '5' to intArrayOf(31,16,16,30,1,1,30),
        '6' to intArrayOf(14,16,16,30,17,17,14),
        '7' to intArrayOf(31,1,2,4,8,8,8),
        '8' to intArrayOf(14,17,17,14,17,17,14),
        '9' to intArrayOf(14,17,17,15,1,1,14),
        ' ' to intArrayOf(0,0,0,0,0,0,0),
        ':' to intArrayOf(0,4,4,0,4,4,0),
        '/' to intArrayOf(1,2,2,4,8,8,16),
        '-' to intArrayOf(0,0,0,31,0,0,0),
        '.' to intArrayOf(0,0,0,0,0,4,4),
        '+' to intArrayOf(0,4,4,31,4,4,0),
        '%' to intArrayOf(25,25,2,4,8,19,19),
        '°' to intArrayOf(6,9,9,6,0,0,0)
    )

    fun supports(value: String): Boolean =
        value.all { glyphs.containsKey(it.uppercaseChar()) }

    fun width(value: String, size: Float): Float = value.length * size * 0.66f

    fun draw(canvas: Canvas, paint: Paint, value: String, x: Float, baseline: Float, size: Float) {
        val stepX = size * 0.11f
        val stepY = size * 0.12f
        value.forEachIndexed { index, char ->
            val rows = glyphs[char.uppercaseChar()] ?: return@forEachIndexed
            for (row in 0..6) {
                for (column in 0..4) {
                    if ((rows[row] and (1 shl (4 - column))) == 0) continue
                    val left = x + index * stepX * 6 + column * stepX
                    val top = baseline - size * 0.84f + row * stepY
                    canvas.drawRect(left, top, left + stepX * 0.82f, top + stepY * 0.75f, paint)
                }
            }
        }
    }
}
