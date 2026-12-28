/*
 * Copyright (C) 2026 VouloirOS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.miuix.volume

import android.graphics.Rect
import android.media.AudioManager
import android.provider.Settings
import android.text.format.DateUtils
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.plugins.VolumeDialogController
import com.android.systemui.res.R
import com.android.systemui.statusbar.BlurUtils
import com.android.systemui.volume.dialog.shared.model.VolumeDialogStateModel
import com.android.systemui.volume.dialog.shared.model.VolumeDialogStreamModel
import com.android.systemui.volume.dialog.shared.model.VolumeDialogVisibilityModel
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Frost = Color(0x38FFFFFF)
private val OnWhite = Color(0xFF333333)
private val Scrim = Color(0x80000000)
private val VouloirSans =
    FontFamily(Font(DeviceFontFamilyName("vouloir-sans"), weight = FontWeight.Normal))

private const val KEY_SOUND_ASSISTANT = "volume_sound_assistant_enabled"
private val TIMER_MINUTES = intArrayOf(0, 30, 60, 120, 480)
private val TIMER_LABELS = arrayOf("", "30m", "1h", "2h", "8h")

private val EXPANDED_WIDTH = 198.dp

/** Window-space areas that take touches, read by the dialog's internal insets listener. */
class MiuixTouchArea {
    /** When set, the whole window is touchable. */
    var fullScreen = false
    val pillar = Rect()
}

@Composable
fun MiuixVolumePanel(
    controller: VolumeDialogController,
    stateFlow: Flow<VolumeDialogStateModel>,
    visibilityFlow: Flow<VolumeDialogVisibilityModel>,
    blurUtils: BlurUtils,
    rootView: View,
    onLeft: Boolean,
    touchArea: MiuixTouchArea,
    onUserActivity: () -> Unit,
    onDismissRequest: () -> Unit,
    onHidden: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val state by stateFlow.collectAsState(initial = VolumeDialogStateModel())

    val show = remember { Animatable(0f) }
    val expand = remember { Animatable(0f) }
    var expanded by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    var collapsedCenter by remember { mutableStateOf(Offset.Zero) }

    val activity = {
        interaction++
        onUserActivity()
    }
    val hidden by rememberUpdatedState(onHidden)

    LaunchedEffect(Unit) { controller.getState() }
    // Drop a Silent countdown once the ringer was turned back on elsewhere. The delay covers the
    // moment between starting a countdown here and the ringer reporting Silent.
    LaunchedEffect(state.ringerModeInternal) {
        if (state.ringerModeInternal == AudioManager.RINGER_MODE_NORMAL) {
            delay(1500)
            if (MiuixQuietTimers.silentEnd(context) != 0L) MiuixQuietTimers.cancelSilent(context)
        }
    }
    LaunchedEffect(visibilityFlow) {
        visibilityFlow.collectLatest { visibility ->
            when (visibility) {
                is VolumeDialogVisibilityModel.Visible ->
                    show.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 700f))
                is VolumeDialogVisibilityModel.Dismissed -> {
                    show.animateTo(0f, spring(dampingRatio = 1f, stiffness = 700f))
                    hidden()
                }
                is VolumeDialogVisibilityModel.Invisible -> Unit
            }
        }
    }
    LaunchedEffect(expanded) {
        expand.animateTo(
            if (expanded) 1f else 0f,
            spring(dampingRatio = 0.85f, stiffness = 380f),
        )
    }
    // The stock timeout is too short for the expanded overlay: hold it open for a while after the
    // last touch.
    LaunchedEffect(expanded, interaction) {
        if (expanded) {
            repeat(3) {
                onUserActivity()
                delay(2000)
            }
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { (show.value * expand.value).coerceIn(0f, 1f) }
            .collect {
                blurUtils.applyBlur(
                    rootView.viewRootImpl,
                    (it * blurUtils.maxBlurRadius).toInt(),
                    false,
                )
            }
    }
    DisposableEffect(Unit) {
        onDispose { blurUtils.applyBlur(rootView.viewRootImpl, 0, false) }
    }
    LaunchedEffect(expanded) {
        touchArea.fullScreen = expanded
        rootView.requestLayout()
    }

    val showCollapsed by remember { derivedStateOf { expand.value < 0.34f } }
    val showExpanded by remember { derivedStateOf { expanded || expand.value > 0.01f } }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize()) {
            if (showExpanded) {
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer { alpha = (show.value * expand.value).coerceIn(0f, 1f) }
                        .background(Scrim)
                        .pointerInput(Unit) { detectTapGestures { onDismissRequest() } }
                )
                Box(
                    Modifier.fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .graphicsLayer { alpha = show.value.coerceIn(0f, 1f) }
                ) {
                    ExpandedPanel(controller, state, { expand.value }, collapsedCenter, activity)
                }
            }
            if (showCollapsed) {
                val side = if (onLeft) -1f else 1f
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    Box(
                        Modifier.align(BiasAlignment(side, -0.25f))
                            .padding(horizontal = 12.dp)
                            .onGloballyPositioned {
                                val bounds = it.boundsInWindow()
                                val slop = with(density) { 8.dp.roundToPx() }
                                // Measured outside the slide animation: more options, then
                                // the gap, then half of the track.
                                collapsedCenter =
                                    Offset(
                                        bounds.center.x,
                                        bounds.top + with(density) { (36 + 8 + 85).dp.toPx() },
                                    )
                                touchArea.pillar.set(
                                    bounds.left.toInt() - slop,
                                    bounds.top.toInt() - slop,
                                    bounds.right.toInt() + slop,
                                    bounds.bottom.toInt() + slop,
                                )
                                rootView.requestLayout()
                            }
                    ) {
                        CollapsedPillar(
                            controller = controller,
                            state = state,
                            modifier =
                                Modifier.graphicsLayer {
                                    val shown = show.value
                                    translationX = side * (1f - shown) * (size.width + 24.dp.toPx())
                                    alpha = (shown * (1f - expand.value * 3f)).coerceIn(0f, 1f)
                                },
                            onExpand = {
                                expanded = true
                                activity()
                                MiuixAppVolumes.start(context)
                            },
                            onUserActivity = activity,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsedPillar(
    controller: VolumeDialogController,
    state: VolumeDialogStateModel,
    modifier: Modifier,
    onExpand: () -> Unit,
    onUserActivity: () -> Unit,
) {
    val context = LocalContext.current
    val stream =
        if (state.streamModels.containsKey(state.activeStream)) state.activeStream
        else AudioManager.STREAM_MUSIC
    val silent = state.ringerModeInternal != AudioManager.RINGER_MODE_NORMAL
    val dnd = state.zenMode != Settings.Global.ZEN_MODE_OFF

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircleButton(
            icon = R.drawable.ic_miuix_vol_more,
            label = R.string.miuix_volume_more,
            checked = false,
            size = 36.dp,
            onClick = onExpand,
        )
        StreamPillar(
            controller = controller,
            state = state,
            stream = stream,
            width = 46.dp,
            height = 170.dp,
            radius = 23.dp,
            onUserActivity = onUserActivity,
        )
        CircleButton(
            icon = R.drawable.ic_miuix_bell,
            label = R.string.miuix_volume_silent,
            checked = silent,
            size = 36.dp,
            onClick = {
                toggleSilent(context, controller, silent)
                onUserActivity()
            },
        )
        CircleButton(
            icon = R.drawable.ic_miuix_vol_dnd,
            label = R.string.miuix_volume_dnd,
            checked = dnd,
            size = 36.dp,
            onClick = {
                MiuixQuietTimers.setDnd(context, !dnd)
                onUserActivity()
            },
        )
    }
}

private fun toggleSilent(
    context: android.content.Context,
    controller: VolumeDialogController,
    silent: Boolean,
) {
    MiuixQuietTimers.cancelSilent(context)
    controller.setRingerMode(
        if (silent) AudioManager.RINGER_MODE_NORMAL else AudioManager.RINGER_MODE_SILENT,
        false,
    )
}

@Composable
private fun CircleButton(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    checked: Boolean,
    size: Dp,
    onClick: () -> Unit,
) {
    val background by animateColorAsState(if (checked) Color.White else Frost, label = "bg")
    val tint by animateColorAsState(if (checked) OnWhite else Color.White, label = "tint")
    Box(
        modifier =
            Modifier.size(size).clip(CircleShape).background(background).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = stringResource(label),
            tint = tint,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

@Composable
private fun StreamPillar(
    controller: VolumeDialogController,
    state: VolumeDialogStateModel,
    stream: Int,
    width: Dp,
    height: Dp,
    radius: Dp,
    onUserActivity: () -> Unit,
) {
    val model: VolumeDialogStreamModel? = state.streamModels[stream]
    val max = (model?.levelMax ?: 1).coerceAtLeast(1)
    val level = if (model == null || model.muted) 0 else model.level
    val (icon, label) =
        when (stream) {
            AudioManager.STREAM_RING,
            AudioManager.STREAM_NOTIFICATION ->
                R.drawable.ic_miuix_bell to R.string.miuix_volume_ring
            AudioManager.STREAM_ALARM ->
                R.drawable.ic_miuix_vol_alarm to R.string.miuix_volume_alarm
            AudioManager.STREAM_VOICE_CALL,
            AudioManager.STREAM_BLUETOOTH_SCO ->
                R.drawable.ic_miuix_vol_call to R.string.miuix_volume_call
            else -> R.drawable.ic_miuix_vol_music to R.string.miuix_volume_media
        }
    val ringerNormal by rememberUpdatedState(
        state.ringerModeInternal == AudioManager.RINGER_MODE_NORMAL
    )
    val current by rememberUpdatedState(model)
    var sent by remember(stream) { mutableIntStateOf(-1) }

    VerticalTrack(
        fraction = level / max.toFloat(),
        width = width,
        height = height,
        radius = radius,
        icon = icon,
        label = label,
        onFraction = { fraction ->
            val target = current ?: return@VerticalTrack
            val newLevel =
                (fraction * target.levelMax)
                    .roundToInt()
                    .coerceIn(target.levelMin, target.levelMax.coerceAtLeast(target.levelMin))
            onUserActivity()
            if (newLevel == sent && newLevel == target.level && !target.muted) {
                return@VerticalTrack
            }
            sent = newLevel
            if (stream == AudioManager.STREAM_RING && newLevel > 0 && !ringerNormal) {
                controller.setRingerMode(AudioManager.RINGER_MODE_NORMAL, false)
            }
            controller.setStreamVolume(stream, newLevel, false)
            controller.setActiveStream(stream, false)
        },
    )
}

@Composable
private fun VerticalTrack(
    fraction: Float,
    width: Dp,
    height: Dp,
    radius: Dp,
    @DrawableRes icon: Int,
    @StringRes label: Int,
    onFraction: (Float) -> Unit,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var dragging by remember { mutableStateOf(false) }
    val external by rememberUpdatedState(fraction)
    val send by rememberUpdatedState(onFraction)
    val shown by
        animateFloatAsState(
            targetValue = drag ?: fraction,
            animationSpec =
                if (dragging) snap() else spring(dampingRatio = 0.85f, stiffness = 450f),
            label = "volume",
        )
    // Hold the finger's position briefly after release, until the new level has come back.
    LaunchedEffect(dragging, drag) {
        if (!dragging && drag != null) {
            delay(300)
            drag = null
        }
    }

    val iconBottom = 18.dp
    val iconSize = 22.dp
    // How far the white fill reaches up into the icon (negative while it is below the icon).
    val fillOverIcon = height * shown.coerceIn(0f, 1f) - iconBottom
    val description = stringResource(label)

    Box(
        modifier =
            Modifier.size(width, height)
                .clip(RoundedCornerShape(radius))
                .background(Frost)
                .drawBehind {
                    val fill = size.height * shown.coerceIn(0f, 1f)
                    drawRect(
                        color = Color.White,
                        topLeft = Offset(0f, size.height - fill),
                        size = Size(size.width, fill),
                    )
                }
                .semantics {
                    contentDescription = description
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    setProgress {
                        send(it.coerceIn(0f, 1f))
                        true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val value = (1f - offset.y / size.height).coerceIn(0f, 1f)
                        drag = value
                        send(value)
                    }
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragging = true
                            drag = drag ?: external
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, amount ->
                        change.consume()
                        val value = ((drag ?: external) - amount / size.height).coerceIn(0f, 1f)
                        drag = value
                        send(value)
                    }
                },
        contentAlignment = Alignment.BottomCenter,
    ) {
        // Split at the fill's edge: dark wherever the icon is on white, white wherever it is on the
        // frosted track, so no level leaves any part of it white-on-white.
        val painter = painterResource(icon)
        val iconModifier = Modifier.padding(bottom = iconBottom).size(iconSize)
        Icon(
            painter = painter,
            contentDescription = null,
            tint = Color.White,
            modifier =
                iconModifier.drawWithContent {
                    clipRect(bottom = size.height - fillOverIcon.toPx()) {
                        this@drawWithContent.drawContent()
                    }
                },
        )
        Icon(
            painter = painter,
            contentDescription = null,
            tint = OnWhite,
            modifier =
                iconModifier.drawWithContent {
                    clipRect(top = size.height - fillOverIcon.toPx()) {
                        this@drawWithContent.drawContent()
                    }
                },
        )
    }
}

@Composable
private fun ExpandedPanel(
    controller: VolumeDialogController,
    state: VolumeDialogStateModel,
    progress: () -> Float,
    collapsedCenter: Offset,
    onUserActivity: () -> Unit,
) {
    val context = LocalContext.current
    val silent = state.ringerModeInternal != AudioManager.RINGER_MODE_NORMAL
    val dnd = state.zenMode != Settings.Global.ZEN_MODE_OFF

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var silentEnd by remember { mutableLongStateOf(0L) }
    var dndEnd by remember { mutableLongStateOf(0L) }
    var assistant by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh, state.zenMode, state.ringerModeInternal) {
        while (true) {
            withContext(Dispatchers.Default) {
                silentEnd = MiuixQuietTimers.silentEnd(context)
                dndEnd = MiuixQuietTimers.dndEnd(context)
                assistant =
                    Settings.Secure.getInt(context.contentResolver, KEY_SOUND_ASSISTANT, 1) != 0
            }
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val scope = rememberCoroutineScope()
    fun refreshSoon() {
        scope.launch {
            delay(200)
            refresh++
        }
    }

    val apps by MiuixAppVolumes.apps.collectAsState()
    val perApp = assistant && apps.size > 1

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Short (landscape) screens scroll; taller ones keep the pillars exactly in place and let
        // the per-app sliders hang below them.
        val compact = maxHeight < 600.dp
        Column(
            modifier = if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                for (stream in
                    intArrayOf(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.STREAM_RING,
                        AudioManager.STREAM_ALARM,
                    )) {
                    Morph(progress, collapsedCenter) {
                        StreamPillar(
                            controller = controller,
                            state = state,
                            stream = stream,
                            width = 54.dp,
                            height = 185.dp,
                            radius = 24.dp,
                            onUserActivity = onUserActivity,
                        )
                    }
                }
            }
            Column(
                modifier =
                    Modifier.padding(top = 24.dp).graphicsLayer {
                        val p = progress()
                        alpha = p.coerceIn(0f, 1f)
                        translationY = (1f - p) * 32.dp.toPx()
                    },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TimerRow(
                    icon = R.drawable.ic_miuix_bell,
                    label = R.string.miuix_volume_silent,
                    checked = silent,
                    remaining = if (silent) silentEnd - now else 0L,
                    onToggle = {
                        toggleSilent(context, controller, silent)
                        onUserActivity()
                        refreshSoon()
                    },
                    onTimer = { minutes ->
                        if (minutes == 0) {
                            MiuixQuietTimers.cancelSilent(context)
                        } else {
                            MiuixQuietTimers.startSilent(context, minutes, state.ringerModeInternal)
                            controller.setRingerMode(AudioManager.RINGER_MODE_SILENT, false)
                        }
                        refreshSoon()
                    },
                    onUserActivity = onUserActivity,
                )
                TimerRow(
                    icon = R.drawable.ic_miuix_vol_dnd,
                    label = R.string.miuix_volume_dnd,
                    checked = dnd,
                    remaining = if (dnd) dndEnd - now else 0L,
                    onToggle = {
                        MiuixQuietTimers.setDnd(context, !dnd)
                        onUserActivity()
                        refreshSoon()
                    },
                    onTimer = { minutes ->
                        // Sliding back to the start turns a running countdown into plain DND.
                        if (minutes == 0) {
                            if (dnd) MiuixQuietTimers.setDnd(context, true)
                        } else {
                            MiuixQuietTimers.startDnd(context, minutes)
                        }
                        refreshSoon()
                    },
                    onUserActivity = onUserActivity,
                )
            }
            if (perApp) {
                Box(
                    if (compact) Modifier
                    else Modifier.height(0.dp).wrapContentHeight(Alignment.Top, unbounded = true)
                ) {
                    Column(
                        modifier = Modifier.padding(top = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        apps.take(3).forEach { app ->
                            AppSlider(app, onUserActivity)
                        }
                    }
                }
            }
        }
    }
}

/** Flies a pillar out of the collapsed track into its place in the overlay. */
@Composable
private fun Morph(progress: () -> Float, from: Offset, content: @Composable () -> Unit) {
    var center by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.onGloballyPositioned { center = it.boundsInWindow().center }) {
        Box(
            Modifier.graphicsLayer {
                val rest = 1f - progress()
                if (from != Offset.Zero && center != Offset.Zero) {
                    translationX = (from.x - center.x) * rest
                    translationY = (from.y - center.y) * rest
                }
                scaleX = 1f - rest * (1f - 46f / 54f)
                scaleY = 1f - rest * (1f - 170f / 185f)
                alpha = (progress() * 3f).coerceIn(0f, 1f)
            }
        ) {
            content()
        }
    }
}

@Composable
private fun TimerRow(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    checked: Boolean,
    remaining: Long,
    onToggle: () -> Unit,
    onTimer: (Int) -> Unit,
    onUserActivity: () -> Unit,
) {
    val density = LocalDensity.current
    val travel = with(density) { (EXPANDED_WIDTH - 44.dp).toPx() }
    var offset by remember { mutableStateOf<Float?>(null) }
    val position by
        animateFloatAsState(
            targetValue = offset ?: 0f,
            animationSpec = if (offset != null) snap() else spring(dampingRatio = 0.8f),
            label = "thumb",
        )
    val step = ((offset ?: 0f) / travel * (TIMER_MINUTES.size - 1)).roundToInt()
    val set by rememberUpdatedState(onTimer)
    val activity by rememberUpdatedState(onUserActivity)

    val text =
        when {
            offset != null && step == 0 -> stringResource(R.string.miuix_timer_release_to_cancel)
            offset != null -> TIMER_LABELS[step]
            remaining > 0 -> DateUtils.formatElapsedTime(remaining / 1000)
            else -> stringResource(R.string.miuix_timer_hint)
        }

    Box(Modifier.width(EXPANDED_WIDTH).height(44.dp)) {
        Box(
            modifier =
                Modifier.align(Alignment.CenterEnd)
                    .width(EXPANDED_WIDTH - 54.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Frost),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = Color.White,
                fontFamily = VouloirSans,
                fontSize = 13.sp,
                maxLines = 1,
            )
        }
        Box(
            Modifier.offset { IntOffset(position.roundToInt(), 0) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            offset = 0f
                            activity()
                        },
                        onDragEnd = {
                            val chosen =
                                ((offset ?: 0f) / travel * (TIMER_MINUTES.size - 1)).roundToInt()
                            offset = null
                            set(TIMER_MINUTES[chosen])
                        },
                        onDragCancel = { offset = null },
                    ) { change, amount ->
                        change.consume()
                        offset = ((offset ?: 0f) + amount).coerceIn(0f, travel)
                        activity()
                    }
                }
        ) {
            CircleButton(
                icon = icon,
                label = label,
                // Lights up while being dragged.
                checked = checked || offset != null,
                size = 44.dp,
                onClick = onToggle,
            )
        }
    }
}

@Composable
private fun AppSlider(app: MiuixAppVolume, onUserActivity: () -> Unit) {
    val activity by rememberUpdatedState(onUserActivity)
    var volume by remember(app.uid) { mutableStateOf(app.volume) }
    fun set(value: Float) {
        volume = value.coerceIn(0f, 1f)
        MiuixAppVolumes.setVolume(app.uid, volume)
        activity()
    }
    Box(
        modifier =
            Modifier.width(EXPANDED_WIDTH)
                .height(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Frost)
                .drawBehind { drawRect(Color.White, size = Size(size.width * volume, size.height)) }
                .semantics {
                    contentDescription = app.label
                    progressBarRangeInfo = ProgressBarRangeInfo(volume, 0f..1f)
                    setProgress {
                        set(it)
                        true
                    }
                }
                .pointerInput(app.uid) { detectTapGestures { set(it.x / size.width) } }
                .pointerInput(app.uid) {
                    detectHorizontalDragGestures { change, amount ->
                        change.consume()
                        set(volume + amount / size.width)
                    }
                },
        contentAlignment = Alignment.CenterStart,
    ) {
        // The label sits over the left edge, which is filled unless the app is nearly muted.
        Text(
            text = app.label,
            color = if (volume > 0.4f) OnWhite else Color.White,
            fontFamily = VouloirSans,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        )
    }
}
