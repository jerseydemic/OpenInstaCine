package com.opencapture.openinstacine.monitor.livestream

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

enum class GfxAccent(val label: String, val primaryArgb: Int, val glowArgb: Int) {
    GOLD("Gold", 0xFFF5C542.toInt(), 0x55F5C542),
    CRIMSON("Crimson", 0xFFFF3B5C.toInt(), 0x55FF3B5C),
    COBALT("Cobalt", 0xFF3B82F6.toInt(), 0x553B82F6),
    EMERALD("Emerald", 0xFF10B981.toInt(), 0x5510B981),
    ;

    companion object {
        fun fromName(raw: String?): GfxAccent = entries.firstOrNull { it.name == raw } ?: GOLD
    }
}

enum class GfxBannerSlot(val label: String, val topFractionVertical: Float, val topFractionHorizontal: Float) {
    /** Sits right below Instagram Live's top avatar/viewer count. */
    IG_SAFE_TOP("IG Safe Top", 0.145f, 0.06f),
    UPPER_THIRD("Upper Third", 0.24f, 0.14f),
    /** Sits cleanly above Instagram Live's bottom comment scroll. */
    LOWER_SAFE("Above Chat", 0.56f, 0.72f),
    ;

    companion object {
        fun fromName(raw: String?): GfxBannerSlot = entries.firstOrNull { it.name == raw } ?: IG_SAFE_TOP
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

data class BroadcastGfxPreset(
    val id: String,
    val name: String,
    val badgeText: String,
    val headline: String,
    val subtext: String,
    val accent: GfxAccent,
    val bannerSlot: GfxBannerSlot = GfxBannerSlot.IG_SAFE_TOP,
    val bannerEnabled: Boolean = true,
    val countdownEnabled: Boolean = false,
    val countdownLabel: String = "ENDS IN",
    val countdownDurationSec: Int = 300,
    val tickerEnabled: Boolean = true,
    val tickerTag: String = "@kingdemic",
    val tickerText: String = "Tap Follow + Drop Your City",
)

data class BroadcastGraphicsState(
    val enabled: Boolean = false,
    val bannerEnabled: Boolean = true,
    val badgeText: String = "GIVEAWAY LIVE",
    val headline: String = "WIN \$100 — COMMENT TO ENTER",
    val subtext: String = "Follow @kingdemic + share this live",
    val accent: GfxAccent = GfxAccent.GOLD,
    val bannerSlot: GfxBannerSlot = GfxBannerSlot.IG_SAFE_TOP,
    val countdownEnabled: Boolean = false,
    val countdownLabel: String = "ENDS IN",
    val countdownDurationSec: Int = 300,
    val countdownEndsAtMs: Long? = null,
    val countdownRemainingSec: Int = 300,
    val tickerEnabled: Boolean = true,
    val tickerTag: String = "@kingdemic",
    val tickerText: String = "Tap Follow + Drop Your City",
    val imageEnabled: Boolean = false,
    val imagePath: String? = null,
    val imageCorner: GfxCorner = GfxCorner.TOP_RIGHT,
    val imageScale: Float = 0.22f,
    val presets: List<BroadcastGfxPreset> = defaultPresets(),
) {
    val activeCountdownSec: Int
        get() = countdownEndsAtMs?.let { end ->
            ((end - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L).toInt()
        } ?: countdownRemainingSec.coerceAtLeast(0)

    val countdownRunning: Boolean get() = countdownEndsAtMs != null

    companion object {
        fun defaultPresets(): List<BroadcastGfxPreset> = listOf(
            BroadcastGfxPreset(
                id = "giveaway",
                name = "Giveaway",
                badgeText = "GIVEAWAY LIVE",
                headline = "WIN \$100 — COMMENT TO ENTER",
                subtext = "Follow @kingdemic + share this live",
                accent = GfxAccent.GOLD,
                countdownEnabled = true,
                countdownLabel = "DRAW IN",
                countdownDurationSec = 300,
                tickerTag = "@kingdemic",
                tickerText = "Comment 'WIN' + Share Live",
            ),
            BroadcastGfxPreset(
                id = "flash_drop",
                name = "Flash Drop",
                badgeText = "FLASH DROP",
                headline = "LIMITED SPOTS — ACT FAST",
                subtext = "Tap the link in bio before timer hits zero",
                accent = GfxAccent.CRIMSON,
                countdownEnabled = true,
                countdownLabel = "CLOSES IN",
                countdownDurationSec = 180,
                tickerTag = "LIVE DROP",
                tickerText = "DM 'DROP' for early access",
            ),
            BroadcastGfxPreset(
                id = "follow_share",
                name = "Follow & Share",
                badgeText = "TAP FOLLOW",
                headline = "JOIN THE LIVE STREAM",
                subtext = "Share with 1 friend to unlock the next drop",
                accent = GfxAccent.COBALT,
                countdownEnabled = false,
                tickerTag = "@kingdemic",
                tickerText = "New Reels & Lives every week",
            ),
            BroadcastGfxPreset(
                id = "live_qa",
                name = "Live Q&A",
                badgeText = "OPEN Q&A",
                headline = "DROP YOUR QUESTIONS BELOW",
                subtext = "Answering live right now",
                accent = GfxAccent.EMERALD,
                countdownEnabled = false,
                tickerTag = "Q&A LIVE",
                tickerText = "Ask anything in the chat",
            ),
        )
    }
}

/**
 * Owns broadcast graphic state, persistence, countdown ticking, custom PNG import, off-main-thread
 * rendering, and live submission to [MonitorCleanPictureTap].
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

    private val _previewBitmap = MutableStateFlow<ImageBitmap?>(null)
    val previewBitmap: StateFlow<ImageBitmap?> = _previewBitmap.asStateFlow()

    private val _isVertical = MutableStateFlow(true)
    val isVertical: StateFlow<Boolean> = _isVertical.asStateFlow()

    @Volatile private var cachedLogoPath: String? = null
    @Volatile private var cachedLogoBitmap: Bitmap? = null
    private var renderJob: Job? = null
    private var tickJob: Job? = null

    init {
        scheduleRender()
        ensureTicker()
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
                badgeText = current.badgeText,
                headline = current.headline,
                subtext = current.subtext,
                accent = current.accent,
                bannerSlot = current.bannerSlot,
                bannerEnabled = current.bannerEnabled,
                countdownEnabled = current.countdownEnabled,
                countdownLabel = current.countdownLabel,
                countdownDurationSec = current.countdownDurationSec,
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
        val needsTick = snapshot.countdownEnabled && snapshot.countdownEndsAtMs != null
        if (!needsTick) {
            tickJob?.cancel()
            tickJob = null
            return
        }
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val current = _state.value
                val end = current.countdownEndsAtMs ?: break
                val remaining = ((end - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L).toInt()
                if (remaining == 0) {
                    _state.value = current.copy(countdownEndsAtMs = null, countdownRemainingSec = 0)
                    saveState(_state.value)
                    scheduleRender()
                    break
                } else {
                    scheduleRender()
                }
            }
        }
    }

    private fun scheduleRender() {
        val snapshot = _state.value
        val vertical = _isVertical.value
        renderJob?.cancel()
        if (!snapshot.enabled) {
            cleanPicture?.setBroadcastOverlay(null)
            _previewBitmap.value = null
            return
        }
        renderJob = scope.launch(Dispatchers.Default) {
            val width = if (vertical) 720 else 1280
            val height = if (vertical) 1280 else 720
            val logo = loadLogoIfNeeded(snapshot.imagePath)
            val bitmap = BroadcastGraphicsRenderer.render(snapshot, width, height, logo)
            val rgba = ByteArray(width * height * 4)
            bitmap.copyPixelsToBuffer(ByteBuffer.wrap(rgba))
            val version = versionCounter.incrementAndGet()
            cleanPicture?.setBroadcastOverlay(MonitorBroadcastOverlay(width, height, rgba, version))
            val preview = bitmap.asImageBitmap()
            withContext(Dispatchers.Main.immediate) {
                _previewBitmap.value = preview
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
                    .put("badgeText", p.badgeText)
                    .put("headline", p.headline)
                    .put("subtext", p.subtext)
                    .put("accent", p.accent.name)
                    .put("bannerSlot", p.bannerSlot.name)
                    .put("bannerEnabled", p.bannerEnabled)
                    .put("countdownEnabled", p.countdownEnabled)
                    .put("countdownLabel", p.countdownLabel)
                    .put("countdownDurationSec", p.countdownDurationSec)
                    .put("tickerEnabled", p.tickerEnabled)
                    .put("tickerTag", p.tickerTag)
                    .put("tickerText", p.tickerText)
            )
        }
        val json = JSONObject()
            .put("enabled", s.enabled)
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
                        add(
                            BroadcastGfxPreset(
                                id = p.optString("id", "preset-$i"),
                                name = p.optString("name", "Preset"),
                                badgeText = p.optString("badgeText", "GIVEAWAY LIVE"),
                                headline = p.optString("headline", ""),
                                subtext = p.optString("subtext", ""),
                                accent = GfxAccent.fromName(p.optString("accent")),
                                bannerSlot = GfxBannerSlot.fromName(p.optString("bannerSlot")),
                                bannerEnabled = p.optBoolean("bannerEnabled", true),
                                countdownEnabled = p.optBoolean("countdownEnabled", false),
                                countdownLabel = p.optString("countdownLabel", "ENDS IN"),
                                countdownDurationSec = p.optInt("countdownDurationSec", 300),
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
                bannerEnabled = o.optBoolean("bannerEnabled", true),
                badgeText = o.optString("badgeText", "GIVEAWAY LIVE"),
                headline = o.optString("headline", "WIN \$100 — COMMENT TO ENTER"),
                subtext = o.optString("subtext", "Follow @kingdemic + share this live"),
                accent = GfxAccent.fromName(o.optString("accent")),
                bannerSlot = GfxBannerSlot.fromName(o.optString("bannerSlot")),
                countdownEnabled = o.optBoolean("countdownEnabled", false),
                countdownLabel = o.optString("countdownLabel", "ENDS IN"),
                countdownDurationSec = o.optInt("countdownDurationSec", 300).coerceIn(10, 3600),
                countdownEndsAtMs = null,
                countdownRemainingSec = o.optInt("countdownRemainingSec", 300).coerceIn(0, 3600),
                tickerEnabled = o.optBoolean("tickerEnabled", true),
                tickerTag = o.optString("tickerTag", "@kingdemic"),
                tickerText = o.optString("tickerText", "Tap Follow + Drop Your City"),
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
    }

    private companion object {
        const val TAG = "BroadcastGfx"
        const val PREFS_NAME = "openinstacine.broadcast_gfx"
        const val KEY_STATE = "state_json"
        const val MAX_LOGO_DIM = 512
    }
}
