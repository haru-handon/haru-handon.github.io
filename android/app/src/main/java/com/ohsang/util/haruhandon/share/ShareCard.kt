package com.ohsang.util.haruhandon.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.ohsang.util.haruhandon.data.Fortune
import com.ohsang.util.haruhandon.ui.renderGoldBarBitmap
import java.io.File
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * 오늘의 문구 공유 카드 (1080×1350, 인스타 4:5). iOS App/ShareCard.swift 와 같은 구성.
 * 골드바 + 오늘의 문구(+광고로 받은 하나 더) + 앱 이름.
 */
object ShareCard {
    private const val W = 1080
    private const val H = 1350
    private const val U = 3f // iOS 1pt = 3px

    private const val GOLD = 0xFFDCAE42.toInt()
    private const val GOLD_HI = 0xFFFBE7A6.toInt()
    private const val GOLD_LO = 0xFF8A6316.toInt()
    private const val TEXT = 0xFFEDE7D7.toInt()
    private const val MUTED = 0xFF9C9585.toInt()
    private const val FAINT = 0xFF6D685D.toInt()
    private const val LINE = 0xFF2C3036.toInt()

    private val serif = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    private val sans = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    private val sansBold = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun render(context: Context, date: LocalDate, don: Int, fortune: Fortune, bonus: Fortune?): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = W / 2f

        // 배경 + 안쪽 금 테두리
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), intArrayOf(0xFF1D1A14.toInt(), 0xFF121214.toInt(), 0xFF0C0C0E.toInt()), null, Shader.TileMode.CLAMP)
        })
        c.drawRect(RectF(12 * U + 1.5f, 12 * U + 1.5f, W - 12 * U - 1.5f, H - 12 * U - 1.5f), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = U
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), (GOLD_LO and 0xE6FFFFFF.toInt()), (GOLD_LO and 0x40FFFFFF), Shader.TileMode.CLAMP)
        })

        var y = 30 * U
        y = text(c, "오늘의 재물운", cx, y, 11 * U, GOLD, sansBold, spacing = 0.24f)
        val dow = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.KOREAN)
        y = text(c, "${date.monthValue}월 ${date.dayOfMonth}일 $dow", cx, y + 4 * U, 10.5f * U, MUTED, sans)

        // 골드바 + 뒤쪽 은은한 빛
        val barH = (if (bonus == null) 168 else 132) * U
        val bar = renderGoldBarBitmap(context, don, landscape = false, longSidePx = barH.toInt(), shadow = true)
        val boxH = barH * 1.2f
        val bw = bar.width * (boxH / bar.height)
        y += 10 * U
        val mid = y + boxH / 2
        c.drawCircle(cx, mid, barH * 0.85f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, mid, barH * 0.85f, intArrayOf((GOLD and 0x47FFFFFF), 0x00000000), null, Shader.TileMode.CLAMP)
        })
        c.drawBitmap(bar, null, RectF(cx - bw / 2, y, cx + bw / 2, y + boxH), Paint(Paint.FILTER_BITMAP_FLAG))
        y += boxH

        y = fortuneBlock(c, fortune, null, if (bonus == null) 18f else 16.5f, y + 8 * U)
        if (bonus != null) {
            y += 14 * U
            c.drawRect(cx - 60 * U, y, cx + 60 * U, y + U, Paint().apply { color = LINE })
            fortuneBlock(c, bonus, "하나 더", 15f, y + 13 * U)
        }

        // 아래: 앱 이름 · 내 금고 / 주소
        val urlY = H - 22 * U - 9.5f * U * 1.25f
        text(c, "haru-handon.ohsangplay.com", cx, urlY, 9.5f * U, FAINT, sans)
        val rowY = urlY - 3 * U - 13 * U * 1.3f
        val p1 = paint(13 * U, GOLD_HI, serif)
        val p2 = paint(10.5f * U, FAINT, sans)
        val p3 = paint(10.5f * U, MUTED, sansBold)
        val a = "하루 한돈"; val dot = "·"; val b = "내 금고 ${don}돈"
        val gap = 7 * U
        val total = p1.measureText(a) + gap + p2.measureText(dot) + gap + p3.measureText(b)
        var x = cx - total / 2
        val base = rowY - p1.fontMetrics.ascent
        c.drawText(a, x, base, p1); x += p1.measureText(a) + gap
        c.drawText(dot, x, base, p2); x += p2.measureText(dot) + gap
        c.drawText(b, x, base, p3)
        return bmp
    }

    private fun fortuneBlock(c: Canvas, f: Fortune, title: String?, sizePt: Float, top: Float): Float {
        val cx = W / 2f
        // 카테고리 칩 (+ "하나 더")
        val chipP = paint(10.5f * U, GOLD_HI, sans)
        val titleP = paint(10.5f * U, GOLD, sansBold)
        val chipW = chipP.measureText(f.category.label) + 12 * U
        val chipH = 10.5f * U * 1.45f
        val titleW = title?.let { titleP.measureText(it) + 6 * U } ?: 0f
        var x = cx - (titleW + chipW) / 2
        val base = top + chipH / 2 - (chipP.fontMetrics.ascent + chipP.fontMetrics.descent) / 2
        if (title != null) { c.drawText(title, x, base, titleP); x += titleW }
        c.drawRoundRect(RectF(x, top, x + chipW, top + chipH), 8 * U, 8 * U, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = U; color = GOLD_LO
        })
        c.drawText(f.category.label, x + 6 * U, base, chipP)

        // 문구 (가운데 정렬, 줄바꿈)
        val tp = paint(sizePt * U, TEXT, serif)
        val width = (W - 2 * 36 * U).toInt()
        val builder = StaticLayout.Builder.obtain(f.text, 0, f.text.length, tp, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(sizePt * U * 0.38f, 1f)
            .setIncludePad(false)
            .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
        // 한글은 글자 단위가 아니라 어절 단위로 줄을 바꾼다 ("요."만 홀로 내려가지 않게)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            builder.setLineBreakConfig(
                android.graphics.text.LineBreakConfig.Builder()
                    .setLineBreakWordStyle(android.graphics.text.LineBreakConfig.LINE_BREAK_WORD_STYLE_PHRASE)
                    .build()
            )
        }
        val layout = builder.build()
        val ty = top + chipH + 8 * U
        c.save(); c.translate(36 * U, ty); layout.draw(c); c.restore()
        return ty + layout.height
    }

    private fun paint(size: Float, color: Int, tf: Typeface) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size; this.color = color; typeface = tf
    }

    /** 가운데 맞춰 한 줄 쓰고, 다음 줄의 y를 돌려준다 */
    private fun text(c: Canvas, s: String, cx: Float, top: Float, size: Float, color: Int, tf: Typeface, spacing: Float = 0f): Float {
        val p = paint(size, color, tf).apply { letterSpacing = spacing; textAlign = Paint.Align.CENTER }
        c.drawText(s, cx, top - p.fontMetrics.ascent, p)
        return top + size * 1.25f
    }

    /** 카드를 캐시에 저장하고 공유 시트를 연다 */
    fun share(context: Context, date: LocalDate, don: Int, fortune: Fortune, bonus: Fortune?) {
        val bmp = render(context, date, don, fortune, bonus)
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "haru-handon-$date.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, "오늘의 재물운 · 하루 한돈\nhttps://haru-handon.ohsangplay.com")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, "오늘의 문구 공유").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
