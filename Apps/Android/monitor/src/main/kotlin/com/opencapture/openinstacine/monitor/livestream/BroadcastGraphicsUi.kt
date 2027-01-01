package com.opencapture.openinstacine.monitor.livestream

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opencapture.opencine.appkitnative.LiveStreamCoordinator

private val GfxCardBg = Color(0xFF14151A)
private val GfxSheetBg = Color(0xFF0C0D11)
private val GfxBorder = Color(0xFF282A33)
private val GfxMuted = Color(0xFF9CA3AF)
private val GfxGold = Color(0xFFF5C542)
private val GfxRed = Color(0xFFFF3B5C)

/**
 * WYSIWYG overlay preview rendered inside the camera frame (`picture` slot) so it always sits
 * strictly behind Zoom, Gimbal stick, Gimbal popup, and all monitor HUD chrome.
 */
@Composable
fun BroadcastGraphicsPictureOverlay(controller: BroadcastGraphicsController) {
    val gfx by controller.state.collectAsState()
    val frame by controller.previewFrame.collectAsState()
    if (gfx.enabled && frame != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Image(
                bitmap = frame!!.bitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Compact top-left controls row: 1-tap `GFX` sheet pill + `Simple` / `Pro` monitor view toggle.
 */
@Composable
fun BroadcastGraphicsControlsHost(
    controller: BroadcastGraphicsController,
    isSimpleMode: Boolean,
    onToggleSimpleMode: () -> Unit,
    liveStream: LiveStreamCoordinator?,
    hidden: Boolean = false,
) {
    val gfx by controller.state.collectAsState()
    val streamState = liveStream?.state?.collectAsState()?.value
    val vertical = streamState?.selected?.vertical ?: true
    LaunchedEffect(vertical) { controller.setVertical(vertical) }

    var sheetOpen by remember { mutableStateOf(false) }

    if (!hidden) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, top = if (isSimpleMode) 46.dp else 74.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val active = gfx.enabled
            Surface(
                shape = RoundedCornerShape(50),
                color = if (active) Color(0xE6181305) else Color(0xBF0B0C10),
                border = BorderStroke(1.dp, if (active) GfxGold else Color(0x44FFFFFF)),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { sheetOpen = true },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    if (active) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .background(GfxRed, CircleShape),
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = if (active) "GFX ON" else "GFX",
                        color = if (active) GfxGold else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = if (isSimpleMode) Color(0xBF0B0C10) else Color(0xCC1E222E),
                border = BorderStroke(1.dp, if (isSimpleMode) Color(0x44FFFFFF) else Color(0x883B82F6)),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onToggleSimpleMode),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                ) {
                    Icon(
                        if (isSimpleMode) Icons.Rounded.AutoAwesome else Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = if (isSimpleMode) Color.White else Color(0xFF93C5FD),
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = if (isSimpleMode) "SIMPLE" else "PRO",
                        color = if (isSimpleMode) Color.White else Color(0xFF93C5FD),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    )
                }
            }
        }
    }

    if (sheetOpen) {
        BroadcastGraphicsSheet(
            controller = controller,
            onDismiss = { sheetOpen = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BroadcastGraphicsSheet(
    controller: BroadcastGraphicsController,
    onDismiss: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val previewFrame by controller.previewFrame.collectAsState()
    val preview = previewFrame?.bitmap
    val vertical by controller.isVertical.collectAsState()
    var savePresetName by remember { mutableStateOf("") }
    var showSaveDialog by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) controller.importImage(uri)
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GfxSheetBg,
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header + Master ON AIR toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        "Broadcast Graphics",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        if (state.enabled) "Live on outgoing stream + monitor" else "Hidden from viewers",
                        fontSize = 12.sp,
                        color = if (state.enabled) GfxGold else GfxMuted,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (state.enabled) "ON AIR" else "OFF",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.enabled) GfxRed else GfxMuted,
                    )
                    Switch(
                        checked = state.enabled,
                        onCheckedChange = controller::setEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = GfxGold,
                        ),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = GfxMuted)
                    }
                }
            }

            // Live mini-preview with IG safe-zone reference hints
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (vertical) 210.dp else 145.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1A1D26))
                    .border(1.dp, GfxBorder, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(if (vertical) 9f / 16f else 16f / 9f)
                        .fillMaxSize()
                        .background(Color(0xFF232734)),
                ) {
                    if (vertical) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.12f)
                                .background(Color(0x44FF3B5C))
                                .align(Alignment.TopCenter),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.26f)
                                .background(Color(0x33FF3B5C))
                                .align(Alignment.BottomCenter),
                        )
                    }
                    preview?.let { bmp ->
                        Image(
                            bitmap = bmp,
                            contentDescription = "Overlay preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } ?: Text(
                        "Turn ON AIR to preview",
                        fontSize = 11.sp,
                        color = GfxMuted,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }

            // Pro Design Style & Creator Font Pickers (live-update preview immediately)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("DESIGN STYLE")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GfxStyle.entries.forEach { style ->
                        val selected = state.style == style
                        FilterChip(
                            selected = selected,
                            onClick = { controller.update { it.copy(style = style) } },
                            label = { Text(style.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = GfxCardBg,
                                labelColor = Color.White,
                                selectedContainerColor = GfxGold,
                                selectedLabelColor = Color.Black,
                            ),
                        )
                    }
                }
                SectionLabel("CREATOR FONT")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GfxFont.entries.forEach { font ->
                        val selected = state.font == font
                        FilterChip(
                            selected = selected,
                            onClick = { controller.update { it.copy(font = font) } },
                            label = { Text(font.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = GfxCardBg,
                                labelColor = Color.White,
                                selectedContainerColor = Color.White,
                                selectedLabelColor = Color.Black,
                            ),
                        )
                    }
                }
            }

            // 1-Tap Presets
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel("1-TAP PRESETS")
                    TextButton(onClick = { showSaveDialog = !showSaveDialog }) {
                        Text("+ Save Current", color = GfxGold, fontSize = 12.sp)
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.presets.forEach { preset ->
                        FilterChip(
                            selected = state.headline == preset.headline && state.badgeText == preset.badgeText && state.style == preset.style,
                            onClick = { controller.applyPreset(preset) },
                            label = { Text(preset.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = GfxCardBg,
                                labelColor = Color.White,
                                selectedContainerColor = Color(preset.accent.primaryArgb),
                                selectedLabelColor = if (preset.accent == GfxAccent.GOLD) Color.Black else Color.White,
                            ),
                        )
                    }
                }
                if (showSaveDialog) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GfxTextField(
                            value = savePresetName,
                            onValueChange = { savePresetName = it },
                            label = "Preset name",
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                controller.saveCurrentAsPreset(savePresetName)
                                savePresetName = ""
                                showSaveDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = GfxGold, contentColor = Color.Black),
                        ) { Text("Save") }
                    }
                }
            }

            // Giveaway / Announcement Banner
            GfxSectionCard(
                title = "Giveaway / Promo Banner",
                checked = state.bannerEnabled,
                onCheckedChange = { enabled -> controller.update { it.copy(bannerEnabled = enabled) } },
            ) {
                GfxTextField(state.badgeText, { v -> controller.update { it.copy(badgeText = v) } }, "Badge (e.g. GIVEAWAY LIVE)")
                GfxTextField(state.headline, { v -> controller.update { it.copy(headline = v) } }, "Headline")
                GfxTextField(state.subtext, { v -> controller.update { it.copy(subtext = v) } }, "Subtext / Rules")

                SectionLabel("ACCENT COLOR")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GfxAccent.entries.forEach { accent ->
                        val selected = state.accent == accent
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(accent.primaryArgb))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) Color.White else Color.Transparent,
                                    shape = CircleShape,
                                )
                                .clickable { controller.update { it.copy(accent = accent) } },
                        )
                    }
                }

                SectionLabel("POSITION")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GfxBannerSlot.entries.forEach { slot ->
                        FilterChip(
                            selected = state.bannerSlot == slot,
                            onClick = { controller.update { it.copy(bannerSlot = slot) } },
                            label = { Text(slot.label, fontSize = 11.sp) },
                        )
                    }
                }
            }

            // Countdown Timer
            GfxSectionCard(
                title = "Countdown Timer (${BroadcastGraphicsRenderer.formatClock(state.activeCountdownSec)})",
                checked = state.countdownEnabled,
                onCheckedChange = { enabled -> controller.update { it.copy(countdownEnabled = enabled) } },
            ) {
                GfxTextField(state.countdownLabel, { v -> controller.update { it.copy(countdownLabel = v) } }, "Label (e.g. DRAW IN)")
                SectionLabel("TIMER SIZE")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GfxTimerSize.entries.forEach { sz ->
                        FilterChip(
                            selected = state.timerSize == sz,
                            onClick = { controller.update { it.copy(timerSize = sz) } },
                            label = { Text(sz.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = GfxCardBg,
                                labelColor = Color.White,
                                selectedContainerColor = GfxGold,
                                selectedLabelColor = Color.Black,
                            ),
                        )
                    }
                }
                SectionLabel("TIMER POSITION")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GfxTimerPosition.entries.forEach { pos ->
                        FilterChip(
                            selected = state.timerPosition == pos,
                            onClick = { controller.update { it.copy(timerPosition = pos) } },
                            label = { Text(pos.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = GfxCardBg,
                                labelColor = Color.White,
                                selectedContainerColor = Color.White,
                                selectedLabelColor = Color.Black,
                            ),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(60 to "1m", 180 to "3m", 300 to "5m", 600 to "10m").forEach { (sec, label) ->
                        FilterChip(
                            selected = state.countdownDurationSec == sec,
                            onClick = { controller.resetCountdown(sec) },
                            label = { Text(label, fontSize = 12.sp) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { if (state.countdownRunning) controller.pauseCountdown() else controller.startCountdown() },
                        colors = ButtonDefaults.buttonColors(containerColor = GfxGold, contentColor = Color.Black),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            if (state.countdownRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.countdownRunning) "Pause" else "Start")
                    }
                    OutlinedButton(onClick = { controller.resetCountdown() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
            }

            // Lower-Third Ticker
            GfxSectionCard(
                title = "Lower-Third Promo Ticker",
                checked = state.tickerEnabled,
                onCheckedChange = { enabled -> controller.update { it.copy(tickerEnabled = enabled) } },
            ) {
                GfxTextField(state.tickerTag, { v -> controller.update { it.copy(tickerTag = v) } }, "Tag / Handle")
                GfxTextField(state.tickerText, { v -> controller.update { it.copy(tickerText = v) } }, "Promo text")
            }

            // Custom PNG / Logo
            GfxSectionCard(
                title = "Custom PNG / Logo",
                checked = state.imageEnabled,
                onCheckedChange = { enabled -> controller.update { it.copy(imageEnabled = enabled) } },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { imagePicker.launch("image/*") },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF272A36), contentColor = Color.White),
                    ) {
                        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.imagePath != null) "Replace PNG" else "Pick Image")
                    }
                    if (state.imagePath != null) {
                        TextButton(onClick = controller::clearImage) {
                            Text("Remove", color = GfxRed)
                        }
                    }
                }
                SectionLabel("CORNER")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GfxCorner.entries.forEach { corner ->
                        FilterChip(
                            selected = state.imageCorner == corner,
                            onClick = { controller.update { it.copy(imageCorner = corner) } },
                            label = { Text(corner.label, fontSize = 11.sp) },
                        )
                    }
                }
                SectionLabel("SIZE (${(state.imageScale * 100).toInt()}%)")
                Slider(
                    value = state.imageScale,
                    onValueChange = { s -> controller.update { it.copy(imageScale = s) } },
                    valueRange = 0.08f..0.42f,
                    colors = SliderDefaults.colors(thumbColor = GfxGold, activeTrackColor = GfxGold),
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        color = GfxMuted,
    )
}

@Composable
private fun GfxSectionCard(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(GfxCardBg)
            .border(1.dp, GfxBorder, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = GfxGold),
            )
        }
        if (checked) {
            content()
        }
    }
}

@Composable
private fun GfxTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 11.sp) },
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = GfxGold,
            unfocusedBorderColor = GfxBorder,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedLabelColor = GfxGold,
            unfocusedLabelColor = GfxMuted,
            cursorColor = GfxGold,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}
