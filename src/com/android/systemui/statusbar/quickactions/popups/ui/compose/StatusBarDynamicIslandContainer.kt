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

import androidx.compose.ui.res.dimensionResource
import com.android.systemui.res.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipId
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupContentModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.SystemEventKind
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Number of concurrently active tasks at which the island starts showing an icon-only companion
 * "peek" chip beside the main one (ported from SmartIsland's secondary bubble). Matches SmartIsland,
 * which reveals its secondary bubble as soon as a second task exists (e.g. Media + Flashlight); the
 * companion then stands in for the two swipe-hint dots.
 */
private const val COMPANION_MIN_TASKS = 2

/** Phone-only centered dynamic island that pages through active popup chips. */
@Composable
fun StatusBarDynamicIslandContainer(
    chips: List<PopupChipModel.Shown>,
    onMediaControlPopupVisibilityChanged: (Boolean) -> Unit,
    onIslandBoundsChanged: (android.graphics.Rect) -> Unit = {},
    appHandleBounds: List<android.graphics.Rect> = emptyList(),
    hasHiddenChips: Boolean = false,
    onRestoreHiddenChips: () -> Unit = {},
    onCardShownChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val cutoutSpec = rememberDynamicIslandCutoutSpec()
    // Tablets show the desktop-windowing app handle at the top centre, where the island sits.
    // Step the island aside so the handle stays visible and tappable. Phones keep their layout.
    val avoidAppHandles = dynamicIslandAvoidsAppHandles()
    var islandBounds by remember { mutableStateOf(Rect.Zero) }
    val appHandleGapPx = with(LocalDensity.current) { DynamicIslandCompanionGap.toPx() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val appHandleShift by
        animateFloatAsState(
            targetValue =
                if (avoidAppHandles) {
                    appHandleClearance(islandBounds, appHandleBounds, appHandleGapPx, isRtl)
                } else {
                    0f
                },
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 400f),
            label = "islandAppHandleShift",
        )
    val cos = false
    val fluid = rememberFluidIslandMotion()
    var selectedChipId by remember { mutableStateOf<PopupChipId?>(null) }
    var popupAnchorChip by remember { mutableStateOf<PopupChipModel.Shown?>(null) }
    var popupVisible by remember { mutableStateOf(false) }
    var knownChipIds by remember { mutableStateOf<List<PopupChipId>>(emptyList()) }
    var mainChipBounds by remember { mutableStateOf<Rect?>(null) }
    var companionChipBounds by remember { mutableStateOf<Rect?>(null) }
    var popupOriginBounds by remember { mutableStateOf<Rect?>(null) }
    // The island where it was when the popup opened: cards sit under it, and one opened from the
    // bubble closes into it once the bubble is gone (its task ended while the card was open).
    var islandBoundsAtOpen by remember { mutableStateOf<Rect?>(null) }
    var openedFromBubble by remember { mutableStateOf(false) }
    var lastDirection by remember { mutableIntStateOf(1) }

    // As on iOS, the player moves into the round bubble once another task is running, and the
    // island pages through the other tasks.
    val pinnedMedia =
        if (chips.size >= COMPANION_MIN_TASKS) {
            chips.firstOrNull { it.chipId == PopupChipId.MediaControl }
        } else {
            null
        }
    val pagedChips = if (pinnedMedia != null) chips.filter { it !== pinnedMedia } else chips

    LaunchedEffect(chips) {
        val currentChipIds = chips.map { it.chipId }
        val pagedChipIds = pagedChips.map { it.chipId }
        val newestChipId =
            if (knownChipIds.isEmpty()) {
                null
            } else {
                pagedChipIds.lastOrNull { it !in knownChipIds }
            }
        selectedChipId =
            when {
                newestChipId != null -> newestChipId
                selectedChipId in pagedChipIds -> selectedChipId
                else -> pagedChipIds.firstOrNull()
            }
        knownChipIds = currentChipIds
    }

    val selectedIndex = pagedChips.indexOfFirst { it.chipId == selectedChipId }.coerceAtLeast(0)
    val selectedChip = pagedChips.getOrNull(selectedIndex)
    val shownChip = chips.firstOrNull { it.isPopupShown }

    val stackChips = remember(chips) { islandCardStack(chips) }
    // Chosen when the popup opens and kept until it closes, so dismissing cards never swaps
    // the stack for the single-card pager while it is open.
    var stacked by remember { mutableStateOf(false) }

    LaunchedEffect(shownChip) {
        if (shownChip != null) {
            if (popupAnchorChip == null) {
                val fromPeek = shownChip.chipId != selectedChipId
                openedFromBubble = fromPeek && companionChipBounds != null
                islandBoundsAtOpen = mainChipBounds
                popupOriginBounds = if (openedFromBubble) companionChipBounds else mainChipBounds
                stacked =
                    stackChips.size >= ISLAND_STACK_MIN_CARDS &&
                        stackChips.any { it.chipId == shownChip.chipId }
            }
            popupAnchorChip = shownChip
            popupVisible = true
        } else if (popupAnchorChip != null) {
            popupVisible = false
            delay(
                if (fluid) FluidCardCloseMillis + 20L else 220L
            )
            popupAnchorChip = null
            stacked = false
        }
    }

    // The open card covers the status bar: its icons step out of the way while it shows and come
    // back as it starts to close.
    LaunchedEffect(popupVisible) { onCardShownChanged(popupVisible) }

    LaunchedEffect(chips) {
        onMediaControlPopupVisibilityChanged(
            chips.any { it.chipId == PopupChipId.MediaControl && it.isPopupShown }
        )
    }

    val switchScaleAnim = remember { Animatable(1f) }
    var switchInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(selectedChipId) {
        if (!switchInitialized) {
            switchInitialized = true
            return@LaunchedEffect
        }
        switchScaleAnim.animateTo(0.92f, spring(dampingRatio = 0.82f, stiffness = 520f))
        switchScaleAnim.animateTo(
            1f,
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 650f),
        )
    }

    fun selectRelative(direction: Int) {
        if (pagedChips.size <= 1) return
        lastDirection = if (direction >= 0) 1 else -1
        val newIndex = (selectedIndex + direction).mod(pagedChips.size)
        val newChip = pagedChips[newIndex]
        selectedChipId = newChip.chipId
        if (popupVisible) {
            newChip.showPopup()
        }
    }

    val showCompanion = chips.size >= COMPANION_MIN_TASKS
    LaunchedEffect(showCompanion) {
        if (!showCompanion && openedFromBubble && popupAnchorChip != null) {
            openedFromBubble = false
            popupOriginBounds = islandBoundsAtOpen ?: popupOriginBounds
        }
    }
    val companionOnRight = pinnedMedia != null || lastDirection >= 0
    val companionChip =
        when {
            !showCompanion -> null
            pinnedMedia != null -> pinnedMedia
            else -> pagedChips.getOrNull((selectedIndex + lastDirection).mod(pagedChips.size))
        }
    var naturalCenterX by remember { mutableFloatStateOf(Float.NaN) }
    val companionDiameter = DynamicIslandCompanionDiameter
    val companionBalance = companionDiameter + DynamicIslandCompanionGap
    val effectivePageCount = if (showCompanion) 1 else pagedChips.size

    Box(
        modifier =
            modifier
                .padding(horizontal = 8.dp)
                .then(
                    if (cutoutSpec.cutoutCenterX != null) {
                        Modifier.onPlaced { naturalCenterX = it.boundsInWindow().center.x }
                            .graphicsLayer {
                                val natural = naturalCenterX
                                translationX =
                                    if (natural.isNaN() || natural == 0f) 0f
                                    else cutoutSpec.cutoutCenterX - natural
                            }
                    } else {
                        Modifier.offset(x = cutoutSpec.horizontalOffset)
                    }
                )
                .then(
                    if (avoidAppHandles) {
                        Modifier.onPlaced { islandBounds = it.boundsInWindow() }
                            .graphicsLayer { translationX = appHandleShift }
                    } else {
                        Modifier
                    }
                )
                .onGloballyPositioned { coordinates ->
                    val b = coordinates.boundsInWindow()
                    onIslandBoundsChanged(
                        if (chips.isEmpty()) {
                            android.graphics.Rect()
                        } else {
                            android.graphics.Rect(
                                b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt(),
                            )
                        }
                    )
                },
        contentAlignment = Alignment.Center,
    ) {
        if (chips.isEmpty() && hasHiddenChips) {
            SwipeToRestoreArea(onRestoreHiddenChips)
        }
        if (selectedChip != null) Row(
            modifier =
                Modifier.graphicsLayer {
                    scaleX = switchScaleAnim.value
                    scaleY = switchScaleAnim.value
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showCompanion && companionChip != null) {
                if (companionOnRight) {
                    Spacer(modifier = Modifier.width(companionBalance))
                } else {
                    CompanionChip(
                        viewModel = companionChip,
                        diameter = companionDiameter,
                        onTap = { companionChip.showPopup() },
                        onBoundsChanged = { companionChipBounds = it },
                    )
                    Spacer(modifier = Modifier.width(DynamicIslandCompanionGap))
                }
            }

            AnimatedContent(
                targetState = selectedChip.chipId,
                transitionSpec = {
                    if (targetState == initialState) {
                        fadeIn(spring(dampingRatio = 1f, stiffness = 460f)) togetherWith
                            fadeOut(spring(dampingRatio = 1f, stiffness = 500f))
                    } else {
                        val slideDirection =
                            if (
                                chips.indexOfFirst { it.chipId == targetState } >
                                    chips.indexOfFirst { it.chipId == initialState }
                            ) {
                                1
                            } else {
                                -1
                            }
                        val slideSpring =
                            spring<IntOffset>(dampingRatio = 0.84f, stiffness = 420f)
                        (slideInHorizontally(
                            animationSpec = slideSpring,
                            initialOffsetX = { fullWidth -> slideDirection * fullWidth / 2 },
                        ) + fadeIn(spring(dampingRatio = 1f, stiffness = 440f))) togetherWith
                            (slideOutHorizontally(
                                animationSpec = slideSpring,
                                targetOffsetX = { fullWidth -> -slideDirection * fullWidth / 3 },
                            ) + fadeOut(spring(dampingRatio = 1f, stiffness = 520f)))
                    }
                },
                label = "dynamic_island_chip",
            ) { chipId ->
                val chip = chips.firstOrNull { it.chipId == chipId } ?: return@AnimatedContent
                var dragAccumulator by remember(chipId, pagedChips.size) { mutableFloatStateOf(0f) }
                val dragOffset = remember(chipId, pagedChips.size) { Animatable(0f) }
                val thresholdPx = with(LocalDensity.current) { 36.dp.toPx() }
                val maxFollowPx = with(LocalDensity.current) { 40.dp.toPx() }
                val dragScope = rememberCoroutineScope()

                StatusBarDynamicIslandChip(
                    viewModel = chip,
                    pageCount = effectivePageCount,
                    cutoutSpec = cutoutSpec,
                    onChipBoundsChanged = { bounds -> mainChipBounds = bounds },
                    modifier =
                        Modifier.graphicsLayer { translationX = dragOffset.value }
                            .swipeUpToHide(chip.chipId, thresholdPx) { chip.hide() }
                            .pointerInput(pagedChips.size, chip.chipId) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        val switched =
                                            when {
                                                chips.size <= 1 &&
                                                    abs(dragAccumulator) >= thresholdPx -> {
                                                    chip.hide()
                                                    true
                                                }
                                                dragAccumulator <= -thresholdPx -> {
                                                    selectRelative(1)
                                                    true
                                                }
                                                dragAccumulator >= thresholdPx -> {
                                                    selectRelative(-1)
                                                    true
                                                }
                                                else -> false
                                            }
                                        dragAccumulator = 0f
                                        dragScope.launch {
                                            if (switched) {
                                                dragOffset.snapTo(0f)
                                            } else {
                                                dragOffset.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec =
                                                        spring(
                                                            dampingRatio =
                                                                Spring.DampingRatioMediumBouncy,
                                                            stiffness = Spring.StiffnessMedium,
                                                        ),
                                                )
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        dragAccumulator = 0f
                                        dragScope.launch {
                                            dragOffset.animateTo(
                                                targetValue = 0f,
                                                animationSpec =
                                                    spring(
                                                        dampingRatio =
                                                            Spring.DampingRatioMediumBouncy,
                                                        stiffness = Spring.StiffnessMedium,
                                                    ),
                                            )
                                        }
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        dragAccumulator += dragAmount
                                        val target =
                                            (dragAccumulator * 0.5f)
                                                .coerceIn(-maxFollowPx, maxFollowPx)
                                        dragScope.launch { dragOffset.snapTo(target) }
                                        if (pagedChips.size > 1 && abs(dragAccumulator) > 8f) {
                                            change.consume()
                                        }
                                    },
                                )
                            },
                    onTap = {
                        if (chip.isPopupShown) chip.hidePopup() else chip.showPopup()
                    },
                )
            }

            if (showCompanion && companionChip != null) {
                if (companionOnRight) {
                    Spacer(modifier = Modifier.width(DynamicIslandCompanionGap))
                    CompanionChip(
                        viewModel = companionChip,
                        diameter = companionDiameter,
                        onTap = { companionChip.showPopup() },
                        onBoundsChanged = { companionChipBounds = it },
                    )
                } else {
                    Spacer(modifier = Modifier.width(companionBalance))
                }
            }
        }

        popupAnchorChip?.let { anchoredChip ->
            StatusBarPopup(
                viewModel = shownChip ?: anchoredChip,
                isVisible = popupVisible,
                chipBoundsInScreen = popupOriginBounds,
                canPage = pagedChips.size > 1 && !stacked,
                pageDirection = lastDirection,
                onPage = { direction -> selectRelative(direction) },
                cos = cos,
                stackedChips = if (stacked) stackChips else null,
                islandCenterX = islandBoundsAtOpen?.center?.x,
            )
        }
    }
}

private const val TABLET_MIN_WIDTH_DP = 600

/** Whether the island steps aside for app handles: tablets only, phones keep their layout. */
@Composable
internal fun dynamicIslandAvoidsAppHandles(): Boolean =
    LocalConfiguration.current.smallestScreenWidthDp >= TABLET_MIN_WIDTH_DP

/**
 * How far to move an island at [island] so it clears every app handle it overlaps, stepping
 * towards the end side and leaving [gapPx] between them. Zero when nothing overlaps.
 */
private fun appHandleClearance(
    island: Rect,
    appHandles: List<android.graphics.Rect>,
    gapPx: Float,
    isRtl: Boolean,
): Float {
    if (island.width <= 0f) return 0f
    var left = island.left
    repeat(appHandles.size) {
        val hit =
            appHandles.firstOrNull {
                !it.isEmpty &&
                    it.left < left + island.width &&
                    it.right > left &&
                    it.top < island.bottom &&
                    it.bottom > island.top
            } ?: return left - island.left
        left = if (isRtl) hit.left - gapPx - island.width else hit.right + gapPx
    }
    return left - island.left
}

/** Where the swiped-away island was: a sideways swipe brings it back, a pull down opens the shade. */
@Composable
private fun SwipeToRestoreArea(onRestore: () -> Unit) {
    val slopPx = with(LocalDensity.current) { 24.dp.toPx() }
    val restore by rememberUpdatedState(onRestore)
    Box(
        Modifier.size(width = RestoreAreaWidth, height = RestoreAreaHeight).pointerInput(Unit) {
            var dragged = 0f
            var restored = false
            detectHorizontalDragGestures(
                onDragStart = {
                    dragged = 0f
                    restored = false
                },
                onHorizontalDrag = { change, amount ->
                    change.consume()
                    dragged += amount
                    if (!restored && abs(dragged) >= slopPx) {
                        restored = true
                        restore()
                    }
                },
            )
        }
    )
}

private val RestoreAreaWidth = 120.dp
private val RestoreAreaHeight = 32.dp

/** Hides the island on a swipe up; a pull down is left to the shade. */
private fun Modifier.swipeUpToHide(key: Any, slopPx: Float, onHide: () -> Unit): Modifier =
    pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var change = down
            while (change.pressed) {
                change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                val delta = change.position - down.position
                if (-delta.y >= slopPx && -delta.y > abs(delta.x)) {
                    change.consume()
                    onHide()
                    break
                }
            }
        }
    }

internal fun PopupChipModel.Shown.isCallChip(): Boolean =
    (popupContent as? PopupContentModel.SystemEvent)?.kind == SystemEventKind.Call
