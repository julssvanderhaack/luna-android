/*
 * The line icons of desktop Luna (its lineicons.rs). Many of the ones for places, drives and
 * views are Folio's, Omarchy's file manager (https://github.com/omacom/folio):
 *
 * MIT License
 *
 * Copyright (c) 2026 David Heinemeier Hansson
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.julssvanderhaack.luna.fs.FileClass
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class Line {
    SIDEBAR, SPLIT, FOLDER, SEARCH, GEAR, CHEVRON_DOWN, CHEVRON_RIGHT, CHEVRON_LEFT, CLOSE, MINUS, PLUS, CHECK, LEFT, RIGHT, UP, DOWN, EYE, EDIT,
    HOME, DESKTOP, DOCUMENTS, DOWNLOADS, MUSIC, PICTURES, VIDEOS, RECENT, STAR, TAG, TRASH, COMPUTER, PHONE, DRIVE, USB, NETWORK, DISC, BOOKMARK, PIN,
    ICONS, COMPACT, LIST, DETAILS, TREE, COLUMNS, PLAY, FILE, ARCHIVE, CODE, SPREADSHEET, PRESENTATION, FONT, PACKAGE, CAMERA, PROGRAM, DATABASE;

    companion object {
        /** The one of a class of files. */
        fun of(c: FileClass): Line = when (c) {
            FileClass.FOLDER -> FOLDER
            FileClass.IMAGE -> PICTURES
            FileClass.VIDEO -> VIDEOS
            FileClass.MUSIC -> MUSIC
            FileClass.DOCUMENT -> DOCUMENTS
            FileClass.SPREADSHEET -> SPREADSHEET
            FileClass.PRESENTATION -> PRESENTATION
            FileClass.CODE -> CODE
            FileClass.ARCHIVE -> ARCHIVE
            FileClass.DISK -> DISC
            FileClass.PACKAGE -> PACKAGE
            FileClass.PROGRAM -> PROGRAM
            FileClass.FONT -> FONT
            FileClass.DATABASE -> DATABASE
            FileClass.OTHER -> FILE
        }
    }
}

@Composable
fun LineIcon(icon: Line, side: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(side)) { line(icon, Offset(size.width / 2, size.height / 2), side.toPx(), color) }
}

/** Draws [icon] in a square of [side] pixels around [c]. */
fun DrawScope.line(icon: Line, c: Offset, side: Float, color: Color) {
    val width = (side * 0.068f).coerceIn(1.6.dp.toPx(), 4.dp.toPx())
    val stroke = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val r = side / 2

    // some are drawn on a grid from -1 to 1…
    fun at(x: Float, y: Float) = Offset(c.x + x * r, c.y + y * r)

    // …and the rest on one from 0 to 24, of which they take from 3 to 21
    val u = side / 24 * 1.2f
    fun pt(x: Float, y: Float) = Offset(c.x + (x - 12) * u, c.y + (y - 12) * u)

    fun poly(points: List<Offset>, close: Boolean = false) = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
        if (close) close()
    }

    fun path(vararg xy: Float) = drawPath(poly(List(xy.size / 2) { at(xy[2 * it], xy[2 * it + 1]) }), color, style = stroke)
    fun line(vararg xy: Float) = drawPath(poly(List(xy.size / 2) { pt(xy[2 * it], xy[2 * it + 1]) }), color, style = stroke)
    fun closed(vararg xy: Float) = drawPath(poly(List(xy.size / 2) { pt(xy[2 * it], xy[2 * it + 1]) }, close = true), color, style = stroke)
    fun ring(x: Float, y: Float, rad: Float) = drawCircle(color, rad * u, pt(x, y), style = stroke)
    fun boxed(x: Float, y: Float, w: Float, h: Float, rad: Float) = drawRoundRect(color, pt(x, y), Size(w * u, h * u), CornerRadius(rad * u), style = stroke)
    fun frame(x: Float, y: Float) {
        val a = at(-x, -y)
        val round = maxOf(3.dp.toPx(), side * 0.12f)
        drawRoundRect(color, Offset(a.x + width / 2, a.y + width / 2), Size(2 * x * r - width, 2 * y * r - width), CornerRadius(round), style = stroke)
    }

    fun arrow(turn: (Float, Float) -> Pair<Float, Float>) {
        fun go(vararg xy: Float) = path(*FloatArray(xy.size).also { out ->
            for (i in xy.indices step 2) turn(xy[i], xy[i + 1]).let { (x, y) -> out[i] = x; out[i + 1] = y }
        })
        go(0f, 0.6f, 0f, -0.6f)
        go(-0.45f, -0.15f, 0f, -0.6f, 0.45f, -0.15f)
    }

    when (icon) {
        Line.SIDEBAR -> {
            frame(0.9f, 0.65f)
            path(-0.25f, -0.65f, -0.25f, 0.65f)
        }
        Line.SPLIT -> {
            frame(0.9f, 0.65f)
            path(0f, -0.65f, 0f, 0.65f)
        }
        Line.FOLDER -> path(-0.9f, -0.6f, -0.3f, -0.6f, -0.05f, -0.3f, 0.9f, -0.3f, 0.9f, 0.65f, -0.9f, 0.65f, -0.9f, -0.6f)
        Line.SEARCH -> {
            drawCircle(color, r * 0.55f, at(-0.15f, -0.15f), style = stroke)
            path(0.27f, 0.27f, 0.85f, 0.85f)
        }
        Line.GEAR -> {
            drawCircle(color, r * 0.32f, c, style = stroke)
            for (i in 0 until 8) {
                val a = i * PI.toFloat() / 4
                path(cos(a) * 0.58f, sin(a) * 0.58f, cos(a) * 0.9f, sin(a) * 0.9f)
            }
            drawCircle(color, r * 0.6f, c, style = stroke)
        }
        Line.PLAY -> drawPath(poly(listOf(at(-0.45f, -0.7f), at(0.75f, 0f), at(-0.45f, 0.7f)), close = true), color)
        Line.CHEVRON_DOWN -> path(-0.5f, -0.25f, 0f, 0.3f, 0.5f, -0.25f)
        Line.CHEVRON_RIGHT -> path(-0.25f, -0.5f, 0.3f, 0f, -0.25f, 0.5f)
        Line.CHEVRON_LEFT -> path(0.25f, -0.5f, -0.3f, 0f, 0.25f, 0.5f)
        Line.CLOSE -> {
            path(-0.6f, -0.6f, 0.6f, 0.6f)
            path(-0.6f, 0.6f, 0.6f, -0.6f)
        }
        Line.MINUS -> path(-0.65f, 0f, 0.65f, 0f)
        Line.PLUS -> {
            path(-0.6f, 0f, 0.6f, 0f)
            path(0f, -0.6f, 0f, 0.6f)
        }
        Line.CHECK -> path(-0.7f, 0.05f, -0.2f, 0.55f, 0.75f, -0.5f)
        Line.UP -> arrow { x, y -> x to y }
        Line.DOWN -> arrow { x, y -> x to -y }
        Line.LEFT -> arrow { x, y -> y to x }
        Line.RIGHT -> arrow { x, y -> -y to x }
        Line.EYE -> {
            path(-0.95f, 0f, -0.5f, -0.42f, 0f, -0.58f, 0.5f, -0.42f, 0.95f, 0f, 0.5f, 0.42f, 0f, 0.58f, -0.5f, 0.42f, -0.95f, 0f)
            drawCircle(color, r * 0.24f, c, style = stroke)
        }
        Line.EDIT -> {
            path(-0.75f, 0.75f, -0.7f, 0.35f, 0.45f, -0.8f, 0.8f, -0.45f, -0.35f, 0.7f, -0.75f, 0.75f)
            path(0.25f, -0.6f, 0.6f, -0.25f)
        }
        Line.HOME -> {
            line(4f, 11f, 12f, 4f, 20f, 11f)
            line(6f, 9.5f, 6f, 20f, 18f, 20f, 18f, 9.5f)
            line(10f, 20f, 10f, 15f, 14f, 15f, 14f, 20f)
        }
        Line.DESKTOP -> {
            boxed(4f, 4f, 16f, 11f, 2f)
            line(9f, 20f, 15f, 20f)
            line(12f, 15f, 12f, 20f)
        }
        Line.DOCUMENTS -> {
            closed(6f, 3f, 14f, 3f, 18f, 7f, 18f, 21f, 6f, 21f)
            line(14f, 3f, 14f, 7f, 18f, 7f)
            line(9f, 12f, 15f, 12f)
            line(9f, 16f, 15f, 16f)
        }
        Line.DOWNLOADS -> {
            line(12f, 4f, 12f, 15f)
            line(7f, 10f, 12f, 15f, 17f, 10f)
            line(4f, 20f, 20f, 20f)
        }
        Line.MUSIC -> {
            line(9f, 17f, 9f, 5f, 20f, 3f, 20f, 15f)
            ring(6.5f, 17f, 2.5f)
            ring(17.5f, 15f, 2.5f)
        }
        Line.PICTURES -> {
            boxed(3f, 5f, 18f, 14f, 2f)
            line(3.5f, 16f, 8f, 11f, 12f, 15f, 15f, 12f, 20.5f, 17.5f)
            ring(16f, 9f, 1.2f)
        }
        Line.CAMERA -> {
            closed(3f, 8f, 7.5f, 8f, 9f, 5f, 15f, 5f, 16.5f, 8f, 21f, 8f, 21f, 19f, 3f, 19f)
            ring(12f, 13f, 3.2f)
        }
        Line.VIDEOS -> {
            boxed(3f, 5f, 18f, 14f, 2f)
            closed(10f, 9f, 10f, 15f, 15f, 12f)
        }
        Line.RECENT -> {
            ring(12f, 12f, 9f)
            line(12f, 7f, 12f, 12f, 15f, 14f)
        }
        Line.STAR -> closed(12f, 3.5f, 14.6f, 8.8f, 20.5f, 9.7f, 16.2f, 13.8f, 17.2f, 19.6f, 12f, 16.9f, 6.8f, 19.6f, 7.8f, 13.8f, 3.5f, 9.7f, 9.4f, 8.8f)
        Line.TAG -> {
            closed(4f, 4f, 12f, 4f, 20.5f, 12.5f, 12.5f, 20.5f, 4f, 12f)
            ring(8.2f, 8.2f, 1.2f)
        }
        Line.TRASH -> {
            line(4f, 7f, 20f, 7f)
            line(9f, 7f, 9f, 4f, 15f, 4f, 15f, 7f)
            line(6f, 7f, 7f, 20f, 17f, 20f, 18f, 7f)
        }
        Line.COMPUTER -> {
            boxed(5f, 5f, 14f, 10f, 1.5f)
            closed(5f, 15f, 19f, 15f, 21f, 19f, 3f, 19f)
        }
        Line.PHONE -> {
            boxed(6.5f, 3f, 11f, 18f, 2f)
            line(10.5f, 18f, 13.5f, 18f)
        }
        Line.DRIVE -> {
            boxed(3f, 6f, 18f, 12f, 2f)
            line(7f, 14f, 9f, 14f)
        }
        Line.USB -> {
            boxed(9f, 3f, 6f, 5f, 1f)
            boxed(7f, 8f, 10f, 13f, 2f)
        }
        Line.NETWORK -> {
            ring(12f, 5f, 2.5f)
            ring(5f, 18f, 2.5f)
            ring(19f, 18f, 2.5f)
            line(10.8f, 7.2f, 6.2f, 15.8f)
            line(13.2f, 7.2f, 17.8f, 15.8f)
            line(7.5f, 18f, 16.5f, 18f)
        }
        Line.DISC -> {
            ring(12f, 12f, 9f)
            ring(12f, 12f, 2.5f)
        }
        Line.BOOKMARK -> closed(6f, 4f, 18f, 4f, 18f, 21f, 12f, 17f, 6f, 21f)
        Line.PIN -> {
            closed(9f, 3.5f, 15f, 3.5f, 15f, 10f, 18f, 14f, 6f, 14f, 9f, 10f)
            line(12f, 14f, 12f, 20.5f)
        }
        Line.ICONS -> for ((x, y) in listOf(4f to 4f, 14f to 4f, 4f to 14f, 14f to 14f)) boxed(x, y, 6f, 6f, 1f)
        Line.COMPACT -> for (y in listOf(6f, 12f, 18f)) {
            line(4f, y, 10.5f, y)
            line(13.5f, y, 20f, y)
        }
        Line.LIST -> for (y in listOf(6f, 12f, 18f)) line(4f, y, 20f, y)
        Line.DETAILS -> {
            boxed(3f, 4f, 18f, 16f, 2f)
            line(3f, 9f, 21f, 9f)
            line(3f, 14.5f, 21f, 14.5f)
            line(10f, 9f, 10f, 20f)
        }
        Line.TREE -> {
            line(6f, 3f, 6f, 19f, 12f, 19f)
            line(6f, 8f, 12f, 8f)
            boxed(13f, 5f, 7f, 6f, 1f)
            boxed(13f, 16f, 7f, 6f, 1f)
        }
        Line.COLUMNS -> {
            boxed(3f, 4f, 18f, 16f, 2f)
            line(9f, 4f, 9f, 20f)
            line(15f, 4f, 15f, 20f)
        }
        Line.FILE -> {
            closed(6f, 3f, 14f, 3f, 18f, 7f, 18f, 21f, 6f, 21f)
            line(14f, 3f, 14f, 7f, 18f, 7f)
        }
        Line.ARCHIVE -> {
            boxed(3f, 4f, 18f, 16f, 2f)
            line(3f, 9f, 21f, 9f)
            line(12f, 9f, 12f, 17f)
            line(9.5f, 12f, 12f, 12f)
            line(12f, 15f, 14.5f, 15f)
        }
        Line.CODE -> {
            line(8f, 8f, 4f, 12f, 8f, 16f)
            line(16f, 8f, 20f, 12f, 16f, 16f)
            line(13.5f, 6f, 10.5f, 18f)
        }
        Line.SPREADSHEET -> {
            boxed(3f, 4f, 18f, 16f, 2f)
            for (y in listOf(9.5f, 14.5f)) line(3f, y, 21f, y)
            for (x in listOf(9f, 15f)) line(x, 9.5f, x, 20f)
        }
        Line.PRESENTATION -> {
            boxed(3f, 4f, 18f, 12f, 2f)
            line(12f, 16f, 12f, 19f)
            line(8f, 21f, 12f, 19f, 16f, 21f)
            for ((x, y) in listOf(7.5f to 11f, 12f to 8f, 16.5f to 9.5f)) line(x, 13f, x, y)
        }
        Line.FONT -> {
            line(5.5f, 20f, 12f, 4f, 18.5f, 20f)
            line(7.5f, 15f, 16.5f, 15f)
            for (x in listOf(4f, 16.5f)) line(x, 20f, x + 3.5f, 20f)
        }
        Line.PACKAGE -> {
            closed(12f, 3f, 20f, 7.5f, 20f, 16.5f, 12f, 21f, 4f, 16.5f, 4f, 7.5f)
            line(4f, 7.5f, 12f, 12f, 20f, 7.5f)
            line(12f, 12f, 12f, 21f)
        }
        Line.PROGRAM -> {
            boxed(3f, 4f, 18f, 16f, 2f)
            line(7f, 10f, 10f, 12.5f, 7f, 15f)
            line(12f, 15f, 17f, 15f)
        }
        Line.DATABASE -> {
            // a cylinder: the whole lid, and of the rest, the half in front
            fun round(y: Float, turn: Float) = line(*FloatArray(50) { i ->
                val a = turn * (i / 2) / 24
                if (i % 2 == 0) 12 + 7.5f * cos(a) else y + 2.5f * sin(a)
            })
            round(6.5f, 2 * PI.toFloat())
            round(12f, PI.toFloat())
            round(17.5f, PI.toFloat())
            for (x in listOf(4.5f, 19.5f)) line(x, 6.5f, x, 17.5f)
        }
    }
}
