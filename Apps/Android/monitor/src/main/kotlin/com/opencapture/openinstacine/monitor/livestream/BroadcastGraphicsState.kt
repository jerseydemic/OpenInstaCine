package com.opencapture.openinstacine.monitor.livestream

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.opencapture.opencine.runtime.MonitorBroadcastOverlay
import com.opencapture.opencine.runtime.MonitorCleanPictureTap
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class GfxStyle(val label: String) {
    /** @rich_anthill style: pure white sticker pill + clean stroked floating display text. */
    IG_NATIVE("IG Native"),
    /** @devinjatho style: feathered vignette + zero-stroke deep drop shadow & accent glow. */
    SHADOW_GLOW("Shadow Glow"),
    /** Gawx / Apple Live Activity style: smoked frosted glass card with specular white border. */
    EDITORIAL("Editorial"),
    /** Modern ESPN / F1 / creator studio lower-third bar with left gradient accent stripe. */
    BROADCAST("Broadcast"),
    ;

    companion object {
        fun fromName(raw: String?): GfxStyle = entries.firstOrNull { it.name == raw } ?: IG_NATIVE
    }
}

enum class GfxFont(val label: String) {
    JAKARTA("Jakarta"),
    MONTSERRAT("Montserrat"),
    EDITORIAL_SERIF("Serif"),
    BEBAS("Bebas"),
    ANTON("Anton"),
    ;

    companion object {
        fun fromName(raw: String?): GfxFont = entries.firstOrNull { it.name == raw } ?: MONTSERRAT
    }
}

enum class GfxAccent(val label: String, val primaryArgb: Int, val glowArgb: Int, val deepArgb: Int) {
    GOLD("Gold", 0xFFF5C542.toInt(), 0x77F5C542, 0xFFD99A18.toInt()),
    CRIMSON("Crimson", 0xFFFF3B5C.toInt(), 0x80FF3B5C.toInt(), 0xFFD11B3F.toInt()),
    COBALT("Cobalt", 0xFF3B82F6.toInt(), 0x803B82F6.toInt(), 0xFF1D4ED8.toInt()),
    EMERALD("Emerald", 0xFF10B981.toInt(), 0x7710B981, 0xFF047857.toInt()),
    ;

    val lightContentOnAccent: Boolean get() = this == GOLD

    companion object {
        fun fromName(raw: String?): GfxAccent = entries.firstOrNull { it.name == raw } ?: GOLD
    }
}

enum class GfxBannerSlot(val label: String, val topFractionVertical: Float, val topFractionHorizontal: Float) {
    /** Sits right below Instagram Live's top avatar/viewer count. */
    IG_SAFE_TOP("IG Safe Top", 0.145f, 0.06f),
    UPPER_THIRD("Upper Third", 0.23f, 0.14f),
    /** Sits cleanly above Instagram Live's bottom comment scroll, keeping faces unobstructed. */
    LOWER_SAFE("Above Chat", 0.54f, 0.72f),
    ;

    companion object {
        fun fromName(raw: String?): GfxBannerSlot = entries.firstOrNull { it.name == raw } ?: LOWER_SAFE
    }
}

enum class GfxTimerPosition(val label: String) {
    INLINE("In Banner"),
    TOP_CENTER("Top Center"),
    TOP_LEFT("Top Left"),
    TOP_RIGHT("Top Right"),
    CENTER_HERO("Center Stage"),
    ABOVE_CHAT("Above Chat"),
    ;

    companion object {
        fun fromName(raw: String?): GfxTimerPosition = entries.firstOrNull { it.name == raw } ?: TOP_CENTER
    }
}

enum class GfxTimerSize(val label: String) {
    COMPACT("Compact"),
    LARGE("Large"),
    HERO("Hero"),
    ;

    companion object {
        fun fromName(raw: String?): GfxTimerSize = entries.firstOrNull { it.name == raw } ?: LARGE
    }
}

enum class GfxCorner(val label: String) {
    TOP_LEFT("TL"),
    TOP_RIGHT("TR"),
    BOTTOM_LEFT("BL"),
    BOTTOM_RIGHT("BR"),
    ;

    companion object {
        fun fromName(raw: String?): GfxCorner = entries.firstOrNull { it.name == raw } ?: TOP_RIGHT
    }
}

/** Monotonic frame wrapper so Compose always redraws reused double-buffered bitmaps. */
data class GfxPreviewFrame(
    val bitmap: ImageBitmap,
    val seq: Long,
)

data class BroadcastGfxPreset(
    val id: String,
    val name: String,
    val style: GfxStyle = GfxStyle.IG_NATIVE,
    val font: GfxFont = GfxFont.MONTSERRAT,
    val badgeText: String,
    val headline: String,
    val subtext: String,
    val accent: GfxAccent,
    val bannerSlot: GfxBannerSlot = GfxBannerSlot.LOWER_SAFE,
    val bannerEnabled: Boolean = true,
    val countdownEnabled: Boolean = false,
    val countdownLabel: String = "ENDS IN",
    val countdownDurationSec: Int = 300,
    val timerPosition: GfxTimerPosition = GfxTimerPosition.TOP_CENTER,
    val timerSize: GfxTimerSize = GfxTimerSize.LARGE,
    val tickerEnabled: Boolean = true,
    val tickerTag: String = "@kingdemic",
    val tickerText: String = "Tap Follow + Drop Your City",
)

data class BroadcastGraphicsState(
    val enabled: Boolean = false,
    val style: GfxStyle = GfxStyle.IG_NATIVE,
    val font: GfxFont = GfxFont.MONTSERRAT,
    val bannerEnabled: Boolean = true,
    val badgeText: String = "GIVEAWAY LIVE",
    val headline: String = "WIN \$100 — COMMENT TO ENTER",
    val subtext: String = "Follow @kingdemic + share this live",
    val accent: GfxAccent = GfxAccent.GOLD,
    val bannerSlot: GfxBannerSlot = GfxBannerSlot.LOWER_SAFE,
    val countdownEnabled: Boolean = false,
    val countdownLabel: String = "DRAW IN",
    val countdownDurationSec: Int = 300,
    val countdownEndsAtMs: Long? = null,
    val countdownRemainingSec: Int = 300,
    val timerPosition: GfxTimerPosition = GfxTimerPosition.TOP_CENTER,
    val timerSize: GfxTimerSize = GfxTimerSize.LARGE,
    val tickerEnabled: Boolean = true,
    val tickerTag: String = "@kingdemic",
    val tickerText: String = "Comment 'WIN' + Share Live",
    val imageEnabled: Boolean = false,
    val imagePath: String? = null,
    val imageCorner: GfxCorner = GfxCorner.TOP_RIGHT,
    val imageScale: Float = 0.22f,
    val presets: List<BroadcastGfxPreset> = defaultPresets(),
) {
    val activeCountdownMs: Long
        get() = countdownEndsAtMs?.let { end ->
            (end - System.currentTimeMillis()).coerceAtLeast(0L)
        } ?: (countdownRemainingSec.coerceAtLeast(0) * 1000L)

    val activeCountdownSec: Int
        get() = (activeCountdownMs / 1000L).toInt().coerceAtLeast(0)

    val countdownRunning: Boolean get() = countdownEndsAtMs != null

    companion object {
        fun defaultPresets(): List<BroadcastGfxPreset> = listOf(
            BroadcastGfxPreset(
                id = "giveaway",
                name = "Giveaway",
                style = GfxStyle.IG_NATIVE,
                font = GfxFont.MONTSERRAT,
                badgeText = "GIVEAWAY LIVE",
                headline = "WIN \$100 — COMMENT TO ENTER",
                subtext = "Follow @kingdemic + share this live",
                accent = GfxAccent.GOLD,
                bannerSlot = GfxBannerSlot.LOWER_SAFE,
                countdownEnabled = true,
                countdownLabel = "DRAW IN",
                countdownDurationSec = 300,
                timerPosition = GfxTimerPosition.TOP_CENTER,
                timerSize = GfxTimerSize.LARGE,
                tickerTag = "@kingdemic",
                tickerText = "Comment 'WIN' + Share Live",
            ),
            BroadcastGfxPreset(
                id = "flash_drop",
                name = "Flash Drop",
                style = GfxStyle.SHADOW_GLOW,
                font = GfxFont.ANTON,
                badgeText = "FLASH DROP",
                headline = "LIMITED SPOTS — ACT FAST",
                subtext = "Link in bio before timer hits 0",
                accent = GfxAccent.CRIMSON,
                bannerSlot = GfxBannerSlot.LOWER_SAFE,
                countdownEnabled = true,
                countdownLabel = "CLOSES IN",
                countdownDurationSec = 180,
                timerPosition = GfxTimerPosition.TOP_CENTER,
                timerSize = GfxTimerSize.LARGE,
                tickerTag = "LIVE DROP",
                tickerText = "DM 'DROP' for early access",
            ),
            BroadcastGfxPreset(
                id = "follow_share",
                name = "Follow & Share",
                style = GfxStyle.EDITORIAL,
                font = GfxFont.EDITORIAL_SERIF,
                badgeText = "LIVE NOW",
                headline = "Follow @kingdemic",
                subtext = "Share this live with a friend",
                accent = GfxAccent.GOLD,
                bannerSlot = GfxBannerSlot.LOWER_SAFE,
                countdownEnabled = false,
                timerPosition = GfxTimerPosition.INLINE,
                timerSize = GfxTimerSize.COMPACT,
                tickerTag = "@kingdemic",
                tickerText = "New Reels & Lives every week",
            ),
            BroadcastGfxPreset(
                id = "live_qa",
                name = "Live Q&A",
                style = GfxStyle.BROADCAST,
                font = GfxFont.JAKARTA,
                badgeText = "OPEN Q&A",
                headline = "DROP YOUR QUESTIONS",
                subtext = "Answering everything live",
                accent = GfxAccent.COBALT,
                bannerSlot = GfxBannerSlot.LOWER_SAFE,
                countdownEnabled = false,
                timerPosition = GfxTimerPosition.INLINE,
                timerSize = GfxTimerSize.COMPACT,
                tickerTag = "Q&A LIVE",
                tickerText = "Ask anything in the chat",
            ),
        )
    }
}

/**
 * Owns broadcast graphic state, persistence, ~15fps double-buffered animated countdown rendering,
 * custom PNG import, and live submission to [MonitorCleanPictureTap].
 */
class BroadcastGraphicsController(
    context: Context,
    private val cleanPicture: MonitorCleanPictureTap?,
    private val scope: CoroutineScope,
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val versionCounter = AtomicLong(0L)
    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<BroadcastGraphicsState> = _state.asStateFlow()

    private val _previewFrame = MutableStateFlow<GfxPreviewFrame?>(null)
    val previewFrame: StateFlow<GfxPreviewFrame?> = _previewFrame.asStateFlow()

    private val _isVertical = MutableStateFlow(true)
    val isVertical: StateFlow<Boolean> = _isVertical.asStateFlow()

    @Volatile private var cachedLogoPath: String? = null
    @Volatile private var cachedLogoBitmap: Bitmap? = null
    private var renderJob: Job? = null
    private var tickJob: Job? = null

    // Reusable double-buffered offscreen canvas & RGBA upload buffers (zero per-frame heap churn).
    private val bufferLock = Any()
    private var bufW = 0
    private var bufH = 0
    private var bufIdx = 0
    private val bitmaps = arrayOfNulls<Bitmap>(2)
    private val imageBitmaps = arrayOfNulls<ImageBitmap>(2)
    private val rgbaBuffers = arrayOfNulls<ByteArray>(2)

    init {
        scheduleRender()
        ensureTicker()
    }

    /** Returns true once on the first launch after upgrading so the monitor starts clean in Simple mode. */
    fun consumeFirstSimpleHudInit(): Boolean {
        if (prefs.getBoolean(KEY_SIMPLE_HUD_INIT, false)) return false
        prefs.edit().putBoolean(KEY_SIMPLE_HUD_INIT, true).apply()
        return true
    }

    fun setVertical(vertical: Boolean) {
        if (_isVertical.value == vertical) return
        _isVertical.value = vertical
        scheduleRender()
    }

    fun setEnabled(enabled: Boolean) {
        mutate { it.copy(enabled = enabled) }
    }

    fun update(transform: (BroadcastGraphicsState) -> BroadcastGraphicsState) {
        mutate(transform)
    }

    fun applyPreset(preset: BroadcastGfxPreset) {
        mutate { current ->
            current.copy(
                style = preset.style,
                font = preset.font,
                bannerEnabled = preset.bannerEnabled,
                badgeText = preset.badgeText,
                headline = preset.headline,
                subtext = preset.subtext,
                accent = preset.accent,
                bannerSlot = preset.bannerSlot,
                countdownEnabled = preset.countdownEnabled,
                countdownLabel = preset.countdownLabel,
                countdownDurationSec = preset.countdownDurationSec,
                countdownEndsAtMs = null,
                countdownRemainingSec = preset.countdownDurationSec,
                timerPosition = preset.timerPosition,
                timerSize = preset.timerSize,
                tickerEnabled = preset.tickerEnabled,
                tickerTag = preset.tickerTag,
                tickerText = preset.tickerText,
            )
        }
    }

    fun saveCurrentAsPreset(name: String) {
        val cleanName = name.trim().take(24)
        if (cleanName.isEmpty()) return
        mutate { current ->
            val preset = BroadcastGfxPreset(
                id = "custom-${UUID.randomUUID()}",
                name = cleanName,
                style = current.style,
                font = current.font,
                badgeText = current.badgeText,
                headline = current.headline,
                subtext = current.subtext,
                accent = current.accent,
                bannerSlot = current.bannerSlot,
                bannerEnabled = current.bannerEnabled,
                countdownEnabled = current.countdownEnabled,
                countdownLabel = current.countdownLabel,
                countdownDurationSec = current.countdownDurationSec,
                timerPosition = current.timerPosition,
                timerSize = current.timerSize,
                tickerEnabled = current.tickerEnabled,
                tickerTag = current.tickerTag,
                tickerText = current.tickerText,
            )
            current.copy(presets = current.presets + preset)
        }
    }

    fun deletePreset(id: String) {
        mutate { current ->
            val next = current.presets.filterNot { it.id == id }
            current.copy(presets = if (next.isEmpty()) BroadcastGraphicsState.defaultPresets() else next)
        }
    }

    fun startCountdown(seconds: Int? = null) {
        mutate { current ->
            val dur = (seconds ?: current.countdownRemainingSec.takeIf { it > 0 } ?: current.countdownDurationSec)
                .coerceIn(10, 3600)
            current.copy(
                countdownEnabled = true,
                countdownDurationSec = seconds?.coerceIn(10, 3600) ?: current.countdownDurationSec,
                countdownRemainingSec = dur,
                countdownEndsAtMs = System.currentTimeMillis() + dur * 1000L,
            )
        }
    }

    fun pauseCountdown() {
        mutate { current ->
            current.copy(
                countdownRemainingSec = current.activeCountdownSec,
                countdownEndsAtMs = null,
            )
        }
    }

    fun resetCountdown(seconds: Int? = null) {
        mutate { current ->
            val dur = (seconds ?: current.countdownDurationSec).coerceIn(10, 3600)
            current.copy(
                countdownDurationSec = dur,
                countdownRemainingSec = dur,
                countdownEndsAtMs = null,
            )
        }
    }

    fun importImage(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val decoded = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                } ?: error("Could not decode image")
                val scaled = scaleDownKeepingAlpha(decoded, MAX_LOGO_DIM)
                val dir = File(appContext.filesDir, "broadcast_gfx").apply { mkdirs() }
                val dest = File(dir, "overlay_logo.png")
                FileOutputStream(dest).use { out ->
                    scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                if (scaled !== decoded) decoded.recycle()
                synchronized(this@BroadcastGraphicsController) {
                    cachedLogoBitmap?.recycle()
                    cachedLogoBitmap = scaled
                    cachedLogoPath = dest.absolutePath
                }
                mutate { it.copy(imagePath = dest.absolutePath, imageEnabled = true) }
            }.onFailure { error ->
                Log.w(TAG, "Failed to import broadcast graphic image", error)
            }
        }
    }

    fun clearImage() {
        val oldPath = _state.value.imagePath
        synchronized(this) {
            cachedLogoBitmap?.recycle()
            cachedLogoBitmap = null
            cachedLogoPath = null
        }
        if (oldPath != null) runCatching { File(oldPath).delete() }
        mutate { it.copy(imagePath = null, imageEnabled = false) }
    }

    private fun mutate(transform: (BroadcastGraphicsState) -> BroadcastGraphicsState) {
        val next = transform(_state.value)
        _state.value = next
        saveState(next)
        scheduleRender()
        ensureTicker()
    }

    private fun ensureTicker() {
        val snapshot = _state.value
        val needsTick = snapshot.enabled && snapshot.countdownEnabled &&
            (snapshot.countdownEndsAtMs != null || snapshot.timerSize != GfxTimerSize.COMPACT || snapshot.countdownRemainingSec == 0)
        if (!needsTick) {
            tickJob?.cancel()
            tickJob = null
            return
        }
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive) {
                delay(ANIM_FRAME_MS)
                val current = _state.value
                if (!current.enabled || !current.countdownEnabled) break
                val end = current.countdownEndsAtMs
                if (end != null) {
                    val remainingMs = (end - System.currentTimeMillis()).coerceAtLeast(0L)
                    if (remainingMs == 0L) {
                        _state.value = current.copy(countdownEndsAtMs = null, countdownRemainingSec = 0)
                        saveState(_state.value)
                    }
                }
                renderFrameSync()
            }
        }
    }

    private fun scheduleRender() {
        val snapshot = _state.value
        renderJob?.cancel()
        if (!snapshot.enabled) {
            cleanPicture?.setBroadcastOverlay(null)
            _previewFrame.value = null
            return
        }
        renderJob = scope.launch(Dispatchers.Default) {
            renderFrameSync()
        }
    }

    private suspend fun renderFrameSync() {
        val snapshot = _state.value
        if (!snapshot.enabled) return
        val vertical = _isVertical.value
        val width = if (vertical) 720 else 1280
        val height = if (vertical) 1280 else 720
        val logo = loadLogoIfNeeded(snapshot.imagePath)
        val nowMs = System.currentTimeMillis()
        val remainingMs = snapshot.activeCountdownMs

        val (bmp, imgBmp, rgba) = synchronized(bufferLock) {
            if (bufW != width || bufH != height || bitmaps[0] == null) {
                bufW = width
                bufH = height
                for (i in 0..1) {
                    val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmaps[i] = b
                    imageBitmaps[i] = b.asImageBitmap()
                    rgbaBuffers[i] = ByteArray(width * height * 4)
                }
                bufIdx = 0
            }
            val slot = bufIdx
            bufIdx = 1 - bufIdx
            Triple(bitmaps[slot]!!, imageBitmaps[slot]!!, rgbaBuffers[slot]!!)
        }

        bmp.eraseColor(Color.TRANSPARENT)
        BroadcastGraphicsRenderer.render(appContext, snapshot, width, height, logo, nowMs, remainingMs, bmp)
        bmp.copyPixelsToBuffer(ByteBuffer.wrap(rgba))
        val version = versionCounter.incrementAndGet()
        cleanPicture?.setBroadcastOverlay(MonitorBroadcastOverlay(width, height, rgba, version))
        val frame = GfxPreviewFrame(imgBmp, version)
        withContext(Dispatchers.Main.immediate) {
            if (_state.value.enabled) {
                _previewFrame.value = frame
            }
        }
    }

    private fun loadLogoIfNeeded(path: String?): Bitmap? = synchronized(this) {
        if (path.isNullOrBlank()) return null
        if (path == cachedLogoPath && cachedLogoBitmap?.isRecycled == false) return cachedLogoBitmap
        val file = File(path)
        if (!file.isFile) return null
        val decoded = runCatching { BitmapFactory.decodeFile(path) }.getOrNull() ?: return null
        cachedLogoBitmap?.recycle()
        cachedLogoBitmap = decoded
        cachedLogoPath = path
        decoded
    }

    private fun scaleDownKeepingAlpha(src: Bitmap, maxDim: Int): Bitmap {
        val largest = max(src.width, src.height)
        if (largest <= maxDim) return src
        val scale = maxDim.toFloat() / largest
        val w = (src.width * scale).roundToInt().coerceAtLeast(1)
        val h = (src.height * scale).roundToInt().coerceAtLeast(1)
        val matrix = Matrix().apply { postScale(w.toFloat() / src.width, h.toFloat() / src.height) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    private fun saveState(s: BroadcastGraphicsState) {
        val presetsArr = JSONArray()
        for (p in s.presets) {
            presetsArr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("style", p.style.name)
                    .put("font", p.font.name)
                    .put("badgeText", p.badgeText)
                    .put("headline", p.headline)
                    .put("subtext", p.subtext)
                    .put("accent", p.accent.name)
                    .put("bannerSlot", p.bannerSlot.name)
                    .put("bannerEnabled", p.bannerEnabled)
                    .put("countdownEnabled", p.countdownEnabled)
                    .put("countdownLabel", p.countdownLabel)
                    .put("countdownDurationSec", p.countdownDurationSec)
                    .put("timerPosition", p.timerPosition.name)
                    .put("timerSize", p.timerSize.name)
                    .put("tickerEnabled", p.tickerEnabled)
                    .put("tickerTag", p.tickerTag)
                    .put("tickerText", p.tickerText)
            )
        }
        val json = JSONObject()
            .put("enabled", s.enabled)
            .put("style", s.style.name)
            .put("font", s.font.name)
            .put("bannerEnabled", s.bannerEnabled)
            .put("badgeText", s.badgeText)
            .put("headline", s.headline)
            .put("subtext", s.subtext)
            .put("accent", s.accent.name)
            .put("bannerSlot", s.bannerSlot.name)
            .put("countdownEnabled", s.countdownEnabled)
            .put("countdownLabel", s.countdownLabel)
            .put("countdownDurationSec", s.countdownDurationSec)
            .put("countdownRemainingSec", s.activeCountdownSec)
            .put("timerPosition", s.timerPosition.name)
            .put("timerSize", s.timerSize.name)
            .put("tickerEnabled", s.tickerEnabled)
            .put("tickerTag", s.tickerTag)
            .put("tickerText", s.tickerText)
            .put("imageEnabled", s.imageEnabled)
            .put("imagePath", s.imagePath ?: "")
            .put("imageCorner", s.imageCorner.name)
            .put("imageScale", s.imageScale.toDouble())
            .put("presets", presetsArr)
        prefs.edit().putString(KEY_STATE, json.toString()).apply()
    }

    private fun loadState(): BroadcastGraphicsState {
        val raw = prefs.getString(KEY_STATE, null) ?: return BroadcastGraphicsState()
        return runCatching {
            val o = JSONObject(raw)
            val presetsArr = o.optJSONArray("presets")
            val presets = buildList {
                if (presetsArr != null) {
                    for (i in 0 until presetsArr.length()) {
                        val p = presetsArr.optJSONObject(i) ?: continue
                        val id = p.optString("id", "preset-$i")
                        val fallbackStyle = when (id) {
                            "flash_drop" -> GfxStyle.SHADOW_GLOW
                            "follow_share" -> GfxStyle.EDITORIAL
                            "live_qa" -> GfxStyle.BROADCAST
                            else -> GfxStyle.IG_NATIVE
                        }
                        val fallbackFont = when (id) {
                            "flash_drop" -> GfxFont.ANTON
                            "follow_share" -> GfxFont.EDITORIAL_SERIF
                            "live_qa" -> GfxFont.JAKARTA
                            else -> GfxFont.MONTSERRAT
                        }
                        val fallbackTimerPos = when (id) {
                            "giveaway", "flash_drop" -> GfxTimerPosition.TOP_CENTER
                            else -> GfxTimerPosition.INLINE
                        }
                        val fallbackTimerSize = when (id) {
                            "giveaway", "flash_drop" -> GfxTimerSize.LARGE
                            else -> GfxTimerSize.COMPACT
                        }
                        add(
                            BroadcastGfxPreset(
                                id = id,
                                name = p.optString("name", "Preset"),
                                style = if (p.has("style")) GfxStyle.fromName(p.optString("style")) else fallbackStyle,
                                font = if (p.has("font")) GfxFont.fromName(p.optString("font")) else fallbackFont,
                                badgeText = p.optString("badgeText", "GIVEAWAY LIVE"),
                                headline = p.optString("headline", ""),
                                subtext = p.optString("subtext", ""),
                                accent = GfxAccent.fromName(p.optString("accent")),
                                bannerSlot = GfxBannerSlot.fromName(p.optString("bannerSlot")),
                                bannerEnabled = p.optBoolean("bannerEnabled", true),
                                countdownEnabled = p.optBoolean("countdownEnabled", false),
                                countdownLabel = p.optString("countdownLabel", "ENDS IN"),
                                countdownDurationSec = p.optInt("countdownDurationSec", 300),
                                timerPosition = if (p.has("timerPosition")) GfxTimerPosition.fromName(p.optString("timerPosition")) else fallbackTimerPos,
                                timerSize = if (p.has("timerSize")) GfxTimerSize.fromName(p.optString("timerSize")) else fallbackTimerSize,
                                tickerEnabled = p.optBoolean("tickerEnabled", true),
                                tickerTag = p.optString("tickerTag", "@kingdemic"),
                                tickerText = p.optString("tickerText", ""),
                            )
                        )
                    }
                }
            }.ifEmpty { BroadcastGraphicsState.defaultPresets() }
            val imgPath = o.optString("imagePath").takeIf { it.isNotBlank() && File(it).isFile }
            BroadcastGraphicsState(
                // Always start OFF on cold launch so stale banners never ambush a stream.
                enabled = false,
                style = GfxStyle.fromName(o.optString("style")),
                font = GfxFont.fromName(o.optString("font")),
                bannerEnabled = o.optBoolean("bannerEnabled", true),
                badgeText = o.optString("badgeText", "GIVEAWAY LIVE"),
                headline = o.optString("headline", "WIN \$100 — COMMENT TO ENTER"),
                subtext = o.optString("subtext", "Follow @kingdemic + share this live"),
                accent = GfxAccent.fromName(o.optString("accent")),
                bannerSlot = GfxBannerSlot.fromName(o.optString("bannerSlot")),
                countdownEnabled = o.optBoolean("countdownEnabled", false),
                countdownLabel = o.optString("countdownLabel", "DRAW IN"),
                countdownDurationSec = o.optInt("countdownDurationSec", 300).coerceIn(10, 3600),
                countdownEndsAtMs = null,
                countdownRemainingSec = o.optInt("countdownRemainingSec", 300).coerceIn(0, 3600),
                timerPosition = GfxTimerPosition.fromName(o.optString("timerPosition")),
                timerSize = GfxTimerSize.fromName(o.optString("timerSize")),
                tickerEnabled = o.optBoolean("tickerEnabled", true),
                tickerTag = o.optString("tickerTag", "@kingdemic"),
                tickerText = o.optString("tickerText", "Comment 'WIN' + Share Live"),
                imageEnabled = o.optBoolean("imageEnabled", false) && imgPath != null,
                imagePath = imgPath,
                imageCorner = GfxCorner.fromName(o.optString("imageCorner")),
                imageScale = o.optDouble("imageScale", 0.22).toFloat().coerceIn(0.08f, 0.45f),
                presets = presets,
            )
        }.getOrElse { BroadcastGraphicsState() }
    }

    override fun close() {
        tickJob?.cancel()
        renderJob?.cancel()
        cleanPicture?.setBroadcastOverlay(null)
        synchronized(this) {
            cachedLogoBitmap?.recycle()
            cachedLogoBitmap = null
        }
        synchronized(bufferLock) {
            bitmaps[0] = null
            bitmaps[1] = null
            imageBitmaps[0] = null
            imageBitmaps[1] = null
            rgbaBuffers[0] = null
            rgbaBuffers[1] = null
        }
    }

    private companion object {
        const val TAG = "BroadcastGfx"
        const val PREFS_NAME = "openinstacine.broadcast_gfx"
        const val KEY_STATE = "state_json"
        const val KEY_SIMPLE_HUD_INIT = "simple_hud_initialized"
        const val MAX_LOGO_DIM = 512
        const val ANIM_FRAME_MS = 66L // ~15 fps smooth animated countdowns & sheen sweeps
    }
}
