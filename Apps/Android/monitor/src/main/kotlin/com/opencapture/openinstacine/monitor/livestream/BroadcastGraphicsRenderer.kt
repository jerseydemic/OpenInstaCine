package com.opencapture.openinstacine.monitor.livestream

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Android Canvas renderer for broadcast-grade live stream overlays (ARGB_8888 premultiplied).
 * Positions respect Instagram Live's 9:16 UI safe zones (top avatar bar & bottom comment stream).
 */
internal object BroadcastGraphicsRenderer {
    fun render(
        state: BroadcastGraphicsState,
        width: Int,
        height: Int,
        logo: Bitmap?,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val vertical = height > width
        val u = min(width, height) / 720f

        if (state.imageEnabled && logo != null && !logo.isRecycled) {
            drawLogo(canvas, state, logo, width, height, vertical, u)
        }

        if (state.bannerEnabled) {
            drawBanner(canvas, state, width, height, vertical, u)
        } else if (state.countdownEnabled) {
            drawStandaloneCountdown(canvas, state, width, height, vertical, u)
        }

        if (state.tickerEnabled && (state.tickerTag.isNotBlank() || state.tickerText.isNotBlank())) {
            drawTicker(canvas, state, width, height, vertical, u)
        }

        return bitmap
    }

    private fun drawBanner(
        canvas: Canvas,
        state: BroadcastGraphicsState,
        width: Int,
        height: Int,
        vertical: Boolean,
        u: Float,
    ) {
        val sideMargin = (if (vertical) 36f else 56f) * u
        val maxCardWidth = if (vertical) width - sideMargin * 2f else min(width * 0.56f, 680f * u)
        val left = if (vertical) sideMargin else (width - maxCardWidth) / 2f
        val top = (if (vertical) state.bannerSlot.topFractionVertical else state.bannerSlot.topFractionHorizontal) * height
        val padX = 24f * u
        val padY = 18f * u
        val innerWidth = (maxCardWidth - padX * 2f).roundToInt().coerceAtLeast(100)

        val badgeText = state.badgeText.trim().uppercase()
        val hasBadge = badgeText.isNotEmpty()
        val hasTimer = state.countdownEnabled
        val headerHeight = if (hasBadge || hasTimer) 38f * u else 0f

        val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.WHITE
            textSize = (if (vertical) 34f else 30f) * u
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(4f * u, 0f, 2f * u, 0x99000000.toInt())
        }
        val headlineText = state.headline.trim()
        val headlineLayout = if (headlineText.isNotEmpty()) {
            StaticLayout.Builder.obtain(headlineText, 0, headlineText.length, headlinePaint, innerWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(2)
                .setIncludePad(false)
                .build()
        } else null

        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = 0xFFD4D4D8.toInt()
            textSize = (if (vertical) 21f else 19f) * u
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val subText = state.subtext.trim()
        val subLayout = if (subText.isNotEmpty()) {
            StaticLayout.Builder.obtain(subText, 0, subText.length, subPaint, innerWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(2)
                .setIncludePad(false)
                .build()
        } else null

        var contentHeight = 0f
        if (headerHeight > 0f) contentHeight += headerHeight
        if (headlineLayout != null) {
            if (contentHeight > 0f) contentHeight += 12f * u
            contentHeight += headlineLayout.height
        }
        if (subLayout != null) {
            if (contentHeight > 0f) contentHeight += 6f * u
            contentHeight += subLayout.height
        }
        val cardHeight = (padY * 2f + contentHeight).coerceAtLeast(64f * u)
        val rect = RectF(left, top, left + maxCardWidth, top + cardHeight)
        val radius = 22f * u

        // Outer soft drop shadow + frosted obsidian card body
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                intArrayOf(0xE812141B.toInt(), 0xDF090A0E.toInt()),
                null, Shader.TileMode.CLAMP,
            )
            setShadowLayer(18f * u, 0f, 8f * u, 0x88000000.toInt())
        }
        canvas.drawRoundRect(rect, radius, radius, cardPaint)

        // Subtle accent border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * u
            color = withAlpha(state.accent.primaryArgb, 0.85f)
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        // Top highlight strip inside the card
        val barRect = RectF(rect.left + radius * 0.7f, rect.top, rect.right - radius * 0.7f, rect.top + 4f * u)
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = state.accent.primaryArgb }
        canvas.drawRoundRect(barRect, 2f * u, 2f * u, barPaint)

        var y = rect.top + padY
        if (headerHeight > 0f) {
            if (hasBadge) {
                drawBadgePill(canvas, badgeText, rect.left + padX, y, headerHeight, state.accent, u)
            }
            if (hasTimer) {
                val remaining = state.activeCountdownSec
                drawTimerPill(canvas, state.countdownLabel, remaining, rect.right - padX, y, headerHeight, u)
            }
            y += headerHeight + 12f * u
        }

        if (headlineLayout != null) {
            canvas.save()
            canvas.translate(rect.left + padX, y)
            headlineLayout.draw(canvas)
            canvas.restore()
            y += headlineLayout.height + 6f * u
        }

        if (subLayout != null) {
            canvas.save()
            canvas.translate(rect.left + padX, y)
            subLayout.draw(canvas)
            canvas.restore()
        }
    }

    private fun drawBadgePill(
        canvas: Canvas,
        text: String,
        left: Float,
        top: Float,
        height: Float,
        accent: GfxAccent,
        u: Float,
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (accent == GfxAccent.GOLD) 0xFF0A0A0D.toInt() else Color.WHITE
            textSize = 18f * u
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.06f
        }
        val dotRadius = 5f * u
        val padX = 14f * u
        val textWidth = textPaint.measureText(text)
        val pillWidth = padX * 2f + dotRadius * 2f + 8f * u + textWidth
        val pill = RectF(left, top, left + pillWidth, top + height)
        canvas.drawRoundRect(pill, height / 2f, height / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent.primaryArgb
        })
        val dotColor = if (accent == GfxAccent.GOLD) 0xFFFF2D55.toInt() else Color.WHITE
        canvas.drawCircle(pill.left + padX + dotRadius, pill.centerY(), dotRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dotColor
        })
        val fm = textPaint.fontMetrics
        val textY = pill.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, pill.left + padX + dotRadius * 2f + 8f * u, textY, textPaint)
    }

    private fun drawTimerPill(
        canvas: Canvas,
        label: String,
        remainingSec: Int,
        right: Float,
        top: Float,
        height: Float,
        u: Float,
    ) {
        val urgent = remainingSec in 1..30
        val finished = remainingSec <= 0
        val timeText = if (finished) "TIME'S UP" else formatClock(remainingSec)
        val labelClean = label.trim().uppercase()
        val combined = if (!finished && labelClean.isNotEmpty()) "$labelClean  $timeText" else timeText

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (urgent || finished) Color.WHITE else 0xFFFAFAFA.toInt()
            textSize = 19f * u
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val padX = 16f * u
        val w = textPaint.measureText(combined) + padX * 2f
        val pill = RectF(right - w, top, right, top + height)
        val bg = when {
            finished || urgent -> 0xE6FF3B5C.toInt()
            else -> 0xCC1E2028.toInt()
        }
        canvas.drawRoundRect(pill, height / 2f, height / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })
        canvas.drawRoundRect(pill, height / 2f, height / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * u
            color = if (urgent || finished) 0xFFFF8FA3.toInt() else 0x55FFFFFF
        })
        val fm = textPaint.fontMetrics
        val textY = pill.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(combined, pill.left + padX, textY, textPaint)
    }

    private fun drawStandaloneCountdown(
        canvas: Canvas,
        state: BroadcastGraphicsState,
        width: Int,
        height: Int,
        vertical: Boolean,
        u: Float,
    ) {
        val h = 48f * u
        val top = (if (vertical) 0.145f else 0.06f) * height
        val remaining = state.activeCountdownSec
        val label = state.countdownLabel.trim().uppercase()
        val timeText = if (remaining <= 0) "TIME'S UP" else formatClock(remaining)
        val combined = if (remaining > 0 && label.isNotEmpty()) "$label  $timeText" else timeText
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = 22f * u
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val w = textPaint.measureText(combined) + 38f * u
        drawTimerPill(canvas, label, remaining, (width + w) / 2f, top, h, u)
    }

    private fun drawTicker(
        canvas: Canvas,
        state: BroadcastGraphicsState,
        width: Int,
        height: Int,
        vertical: Boolean,
        u: Float,
    ) {
        val margin = (if (vertical) 36f else 56f) * u
        val top = (if (vertical) 0.65f else 0.84f) * height
        val barHeight = 52f * u
        val radius = 14f * u

        val tag = state.tickerTag.trim()
        val text = state.tickerText.trim()

        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (state.accent == GfxAccent.GOLD) 0xFF0A0A0D.toInt() else Color.WHITE
            textSize = 20f * u
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.WHITE
            textSize = 21f * u
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val tagW = if (tag.isNotEmpty()) tagPaint.measureText(tag) + 28f * u else 0f
        val maxTotalW = width - margin * 2f
        val availTextW = (maxTotalW - tagW - 32f * u).coerceAtLeast(80f * u)
        val body = ellipsize(text, textPaint, availTextW)
        val bodyW = if (body.isNotEmpty()) textPaint.measureText(body) + 32f * u else 0f
        val totalW = (tagW + bodyW).coerceAtMost(maxTotalW)
        val left = if (vertical) (width - totalW) / 2f else margin
        val bar = RectF(left, top, left + totalW, top + barHeight)

        // Frosted bar background
        canvas.drawRoundRect(bar, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xDC0B0C10.toInt()
            setShadowLayer(12f * u, 0f, 4f * u, 0x77000000.toInt())
        })
        if (tagW > 0f) {
            val tagRect = RectF(bar.left, bar.top, bar.left + tagW, bar.bottom)
            canvas.drawRoundRect(tagRect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = state.accent.primaryArgb
            })
            val fm = tagPaint.fontMetrics
            val y = tagRect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(tag, tagRect.left + 14f * u, y, tagPaint)
        }
        if (body.isNotEmpty()) {
            val fm = textPaint.fontMetrics
            val y = bar.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(body, bar.left + tagW + 16f * u, y, textPaint)
        }
    }

    private fun drawLogo(
        canvas: Canvas,
        state: BroadcastGraphicsState,
        logo: Bitmap,
        width: Int,
        height: Int,
        vertical: Boolean,
        u: Float,
    ) {
        val targetW = (width * state.imageScale.coerceIn(0.08f, 0.45f)).coerceAtLeast(32f)
        val targetH = targetW * (logo.height.toFloat() / logo.width.coerceAtLeast(1))
        val sidePad = 32f * u
        val topPad = (if (vertical) 0.135f else 0.05f) * height
        val bottomPad = (if (vertical) 0.34f else 0.06f) * height

        val left = when (state.imageCorner) {
            GfxCorner.TOP_LEFT, GfxCorner.BOTTOM_LEFT -> sidePad
            GfxCorner.TOP_RIGHT, GfxCorner.BOTTOM_RIGHT -> width - sidePad - targetW
        }
        val top = when (state.imageCorner) {
            GfxCorner.TOP_LEFT, GfxCorner.TOP_RIGHT -> topPad
            GfxCorner.BOTTOM_LEFT, GfxCorner.BOTTOM_RIGHT -> height - bottomPad - targetH
        }
        val dst = RectF(left, top, left + targetW, top + targetH)
        canvas.drawBitmap(logo, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + "…"
    }

    private fun withAlpha(argb: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        return (argb and 0x00FFFFFF) or (a shl 24)
    }

    fun formatClock(totalSec: Int): String {
        val safe = totalSec.coerceAtLeast(0)
        val m = safe / 60
        val s = safe % 60
        return "%02d:%02d".format(m, s)
    }
}
