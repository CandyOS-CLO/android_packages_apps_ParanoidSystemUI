/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.statusbar.quickactions.popups.ui.compose

import android.view.DisplayCutout
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings.observeDynamicIslandScale
import kotlin.math.roundToInt
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.systemui.common.shared.model.Icon as IconModel
import com.android.systemui.common.ui.compose.Icon
import com.android.systemui.res.R
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupContentModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.SystemEventKind
import com.android.systemui.statusbar.quickactions.screenrecord.shared.model.ScreenRecordPopupModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import co.aospa.systemui.R as PenguinR
import kotlinx.coroutines.launch

/** Single centered status bar capsule styled like a compact dynamic island. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StatusBarDynamicIslandChip(
    viewModel: PopupChipModel.Shown,
    pageCount: Int,
    cutoutSpec: DynamicIslandCutoutSpec,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    onChipBoundsChanged: (Rect) -> Unit = {},
    cos: Boolean = false,
) {
    val isMediaChip = viewModel.popupContent is PopupContentModel.Media
    val chipShape = RoundedCornerShape(50)
    val colors = viewModel.colors
    val chipContentColor =
        colors.chipContent(
            isPopupShown = viewModel.isPopupShown,
            colorScheme = MaterialTheme.colorScheme,
        )
    val view = LocalView.current
    val boundsModifier =
        Modifier.onGloballyPositioned { coordinates ->
            onChipBoundsChanged(coordinates.boundsInScreen(view))
        }
    val hapticOnTap: () -> Unit = {
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        onTap()
    }
    val mediaOpenApp: (() -> Unit)? =
        (viewModel.popupContent as? PopupContentModel.Media)
            ?.takeIf { it.model.isPlaying }
            ?.model
            ?.openApp
    val hapticOnLongPress: () -> Unit = {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        mediaOpenApp?.invoke()
    }
    val widthScale = rememberPenguinIslandWidthScale()
    if (!cos && viewModel.popupContent.isUtilityStatusContent() && viewModel.icons.isNotEmpty()) {
        UtilityStatusIslandChip(
            viewModel = viewModel,
            onTap = hapticOnTap,
            cutoutSpec = cutoutSpec,
            chipContentColor = chipContentColor,
            widthScale = widthScale,
            modifier = modifier.then(boundsModifier),
        )
        return
    }

    val compactWidth = compactIslandWidthFor(viewModel.popupContent)
    val hasInlineTimer = viewModel.popupContent is PopupContentModel.Stopwatch
    val trailingDecorationWidth =
        when (val popupContent = viewModel.popupContent) {
            is PopupContentModel.Media ->
                if (popupContent.model.isPlaying) {
                    14.dp
                } else if (pageCount > 1) {
                    11.dp
                } else {
                    0.dp
                }
            is PopupContentModel.ScreenRecord -> 11.dp
            else -> {
                if (pageCount > 1) 11.dp else 0.dp
            }
        }
    val leadingDecorationWidth =
        when {
            viewModel.icons.isEmpty() -> 0.dp
            else -> 18.dp + (8.dp * (viewModel.icons.size - 1))
        }
    val maxTextWidth =
        (CompactIslandMaxWidth - 24.dp - leadingDecorationWidth - trailingDecorationWidth)
            .coerceAtLeast(56.dp)

    val collapseState = rememberDynamicIslandCollapseState(viewModel.isPopupShown)
    val cosMedia = (viewModel.popupContent as? PopupContentModel.Media)?.takeIf { cos }?.model
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by
        animateFloatAsState(
            targetValue = if (isPressed) 0.95f else 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
            label = "chipPressScale",
        )

    // COS chips sit centred on the camera; keep their icon and text on either side of it.
    val cosCameraGap =
        cutoutSpec.embeddedGapWidth.takeIf {
            cos && !isMediaChip && cutoutSpec.cutoutCenterX != null
        }

    CameraSplitRow(
        leadingCount = viewModel.icons.size,
        cameraGap = cosCameraGap,
        widthScale = widthScale,
        modifier =
            modifier
                .then(boundsModifier)
                .then(
                    Modifier.defaultMinSize(minHeight = 32.dp)
                        .widthIn(
                            min = (compactWidth ?: 0.dp) * widthScale,
                            max = (compactWidth ?: CompactIslandMaxWidth) * widthScale,
                        )
                        .graphicsLayer {
                            scaleX = collapseState.scaleX * pressScale
                            scaleY = collapseState.scaleY * pressScale
                        }
                        .clip(chipShape)
                        .background(Color.Black)
                )
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = hapticOnTap,
                    onLongClick = mediaOpenApp?.let { { hapticOnLongPress() } },
                )
                .then(
                    Modifier.padding(
                        start = 8.dp,
                        end = 12.dp,
                        top = 7.dp,
                        bottom = 7.dp,
                    )
                        .graphicsLayer { alpha = collapseState.contentAlpha }
                ),
        horizontalArrangement =
            if (isMediaChip) Arrangement.SpaceBetween else Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A call keeps its green handset and timer in every island look.
        val callAccent =
            (viewModel.popupContent as? PopupContentModel.SystemEvent)
                ?.takeIf { it.kind == SystemEventKind.Call }
                ?.let { IslandAccents.Calls }
        viewModel.icons.forEachIndexed { index, chipIcon ->
            val isArtworkLike =
                index == 0 &&
                    (viewModel.popupContent is PopupContentModel.Media ||
                        viewModel.popupContent is PopupContentModel.LiveScore)
    val cosArtwork: android.graphics.drawable.Drawable? = null
            val media = viewModel.popupContent as? PopupContentModel.Media
            if (!cos && isArtworkLike && media != null) {
                MediaArtFlip(track = media.model.songName?.toString(), artwork = chipIcon.icon) { icon ->
                    Icon(
                        icon = icon,
                        modifier = Modifier.size(18.dp).clip(CircleShape),
                        tint = Color.Unspecified,
                    )
                }
                return@forEachIndexed
            }
            Icon(
                icon = chipIcon.icon,
                modifier = Modifier
                    .size(if (isArtworkLike) 18.dp else 16.dp)
                    .then(
                        if (isArtworkLike) {
                            Modifier.clip(CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .then(Modifier),
                tint = if (isArtworkLike || !chipIcon.tint) Color.Unspecified
                    else callAccent ?: chipContentColor,
            )
        }

        rememberChipText(viewModel)
            ?.takeIf {
                !isMediaChip &&
                    viewModel.popupContent !is PopupContentModel.ScreenRecord &&
                    !hasInlineTimer &&
                    it.isNotBlank()
            }
            ?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = callAccent ?: chipContentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = maxTextWidth),
                )
            }

        when (val popupContent = viewModel.popupContent) {
            is PopupContentModel.Media -> {
                val artworkDrawable = remember(popupContent.model.artworkIcon) {
                    (popupContent.model.artworkIcon as? IconModel.Loaded)?.drawable
                }
                if (popupContent.model.isPlaying) {
                    AudioReactiveBars(
                        isPlaying = true,
                        color = IslandAccents.Music,
                        artworkDrawable = artworkDrawable,
                    )
                } else if (pageCount > 1) {
                    SwipeHint(color = chipContentColor.copy(alpha = 0.72f))
                }
            }
            is PopupContentModel.ScreenRecord ->
                when (val model = popupContent.model) {
                    is ScreenRecordPopupModel.Starting ->
                        StatusContent(
                            text = viewModel.chipText.orEmpty(),
                            color = chipContentColor,
                            showSwipeHint = pageCount > 1,
                        )
                    is ScreenRecordPopupModel.Recording ->
                        StatusContent(
                            text = viewModel.chipText.orEmpty(),
                            color = chipContentColor,
                            showSwipeHint = pageCount > 1,
                        )
                }
            is PopupContentModel.Stopwatch ->
                StatusContent(
                    text =
                        rememberStopwatchText(popupContent.model),
                    color = chipContentColor,
                    showSwipeHint = pageCount > 1,
                )
            else -> {
                if (pageCount > 1) {
                    SwipeHint(color = chipContentColor.copy(alpha = 0.72f))
                }
            }
        }
    }
}

@Composable
private fun UtilityStatusIslandChip(
    viewModel: PopupChipModel.Shown,
    onTap: () -> Unit,
    cutoutSpec: DynamicIslandCutoutSpec,
    chipContentColor: Color,
    widthScale: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val collapseState = rememberDynamicIslandCollapseState(viewModel.isPopupShown)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by
        animateFloatAsState(
            targetValue = if (isPressed) 0.95f else 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
            label = "utilityChipPressScale",
        )
    val isSystemEvent = viewModel.popupContent is PopupContentModel.SystemEvent
    val isFlashlight = viewModel.popupContent is PopupContentModel.Flashlight
    val hasBalancedSegments = isSystemEvent || isFlashlight
    val deviceImage = (viewModel.popupContent as? PopupContentModel.SystemEvent)
        ?.takeIf { it.kind == SystemEventKind.Bluetooth }?.image
    val deviceImageSize = 20.dp
    val deviceImageSpace = if (deviceImage != null) deviceImageSize + 6.dp else 0.dp
    val omitCameraGap = when (val content = viewModel.popupContent) {
        is PopupContentModel.Stopwatch -> true
        is PopupContentModel.SystemEvent ->
            content.kind == SystemEventKind.Bluetooth ||
                content.kind == SystemEventKind.Charging ||
                content.kind == SystemEventKind.Unlock ||
                content.kind == SystemEventKind.Timer
        else -> false
    }
    val cameraGapWidth = if (omitCameraGap) 0.dp else cutoutSpec.embeddedGapWidth
    val liveChipText = rememberChipText(viewModel).orEmpty()
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val textEndPadding =
        (when {
            isSystemEvent -> 12.dp
            isFlashlight -> 10.dp
            else -> 6.dp
        })
    val eventTextWidth = if (isSystemEvent) {
        val measured = textMeasurer.measure(liveChipText,
            style = MaterialTheme.typography.labelLarge, maxLines = 1)
        with(density) { measured.size.width.toDp() } +
            6.dp + textEndPadding + deviceImageSpace
    } else 0.dp
    val rightSegmentWidth =
        (when (viewModel.popupContent) {
            is PopupContentModel.Alarm -> 72.dp
            is PopupContentModel.SystemEvent -> 60.dp
            else -> 80.dp
        }).coerceAtLeast(eventTextWidth)
    val connectedIslandWidth = if (isSystemEvent) {
        rightSegmentWidth * 2 + cameraGapWidth
    } else
        (CompactUtilityConnectedIslandChromeWidth +
                cameraGapWidth +
                rightSegmentWidth)
            .coerceIn(
                (if (omitCameraGap) 0.dp else CompactUtilityConnectedIslandMinWidth),
                CompactUtilityConnectedIslandMaxWidth,
            )
    // A wider island grows both sides alike, so the icon keeps to the start, the text to the
    // end and the camera gap stays where it was.
    // They never shrink below the default: the icon side has no room to give.
    val sideExtra = connectedIslandWidth * (widthScale - 1f).coerceAtLeast(0f) / 2f
    val utilityText =
        when (val popupContent = viewModel.popupContent) {
            is PopupContentModel.ScreenRecord ->
                when (val model = popupContent.model) {
                    is ScreenRecordPopupModel.Starting -> "${model.secondsUntilStarted}s"
                    is ScreenRecordPopupModel.Recording ->
                        rememberElapsedDurationText(model.startElapsedRealtimeMs)
                }
            is PopupContentModel.Stopwatch ->
                rememberStopwatchText(popupContent.model)
            is PopupContentModel.Alarm -> viewModel.chipText.orEmpty()
            is PopupContentModel.Flashlight -> viewModel.chipText.orEmpty()
            is PopupContentModel.LiveActivity -> viewModel.chipText.orEmpty()
            is PopupContentModel.SystemEvent -> if (popupContent.kind == SystemEventKind.Timer)
                rememberTimerText(popupContent) else liveChipText
            else -> ""
        }
    Row(
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = collapseState.scaleX * pressScale
                    scaleY = collapseState.scaleY * pressScale
                }
                .defaultMinSize(minHeight = 32.dp)
                .then(
                    if (isFlashlight) {
                        if (widthScale > 1f) Modifier.widenedBy(widthScale)
                        else Modifier.width(IntrinsicSize.Max)
                    } else {
                        Modifier.width(connectedIslandWidth + sideExtra * 2)
                    }
                )
                .then(if (isSystemEvent) Modifier.semantics {
                    contentDescription = viewModel.contentDescription.orEmpty()
                } else Modifier)
                .clip(RoundedCornerShape(50))
                .background(Color.Black)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onTap,
                )
                .graphicsLayer { alpha = collapseState.contentAlpha },
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                (if (isFlashlight) {
                    Modifier.weight(1f)
                } else {
                    Modifier.width((if (isSystemEvent) rightSegmentWidth else 30.dp) + sideExtra)
                })
                    .padding(start = if (isSystemEvent) 12.dp else 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val chipIcon = viewModel.icons.first()
            if (isSystemEvent) {
                val event = viewModel.popupContent as PopupContentModel.SystemEvent
                if (event.kind == SystemEventKind.Charging) {
                    ChargingChipGlyph(
                        pulse = event.pulse,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Icon(icon = chipIcon.icon, modifier = Modifier.size(18.dp),
                        tint = if (chipIcon.tint) islandChipAccentFor(event) ?: chipContentColor
                            else Color.Unspecified)
                }
            } else {
                CollapsedGlyphBadge(
                    icon = chipIcon.icon,
                    accent = islandChipAccentFor(viewModel.popupContent) ?: chipContentColor,
                    content = viewModel.popupContent,
                    badgeSize = 20.dp,
                    iconSize = 13.dp,
                )
            }
        }
        Spacer(modifier = Modifier.width(cameraGapWidth))
        Box(
            modifier =
                (if (isFlashlight) Modifier.weight(1f)
                else Modifier.width(rightSegmentWidth + sideExtra))
                    .padding(
                        start = 6.dp,
                        top = 7.dp,
                        bottom = 7.dp,
                        end = textEndPadding,
                    ),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = utilityText,
                    style = MaterialTheme.typography.labelLarge,
                    color = islandChipAccentFor(viewModel.popupContent)
                        ?.takeIf { isSystemEvent } ?: chipContentColor,
                    maxLines = 1,
                    softWrap = !isFlashlight,
                    overflow = if (isFlashlight) TextOverflow.Clip else TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = if (isFlashlight) Modifier else Modifier.weight(1f),
                )
                deviceImage?.let { artwork ->
                    Icon(icon = artwork, tint = Color.Unspecified,
                        modifier = Modifier.size(deviceImageSize))
                }
            }
        }
        if (!hasBalancedSegments) Spacer(modifier = Modifier.width(10.dp))
    }
}

private val IslandGlowCorner = 100.dp

private fun PopupChipModel.Shown.statusGlowKey(): Any =
    when (val content = popupContent) {
        is PopupContentModel.Media -> chipId to content.model.songName?.toString()
        is PopupContentModel.SystemEvent -> chipId to (content.kind to content.title)
        else -> chipId to content::class
    }

@Composable
private fun ChargingChipGlyph(pulse: Boolean, modifier: Modifier = Modifier) {
    val alpha = if (pulse) {
        val transition = rememberInfiniteTransition(label = "charging_chip")
        val animatedAlpha by transition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse,
            ),
            label = "charging_bolt_alpha",
        )
        animatedAlpha
    } else 1f
    Icon(
        icon = IconModel.Resource(PenguinR.drawable.dynamic_island_charging, null),
        tint = IslandAccents.Battery,
        modifier = modifier.graphicsLayer { this.alpha = alpha },
    )
}

@Composable
private fun StatusContent(
    text: String,
    color: Color,
    showSwipeHint: Boolean,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = color,
            maxLines = 1,
        )
        if (showSwipeHint) {
            SwipeHint(color = color.copy(alpha = 0.72f))
        }
    }
}

@Composable
private fun SwipeHint(color: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(2) {
            Box(
                modifier = Modifier.size(width = 3.dp, height = 3.dp)
                    .background(color = color, shape = CircleShape)
            )
        }
    }
}

/**
 * A [Row] that, given a [cameraGap], keeps the first [leadingCount] children before a centred gap
 * and the rest after it. Both sides take the same width so the gap stays over the camera.
 */
@Composable
private fun CameraSplitRow(
    leadingCount: Int,
    cameraGap: Dp?,
    modifier: Modifier,
    horizontalArrangement: Arrangement.Horizontal,
    verticalAlignment: Alignment.Vertical,
    widthScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    if (cameraGap == null && widthScale > 1f) {
        EdgeSpreadRow(widthScale = widthScale, modifier = modifier, content = content)
        return
    }
    if (cameraGap == null) {
        Row(
            modifier = modifier,
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = verticalAlignment,
        ) {
            content()
        }
        return
    }
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gapPx = cameraGap.roundToPx()
        val spacingPx = CameraSplitSpacing.roundToPx()
        val sideMaxPx = ((constraints.maxWidth - gapPx) / 2).coerceAtLeast(0)
        fun measureSide(items: List<Measurable>): List<Placeable> {
            var remaining = sideMaxPx
            return items.map { item ->
                item.measure(
                        Constraints(
                            maxWidth = remaining.coerceAtLeast(0),
                            maxHeight = constraints.maxHeight,
                        )
                    )
                    .also { remaining -= it.width + spacingPx }
            }
        }
        fun List<Placeable>.span() =
            if (isEmpty()) 0 else sumOf { it.width } + spacingPx * (size - 1)

        val leading = measureSide(measurables.take(leadingCount))
        val trailing = measureSide(measurables.drop(leadingCount))
        val side = maxOf(leading.span(), trailing.span())
        // A wider island keeps each side pinned to its edge, with the gap still centred.
        val natural = side * 2 + gapPx
        val width =
            maxOf((natural * widthScale).roundToInt(), natural)
                .coerceIn(constraints.minWidth, constraints.maxWidth)
        val height =
            (leading + trailing).maxOfOrNull { it.height }
                ?.coerceIn(constraints.minHeight, constraints.maxHeight)
                ?: constraints.minHeight
        layout(width, height) {
            var x = 0
            leading.forEach {
                it.placeRelative(x, (height - it.height) / 2)
                x += it.width + spacingPx
            }
            x = width
            trailing.asReversed().forEach {
                x -= it.width
                it.placeRelative(x, (height - it.height) / 2)
                x -= spacingPx
            }
        }
    }
}

/**
 * The island's content at its natural spacing, made [widthScale] times as wide: the first child
 * keeps to the start and the last to the end, as at the default width, and the extra width is
 * shared between the gaps. A lone child stays centred.
 */
@Composable
private fun EdgeSpreadRow(
    widthScale: Float,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val spacingPx = CameraSplitSpacing.roundToPx()
        var remaining = constraints.maxWidth
        val placeables =
            measurables.map { measurable ->
                measurable
                    .measure(
                        Constraints(
                            maxWidth = remaining.coerceAtLeast(0),
                            maxHeight = constraints.maxHeight,
                        )
                    )
                    .also { remaining -= it.width + spacingPx }
            }
        val natural =
            placeables.sumOf { it.width } + spacingPx * (placeables.size - 1).coerceAtLeast(0)
        val width = constraints.constrainWidth(maxOf((natural * widthScale).roundToInt(), natural))
        val height = constraints.constrainHeight(placeables.maxOfOrNull { it.height } ?: 0)
        val extra =
            if (placeables.size > 1) (width - natural).coerceAtLeast(0) / (placeables.size - 1)
            else 0
        layout(width, height) {
            if (placeables.size == 1) {
                val only = placeables.first()
                only.placeRelative((width - only.width) / 2, (height - only.height) / 2)
                return@layout
            }
            var x = 0
            placeables.forEachIndexed { index, placeable ->
                // The last child is placed from the end so rounding never leaves it short.
                val left = if (index == placeables.lastIndex) width - placeable.width else x
                placeable.placeRelative(left, (height - placeable.height) / 2)
                x += placeable.width + spacingPx + extra
            }
        }
    }
}

/** Measures at the natural (intrinsic) width, then lays out [scale] times as wide. */
private fun Modifier.widenedBy(scale: Float): Modifier =
    layout { measurable, constraints ->
        val natural = measurable.maxIntrinsicWidth(constraints.maxHeight)
        val width = constraints.constrainWidth((natural * scale).roundToInt())
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/** How wide the Penguin island is drawn against its default (Settings, 70-140%). */
@Composable
internal fun rememberPenguinIslandWidthScale(): Float {
    val context = LocalContext.current
    val scale by
        remember {
                observeDynamicIslandScale(context, DynamicIslandFeatureSettings.PENGUIN_WIDTH_SCALE)
            }
            .collectAsState(initial = 1f)
    // The iOS island height makes the capsule taller, so it widens with it to keep its shape.
    return scale
}

private val CameraSplitSpacing = 8.dp

private val CompactIslandMaxWidth = 192.dp
private val CompactMediaIslandWidth = 108.dp
private val CompactTimerIslandWidth = 116.dp
private val CompactRecordingIslandWidth = 88.dp
private val CompactAlarmIslandWidth = 92.dp
private val CompactUtilityIslandWidth = 74.dp
private val CompactUtilityConnectedIslandChromeWidth = 42.dp
private val CompactUtilityConnectedIslandMinWidth = 132.dp
private val CompactUtilityConnectedIslandMaxWidth = 188.dp
private val DynamicIslandEmbeddedGapFallbackWidth = 38.dp
private val DynamicIslandEmbeddedGapMinWidth = 34.dp
private val DynamicIslandEmbeddedGapMaxWidth = 88.dp
private val DynamicIslandEmbeddedGapSidePadding = 10.dp

internal val DynamicIslandCompanionDiameter = 34.dp
internal val DynamicIslandCompanionGap = 8.dp

data class DynamicIslandCutoutSpec(
    val embeddedGapWidth: Dp,
    val horizontalOffset: Dp,
    val cutoutCenterX: Float? = null,
    val holeSize: Dp = 20.dp,
)

@Composable
fun rememberDynamicIslandCutoutSpec(): DynamicIslandCutoutSpec {
    val density = LocalDensity.current
    val view = LocalView.current
    var windowLayout by remember { mutableIntStateOf(0) }
    DisposableEffect(view) {
        val root = view.rootView
        val listener =
            View.OnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
                if (r - l != oldR - oldL || b - t != oldB - oldT) windowLayout++
            }
        root.addOnLayoutChangeListener(listener)
        onDispose { root.removeOnLayoutChangeListener(listener) }
    }
    @Suppress("UNUSED_EXPRESSION") windowLayout
    val displayCutout = view.rootWindowInsets?.displayCutout ?: view.display?.cutout
    val topCutout = displayCutout?.topBoundingRectOrNull()
    val rootWidthPx =
        when {
            view.rootView.width > 0 -> view.rootView.width
            view.width > 0 -> view.width
            else -> view.resources.configuration.windowConfiguration.maxBounds.width()
        }

    return with(density) {
        if (topCutout == null || rootWidthPx <= 0) {
            DynamicIslandCutoutSpec(
                embeddedGapWidth = DynamicIslandEmbeddedGapFallbackWidth,
                horizontalOffset = 0.dp,
            )
        } else {
            val embeddedGapWidthDp =
                (topCutout.width().toDp() + (DynamicIslandEmbeddedGapSidePadding * 2))
                    .coerceIn(DynamicIslandEmbeddedGapMinWidth, DynamicIslandEmbeddedGapMaxWidth)
            val horizontalOffsetDp = (topCutout.exactCenterX() - (rootWidthPx / 2f)).toDp()
            DynamicIslandCutoutSpec(
                embeddedGapWidth = embeddedGapWidthDp,
                horizontalOffset = horizontalOffsetDp,
                cutoutCenterX = topCutout.exactCenterX(),
                holeSize = topCutout.width().toDp(),
            )
        }
    }
}

private fun DisplayCutout.topBoundingRectOrNull(): android.graphics.Rect? {
    val top = getBoundingRectTop().takeUnless { it.isEmpty } ?: return null
    val path = cutoutPath ?: return top
    val bounds = android.graphics.RectF()
    path.computeBounds(bounds, true)
    if (bounds.isEmpty || bounds.top > top.bottom) return top
    return android.graphics.Rect(
        bounds.left.toInt(),
        bounds.top.toInt(),
        kotlin.math.ceil(bounds.right).toInt(),
        kotlin.math.ceil(bounds.bottom).toInt(),
    )
}

private fun PopupContentModel.isUtilityStatusContent(): Boolean {
    return this is PopupContentModel.ScreenRecord ||
        this is PopupContentModel.Stopwatch ||
        this is PopupContentModel.Alarm ||
        this is PopupContentModel.Flashlight ||
        this is PopupContentModel.LiveActivity ||
        (this is PopupContentModel.SystemEvent && kind in setOf(
            SystemEventKind.Notification, SystemEventKind.Ongoing, SystemEventKind.Unlock,
            SystemEventKind.Call, SystemEventKind.Bluetooth, SystemEventKind.Ringer,
            SystemEventKind.RecentApps, SystemEventKind.Hotspot,
            SystemEventKind.Charging, SystemEventKind.Recording, SystemEventKind.Timer,
        ))
}

private fun compactIslandWidthFor(content: PopupContentModel): Dp? {
    return when (content) {
        is PopupContentModel.Media -> CompactMediaIslandWidth
        is PopupContentModel.ScreenRecord ->
            when (content.model) {
                is ScreenRecordPopupModel.Starting -> CompactTimerIslandWidth
                is ScreenRecordPopupModel.Recording -> CompactRecordingIslandWidth
            }
        is PopupContentModel.Stopwatch -> CompactTimerIslandWidth
        is PopupContentModel.Alarm -> CompactAlarmIslandWidth
        is PopupContentModel.Flashlight -> CompactUtilityIslandWidth
        is PopupContentModel.LiveActivity -> CompactTimerIslandWidth
        else -> null
    }
}

/** Per-feature glyph accent for the collapsed pill — SmartIsland's colored-glyph motif. */
private fun islandChipAccentFor(content: PopupContentModel): Color? =
    when (content) {
        is PopupContentModel.Flashlight -> IslandAccents.Flashlight
        is PopupContentModel.Alarm -> IslandAccents.Alarm
        is PopupContentModel.Stopwatch -> IslandAccents.Stopwatch
        is PopupContentModel.ScreenRecord -> IslandAccents.Recording
        is PopupContentModel.LiveActivity -> content.model.accent ?: IslandAccents.Timer
        is PopupContentModel.SystemEvent ->
            IslandAccents.Calls.takeIf { content.kind == SystemEventKind.Call }
        else -> null
    }

/**
 * Collapsed-pill leading glyph wrapped in SmartIsland's circular accent badge, carrying the
 * per-feature motion SmartIsland shows in its collapsed island: a pulsing recording indicator, a
 * slowly spinning stopwatch, and a gently breathing alarm. Features without a motif (flashlight)
 * render a still glyph. Sizes are passed pre-scaled by the island's width scale so the badge stays
 * within the cutout-split chrome at every scale.
 */
@Composable
private fun CollapsedGlyphBadge(
    icon: IconModel,
    accent: Color,
    content: PopupContentModel,
    modifier: Modifier = Modifier,
    badgeSize: Dp = 20.dp,
    iconSize: Dp = 13.dp,
) {
    Box(
        modifier =
            modifier
                .size(badgeSize)
                .clip(CircleShape)
                .background(IslandAccents.badgeFill(accent)),
        contentAlignment = Alignment.Center,
    ) {
        val iconModifier =
            when (content) {
                is PopupContentModel.ScreenRecord -> Modifier.size(iconSize).recordingPulse()
                is PopupContentModel.Stopwatch -> Modifier.size(iconSize).stopwatchSpin()
                is PopupContentModel.Alarm -> Modifier.size(iconSize).alarmBreathe()
                else -> Modifier.size(iconSize)
            }
        Icon(icon = icon, modifier = iconModifier, tint = accent)
    }
}

@Composable
private fun Modifier.recordingPulse(): Modifier {
    val transition = rememberInfiniteTransition(label = "collapsed_glyph_rec")
    val scale by
        transition.animateFloat(
            initialValue = 0.9f,
            targetValue = 1.12f,
            animationSpec =
                infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "rec_scale",
        )
    val alpha by
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "rec_alpha",
        )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
        this.alpha = alpha
    }
}

@Composable
private fun Modifier.stopwatchSpin(): Modifier {
    val transition = rememberInfiniteTransition(label = "collapsed_glyph_spin")
    val spin by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart),
            label = "spin",
        )
    return graphicsLayer { rotationZ = spin }
}

@Composable
private fun Modifier.alarmBreathe(): Modifier {
    val transition = rememberInfiniteTransition(label = "collapsed_glyph_breathe")
    val breathe by
        transition.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.08f,
            animationSpec =
                infiniteRepeatable(tween(1000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "breathe",
        )
    return graphicsLayer {
        scaleX = breathe
        scaleY = breathe
    }
}

/**
 * Small icon-only "peek" chip shown beside the main island when several tasks are active, ported
 * from SmartIsland's secondary bubble. It shows album art for media or the feature's accent-tinted
 * glyph otherwise, pops in with a bouncy scale, and squishes on press. It is an independent popup
 * trigger: tapping it opens that task's popup anchored to the peek's own position and folds the peek
 * away in place, without moving it to the centre or disturbing the main chip.
 */
@Composable
internal fun CompanionChip(
    viewModel: PopupChipModel.Shown,
    diameter: Dp,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    onBoundsChanged: (Rect) -> Unit = {},
) {
    val colors = viewModel.colors
    val chipContentColor =
        colors.chipContent(isPopupShown = false, colorScheme = MaterialTheme.colorScheme)
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by
        animateFloatAsState(
            targetValue = if (isPressed) 0.9f else 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
            label = "companionPressScale",
        )
    val appear = remember { Animatable(0.3f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 480f)) }
    val popupOpen = viewModel.isPopupShown
    val collapse by
        animateFloatAsState(
            targetValue = if (popupOpen) 0f else 1f,
            animationSpec =
                if (popupOpen) {
                    spring(dampingRatio = 0.9f, stiffness = 500f)
                } else {
                    spring(dampingRatio = 0.65f, stiffness = 520f)
                },
            label = "companionCollapse",
        )

    Box(
        modifier =
            modifier
                .graphicsLayer {
                    val s = pressScale * appear.value * collapse
                    scaleX = s
                    scaleY = s
                    alpha = appear.value * collapse
                }
                .size(diameter)
                .onGloballyPositioned { onBoundsChanged(it.boundsInScreen(view)) }
                .clip(CircleShape)
                .background(Color.Black)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onTap,
                ),
        contentAlignment = Alignment.Center,
    ) {
        val chipIcon = viewModel.icons.firstOrNull()
        val icon = chipIcon?.icon
        val content = viewModel.popupContent
        if (icon != null) {
            if (content is PopupContentModel.Media) {
                Icon(
                    icon = icon,
                    modifier = Modifier.size(diameter * 0.72f).clip(CircleShape),
                    tint = Color.Unspecified,
                )
            } else {
                Icon(
                    icon = icon,
                    modifier = Modifier.size(diameter * 0.46f),
                    tint = if (chipIcon?.tint == false) Color.Unspecified
                        else islandChipAccentFor(content) ?: chipContentColor,
                )
            }
        }
    }
}

private data class DynamicIslandCollapseState(
    val scaleX: Float,
    val scaleY: Float,
    val contentAlpha: Float,
)

@Composable
private fun rememberDynamicIslandCollapseState(isOpen: Boolean): DynamicIslandCollapseState {
    val progress = remember { Animatable(if (isOpen) 1f else 0f, visibilityThreshold = 0.0005f) }
    val currentIsOpen by rememberUpdatedState(isOpen)

    LaunchedEffect(Unit) {
        snapshotFlow { currentIsOpen }
            .drop(1)
            .collectLatest { open ->
                if (open) {
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.9f, stiffness = 500f),
                    )
                } else {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
                    )
                }
            }
    }

    val p = progress.value
    val squash = p.coerceIn(0f, 1f)
    val scaleX = (1f - p).coerceAtLeast(0f)
    val scaleY = 1f - 0.18f * squash
    val contentAlpha = ((1f - p) / 0.62f).coerceIn(0f, 1f)
    return DynamicIslandCollapseState(scaleX = scaleX, scaleY = scaleY, contentAlpha = contentAlpha)
}

private fun LayoutCoordinates.boundsInScreen(view: android.view.View): Rect {
    val location = IntArray(2)
    view.getLocationOnScreen(location)
    return boundsInRoot().translate(Offset(location[0].toFloat(), location[1].toFloat()))
}
