package com.opencapture.openinstacine.monitor.livestream

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Thread-safe bank of bundled pro creator TrueType fonts from `assets/fonts/`.
 * Uses variable font axes (`wght`) on Android 10+ (minSdk 29) with clean fallbacks.
 */
private object BroadcastFontBank {
    private val cache = mutableMapOf<String, Typeface>()

    @Synchronized
    fun get(context: Context, assetFile: String, weight: Int? = null): Typeface {
        val key = "$assetFile:${weight ?: "def"}"
        cache[key]?.let { return it }
        val loaded = runCatching {
            val builder = Typeface.Builder(context.assets, "fonts/$assetFile")
            if (weight != null) {
                builder.setFontVariationSettings("'wght' $weight")
            }
            builder.build()
        }.getOrNull() ?: if (weight != null && weight >= 600) {
            Typeface.DEFAULT_BOLD
        } else {
            Typeface.DEFAULT
        }
        cache[key] = loaded
        return loaded
    }

    fun headline(context: Context, font: GfxFont): Typeface = when (font) {
        GfxFont.JAKARTA -> get(context, "PlusJakartaSans-Var.ttf", 800)
        GfxFont.MONTSERRAT -> get(context, "Montserrat-Var.ttf", 900)
        GfxFont.EDITORIAL_SERIF -> get(context, "PlayfairDisplay-Italic-Var.ttf", 700)
        GfxFont.BEBAS -> get(context, "BebasNeue-Regular.ttf")
        GfxFont.ANTON -> get(context, "Anton-Regular.ttf")
    }

    fun uiBold(context: Context): Typeface = get(context, "PlusJakartaSans-Var.ttf", 800)
    fun uiSemiBold(context: Context): Typeface = get(context, "PlusJakartaSans-Var.ttf", 600)
    fun uiMedium(context: Context): Typeface = get(context, "PlusJakartaSans-Var.ttf", 500)
    fun eyebrow(context: Context): Typeface = get(context, "Montserrat-Var.ttf", 800)
    fun monoBold(context: Context): Typeface = get(context, "JetBrainsMono-Var.ttf", 800)
    fun monoSemiBold(context: Context): Typeface = get(context, "JetBrainsMono-Var.ttf", 600)
}

/**
 * Pure Android Canvas renderer producing studio-grade Instagram creator live stream overlays
 * (ARGB_8888 premultiplied) aligned to IG Live's 9:16 safe zones.
 */
internal object BroadcastGraphicsRenderer {
    fun render(
        context: Context,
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

        val showTicker = state.tickerEnabled && (state.tickerTag.isNotBlank() || state.tickerText.isNotBlank())
        val tickerTop = if (vertical) 0.688f * height else 0.85f * height
        val lowerAnchorBottom = if (showTicker) tickerTop - 16f * u else (if (vertical) 0.72f else 0.90f) * height

        if (state.bannerEnabled) {
            when (state.style) {
                GfxStyle.IG_NATIVE -> drawIgNative(context, canvas, state, width, height, vertical, u, lowerAnchorBottom)
                GfxStyle.SHADOW_GLOW -> drawShadowGlow(context, canvas, state, width, height, vertical, u, lowerAnchorBottom)
                GfxStyle.EDITORIAL -> drawEditorial(context, canvas, state, width, height, vertical, u, lowerAnchorBottom)
                GfxStyle.BROADCAST -> drawBroadcast(context, canvas, state, width, height, vertical, u, lowerAnchorBottom)
            }
        } else if (state.countdownEnabled) {
            drawStandaloneCountdown(context, canvas, state, width, height, vertical, u, lowerAnchorBottom)
        }

        if (showTicker) {
            drawTicker(context, canvas, state, width, tickerTop, vertical, u)
        }

        return bitmap
    }

    // -------------------------------------------------------------------------
    // Style 1: IG_NATIVE (@rich_anthill / @therealjumperguy)
    // Pure white sticker pill + dark-frosted mono timer + ZERO boxy card behind headline.
    // Crisp tight-tracked display text with thin dark contour + soft diffused shadow.
    // -------------------------------------------------------------------------
    private fun drawIgNative(
        context: Context,
        canvas: Canvas,
        state: BroadcastGraphicsState,
        width: Int,
        height: Int,
        vertical: Boolean,
        u: Float,
        lowerAnchorBottom: Float,
    ) {
        val sideMargin = (if (vertical) 36f else 56f) * u
        val maxW = if (vertical) width - sideMargin * 2f else min(width * 0.62f, 720f * u)
        val innerW = maxW.roundToInt().coerceAtLeast(120)
        val centerX = if (vertical) width / 2f else sideMargin + maxW / 2f

        val badgeText = state.badgeText.trim().uppercase()
        val hasBadge = badgeText.isNotEmpty()
        val hasTimer = state.countdownEnabled
        val headerH = if (hasBadge || hasTimer) 40f * u else 0f

        val headlineText = normalizeHeadline(state.headline.trim(), state.font)
        val headlineFill = createHeadlinePaint(context, state.font, vertical, u, 44f, 38f).apply {
            color = Color.WHITE
            setShadowLayer(12f * u, 0f, 4f * u, 0xCC000000.toInt())
        }
        val headlineStroke = createHeadlinePaint(context, state.font, vertical, u, 44f, 38f).apply {
            color = 0xB8000000.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 4.6f * u
            strokeJoin = Paint.Join.ROUND
        }
        val alignment = if (vertical) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
        val headlineFillLayout = makeStaticLayout(headlineText, headlineFill, innerW, alignment, 2, 0.98f)
        val headlineStrokeLayout = makeStaticLayout(headlineText, headlineStroke, innerW, alignment, 2, 0.98f)

        val subText = state.subtext.trim()
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = 0xFFF4F4F5.toInt()
            textSize = (if (vertical) 20f else 18f) * u
            typeface = BroadcastFontBank.uiSemiBold(context)
        }
        val subW = if (subText.isNotEmpty()) min(subPaint.measureText(subText) + 32f * u, maxW) else 0f
        val subH = if (subText.isNotEmpty()) 36f * u else 0f

        var totalH = 0f
        if (headerH > 0f) totalH += headerH
        if (headlineFillLayout != null) {
            if (totalH > 0f) totalH += 10f * u
            totalH += headlineFillLayout.height
        }
        if (subH > 0f) {
            if (totalH > 0f) totalH += 10f * u
            totalH += subH
        }

        val top = resolveTop(state.bannerSlot, height, vertical, totalH, lowerAnchorBottom)
        var y = top

        if (headerH > 0f) {
            val badgeW = if (hasBadge) measureStickerPill(context, badgeText, headerH, u) else 0f
            val timerW = if (hasTimer) measureTimerPill(context, state.countdownLabel, state.activeCountdownSec, headerH, u) else 0f
            val gap = if (hasBadge && hasTimer) 10f * u else 0f
            val rowW = badgeW + gap + timerW
            var x = if (vertical) centerX - rowW / 2f else sideMargin
            if (hasBadge) {
                drawWhiteStickerPill(context, canvas, badgeText, x, y, headerH, state.accent, u)
                x += badgeW + gap
            }
            if (hasTimer) {
                drawTimerPill(context, canvas, state.countdownLabel, state.activeCountdownSec, x + timerW, y, headerH, state.accent, GfxStyle.IG_NATIVE, u)
            }
            y += headerH + 10f * u
        }

        if (headlineFillLayout != null && headlineStrokeLayout != null) {
            val lx = if (vertical) (width - innerW) / 2f else sideMargin
            canvas.save()
            canvas.translate(lx, y)
            headlineStrokeLayout.draw(canvas)
            headlineFillLayout.draw(canvas)
            canvas.restore()
            y += headlineFillLayout.height + 10f * u
        }

        if (subH > 0f) {
            val sx = if (vertical) centerX - subW / 2f else sideMargin
            val pill = RectF(sx, y, sx + subW, y + subH)
            canvas.drawRoundRect(pill, subH / 2f, subH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xAD0A0B0F.toInt()
                setShadowLayer(10f * u, 0f, 3f * u, 0x80000000.toInt())
            })
            canvas.drawRoundRect(pill, subH / 2f, subH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.2f * u
                color = 0x33FFFFFF
            })
            val body = ellipsize(subText, subPaint, subW - 30f * u)
            val tw = subPaint.measureText(body)
            val fm = subPaint.fontMetrics
            val ty = pill.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(body, pill.centerX() - tw / 2f, ty, subPaint)
        }
    }

    // -------------------------------------------------------------------------
    // Style 2: SHADOW_GLOW (@devinjatho)
    // Feathered vignette backdrop (zero boxes/borders), ZERO outline stroke,
    // deep multi-pass drop shadow + accent glow highlighting the key token.
    // -------------------------------------------------------------------------
    private fun drawShadowGlow(
        context: Context,
        canvas: Canvas,
        state: BroadcastGraphicsState,
        width: Int,
        height: Int,
        vertical: Boolean,
        u: Float,
        lowerAnchorBottom: Float,
    ) {
        val sideMargin = (if (vertical) 32f else 56f) * u
        val maxW = if (vertical) width - sideMargin * 2f else min(width * 0.65f, 760f * u)
        val innerW = maxW.roundToInt().coerceAtLeast(120)
        val centerX = if (vertical) width / 2f else sideMargin + maxW / 2f

        val badgeText = state.badgeText.trim().uppercase()
        val hasBadge = badgeText.isNotEmpty()
        val hasTimer = state.countdownEnabled
        val headerH = if (hasBadge || hasTimer) 38f * u else 0f

        val headlineRaw = normalizeHeadline(state.headline.trim(), state.font)
        val spanned = buildAccentHeadlineSpan(headlineRaw, state.accent.primaryArgb)
        val baseSize = if (state.font == GfxFont.ANTON || state.font == GfxFont.BEBAS) 52f else 44f
        val shadowPaint = createHeadlinePaint(context, state.font, vertical, u, baseSize, baseSize - 6f).apply {
            color = Color.WHITE
            setShadowLayer(22f * u, 0f, 8f * u, 0xEE000000.toInt())
        }
        val glowPaint = createHeadlinePaint(context, state.font, vertical, u, baseSize, baseSize - 6f).apply {
            color = Color.WHITE
            setShadowLayer(18f * u, 0f, 0f, withAlpha(state.accent.primaryArgb, 0.55f))
        }
        val alignment = if (vertical) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
        val shadowLayout = makeStaticLayout(headlineRaw, shadowPaint, innerW, alignment, 2, 0.94f)
        val mainLayout = makeStaticLayout(spanned, glowPaint, innerW, alignment, 2, 0.94f)

        val subText = state.subtext.trim()
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = 0xF2FFFFFF.toInt()
            textSize = (if (vertical) 21f else 19f) * u
            typeface = BroadcastFontBank.uiSemiBold(context)
            setShadowLayer(12f * u, 0f, 3f * u, 0xDD000000.toInt())
        }
        val subLayout = makeStaticLayout(subText, subPaint, innerW, alignment, 2, 1.05f)

        var totalH = 0f
        if (headerH > 0f) totalH += headerH
        if (mainLayout != null) {
            if (totalH > 0f) totalH += 10f * u
            totalH += mainLayout.height
        }
        if (subLayout != null) {
            if (totalH > 0f) totalH += 8f * u
            totalH += subLayout.height
        }

        val top = resolveTop(state.bannerSlot, height, vertical, totalH, lowerAnchorBottom)

        // Feather-soft scrim gradient behind the typography zone — zero edges, zero boxes.
        val scrimTop = (top - 90f * u).coerceAtLeast(0f)
        val scrimBottom = (top + totalH + 110f * u).coerceAtMost(height.toFloat())
        canvas.drawRect(
            0f, scrimTop, width.toFloat(), scrimBottom,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, scrimTop, 0f, scrimBottom,
                    intArrayOf(0x00000000, 0xB0000000.toInt(), 0xB8000000.toInt(), 0x00000000),
                    floatArrayOf(0f, 0.36f, 0.72f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )

        var y = top
        if (headerH > 0f) {
            val badgeW = if (hasBadge) measureAccentPill(context, badgeText, headerH, u) else 0f
            val timerW = if (hasTimer) measureTimerPill(context, state.countdownLabel, state.activeCountdownSec, headerH, u) else 0f
            val gap = if (hasBadge && hasTimer) 10f * u else 0f
            val rowW = badgeW + gap + timerW
            var x = if (vertical) centerX - rowW / 2f else sideMargin
            if (hasBadge) {
                drawGlowAccentPill(context, canvas, badgeText, x, y, headerH, state.accent, u)
                x += badgeW + gap
            }
            if (hasTimer) {
                drawTimerPill(context, canvas, state.countdownLabel, state.activeCountdownSec, x + timerW, y, headerH, state.accent, GfxStyle.SHADOW_GLOW, u)
            }
            y += headerH + 10f * u
        }

        if (shadowLayout != null && mainLayout != null) {
            val lx = if (vertical) (width - innerW) / 2f else sideMargin
            canvas.save()
            canvas.translate(lx, y)
            shadowLayout.draw(canvas)
            mainLayout.draw(canvas)
            canvas.restore()
            y += mainLayout.height + 8f * u
        }

        if (subLayout != null) {
            val lx = if (vertical) (width - innerW) / 2f else sideMargin
            canvas.save()
            canvas.translate(lx, y)
            subLayout.draw(canvas)
            canvas.restore()
        }
    }

    // -------------------------------------------------------------------------
    // Style 3: EDITORIAL (Gawx / Apple Live Activity)
    // Smoked obsidian glass card, 1.5px specular gradient border, wide-tracked eyebrow,
    // Playfair Display Italic / chosen font, luxury restraint.
    // -------------------------------------------------------------------------
    private fun drawEditorial(
        context: Context,
        canvas: Canvas,
        state: BroadcastGraphicsState,
        width: Int,
        height: Int,
        vertical: Boolean,
        u: Float,
        lowerAnchorBottom: Float,
    ) {
        val sideMargin = (if (vertical) 36f else 56f) * u
        val maxW = if (vertical) width - sideMargin * 2f else min(width * 0.56f, 660f * u)
        val left = if (vertical) sideMargin else sideMargin
        val padX = 28f * u
        val padY = 22f * u
        val innerW = (maxW - padX * 2f).roundToInt().coerceAtLeast(120)

        val badgeText = state.badgeText.trim().uppercase()
        val hasBadge = badgeText.isNotEmpty()
        val hasTimer = state.countdownEnabled
        val headerH = if (hasBadge || hasTimer) 32f * u else 0f

        val headlineText = state.headline.trim()
        val headlinePaint = createHeadlinePaint(context, state.font, vertical, u, 38f, 32f).apply {
            color = 0xFFFAFAFA.toInt()
            if (state.font == GfxFont.EDITORIAL_SERIF) {
                letterSpacing = -0.01f
            }
        }
        val headlineLayout = makeStaticLayout(headlineText, headlinePaint, innerW, Layout.Alignment.ALIGN_NORMAL, 2, 1.04f)

        val subText = state.subtext.trim()
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = 0xFFD4D7DF.toInt()
            textSize = (if (vertical) 20f else 18f) * u
            typeface = BroadcastFontBank.uiMedium(context)
        }
        val subLayout = makeStaticLayout(subText, subPaint, innerW, Layout.Alignment.ALIGN_NORMAL, 2, 1.15f)

        var contentH = 0f
        if (headerH > 0f) contentH += headerH
        if (headlineLayout != null) {
            if (contentH > 0f) contentH += 10f * u
            contentH += headlineLayout.height
        }
        if (subLayout != null) {
            if (contentH > 0f) contentH += 6f * u
            contentH += subLayout.height
        }
        val cardH = (padY * 2f + contentH).coerceAtLeast(70f * u)
        val top = resolveTop(state.bannerSlot, height, vertical, cardH, lowerAnchorBottom)
        val rect = RectF(left, top, left + maxW, top + cardH)
        val radius = 26f * u

        // Smoked obsidian glass body + soft elevation shadow
        canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                intArrayOf(0xC90E1016.toInt(), 0xDC07080C.toInt()),
                null, Shader.TileMode.CLAMP,
            )
            setShadowLayer(24f * u, 0f, 10f * u, 0x99000000.toInt())
        })

        // Specular 1.5px top-to-bottom white border gradient (Apple Live Activity feel)
        canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * u
            shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                intArrayOf(0x6EFFFFFF, 0x18FFFFFF, 0x28FFFFFF),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        })

        // Delicate fading accent hairline inside top edge
        val lineRect = RectF(rect.left + padX, rect.top + 1.5f * u, rect.right - padX, rect.top + 4f * u)
        canvas.drawRoundRect(lineRect, 1.5f * u, 1.5f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                lineRect.left, lineRect.top, lineRect.right, lineRect.top,
                intArrayOf(withAlpha(state.accent.primaryArgb, 0.95f), withAlpha(state.accent.primaryArgb, 0f)),
                null, Shader.TileMode.CLAMP,
            )
        })

        var y = rect.top + padY
        if (headerH > 0f) {
            if (hasBadge) {
                val dotR = 4.2f * u
                val dotX = rect.left + padX + dotR
                val dotY = y + headerH / 2f
                canvas.drawCircle(dotX, dotY, dotR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = state.accent.primaryArgb
                    setShadowLayer(8f * u, 0f, 0f, state.accent.glowArgb)
                })
                val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = state.accent.primaryArgb
                    textSize = 15.5f * u
                    typeface = BroadcastFontBank.eyebrow(context)
                    letterSpacing = 0.16f
                }
                val fm = eyePaint.fontMetrics
                val ey = dotY - (fm.ascent + fm.descent) / 2f
                canvas.drawText(badgeText, dotX + dotR + 10f * u, ey, eyePaint)
            }
            if (hasTimer) {
                drawMinimalTimer(context, canvas, state.countdownLabel, state.activeCountdownSec, rect.right - padX, y, headerH, state.accent, u)
            }
            y += headerH + 10f * u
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

    // -------------------------------------------------------------------------
    // Style 4: BROADCAST (modern ESPN / F1 / Kai studio package)
    // Sharp translucent dark slate bar, bold 5.5dp left gradient accent stripe,
    // crisp specular hairline border, recessed tabular-nums clock block.
    // -------------------------------------------------------------------------
    private fun drawBroadcast(
        context: Context,
        canvas: Canvas,
        state: BroadcastGraphicsState,
        width: Int,
        height: Int,
        vertical: Boolean,
        u: Float,
        lowerAnchorBottom: Float,
    ) {
        val sideMargin = (if (vertical) 32f else 56f) * u
        val maxW = if (vertical) width - sideMargin * 2f else min(width * 0.58f, 700f * u)
        val left = sideMargin
        val stripeW = 8f * u
        val padX = 22f * u
        val padY = 18f * u
        val innerW = (maxW - stripeW - padX * 2f).roundToInt().coerceAtLeast(120)

        val badgeText = state.badgeText.trim().uppercase()
        val hasBadge = badgeText.isNotEmpty()
        val hasTimer = state.countdownEnabled
        val headerH = if (hasBadge || hasTimer) 34f * u else 0f

        val headlineText = normalizeHeadline(state.headline.trim(), state.font)
        val headlinePaint = createHeadlinePaint(context, state.font, vertical, u, 36f, 31f).apply {
            color = Color.WHITE
            setShadowLayer(4f * u, 0f, 2f * u, 0x80000000.toInt())
        }
        val headlineLayout = makeStaticLayout(headlineText, headlinePaint, innerW, Layout.Alignment.ALIGN_NORMAL, 2, 1.0f)

        val subText = state.subtext.trim()
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = 0xFFD4D4D8.toInt()
            textSize = (if (vertical) 19f else 17.5f) * u
            typeface = BroadcastFontBank.uiMedium(context)
        }
        val subLayout = makeStaticLayout(subText, subPaint, innerW, Layout.Alignment.ALIGN_NORMAL, 2, 1.1f)

        var contentH = 0f
        if (headerH > 0f) contentH += headerH
        if (headlineLayout != null) {
            if (contentH > 0f) contentH += 10f * u
            contentH += headlineLayout.height
        }
        if (subLayout != null) {
            if (contentH > 0f) contentH += 5f * u
            contentH += subLayout.height
        }
        val cardH = (padY * 2f + contentH).coerceAtLeast(66f * u)
        val top = resolveTop(state.bannerSlot, height, vertical, cardH, lowerAnchorBottom)
        val rect = RectF(left, top, left + maxW, top + cardH)
        val radius = 12f * u

        // Studio slate panel
        canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(0xE80C0F16.toInt(), 0xEE08090D.toInt()),
                null, Shader.TileMode.CLAMP,
            )
            setShadowLayer(20f * u, 0f, 8f * u, 0x99000000.toInt())
        })

        // Clip inside rounded rect to paint crisp left vertical accent stripe
        canvas.save()
        val clipPath = android.graphics.Path().apply {
            addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        val stripeRect = RectF(rect.left, rect.top, rect.left + stripeW, rect.bottom)
        canvas.drawRect(stripeRect, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, stripeRect.top, 0f, stripeRect.bottom,
                intArrayOf(state.accent.primaryArgb, state.accent.deepArgb),
                null, Shader.TileMode.CLAMP,
            )
        })
        // Subtle ambient wash bleeding off the stripe
        canvas.drawRect(
            rect.left + stripeW, rect.top, rect.left + 120f * u, rect.bottom,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    rect.left + stripeW, 0f, rect.left + 120f * u, 0f,
                    intArrayOf(withAlpha(state.accent.primaryArgb, 0.14f), 0x00000000),
                    null, Shader.TileMode.CLAMP,
                )
            },
        )
        canvas.restore()

        // 1px specular border around entire panel
        canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f * u
            color = 0x33FFFFFF
        })

        val contentLeft = rect.left + stripeW + padX
        var y = rect.top + padY
        if (headerH > 0f) {
            if (hasBadge) {
                val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = if (state.accent.lightContentOnAccent) 0xFF0A0A0D.toInt() else Color.WHITE
                    textSize = 15f * u
                    typeface = BroadcastFontBank.uiBold(context)
                    letterSpacing = 0.08f
                }
                val bW = badgePaint.measureText(badgeText) + 22f * u
                val bRect = RectF(contentLeft, y, contentLeft + bW, y + headerH)
                canvas.drawRoundRect(bRect, 6f * u, 6f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = state.accent.primaryArgb
                })
                val fm = badgePaint.fontMetrics
                canvas.drawText(badgeText, bRect.left + 11f * u, bRect.centerY() - (fm.ascent + fm.descent) / 2f, badgePaint)
            }
            if (hasTimer) {
                drawBroadcastClockBlock(context, canvas, state.countdownLabel, state.activeCountdownSec, rect.right - padX, y, headerH, state.accent, u)
            }
            y += headerH + 10f * u
        }

        if (headlineLayout != null) {
            canvas.save()
            canvas.translate(contentLeft, y)
            headlineLayout.draw(canvas)
            canvas.restore()
            y += headlineLayout.height + 5f * u
        }

        if (subLayout != null) {
            canvas.save()
            canvas.translate(contentLeft, y)
            subLayout.draw(canvas)
            canvas.restore()
        }
    }

    // -------------------------------------------------------------------------
    // Lower-Third Ticker (styled cleanly to match each GfxStyle)
    // -------------------------------------------------------------------------
    private fun drawTicker(
        context: Context,
        canvas: Canvas,
        state: BroadcastGraphicsState,
        width: Int,
        top: Float,
        vertical: Boolean,
        u: Float,
    ) {
        val margin = (if (vertical) 36f else 56f) * u
        val maxTotalW = width - margin * 2f
        val barHeight = 44f * u
        val tag = state.tickerTag.trim()
        val text = state.tickerText.trim()

        when (state.style) {
            GfxStyle.IG_NATIVE -> {
                val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = Color.WHITE
                    textSize = 18.5f * u
                    typeface = BroadcastFontBank.uiBold(context)
                }
                val sepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0x66FFFFFF
                    textSize = 18f * u
                    typeface = BroadcastFontBank.uiMedium(context)
                }
                val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = 0xFFE5E7EB.toInt()
                    textSize = 18.5f * u
                    typeface = BroadcastFontBank.uiMedium(context)
                }
                val dotR = 4.5f * u
                val padX = 18f * u
                val tagW = if (tag.isNotEmpty()) tagPaint.measureText(tag) else 0f
                val sep = if (tag.isNotEmpty() && text.isNotEmpty()) "  ·  " else ""
                val sepW = if (sep.isNotEmpty()) sepPaint.measureText(sep) else 0f
                val availBody = (maxTotalW - padX * 2f - dotR * 2f - 10f * u - tagW - sepW).coerceAtLeast(60f * u)
                val body = ellipsize(text, bodyPaint, availBody)
                val bodyW = if (body.isNotEmpty()) bodyPaint.measureText(body) else 0f
                val totalW = (padX * 2f + dotR * 2f + 10f * u + tagW + sepW + bodyW).coerceAtMost(maxTotalW)
                val left = if (vertical) (width - totalW) / 2f else margin
                val pill = RectF(left, top, left + totalW, top + barHeight)

                canvas.drawRoundRect(pill, barHeight / 2f, barHeight / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xC40A0B0F.toInt()
                    setShadowLayer(12f * u, 0f, 4f * u, 0x80000000.toInt())
                })
                canvas.drawRoundRect(pill, barHeight / 2f, barHeight / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.2f * u
                    color = 0x33FFFFFF
                })
                var x = pill.left + padX
                canvas.drawCircle(x + dotR, pill.centerY(), dotR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = state.accent.primaryArgb
                })
                x += dotR * 2f + 10f * u
                val fm = tagPaint.fontMetrics
                val ty = pill.centerY() - (fm.ascent + fm.descent) / 2f
                if (tag.isNotEmpty()) {
                    canvas.drawText(tag, x, ty, tagPaint)
                    x += tagW
                }
                if (sep.isNotEmpty()) {
                    canvas.drawText(sep, x, ty, sepPaint)
                    x += sepW
                }
                if (body.isNotEmpty()) {
                    canvas.drawText(body, x, ty, bodyPaint)
                }
            }

            GfxStyle.SHADOW_GLOW -> {
                val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = state.accent.primaryArgb
                    textSize = 19f * u
                    typeface = BroadcastFontBank.eyebrow(context)
                    letterSpacing = 0.04f
                    setShadowLayer(12f * u, 0f, 0f, state.accent.glowArgb)
                }
                val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = Color.WHITE
                    textSize = 19.5f * u
                    typeface = BroadcastFontBank.uiSemiBold(context)
                    setShadowLayer(12f * u, 0f, 3f * u, 0xEE000000.toInt())
                }
                val sep = if (tag.isNotEmpty() && text.isNotEmpty()) "   " else ""
                val tagW = if (tag.isNotEmpty()) tagPaint.measureText(tag) else 0f
                val sepW = if (sep.isNotEmpty()) bodyPaint.measureText(sep) else 0f
                val availBody = (maxTotalW - tagW - sepW - 24f * u).coerceAtLeast(60f * u)
                val body = ellipsize(text, bodyPaint, availBody)
                val bodyW = if (body.isNotEmpty()) bodyPaint.measureText(body) else 0f
                val totalW = tagW + sepW + bodyW
                var x = if (vertical) (width - totalW) / 2f else margin
                val fm = bodyPaint.fontMetrics
                val ty = top + barHeight / 2f - (fm.ascent + fm.descent) / 2f
                if (tag.isNotEmpty()) {
                    canvas.drawText(tag, x, ty, tagPaint)
                    x += tagW + sepW
                }
                if (body.isNotEmpty()) {
                    canvas.drawText(body, x, ty, bodyPaint)
                }
            }

            GfxStyle.EDITORIAL -> {
                val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = state.accent.primaryArgb
                    textSize = 16.5f * u
                    typeface = BroadcastFontBank.eyebrow(context)
                    letterSpacing = 0.08f
                }
                val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = 0xFFF3F4F6.toInt()
                    textSize = 17.5f * u
                    typeface = BroadcastFontBank.uiMedium(context)
                }
                val padX = 20f * u
                val tagW = if (tag.isNotEmpty()) tagPaint.measureText(tag) else 0f
                val divGap = if (tag.isNotEmpty() && text.isNotEmpty()) 26f * u else 0f
                val availBody = (maxTotalW - padX * 2f - tagW - divGap).coerceAtLeast(60f * u)
                val body = ellipsize(text, bodyPaint, availBody)
                val bodyW = if (body.isNotEmpty()) bodyPaint.measureText(body) else 0f
                val totalW = (padX * 2f + tagW + divGap + bodyW).coerceAtMost(maxTotalW)
                val left = if (vertical) (width - totalW) / 2f else margin
                val pill = RectF(left, top, left + totalW, top + barHeight)

                canvas.drawRoundRect(pill, barHeight / 2f, barHeight / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xC40B0D12.toInt()
                    setShadowLayer(16f * u, 0f, 6f * u, 0x88000000.toInt())
                })
                canvas.drawRoundRect(pill, barHeight / 2f, barHeight / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.4f * u
                    shader = LinearGradient(
                        pill.left, pill.top, pill.left, pill.bottom,
                        intArrayOf(0x66FFFFFF, 0x1AFFFFFF),
                        null, Shader.TileMode.CLAMP,
                    )
                })
                var x = pill.left + padX
                val fm = bodyPaint.fontMetrics
                val ty = pill.centerY() - (fm.ascent + fm.descent) / 2f
                if (tag.isNotEmpty()) {
                    val tfm = tagPaint.fontMetrics
                    canvas.drawText(tag, x, pill.centerY() - (tfm.ascent + tfm.descent) / 2f, tagPaint)
                    x += tagW
                }
                if (divGap > 0f) {
                    val dx = x + divGap / 2f
                    canvas.drawLine(dx, pill.top + 11f * u, dx, pill.bottom - 11f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0x44FFFFFF
                        strokeWidth = 1.2f * u
                    })
                    x += divGap
                }
                if (body.isNotEmpty()) {
                    canvas.drawText(body, x, ty, bodyPaint)
                }
            }

            GfxStyle.BROADCAST -> {
                val radius = 8f * u
                val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = if (state.accent.lightContentOnAccent) 0xFF0A0A0D.toInt() else Color.WHITE
                    textSize = 17f * u
                    typeface = BroadcastFontBank.uiBold(context)
                    letterSpacing = 0.04f
                }
                val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = Color.WHITE
                    textSize = 18.5f * u
                    typeface = BroadcastFontBank.uiSemiBold(context)
                }
                val tagW = if (tag.isNotEmpty()) tagPaint.measureText(tag) + 28f * u else 0f
                val availBody = (maxTotalW - tagW - 30f * u).coerceAtLeast(60f * u)
                val body = ellipsize(text, bodyPaint, availBody)
                val bodyW = if (body.isNotEmpty()) bodyPaint.measureText(body) + 30f * u else 0f
                val totalW = (tagW + bodyW).coerceAtMost(maxTotalW)
                val left = if (vertical) (width - totalW) / 2f else margin
                val bar = RectF(left, top, left + totalW, top + barHeight)

                canvas.drawRoundRect(bar, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xE60B0D13.toInt()
                    setShadowLayer(14f * u, 0f, 5f * u, 0x88000000.toInt())
                })
                if (tagW > 0f) {
                    canvas.save()
                    val clip = android.graphics.Path().apply {
                        addRoundRect(bar, radius, radius, android.graphics.Path.Direction.CW)
                    }
                    canvas.clipPath(clip)
                    val tRect = RectF(bar.left, bar.top, bar.left + tagW, bar.bottom)
                    canvas.drawRect(tRect, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            tRect.left, tRect.top, tRect.right, tRect.bottom,
                            intArrayOf(state.accent.primaryArgb, state.accent.deepArgb),
                            null, Shader.TileMode.CLAMP,
                        )
                    })
                    canvas.restore()
                    val fm = tagPaint.fontMetrics
                    canvas.drawText(tag, tRect.left + 14f * u, tRect.centerY() - (fm.ascent + fm.descent) / 2f, tagPaint)
                }
                canvas.drawRoundRect(bar, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.1f * u
                    color = 0x33FFFFFF
                })
                if (body.isNotEmpty()) {
                    val fm = bodyPaint.fontMetrics
                    canvas.drawText(body, bar.left + tagW + 14f * u, bar.centerY() - (fm.ascent + fm.descent) / 2f, bodyPaint)
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Shared Pills & Countdown Widgets
    // -------------------------------------------------------------------------
    private fun measureStickerPill(context: Context, text: String, height: Float, u: Float): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 17f * u
            typeface = BroadcastFontBank.uiBold(context)
            letterSpacing = 0.04f
        }
        return 14f * u * 2f + 10f * u + 8f * u + paint.measureText(text)
    }

    private fun drawWhiteStickerPill(
        context: Context,
        canvas: Canvas,
        text: String,
        left: Float,
        top: Float,
        height: Float,
        accent: GfxAccent,
        u: Float,
    ) {
        val w = measureStickerPill(context, text, height, u)
        val pill = RectF(left, top, left + w, top + height)
        canvas.drawRoundRect(pill, 13f * u, 13f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xF8FFFFFF.toInt()
            setShadowLayer(12f * u, 0f, 4f * u, 0x80000000.toInt())
        })
        val dotR = 5f * u
        val dotCx = pill.left + 14f * u + dotR
        canvas.drawCircle(dotCx, pill.centerY(), dotR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (accent == GfxAccent.GOLD) 0xFFFF2D55.toInt() else accent.primaryArgb
        })
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = 0xFF0A0A0D.toInt()
            textSize = 17f * u
            typeface = BroadcastFontBank.uiBold(context)
            letterSpacing = 0.04f
        }
        val fm = textPaint.fontMetrics
        canvas.drawText(text, dotCx + dotR + 8f * u, pill.centerY() - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun measureAccentPill(context: Context, text: String, height: Float, u: Float): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 16.5f * u
            typeface = BroadcastFontBank.eyebrow(context)
            letterSpacing = 0.08f
        }
        return 15f * u * 2f + 10f * u + 7f * u + paint.measureText(text)
    }

    private fun drawGlowAccentPill(
        context: Context,
        canvas: Canvas,
        text: String,
        left: Float,
        top: Float,
        height: Float,
        accent: GfxAccent,
        u: Float,
    ) {
        val w = measureAccentPill(context, text, height, u)
        val pill = RectF(left, top, left + w, top + height)
        canvas.drawRoundRect(pill, height / 2f, height / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent.primaryArgb
            setShadowLayer(18f * u, 0f, 0f, accent.glowArgb)
        })
        val dotR = 4.6f * u
        val dotCx = pill.left + 15f * u + dotR
        canvas.drawCircle(dotCx, pill.centerY(), dotR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (accent.lightContentOnAccent) 0xFFFF2D55.toInt() else Color.WHITE
        })
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (accent.lightContentOnAccent) 0xFF0A0A0D.toInt() else Color.WHITE
            textSize = 16.5f * u
            typeface = BroadcastFontBank.eyebrow(context)
            letterSpacing = 0.08f
        }
        val fm = textPaint.fontMetrics
        canvas.drawText(text, dotCx + dotR + 7f * u, pill.centerY() - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun formatTimerText(label: String, remainingSec: Int): Pair<String, String> {
        val finished = remainingSec <= 0
        val clean = label.trim().uppercase()
        val timeText = if (finished) "ENDED" else formatClock(remainingSec)
        return (if (!finished && clean.isNotEmpty()) "$clean " else "") to timeText
    }

    private fun measureTimerPill(context: Context, label: String, remainingSec: Int, height: Float, u: Float): Float {
        val (prefix, clock) = formatTimerText(label, remainingSec)
        val prefixPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 13.5f * u
            typeface = BroadcastFontBank.eyebrow(context)
            letterSpacing = 0.06f
        }
        val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 18.5f * u
            typeface = BroadcastFontBank.monoBold(context)
            fontFeatureSettings = "tnum"
        }
        return 14f * u * 2f + prefixPaint.measureText(prefix) + clockPaint.measureText(clock)
    }

    private fun drawTimerPill(
        context: Context,
        canvas: Canvas,
        label: String,
        remainingSec: Int,
        right: Float,
        top: Float,
        height: Float,
        accent: GfxAccent,
        gfxStyle: GfxStyle,
        u: Float,
    ) {
        val urgent = remainingSec in 1..30
        val finished = remainingSec <= 0
        val (prefix, clock) = formatTimerText(label, remainingSec)
        val prefixPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (urgent || finished) 0xFFFFE4E6.toInt() else 0xB8FFFFFF.toInt()
            textSize = 13.5f * u
            typeface = BroadcastFontBank.eyebrow(context)
            letterSpacing = 0.06f
        }
        val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.WHITE
            textSize = 18.5f * u
            typeface = BroadcastFontBank.monoBold(context)
            fontFeatureSettings = "tnum"
        }
        val pW = prefixPaint.measureText(prefix)
        val cW = clockPaint.measureText(clock)
        val totalW = 14f * u * 2f + pW + cW
        val pill = RectF(right - totalW, top, right, top + height)
        val corner = if (gfxStyle == GfxStyle.IG_NATIVE) 13f * u else height / 2f

        val bg = when {
            urgent || finished -> 0xE8FF3B5C.toInt()
            else -> 0xCC0D0E13.toInt()
        }
        canvas.drawRoundRect(pill, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bg
            if (urgent || finished) {
                setShadowLayer(16f * u, 0f, 0f, 0x99FF3B5C.toInt())
            } else {
                setShadowLayer(10f * u, 0f, 3f * u, 0x66000000.toInt())
            }
        })
        canvas.drawRoundRect(pill, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.3f * u
            color = when {
                urgent || finished -> 0xFFFF99AA.toInt()
                gfxStyle == GfxStyle.SHADOW_GLOW -> withAlpha(accent.primaryArgb, 0.55f)
                else -> 0x40FFFFFF
            }
        })
        var x = pill.left + 14f * u
        if (prefix.isNotEmpty()) {
            val pfm = prefixPaint.fontMetrics
            canvas.drawText(prefix, x, pill.centerY() - (pfm.ascent + pfm.descent) / 2f, prefixPaint)
            x += pW
        }
        val cfm = clockPaint.fontMetrics
        canvas.drawText(clock, x, pill.centerY() - (cfm.ascent + cfm.descent) / 2f, clockPaint)
    }

    private fun drawMinimalTimer(
        context: Context,
        canvas: Canvas,
        label: String,
        remainingSec: Int,
        right: Float,
        top: Float,
        height: Float,
        accent: GfxAccent,
        u: Float,
    ) {
        val urgent = remainingSec in 1..30
        val finished = remainingSec <= 0
        val (prefix, clock) = formatTimerText(label, remainingSec)
        val prefixPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (urgent || finished) 0xFFFF6B84.toInt() else 0xA8FFFFFF.toInt()
            textSize = 12.5f * u
            typeface = BroadcastFontBank.eyebrow(context)
            letterSpacing = 0.1f
        }
        val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (urgent || finished) 0xFFFF3B5C.toInt() else Color.WHITE
            textSize = 19f * u
            typeface = BroadcastFontBank.monoSemiBold(context)
            fontFeatureSettings = "tnum"
        }
        val pW = prefixPaint.measureText(prefix)
        val cW = clockPaint.measureText(clock)
        val xStart = right - (pW + cW)
        if (prefix.isNotEmpty()) {
            val pfm = prefixPaint.fontMetrics
            canvas.drawText(prefix, xStart, top + height / 2f - (pfm.ascent + pfm.descent) / 2f, prefixPaint)
        }
        val cfm = clockPaint.fontMetrics
        canvas.drawText(clock, xStart + pW, top + height / 2f - (cfm.ascent + cfm.descent) / 2f, clockPaint)
    }

    private fun drawBroadcastClockBlock(
        context: Context,
        canvas: Canvas,
        label: String,
        remainingSec: Int,
        right: Float,
        top: Float,
        height: Float,
        accent: GfxAccent,
        u: Float,
    ) {
        val urgent = remainingSec in 1..30
        val finished = remainingSec <= 0
        val (prefix, clock) = formatTimerText(label, remainingSec)
        val prefixPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (urgent || finished) 0xFFFFE4E6.toInt() else 0xAAFFFFFF.toInt()
            textSize = 12f * u
            typeface = BroadcastFontBank.eyebrow(context)
            letterSpacing = 0.08f
        }
        val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.WHITE
            textSize = 18.5f * u
            typeface = BroadcastFontBank.monoBold(context)
            fontFeatureSettings = "tnum"
        }
        val pW = prefixPaint.measureText(prefix)
        val cW = clockPaint.measureText(clock)
        val boxW = pW + cW + 20f * u
        val box = RectF(right - boxW, top, right, top + height)
        canvas.drawRoundRect(box, 6f * u, 6f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (urgent || finished) 0xE6FF3B5C.toInt() else 0xAA000000.toInt()
        })
        canvas.drawRoundRect(box, 6f * u, 6f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * u
            color = if (urgent || finished) 0xFFFF99AA.toInt() else withAlpha(accent.primaryArgb, 0.4f)
        })
        var x = box.left + 10f * u
        if (prefix.isNotEmpty()) {
            val pfm = prefixPaint.fontMetrics
            canvas.drawText(prefix, x, box.centerY() - (pfm.ascent + pfm.descent) / 2f, prefixPaint)
            x += pW
        }
        val cfm = clockPaint.fontMetrics
        canvas.drawText(clock, x, box.centerY() - (cfm.ascent + cfm.descent) / 2f, clockPaint)
    }

    private fun drawStandaloneCountdown(
        context: Context,
        canvas: Canvas,
        state: BroadcastGraphicsState,
        width: Int,
        height: Int,
        vertical: Boolean,
        u: Float,
        lowerAnchorBottom: Float,
    ) {
        val h = 44f * u
        val top = resolveTop(state.bannerSlot, height, vertical, h, lowerAnchorBottom)
        val w = measureTimerPill(context, state.countdownLabel, state.activeCountdownSec, h, u)
        drawTimerPill(context, canvas, state.countdownLabel, state.activeCountdownSec, (width + w) / 2f, top, h, state.accent, state.style, u)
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

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------
    private fun resolveTop(
        slot: GfxBannerSlot,
        height: Int,
        vertical: Boolean,
        blockHeight: Float,
        lowerAnchorBottom: Float,
    ): Float = when (slot) {
        GfxBannerSlot.LOWER_SAFE -> (lowerAnchorBottom - blockHeight).coerceAtLeast(if (vertical) 0.14f * height else 0.06f * height)
        else -> (if (vertical) slot.topFractionVertical else slot.topFractionHorizontal) * height
    }

    private fun createHeadlinePaint(
        context: Context,
        font: GfxFont,
        vertical: Boolean,
        u: Float,
        verticalSize: Float,
        horizontalSize: Float,
    ): TextPaint {
        val scaleAdj = when (font) {
            GfxFont.BEBAS -> 1.18f
            GfxFont.ANTON -> 1.04f
            GfxFont.EDITORIAL_SERIF -> 1.06f
            else -> 1f
        }
        val tracking = when (font) {
            GfxFont.BEBAS -> 0.025f
            GfxFont.ANTON -> 0.01f
            GfxFont.EDITORIAL_SERIF -> -0.01f
            GfxFont.MONTSERRAT -> -0.03f
            GfxFont.JAKARTA -> -0.025f
        }
        return TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = BroadcastFontBank.headline(context, font)
            textSize = (if (vertical) verticalSize else horizontalSize) * scaleAdj * u
            letterSpacing = tracking
        }
    }

    private fun normalizeHeadline(text: String, font: GfxFont): String = when (font) {
        GfxFont.BEBAS, GfxFont.ANTON -> text.uppercase()
        else -> text
    }

    private fun buildAccentHeadlineSpan(text: String, accentArgb: Int): CharSequence {
        if (text.isEmpty()) return text
        val span = SpannableString(text)
        // Highlight key money/number token first (e.g. "$100", "50%"), else the first 1-2 words before em-dash.
        val tokenRegex = Regex("""\$[\d,.]+%?|\b\d+(?:\.\d+)?%?\b|\b(FREE|WIN|LIVE|DROP|NOW)\b""", RegexOption.IGNORE_CASE)
        val match = tokenRegex.find(text)
        if (match != null) {
            span.setSpan(ForegroundColorSpan(accentArgb), match.range.first, match.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return span
        }
        val dashIdx = text.indexOf('—').takeIf { it > 0 } ?: text.indexOf('-').takeIf { it > 0 }
        val end = if (dashIdx != null) dashIdx else text.indexOf(' ').takeIf { it > 0 } ?: text.length
        span.setSpan(ForegroundColorSpan(accentArgb), 0, end.coerceAtMost(text.length), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return span
    }

    private fun makeStaticLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        alignment: Layout.Alignment,
        maxLines: Int,
        lineSpacingMult: Float,
    ): StaticLayout? {
        if (text.isEmpty()) return null
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(alignment)
            .setMaxLines(maxLines)
            .setLineSpacing(0f, lineSpacingMult)
            .setIncludePad(false)
            .build()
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
