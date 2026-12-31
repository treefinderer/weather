package io.github.treefinderer.weather.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.PostcardColors
import io.github.treefinderer.weather.calc.PostcardWords
import io.github.treefinderer.weather.calc.Spot

/**
 * Draws a postcard, as `draw` in the website's postcard.js, with the system font and what docs/design/0031-android-postcard.md
 * changes for it. Every size is in the card's own pixels, so the phone's font size changes nothing. Works on any thread.
 */
open class PostcardArtist(private val context: Context) {
    /** An empty card. It takes 7.7 MB, so it can fail for want of memory. */
    open fun blank(): Bitmap = createBitmap(WIDTH, HEIGHT).apply { setHasAlpha(false) }

    /** Draws over all of [card]. Without a [picture] it gets the plain panel. */
    open fun draw(card: Bitmap, words: PostcardWords, picture: Bitmap?, spot: Spot?, colors: PostcardColors) {
        val canvas = Canvas(card)
        canvas.drawColor(colors.paper.toInt())
        square(canvas, picture, spot, colors)
        val pen = Pen(canvas)
        pen.set(BOLD, 46f, colors.ink, spacing = -0.01f)
        pen.shrink(36f) { pen.width(words.place) <= ROOM }
        pen.write(words.place, MARGIN, 1217f, ROOM)
        pen.set(MEDIUM, 30f, colors.muted)
        pen.write(words.date, MARGIN, 1262f, ROOM)
        rows(pen, words, colors)
        if (words.line.isNotEmpty()) {
            pen.set(MEDIUM, 32f, colors.ink)
            wrap(words.line, ROOM, pen::width, pen::cut).forEachIndexed { i, text -> pen.write(text, MARGIN, 1422f + i * 42) }
        }
        footer(canvas, pen, words, colors)
    }

    private fun square(canvas: Canvas, picture: Bitmap?, spot: Spot?, colors: PostcardColors) {
        val frame = RectF(MARGIN, MARGIN, MARGIN + ROOM, MARGIN + ROOM)
        val muted = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.muted.toInt() }
        canvas.withClip(Path().apply { addRoundRect(frame, 20f, 20f, Path.Direction.CW) }) {
            if (picture != null) {
                val side = minOf(picture.width, picture.height)
                val left = (picture.width - side) / 2
                val top = (picture.height - side) / 2
                drawBitmap(picture, Rect(left, top, left + side, top + side), frame, Paint(Paint.FILTER_BITMAP_FLAG))
                if (spot != null) image(this, R.drawable.ic_pic_marker, MARGIN + spot.left / 100 * ROOM, MARGIN + spot.top / 100 * ROOM, 72)
            } else {
                muted.alpha = 41
                drawRect(frame, muted)
                image(this, R.drawable.ic_picture, frame.centerX().toDouble(), frame.centerY().toDouble(), 160, colors.muted)
            }
        }
        frame.inset(1f, 1f)
        muted.alpha = 89
        muted.style = Paint.Style.STROKE
        muted.strokeWidth = 2f
        canvas.drawRoundRect(frame, 19f, 19f, muted)
    }

    private fun image(canvas: Canvas, id: Int, x: Double, y: Double, size: Int, tint: Long? = null) {
        // Its own, so a tint doesn't reach the screens that show the same one.
        val image = context.getDrawable(id)!!.mutate()
        if (tint != null) image.setTint(tint.toInt())
        image.setBounds(0, 0, size, size)
        canvas.withTranslation((x - size / 2).toFloat(), (y - size / 2).toFloat()) { image.draw(this) }
    }

    private fun rows(pen: Pen, words: PostcardWords, colors: PostcardColors) {
        pen.set(MEDIUM, 34f, colors.muted)
        // Beside the wider label, which some system fonts make wider than the website's.
        val start = maxOf(300f, MARGIN + words.rows.maxOf { pen.width(it.label) } + 24)
        val room = WIDTH - MARGIN - start
        words.rows.forEachIndexed { i, row ->
            val y = 1321f + i * 44
            pen.set(MEDIUM, 34f, colors.muted)
            pen.write(row.label, MARGIN, y)
            val temperature = row.values?.first()
            val rest = row.values.orEmpty().drop(1).joinToString("") { " · $it" }
            pen.set(BOLD, 34f, colors.ink)
            if (temperature == null) {
                pen.write(NONE, start, y)
                return@forEachIndexed
            }
            fun wide(): Float = pen.also { it.face(BOLD) }.width(temperature)
            pen.shrink(24f) { wide() + pen.also { it.face(NORMAL) }.width(rest) <= room }
            val taken = wide()
            pen.write(temperature, start, y)
            pen.face(NORMAL)
            pen.write(rest, start + taken, y, room - taken)
        }
    }

    private fun footer(canvas: Canvas, pen: Pen, words: PostcardWords, colors: PostcardColors) {
        canvas.drawRect(MARGIN, 1511f, MARGIN + ROOM, 1513f, Paint().apply { color = colors.muted.toInt(); alpha = 77 })
        pen.set(MEDIUM, 22f, colors.muted)
        pen.write(words.brand, MARGIN, 1556f)
        val room = ROOM - pen.width(words.brand) - 24
        val credits = words.credits.joinToString(" · ")
        pen.set(NORMAL, 22f, colors.muted)
        pen.shrink(16f) { pen.width(credits) <= room }
        val shown = pen.cut(credits, room)
        pen.write(shown, MARGIN + ROOM - pen.width(shown), 1556f)
    }

    /** Text in one style, on its baseline. */
    private class Pen(private val canvas: Canvas) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)

        fun set(face: Typeface, size: Float, color: Long, spacing: Float = 0f) {
            paint.typeface = face
            paint.textSize = size
            paint.color = color.toInt()
            paint.letterSpacing = spacing
        }

        fun face(face: Typeface) {
            paint.typeface = face
        }

        fun width(text: String): Float = paint.measureText(text)

        /** Makes the text smaller until it [fits], but not under [smallest]. */
        fun shrink(smallest: Float, fits: () -> Boolean) {
            while (paint.textSize > smallest && !fits()) paint.textSize -= 2
        }

        fun cut(text: String, room: Float) = cut(text, room, ::width)

        fun write(text: String, x: Float, y: Float, room: Float = Float.MAX_VALUE) = canvas.drawText(cut(text, room), x, y, paint)
    }

    companion object {
        const val WIDTH = 1200
        const val HEIGHT = 1600
        private const val MARGIN = 56f
        private const val ROOM = WIDTH - 2 * MARGIN

        // Older versions know no weights by number, and have no 600. So neither has the card.
        private val byNumber = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        private val NORMAL: Typeface = Typeface.DEFAULT
        private val MEDIUM: Typeface = if (byNumber) Typeface.create(Typeface.DEFAULT, 500, false) else Typeface.create("sans-serif-medium", Typeface.NORMAL)
        private val BOLD: Typeface = if (byNumber) Typeface.create(Typeface.DEFAULT, 700, false) else Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
}

/** [text], or as much of it as fits in [room] with "…". Never half of a character that is two in Java. */
internal fun cut(text: String, room: Float, width: (String) -> Float): String {
    if (width(text) <= room) return text
    var end = text.length
    while (end > 0 && width(text.substring(0, end) + "…") > room) end = text.offsetByCodePoints(end, -1)
    return text.substring(0, end).trimEnd() + "…"
}

/** [text] in at most two lines, broken between words, or inside one that is too long for a line. [cut] shortens the second. */
internal fun wrap(text: String, room: Float, width: (String) -> Float, cut: (String, Float) -> String): List<String> {
    val lines = mutableListOf<String>()
    var line = ""
    text.split(GAPS).forEach { word ->
        val longer = if (line.isEmpty()) word else "$line $word"
        if (width(longer) <= room) {
            line = longer
            return@forEach
        }
        if (line.isNotEmpty()) lines += line
        line = word
        while (width(line) > room && line.codePointCount(0, line.length) > 1) {
            var end = line.offsetByCodePoints(line.length, -1)
            while (line.codePointCount(0, end) > 1 && width(line.substring(0, end)) > room) end = line.offsetByCodePoints(end, -1)
            lines += line.substring(0, end)
            line = line.substring(end)
        }
    }
    if (line.isNotEmpty()) lines += line
    return if (lines.size <= 2) lines else listOf(lines[0], cut(lines.drop(1).joinToString(" "), room))
}

/** What JavaScript counts as space. */
private val GAPS = Regex("[\\s\\p{Z}\uFEFF]+")
