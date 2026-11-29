package com.example.bac1

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

object MindMapRenderer {

    class Branch(val name: String, val children: List<String>)

    private val palette = intArrayOf(
        0xFF0D9488.toInt(), 0xFF6A3CD6.toInt(), 0xFFE5365A.toInt(), 0xFFF08A24.toInt(),
        0xFF2F6BEA.toInt(), 0xFF1FAE7C.toInt(), 0xFFB8860B.toInt(), 0xFF8E24AA.toInt()
    )

    private class Node(val l: StaticLayout, val x: Int, val y: Int, val w: Int, val h: Int, val fill: Int, val stroke: Int)

    private fun tint(c: Int, f: Float): Int {
        val r = (Color.red(c) + (255 - Color.red(c)) * f).toInt()
        val g = (Color.green(c) + (255 - Color.green(c)) * f).toInt()
        val b = (Color.blue(c) + (255 - Color.blue(c)) * f).toInt()
        return Color.rgb(r, g, b)
    }

    // بيرسم الخريطة كصورة: الفكرة الرئيسية على اليمين وفروعها ناحية الشمال (مناسب للعربي)
    fun render(title: String, branches: List<Branch>): Bitmap {
        val W = 1490
        val margin = 30
        val rootW = 300
        val g1 = 90
        val brW = 400
        val g2 = 80
        val chW = 560
        val padH = 22
        val padV = 16
        val childGap = 16
        val groupGap = 36

        val rootX = W - margin - rootW
        val brX = rootX - g1 - brW
        val chX = brX - g2 - chW

        fun layout(text: String, width: Int, size: Float, bold: Boolean, color: Int): StaticLayout {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG)
            p.textSize = size
            p.color = color
            p.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            return StaticLayout.Builder.obtain(text, 0, text.length, p, width - 2 * padH)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .build()
        }

        val nodes = ArrayList<Node>()
        val links = ArrayList<Pair<Path, Int>>()

        fun link(x1: Float, y1: Float, x2: Float, y2: Float, c: Int) {
            val p = Path()
            p.moveTo(x1, y1)
            val mx = (x1 + x2) / 2f
            p.cubicTo(mx, y1, mx, y2, x2, y2)
            links.add(Pair(p, c))
        }

        // نجهّز قياسات كل مجموعة (فرع + أبناؤه)
        class Group(val bl: StaticLayout, val cls: List<StaticLayout>, val color: Int) {
            val bh = bl.height + 2 * padV
            val chs = cls.map { it.height + 2 * padV }
            val kidsH = if (chs.isEmpty()) 0 else chs.sum() + childGap * (chs.size - 1)
            val h = maxOf(bh, kidsH)
        }

        val groups = branches.mapIndexed { i, b ->
            val c = palette[i % palette.size]
            Group(
                layout(b.name, brW, 40f, true, Color.WHITE),
                b.children.map { layout(it, chW, 34f, false, 0xFF222222.toInt()) },
                c
            )
        }

        val rootL = layout(title.ifBlank { "الخريطة الذهنية" }, rootW, 46f, true, Color.WHITE)
        val rootH = rootL.height + 2 * padV + 30

        val total = groups.sumOf { it.h } + groupGap * (groups.size - 1).coerceAtLeast(0)
        val H = maxOf(total, rootH) + 2 * margin
        val rootCy = H / 2f

        nodes.add(Node(rootL, rootX, (rootCy - rootH / 2f).toInt(), rootW, rootH, 0xFF0F766E.toInt(), 0xFF0B4F4A.toInt()))

        var y = margin + (H - 2 * margin - total) / 2
        for (g in groups) {
            val gc = y + g.h / 2f
            link(rootX.toFloat(), rootCy, (brX + brW).toFloat(), gc, g.color)
            nodes.add(Node(g.bl, brX, (gc - g.bh / 2f).toInt(), brW, g.bh, g.color, g.color))

            var cy = gc - g.kidsH / 2f
            for ((k, cl) in g.cls.withIndex()) {
                val ch = g.chs[k]
                val mid = cy + ch / 2f
                link(brX.toFloat(), gc, (chX + chW).toFloat(), mid, g.color)
                nodes.add(Node(cl, chX, cy.toInt(), chW, ch, tint(g.color, 0.88f), g.color))
                cy += ch + childGap
            }
            y += g.h + groupGap
        }

        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)

        val lp = Paint(Paint.ANTI_ALIAS_FLAG)
        lp.style = Paint.Style.STROKE
        lp.strokeWidth = 6f
        lp.strokeCap = Paint.Cap.ROUND
        for ((path, c) in links) {
            lp.color = c
            canvas.drawPath(path, lp)
        }

        val fp = Paint(Paint.ANTI_ALIAS_FLAG)
        val sp = Paint(Paint.ANTI_ALIAS_FLAG)
        sp.style = Paint.Style.STROKE
        sp.strokeWidth = 4f
        for (n in nodes) {
            val r = RectF(n.x.toFloat(), n.y.toFloat(), (n.x + n.w).toFloat(), (n.y + n.h).toFloat())
            fp.color = n.fill
            sp.color = n.stroke
            canvas.drawRoundRect(r, 26f, 26f, fp)
            canvas.drawRoundRect(r, 26f, 26f, sp)
            canvas.save()
            canvas.translate(n.x + padH.toFloat(), n.y + (n.h - n.l.height) / 2f)
            n.l.draw(canvas)
            canvas.restore()
        }
        return bmp
    }
}
