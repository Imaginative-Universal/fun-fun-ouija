package com.jamesashley.ouija.kit.scene

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.Layout as TextLayout
import android.text.StaticLayout
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import java.util.concurrent.Executors

/**
 * The text of a set of glass cards (the `Slab` graph), painted into one texture: white text on black, one cell per
 * card at [PPM] pixels a metre of card, so the text is as sharp as the card is big. Painted off the main thread (a
 * texture this size takes a second or so) and handed over on it. One texture per set and language: every
 * `TextureResource.create` costs a runtime handle for good, so never paint per frame.
 */
class TextPlate(private val name: String) {
    /**
     * A card: its text and its face's size in metres. [title] is drawn small above the text (a heading, a post's
     * handle), [words] a word count under it (0: none). [tells]: words lit red on a [Page.TELLS] page.
     */
    class Card(val text: String, val w: Float, val h: Float, val title: String? = null, val chinese: Boolean = false,
               val tells: List<String> = emptyList(), val words: Int = 0)

    /**
     * What a page shows of every card. The pages share one layout, so a card's state is a shift of its texture
     * coordinates ([pageShift]); no mesh is rebuilt. [PLAIN] the card; [TELLS] its giveaway words in red; [STRUCK] a
     * coral line through it; [Stamp] a stamp across it in [color] (0xAARRGGBB).
     */
    sealed class Page {
        object PLAIN : Page()
        object TELLS : Page()
        object STRUCK : Page()
        class Stamp(val text: String, val color: Int) : Page()
    }

    /** Where card [i]'s face sits on page 0: u0, v0 (bottom left), u1, v1 (top right). */
    var cells: List<FloatArray> = emptyList()
        private set
    /** How far down the texture each page lies, in v (a page's [VOff] is minus this times its index). */
    var pageShift = 0f
        private set

    /**
     * Paints [cards] on every page of [pages] ([mono]: greys only, for the noir look) and hands over the texture on
     * the main thread.
     */
    fun paint(cards: List<Card>, pages: List<Page> = listOf(Page.PLAIN), mono: Boolean = false, done: (TextureResource) -> Unit) {
        worker.execute {
            val t0 = System.nanoTime()
            val made = runCatching { make(cards, pages, mono) }.onFailure { Log.w(Kit.TAG, "text plate $name: no texture", it) }.getOrNull()
            val took = (System.nanoTime() - t0) / 1e6
            main.post {
                val (tex, uvs) = made ?: return@post
                cells = uvs
                Log.i(Kit.TAG, "text plate $name: ${cards.size} cards x ${pages.size} pages in %.0f ms off the main thread".format(took))
                done(tex)
            }
        }
    }

    private fun make(cards: List<Card>, pages: List<Page>, mono: Boolean): Pair<TextureResource, List<FloatArray>> {
        // Shelf packing of one page at [ppm] pixels a metre, as fine as fits every page in the texture.
        var ppm = PPM
        var rects: List<IntArray>
        var pageH: Int
        while (true) {
            val r = ArrayList<IntArray>()
            var x = PAD; var y = PAD; var row = 0
            for (c in cards) {
                val w = (c.w * ppm).toInt(); val h = (c.h * ppm).toInt()
                if (x + w + PAD > SIZE) { x = PAD; y += row + PAD; row = 0 }
                r += intArrayOf(x, y, w, h)
                x += w + PAD; row = maxOf(row, h)
            }
            rects = r; pageH = y + row + PAD
            if (pageH * pages.size <= MAX_H || ppm < 900f) break
            ppm *= 0.94f
        }
        val height = (pageH * pages.size).coerceAtLeast(64).let { h -> var p = 64; while (p < h) p *= 2; p }
        val bmp = Bitmap.createBitmap(SIZE, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        val ice = if (mono) Color.rgb(236, 236, 236) else Color.rgb(240, 250, 255)
        val dim = if (mono) Color.rgb(160, 160, 160) else Color.rgb(127, 222, 214)
        val red = if (mono) Color.WHITE else Color.rgb(255, 106, 88)
        for ((pi, page) in pages.withIndex()) for ((i, c) in cards.withIndex()) {
            val (rx, ry0, rw, rh) = rects[i]
            val ry = ry0 + pi * pageH
            val margin = rw * 0.07f
            val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ice; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL) }
            val head = TextPaint(body).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); letterSpacing = 0.1f; color = dim }
            val room = (rw - 2 * margin).toInt()
            var titleH = 0f
            canvas.save()
            canvas.clipRect(rx, ry, rx + rw, ry + rh)
            c.title?.let { t ->
                head.textSize = rh * 0.12f
                while (head.measureText(t) > room && head.textSize > 8f) head.textSize *= 0.94f
                canvas.drawText(t, rx + margin, ry + margin + head.textSize, head)
                titleH = head.textSize * 1.6f
            }
            val footH = if (c.words > 0) rh * 0.16f else 0f
            val text: CharSequence = if (page is Page.TELLS && c.tells.isNotEmpty()) SpannableString(c.text).apply {
                for (t in c.tells.filter { it.isNotBlank() }) {
                    var at = c.text.indexOf(t)
                    while (at >= 0) {
                        setSpan(ForegroundColorSpan(red), at, at + t.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        setSpan(StyleSpan(Typeface.BOLD), at, at + t.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        at = c.text.indexOf(t, at + t.length)
                    }
                }
            } else c.text
            if (page is Page.TELLS || page is Page.STRUCK) body.color = if (page is Page.STRUCK) dim else Color.rgb(190, 200, 204)
            // The largest size at which the text fits the face, wrapped.
            var size = rh * 0.2f
            var layout: StaticLayout
            val avail = rh - 2 * margin - titleH - footH
            while (true) {
                body.textSize = size
                layout = StaticLayout.Builder.obtain(text, 0, text.length, body, room)
                    .setAlignment(TextLayout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.1f).build()
                if (layout.height <= avail || size < 10f) break
                size *= 0.93f
            }
            val top = ry + margin + titleH + (avail - layout.height) / 2f
            canvas.save(); canvas.translate(rx + margin, top); layout.draw(canvas); canvas.restore()
            if (c.words > 0) {
                head.textSize = rh * 0.1f; head.color = if (page is Page.STRUCK) red else dim
                val w = "${c.words}"
                canvas.drawText(w, rx + rw - margin - head.measureText(w), ry + rh - margin, head)
            }
            if (page is Page.STRUCK) {
                // A line through each line of the text.
                val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = red; strokeWidth = rh * 0.02f }
                for (l in 0 until layout.lineCount) {
                    val y = top + (layout.getLineTop(l) + layout.getLineBottom(l)) / 2f
                    canvas.drawLine(rx + margin + layout.getLineLeft(l), y, rx + margin + layout.getLineRight(l), y, line)
                }
            }
            if (page is Page.Stamp) {
                // A stamp across the middle, turned a little: a box of the colour, its word in capitals.
                val col = if (mono) Color.WHITE else page.color or 0xFF000000.toInt()
                val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = col; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = rh * 0.2f; letterSpacing = 0.15f }
                val word = page.text.uppercase()
                val tw = sp.measureText(word)
                canvas.save()
                canvas.rotate(-12f, rx + rw / 2f, ry + rh / 2f)
                val bw = tw + rh * 0.2f; val bh = rh * 0.32f
                val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
                canvas.drawRoundRect(rx + rw / 2f - bw / 2, ry + rh / 2f - bh / 2, rx + rw / 2f + bw / 2, ry + rh / 2f + bh / 2, rh * 0.04f, rh * 0.04f, box)
                box.color = col; box.style = Paint.Style.STROKE; box.strokeWidth = rh * 0.025f
                canvas.drawRoundRect(rx + rw / 2f - bw / 2, ry + rh / 2f - bh / 2, rx + rw / 2f + bw / 2, ry + rh / 2f + bh / 2, rh * 0.04f, rh * 0.04f, box)
                canvas.drawText(word, rx + rw / 2f - tw / 2, ry + rh / 2f + sp.textSize * 0.36f, sp)
                canvas.restore()
            }
            canvas.restore()
        }
        val option = TextureCreateOption().apply { name = "plate-${this@TextPlate.name}"; mipmapMode = TextureMipmapMode.GENERATE_ALL }
        val tex = TextureResource.create(bmp, option).apply { toGlobal() }
        bmp.recycle()
        pageShift = pageH.toFloat() / height
        val uvs = rects.map { (rx, ry, rw, rh) ->
            floatArrayOf(rx.toFloat() / SIZE, 1f - (ry + rh).toFloat() / height, (rx + rw).toFloat() / SIZE, 1f - ry.toFloat() / height)
        }
        return tex to uvs
    }

    companion object {
        const val SIZE = 2048
        /** Pixels of texture a metre of card, at best: a 20 cm card's text is 480 px wide. */
        const val PPM = 2400f
        /** The tallest texture painted. */
        private const val MAX_H = 2048
        private const val PAD = 8
        /** A black texel (the top left corner is always margin): the sides and back of a slab show it. */
        private val BLACK = Vector2(2f / SIZE, 0.9999f)
        private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "text-plate").apply { isDaemon = true } }
        private val main = Handler(Looper.getMainLooper())

        /**
         * A glass slab [w] x [h], [d] thick, centred on its origin, its face toward +Z showing [cell] of a plate. uv1
         * is each point's place on the face in metres from the centre (the `Slab` graph lights the edge from it); the
         * sides carry the corner, so they are lit all over, and they and the back show black text.
         */
        fun slab(name: String, w: Float, h: Float, d: Float, cell: FloatArray): MeshResource {
            val hw = w / 2; val hh = h / 2; val hd = d / 2
            val pos = ArrayList<Vector3>(); val nor = ArrayList<Vector3>(); val uv0 = ArrayList<Vector2>(); val uv1 = ArrayList<Vector2>()
            val idx = ArrayList<Int>()
            fun quad(a: Vector3, b: Vector3, c: Vector3, e: Vector3, n: Vector3, t: List<Vector2>, s: List<Vector2>) {
                val i = pos.size
                pos += a; pos += b; pos += c; pos += e
                repeat(4) { nor += n }
                uv0 += t; uv1 += s
                idx += listOf(i, i + 1, i + 2, i, i + 2, i + 3)
            }
            val corner = List(4) { Vector2(hw, hh) }
            val black = List(4) { BLACK }
            // Face (+Z): text upright, uv1 the place in metres.
            quad(Vector3(-hw, -hh, hd), Vector3(hw, -hh, hd), Vector3(hw, hh, hd), Vector3(-hw, hh, hd), Vector3(0f, 0f, 1f),
                listOf(Vector2(cell[0], cell[1]), Vector2(cell[2], cell[1]), Vector2(cell[2], cell[3]), Vector2(cell[0], cell[3])),
                listOf(Vector2(-hw, -hh), Vector2(hw, -hh), Vector2(hw, hh), Vector2(-hw, hh)))
            // Back (-Z): no text, its edge lit the same way.
            quad(Vector3(hw, -hh, -hd), Vector3(-hw, -hh, -hd), Vector3(-hw, hh, -hd), Vector3(hw, hh, -hd), Vector3(0f, 0f, -1f),
                black, listOf(Vector2(hw, -hh), Vector2(-hw, -hh), Vector2(-hw, hh), Vector2(hw, hh)))
            // The four sides, lit all over.
            quad(Vector3(hw, -hh, hd), Vector3(hw, -hh, -hd), Vector3(hw, hh, -hd), Vector3(hw, hh, hd), Vector3(1f, 0f, 0f), black, corner)
            quad(Vector3(-hw, -hh, -hd), Vector3(-hw, -hh, hd), Vector3(-hw, hh, hd), Vector3(-hw, hh, -hd), Vector3(-1f, 0f, 0f), black, corner)
            quad(Vector3(-hw, hh, hd), Vector3(hw, hh, hd), Vector3(hw, hh, -hd), Vector3(-hw, hh, -hd), Vector3(0f, 1f, 0f), black, corner)
            quad(Vector3(-hw, -hh, -hd), Vector3(hw, -hh, -hd), Vector3(hw, -hh, hd), Vector3(-hw, -hh, hd), Vector3(0f, -1f, 0f), black, corner)
            val model = MeshModel(pos, idx, nor, emptyList(), uv0, uv1)
            return MeshResource.createWithMeshModel(model, BoundingBox(center = Vector3(0f, 0f, 0f), halfExtent = Vector3(hw, hh, hd)), name)
        }
    }
}
