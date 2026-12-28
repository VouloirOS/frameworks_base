/*
 * Copyright (C) 2026 VouloirOS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.miuix

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.Animatable
import android.media.AudioManager
import android.os.BatteryManager
import android.service.quicksettings.Tile
import android.widget.ImageView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.animation.scene.ContentScope
import com.android.systemui.brightness.domain.model.GammaBrightness
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.brightness.ui.viewmodel.Drag
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.media.remedia.shared.model.MediaSessionState
import com.android.systemui.media.remedia.ui.viewmodel.MediaCarouselVisibility
import com.android.systemui.media.remedia.ui.viewmodel.MediaSecondaryActionViewModel
import com.android.systemui.qs.panels.ui.compose.TileListener
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.toIconProvider
import com.android.systemui.qs.panels.ui.viewmodel.toUiState
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.res.R
import com.android.systemui.util.policy.PolicyRestriction
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val RINGER_SLIDER_SETTING = "qs_coloros_ringer_slider_enabled"
private const val COLUMNS = 4

/**
 * MIUI 13 Control Center. Collapsed: 2x2 hero cards and [quickRows] rows of icon-only toggles.
 * Pulling down on them (or the handle) turns both into a labelled, scrollable grid. Brightness (and
 * the optional ringer slider) stay below in both states.
 *
 * @param showEmptyMedia whether the media card is shown when nothing is playing.
 */
@SuppressLint("ConfigurationScreenWidthHeight")
@Composable
fun ContentScope.MiuixControlCenter(
    viewModel: QuickSettingsContainerViewModel,
    quickRows: Int,
    showEmptyMedia: Boolean,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit = {},
) {
    val allTiles = viewModel.tileGridViewModel.tileViewModels
    val bluetooth = allTiles.firstOrNull { it.spec.spec == "bt" }
    val mobileData = allTiles.firstOrNull { it.spec.spec == "cell" }
    val wifi =
        allTiles.firstOrNull { it.spec.spec == "wifi" }
            ?: allTiles.firstOrNull { it.spec.spec == "internet" }
    val heroes = listOfNotNull(bluetooth, mobileData, wifi)
    val toggles = allTiles.filter { it !in heroes }

    var expanded by remember { mutableStateOf(false) }
    val visible = isAlwaysComposedContentVisible()
    val currentVisible by rememberUpdatedState(visible)
    LaunchedEffect(visible) { if (!visible) expanded = false }

    var started by remember { mutableStateOf(false) }
    LifecycleStartEffect(Unit) {
        started = true
        onStopOrDispose { started = false }
    }
    TileListener(allTiles) { started && currentVisible }

    val onEdit = { viewModel.editModeViewModel.startEditing() }
    val maxGridHeight = (LocalConfiguration.current.screenHeightDp * 0.42f).dp

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth().animateContentSize(),
    ) {
        Box(Modifier.fillMaxWidth().pullDown { expanded = true }) {
            AnimatedContent(
                targetState = expanded,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "MiuixControlCenter",
            ) { isExpanded ->
                if (isExpanded) {
                    Column(
                        Modifier.fillMaxWidth()
                            .heightIn(max = maxGridHeight)
                            .verticalScroll(rememberScrollState())
                    ) {
                        // Hero tiles stay reachable while expanded.
                        ToggleGrid(heroes + toggles, showLabels = true)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HeroGrid(viewModel, bluetooth, mobileData, wifi, onEdit)
                        ToggleGrid(toggles.take(quickRows * COLUMNS), showLabels = false)
                    }
                }
            }
        }

        if (viewModel.isBrightnessSliderVisible) {
            BrightnessRow(viewModel.brightnessSliderViewModel)
        }
        if (rememberSecureBoolean(RINGER_SLIDER_SETTING, default = false)) {
            RingerSlider()
        }
        Handle(
            onPull = { down ->
                when {
                    down -> expanded = true
                    expanded -> expanded = false
                    else -> onDismiss()
                }
            },
            onClick = { expanded = !expanded },
        )
        MediaCard(viewModel, showEmptyMedia)
    }
}

/** Consumes downward drags only, so that swiping up still closes the shade. */
private fun Modifier.pullDown(onPull: () -> Unit) =
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val drag =
                awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                    if (overSlop > 0) change.consume()
                }
            if (drag != null && drag.isConsumed) {
                onPull()
                verticalDrag(drag.id) { it.consume() }
            }
        }
    }

@Composable
private fun Handle(onPull: (down: Boolean) -> Unit, onClick: () -> Unit) {
    var total by remember { mutableFloatStateOf(0f) }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.fillMaxWidth()
                .height(24.dp)
                .draggable(
                    state = rememberDraggableState { total += it },
                    orientation = Orientation.Vertical,
                    onDragStarted = { total = 0f },
                    onDragStopped = { if (total != 0f) onPull(total > 0) },
                )
                .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        Box(Modifier.width(36.dp).height(4.dp).clip(CircleShape).background(Miuix.Fill))
    }
}

@Composable
private fun HeroGrid(
    viewModel: QuickSettingsContainerViewModel,
    bluetooth: TileViewModel?,
    mobileData: TileViewModel?,
    wifi: TileViewModel?,
    onEdit: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BatteryCard(
                onClick = {
                    viewModel.shadeHeaderViewModel.openShadeActivity(
                        Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
                    )
                },
                modifier = Modifier.weight(1f),
            )
            HeroCard(bluetooth, R.string.miuix_bluetooth, true, onEdit, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HeroCard(mobileData, R.string.miuix_mobile_data, false, onEdit, Modifier.weight(1f))
            HeroCard(wifi, R.string.miuix_wifi, true, onEdit, Modifier.weight(1f))
        }
    }
}

/**
 * Height of the hero cards: 84dp, growing with large font sizes so that the icon, title and
 * subtitle (with their padding and spacing) are never cut off.
 */
@Composable
private fun heroCardHeight(): Dp = maxOf(84.dp, 46.dp + with(LocalDensity.current) { 33.sp.toDp() })

@Composable
private fun BatteryCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    var level by remember { mutableIntStateOf(0) }
    var charging by remember { mutableStateOf(false) }
    BroadcastEffect(Intent.ACTION_BATTERY_CHANGED) { intent ->
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale
        charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier =
            modifier
                .height(heroCardHeight())
                .clip(Miuix.CardShape)
                .background(Color.White)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Text(
            text =
                stringResource(
                    if (charging) R.string.miuix_charging else R.string.miuix_battery
                ),
            color = Miuix.ContentOnWhite,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
        Text(
            text = "$level%",
            color = Miuix.Blue,
            fontSize = 24.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * A large tile. Tapping the card toggles; the corner chevron opens the tile's detail UI. If the
 * user removed the tile from Quick Settings, the card offers to add it back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeroCard(
    tile: TileViewModel?,
    title: Int,
    hasChevron: Boolean,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val titleText = stringResource(title)
    if (tile == null) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom),
            modifier =
                modifier
                    .height(heroCardHeight())
                    .clip(Miuix.CardShape)
                    .background(Miuix.FillDisabled)
                    .clickable(onClick = onEdit)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
        ) {
            Text(
                titleText,
                color = Miuix.Content,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                maxLines = 1,
            )
            Text(
                stringResource(R.string.miuix_add_in_edit),
                color = Miuix.ContentSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 1,
            )
        }
        return
    }
    key(tile.spec) {
        val resources = LocalContext.current.resources
        val state by
            remember { tile.state }.collectAsStateWithLifecycle(initialValue = tile.currentState)
        val ui = state.toUiState(resources)
        val active = ui.visualState == Tile.STATE_ACTIVE
        val subtitle =
            ui.secondaryLabel.ifEmpty {
                if (ui.label != titleText && active) {
                    ui.label
                } else {
                    stringResource(if (active) R.string.miuix_on else R.string.miuix_off)
                }
            }
        Box(
            modifier =
                modifier
                    .height(heroCardHeight())
                    .clip(Miuix.CardShape)
                    .background(if (active) Miuix.Blue else Miuix.Fill)
                    .combinedClickable(
                        onClick = {
                            if (ui.handlesToggleClick) tile.toggleClick() else tile.mainClick(null)
                        },
                        onLongClick = { tile.settingsClick(null) },
                    )
        ) {
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier =
                    Modifier.fillMaxHeight().padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                TileIcon(state, Miuix.Content, Modifier.size(22.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(end = if (hasChevron) 20.dp else 0.dp),
                ) {
                    Text(
                        titleText,
                        color = Miuix.Content,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        maxLines = 1,
                    )
                    Text(
                        subtitle,
                        color = Miuix.ContentSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (hasChevron) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.align(Alignment.BottomEnd)
                            .size(44.dp)
                            .clickable { tile.mainClick(null) },
                ) {
                    Icon(
                        painterResource(R.drawable.ic_miuix_chevron),
                        contentDescription = stringResource(R.string.miuix_details, titleText),
                        tint = Miuix.Content,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleGrid(tiles: List<TileViewModel>, showLabels: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        tiles.chunked(COLUMNS).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { tile ->
                    key(tile.spec) { CircleToggle(tile, showLabels, Modifier.weight(1f)) }
                }
                repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CircleToggle(tile: TileViewModel, showLabel: Boolean, modifier: Modifier = Modifier) {
    val resources = LocalContext.current.resources
    val state by
        remember { tile.state }.collectAsStateWithLifecycle(initialValue = tile.currentState)
    val ui = state.toUiState(resources)
    val unavailable = ui.visualState == Tile.STATE_UNAVAILABLE
    val background =
        when (ui.visualState) {
            Tile.STATE_ACTIVE -> Miuix.Blue
            Tile.STATE_INACTIVE -> Miuix.Fill
            else -> Miuix.FillDisabled
        }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(48.dp)
                    .clip(CircleShape)
                    .background(background)
                    .combinedClickable(
                        onClick = { tile.mainClick(null) },
                        onLongClick = { tile.settingsClick(null) },
                    )
                    .semantics { contentDescription = "${ui.label} ${ui.secondaryLabel}" },
        ) {
            TileIcon(
                state,
                Miuix.Content,
                Modifier.size(22.dp).alpha(if (unavailable) 0.4f else 1f),
            )
        }
        if (showLabel) {
            Text(
                text = ui.label,
                color = Miuix.Content,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
            )
        }
    }
}

@Composable
private fun TileIcon(
    state: com.android.systemui.plugins.qs.QSTile.State,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val icon = state.toIconProvider().icon
    val drawable = remember(icon, state.state) { icon?.getDrawable(context) }
    AndroidView(
        factory = { ImageView(it) },
        update = { view ->
            view.setImageDrawable(drawable)
            view.imageTintList = ColorStateList.valueOf(tint.toArgb())
            (drawable as? Animatable)?.start()
        },
        modifier = modifier,
    )
}

/** The round "A" auto-brightness toggle followed by the chunky brightness pill. */
@Composable
private fun BrightnessRow(viewModel: BrightnessSliderViewModel) {
    val gamma = viewModel.currentBrightness.value
    if (gamma == BrightnessSliderViewModel.initialValue.value) return

    val context = LocalContext.current
    val hasAuto =
        context.resources.getBoolean(
            com.android.internal.R.bool.config_automatic_brightness_available
        )
    val restriction by
        viewModel.policyRestriction.collectAsStateWithLifecycle(
            initialValue = PolicyRestriction.NoRestriction
        )
    val overridden by viewModel.brightnessOverriddenByWindow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val min = viewModel.minBrightness.value
    val max = viewModel.maxBrightness.value
    val range = (max - min).coerceAtLeast(1)
    var dragValue by remember { mutableStateOf<Int?>(null) }
    val fraction = (((dragValue ?: gamma) - min).toFloat() / range).coerceIn(0f, 1f)
    val label = stringResource(R.string.accessibility_brightness)

    fun allowed(): Boolean {
        val current = restriction
        if (current is PolicyRestriction.Restricted) {
            viewModel.showPolicyRestrictionDialog(current)
            return false
        }
        if (overridden) {
            viewModel.showToast(context, com.android.internal.R.string.brightness_unable_adjust_msg)
            return false
        }
        return true
    }

    fun set(value: Int, stop: Boolean) {
        val gammaValue = GammaBrightness(value)
        scope.launch {
            viewModel.onDrag(if (stop) Drag.Stopped(gammaValue) else Drag.Dragging(gammaValue))
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (hasAuto) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .background(if (viewModel.autoMode) Miuix.Blue else Miuix.Fill)
                        .clickable { viewModel.onIconClick() },
            ) {
                Text("A", color = Miuix.Content, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }
        }
        Box(
            modifier =
                Modifier.weight(1f)
                    .height(44.dp)
                    .clip(Miuix.CardShape)
                    .background(Miuix.Fill)
                    .semantics {
                        contentDescription = label
                        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                        setProgress { target ->
                            if (!allowed()) return@setProgress false
                            set(min + (target.coerceIn(0f, 1f) * range).roundToInt(), stop = true)
                            true
                        }
                    }
                    .pointerInput(min, max) {
                        detectTapGestures { offset ->
                            if (allowed()) {
                                val f = (offset.x / size.width).coerceIn(0f, 1f)
                                set(min + (f * range).roundToInt(), stop = true)
                            }
                        }
                    }
                    .pointerInput(min, max) {
                        var enabled = false
                        fun finish() {
                            dragValue?.let { set(it, stop = true) }
                            dragValue = null
                        }
                        detectHorizontalDragGestures(
                            onDragStart = { enabled = allowed() },
                            onDragEnd = ::finish,
                            onDragCancel = ::finish,
                        ) { change, _ ->
                            if (enabled) {
                                change.consume()
                                val f = (change.position.x / size.width).coerceIn(0f, 1f)
                                val value = min + (f * range).roundToInt()
                                dragValue = value
                                set(value, stop = false)
                            }
                        }
                    }
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(Color.White))
        }
    }
}

/** ColorOS-style three-stop ringer selector. */
@Composable
private fun RingerSlider() {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java)!! }
    var mode by remember { mutableIntStateOf(audioManager.ringerModeInternal) }
    BroadcastEffect(AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION) {
        mode = audioManager.ringerModeInternal
    }
    Row(Modifier.fillMaxWidth().height(42.dp).clip(Miuix.CardShape).background(Miuix.Fill)) {
        listOf(
                AudioManager.RINGER_MODE_NORMAL to R.string.miuix_ringer_ring,
                AudioManager.RINGER_MODE_VIBRATE to R.string.miuix_ringer_vibrate,
                AudioManager.RINGER_MODE_SILENT to R.string.miuix_ringer_silent,
            )
            .forEach { (target, label) ->
                val selected = mode == target
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.weight(1f)
                            .fillMaxHeight()
                            .padding(3.dp)
                            .clip(Miuix.CardShape)
                            .background(if (selected) Color.White else Color.Transparent)
                            .clickable {
                                audioManager.ringerModeInternal = target
                                mode = audioManager.ringerModeInternal
                            },
                ) {
                    Text(
                        stringResource(label),
                        color = if (selected) Miuix.ContentOnWhite else Miuix.Content,
                        fontSize = 13.sp,
                    )
                }
            }
    }
}

/** Single-row media player: title, previous, play/pause, next and output switcher. */
@Composable
private fun MediaCard(viewModel: QuickSettingsContainerViewModel, showWhenEmpty: Boolean) {
    val context = LocalContext.current
    val media =
        rememberViewModel("MiuixMediaCard") {
            viewModel.mediaViewModelFactory.create(context, MediaCarouselVisibility.WhenNotEmpty)
        }
    val card = media.cards.getOrNull(media.currentIndex) ?: media.cards.firstOrNull()
    if (card == null && !showWhenEmpty) return

    val playing = card?.playPauseAction?.state == MediaSessionState.Playing
    val previous = card?.navigation?.left as? MediaSecondaryActionViewModel.Action
    val next = card?.navigation?.right as? MediaSecondaryActionViewModel.Action

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .height(72.dp)
                .clip(Miuix.CardShape)
                .background(Miuix.Fill)
                .padding(start = 16.dp, end = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = card?.title ?: stringResource(R.string.miuix_no_playback),
                color = Miuix.Content,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (card != null) {
                Text(
                    text = card.subtitle,
                    color = Miuix.ContentSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        MediaButton(R.drawable.ic_miuix_previous, R.string.miuix_previous, previous?.onClick)
        MediaButton(
            if (playing) R.drawable.ic_miuix_pause else R.drawable.ic_miuix_play,
            R.string.miuix_play_pause,
            card?.playPauseAction?.onClick,
        )
        MediaButton(R.drawable.ic_miuix_next, R.string.miuix_next, next?.onClick)
        MediaButton(
            R.drawable.ic_miuix_output,
            R.string.miuix_audio_output,
            card?.outputSwitcherChipButton?.onClick,
        )
    }
}

@Composable
private fun MediaButton(icon: Int, label: Int, onClick: (() -> Unit)?) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(42.dp)
                .clip(CircleShape)
                .clickable(enabled = onClick != null) { onClick?.invoke() },
    ) {
        Icon(
            painterResource(icon),
            contentDescription = stringResource(label),
            tint = if (onClick != null) Miuix.Content else Miuix.ContentSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}
