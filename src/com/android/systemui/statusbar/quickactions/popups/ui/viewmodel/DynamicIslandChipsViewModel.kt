/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.statusbar.quickactions.popups.ui.viewmodel

import com.android.systemui.statusbar.chips.call.ui.viewmodel.CallChipViewModel
import com.android.systemui.statusbar.chips.ui.viewmodel.IslandChipClaims
import com.android.systemui.statusbar.quickactions.liveactivity.ui.viewmodel.LiveActivityPopupChipsViewModel
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.lifecycle.ExclusiveActivatable
import com.android.systemui.settings.UserTracker
import com.android.systemui.shade.domain.interactor.ShadeInteractor
import com.android.systemui.statusbar.quickactions.alarm.ui.viewmodel.AlarmPopupChipViewModel
import com.android.systemui.statusbar.quickactions.flashlight.ui.viewmodel.FlashlightPopupChipViewModel
import com.android.systemui.statusbar.quickactions.livescore.ui.viewmodel.LiveScorePopupChipViewModel
import com.android.systemui.statusbar.quickactions.dynamicisland.media.ui.viewmodel.MediaControlChipViewModel
import com.android.systemui.statusbar.quickactions.popups.StatusBarPopupChips
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings.LOCKSCREEN
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings.readDynamicIslandFeatureEnabled
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipId
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupContentModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.SystemEventKind
import com.android.systemui.statusbar.quickactions.screenrecord.ui.viewmodel.ScreenRecordPopupChipViewModel
import com.android.systemui.statusbar.quickactions.stopwatch.ui.viewmodel.StopwatchPopupChipViewModel
import com.android.systemui.shared.system.ActivityManagerWrapper
import com.android.systemui.shared.system.TaskStackChangeListener
import com.android.systemui.shared.system.TaskStackChangeListeners
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import com.android.systemui.keyguard.domain.interactor.KeyguardTransitionInteractor
import com.android.systemui.keyguard.shared.model.KeyguardState
import com.android.systemui.scene.shared.model.Scenes
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * View model deciding which system process chips to show in the status bar. Emits a list of
 * PopupChipModels.
 */
class DynamicIslandChipsViewModel
@AssistedInject
constructor(
    @Application private val context: Context,
    private val keyguardTransitionInteractor: KeyguardTransitionInteractor,
    private val shadeInteractor: ShadeInteractor,
    private val userTracker: UserTracker,
    systemEventChipsFactory: SystemEventPopupChipsViewModel.Factory,
    mediaControlChipFactory: MediaControlChipViewModel.Factory,
    screenRecordChipFactory: ScreenRecordPopupChipViewModel.Factory,
    liveScoreChipFactory: LiveScorePopupChipViewModel.Factory,
    flashlightChipFactory: FlashlightPopupChipViewModel.Factory,
    stopwatchChipFactory: StopwatchPopupChipViewModel.Factory,
    alarmChipFactory: AlarmPopupChipViewModel.Factory,
    liveActivityChipsFactory: LiveActivityPopupChipsViewModel.Factory,
) : ExclusiveActivatable() {

    private val systemEventChips by lazy { systemEventChipsFactory.create() }
    private val mediaControlChip by lazy { mediaControlChipFactory.create() }
    private val screenRecordChip by lazy { screenRecordChipFactory.create() }
    private val liveScoreChip by lazy { liveScoreChipFactory.create() }
    private val flashlightChip by lazy { flashlightChipFactory.create() }
    private val stopwatchChip by lazy { stopwatchChipFactory.create() }
    private val alarmChip by lazy { alarmChipFactory.create() }
    private val liveActivityChips by lazy { liveActivityChipsFactory.create() }
    private var isDynamicIslandEnabled by mutableStateOf(readDynamicIslandEnabled())
    private var isLockscreenEnabled by
        mutableStateOf(
            context.contentResolver.readDynamicIslandFeatureEnabled(LOCKSCREEN, defaultValue = false)
        )
    private val dynamicIslandObserver =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                isDynamicIslandEnabled = readDynamicIslandEnabled()
                isLockscreenEnabled =
                    context.contentResolver.readDynamicIslandFeatureEnabled(
                        LOCKSCREEN,
                        defaultValue = false,
                    )
                if (!isDynamicIslandEnabled || (isOnLockscreen && !isLockscreenEnabled)) {
                    showPopup(null)
                }
            }
        }
    private val userChangedCallback =
        object : UserTracker.Callback {
            override fun onUserChanged(newUser: Int, userContext: Context) {
                showPopup(null)
                dynamicIslandObserver.onChange(false)
            }
        }

    private var isOnLockscreen by
        mutableStateOf(
            keyguardTransitionInteractor.currentKeyguardState.value == KeyguardState.LOCKSCREEN
        )
    private var isShadeVisible by
        mutableStateOf(
            (shadeInteractor.isAnyExpanded.value && !isOnLockscreen) ||
                shadeInteractor.anyExpansion.value > 0f ||
                shadeInteractor.isUserInteracting.value
        )
    private var isReadyForAutoPopup by mutableStateOf(false)

    /** The island opens an incoming call's card now, so its heads-up would show it twice. */
    internal val canShowCalls: Boolean
        get() =
            isDynamicIslandEnabled &&
                !isShadeVisible &&
                (isReadyForAutoPopup || (isOnLockscreen && isLockscreenEnabled))
    private var autoPopupJob: Job? = null

    private var foregroundPackage by mutableStateOf<String?>(null)
    private val taskStackListener =
        object : TaskStackChangeListener {
            override fun onTaskStackChanged() {
                updateForegroundPackage()
            }
        }

    private fun updateForegroundPackage() {
        val top = ActivityManagerWrapper.getInstance().runningTask?.topActivity?.packageName
        if (top != foregroundPackage) {
            foregroundPackage = top
            showPopup(null)
        }
    }

    private fun showPopup(id: PopupChipId?) {
        if (
            id != null &&
                (!isDynamicIslandEnabled || isShadeVisible ||
                    (isOnLockscreen && !isLockscreenEnabled))
        ) {
            return
        }
        autoPopupJob?.cancel()
        autoPopupJob = null
        if (currentShownPopupChipId != id) {
            systemEventChips.chips.firstOrNull { it.chipId == currentShownPopupChipId }?.onPopupHidden?.invoke()
        }
        currentShownPopupChipId = id
        systemEventChips.chips.firstOrNull { it.chipId == id }?.onPopupShown?.invoke()
    }

    /** Chips swiped away, with what they showed then; they return once that changes. */
    private val hiddenChips = mutableStateMapOf<PopupChipId, Any?>()

    /** What a hidden chip has to change to come back: a new event, or a new song. */
    private fun PopupChipModel.Shown.hideKey(): Any? =
        autoPopupRequest
            ?: (popupContent as? PopupContentModel.Media)?.model?.let {
                listOf(it.packageName, it.songName?.toString(), it.artistName?.toString())
            }

    private fun presentChips(): List<PopupChipModel.Shown> {
        val bundle = incomingPopupChipBundle
        return systemEventChips.chips +
            listOfNotNull(
                    bundle.media,
                    bundle.screenRecord,
                    bundle.liveScore,
                    bundle.stopwatch,
                    bundle.alarm,
                    bundle.flashlight,
                )
                .filterIsInstance<PopupChipModel.Shown>() +
            liveChips()
    }

    /**
     * Live Updates, minus the one the stopwatch card already shows: that card has the stopwatch's
     * own controls.
     */
    private fun liveChips(): List<PopupChipModel.Shown> {
        val stopwatchKey =
            ((incomingPopupChipBundle.stopwatch as? PopupChipModel.Shown)?.popupContent
                    as? PopupContentModel.Stopwatch)
                ?.model
                ?.notificationKey
        return liveActivityChips.chips.filterNot {
            (it.chipId as? PopupChipId.LiveActivity)?.key == stopwatchKey
        }
    }

    /** What the island shows itself, so the stock status bar chips leave those out. */
    private val islandClaims: IslandChipClaims.Claims by derivedStateOf {
        if (!isDynamicIslandEnabled) return@derivedStateOf IslandChipClaims.Claims()
        val present = presentChips()
        IslandChipClaims.Claims(
            notificationKeys =
                present.mapNotNullTo(mutableSetOf()) { chip ->
                    val eventId = (chip.chipId as? PopupChipId.SystemEvent)?.eventId
                    when (val content = chip.popupContent) {
                        is PopupContentModel.LiveActivity -> content.model.key
                        is PopupContentModel.Stopwatch -> content.model.notificationKey
                        // The stock call chip is keyed by its notification too.
                        else ->
                            eventId?.takeIf { it.startsWith(CALL_EVENT_PREFIX) }?.let {
                                CallChipViewModel.KEY_PREFIX + it.removePrefix(CALL_EVENT_PREFIX)
                            }
                    }
                },
            screenRecord = present.any { it.chipId == PopupChipId.ScreenRecord },
        )
    }

    private fun hideChip(id: PopupChipId) {
        val chip = presentChips().firstOrNull { it.chipId == id } ?: return
        if (currentShownPopupChipId == id) showPopup(null)
        hiddenChips[id] = chip.hideKey()
    }

    /** The ID of the current chip that is showing its popup, or `null` if no chip is shown. */
    private var currentShownPopupChipId by mutableStateOf<PopupChipId?>(null)

    private val incomingPopupChipBundle: PopupChipBundle by derivedStateOf {
        PopupChipBundle(
            media = mediaControlChip.chip,
            screenRecord = screenRecordChip.chip,
            liveScore = liveScoreChip.chip,
            flashlight = flashlightChip.chip,
            stopwatch = stopwatchChip.chip,
            alarm = alarmChip.chip,
        )
    }

    val shownPopupChips: List<PopupChipModel.Shown>
        get() = if (isOnLockscreen) emptyList() else visiblePopupChips

    val lockscreenPopupChips: List<PopupChipModel.Shown>
        get() = if (isOnLockscreen) visiblePopupChips else emptyList()

    /** The chips the island would show, swiped-away ones included. */
    private val activePopupChips: List<PopupChipModel.Shown> by derivedStateOf {
        if (!isDynamicIslandEnabled || (isOnLockscreen && !isLockscreenEnabled) || isShadeVisible) {
            return@derivedStateOf emptyList()
        }

        val bundle = incomingPopupChipBundle
        val candidateChips =
            if (StatusBarPopupChips.isEnabled) {
                listOfNotNull(
                    bundle.media,
                    bundle.screenRecord,
                    bundle.liveScore,
                    bundle.stopwatch,
                    bundle.alarm,
                    bundle.flashlight,
                )
            } else {
                listOfNotNull(
                    bundle.media,
                    bundle.screenRecord,
                    bundle.liveScore,
                    bundle.stopwatch,
                    bundle.alarm,
                    bundle.flashlight,
                )
            }

        val openApp = if (isOnLockscreen) null else foregroundPackage
        (systemEventChips.chips + candidateChips.filterIsInstance<PopupChipModel.Shown>() +
                liveChips())
            .filter { it.ownerPackage == null || it.ownerPackage != openApp }
    }

    private fun PopupChipModel.Shown.isHidden(): Boolean =
        chipId in hiddenChips && hiddenChips[chipId] == hideKey()

    /** Whether a swipe on the empty island spot has anything to bring back. */
    val hasHiddenChips: Boolean
        get() = activePopupChips.any { it.isHidden() }

    /** Brings back every chip swiped away. */
    fun restoreHiddenChips() {
        hiddenChips.clear()
    }

    private val visiblePopupChips: List<PopupChipModel.Shown> by derivedStateOf {
        activePopupChips
            .filterNot { it.isHidden() }
            .map { chip ->
            chip.copy(
                isPopupShown = chip.chipId == currentShownPopupChipId,
                showPopup = { showPopup(chip.chipId) },
                hidePopup = {
                    if (currentShownPopupChipId == chip.chipId) showPopup(null)
                },
                hide = { hideChip(chip.chipId) },
            )
        }
    }

    override suspend fun onActivated(): Nothing {
        coroutineScope {
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(LOCKSCREEN),
                false,
                dynamicIslandObserver,
                UserHandle.USER_ALL,
            )
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(
                    Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND
                ),
                false,
                dynamicIslandObserver,
                UserHandle.USER_ALL,
            )
            userTracker.addCallback(userChangedCallback, context.mainExecutor)
            dynamicIslandObserver.onChange(false)
            TaskStackChangeListeners.getInstance().registerTaskStackListener(taskStackListener)
            updateForegroundPackage()
            launch {
                combine(
                        shadeInteractor.isAnyExpanded,
                        shadeInteractor.anyExpansion,
                        shadeInteractor.isUserInteracting,
                        keyguardTransitionInteractor.isFinishedIn(KeyguardState.LOCKSCREEN),
                    ) { expanded, expansion, interacting, onLockscreen ->
                        (expanded && !onLockscreen) || expansion > 0f || interacting
                    }
                    .distinctUntilChanged()
                    .collect { visible ->
                        isShadeVisible = visible
                        if (visible) showPopup(null)
                    }
            }
            launch {
                keyguardTransitionInteractor.isFinishedIn(KeyguardState.LOCKSCREEN)
                    .collectLatest {
                        if (isOnLockscreen != it) showPopup(null)
                        isOnLockscreen = it
                    }
            }
            launch {
                // GONE is not a keyguard state with the scene container; Gone is a scene.
                keyguardTransitionInteractor.isFinishedIn(Scenes.Gone, KeyguardState.GONE)
                    .collectLatest { isReadyForAutoPopup = it }
            }
            launch {
                val consumedRequests = mutableMapOf<PopupChipId, Long>()
                var heldPopupId: PopupChipId? = null
                // Calls that already opened their card once they showed in the island.
                val expandedCalls = mutableSetOf<PopupChipId>()
                snapshotFlow {
                    Triple(
                        systemEventChips.chips,
                        isDynamicIslandEnabled,
                        (isReadyForAutoPopup || (isOnLockscreen && isLockscreenEnabled)) &&
                            !isShadeVisible,
                    ) to visiblePopupChips.map { it.chipId }.toSet()
                }.collect { (state, visibleIds) ->
                    val (chips, enabled, canAutoPopup) = state
                    val ids = chips.map { it.chipId }.toSet()
                    consumedRequests.keys.retainAll(ids)
                    expandedCalls.retainAll(ids)
                    if (!enabled || !canAutoPopup) {
                        showPopup(null)
                        return@collect
                    }
                    if (currentShownPopupChipId is PopupChipId.SystemEvent &&
                        currentShownPopupChipId !in ids) {
                        showPopup(null)
                    }
                    val held = chips.firstOrNull { it.chipId == heldPopupId }
                    if (heldPopupId != null && (held == null || held.autoPopupRequest == null)) {
                        if (currentShownPopupChipId == heldPopupId) showPopup(null)
                        heldPopupId = null
                    }
                    val requests = chips.filter { chip ->
                        chip.autoPopupRequest != null &&
                            consumedRequests[chip.chipId] != chip.autoPopupRequest
                    }
                    requests.forEach { consumedRequests[it.chipId] = it.autoPopupRequest!! }
                    val request = requests.firstOrNull()
                    request?.let { chip ->
                        showPopup(chip.chipId)
                        chip.onAutoPopupShown()
                        if (chip.isCall() && chip.chipId in visibleIds) expandedCalls += chip.chipId
                        if (chip.autoPopupDurationMs == 0L) heldPopupId = chip.chipId
                        if (chip.autoPopupDurationMs > 0L) autoPopupJob = launch {
                            delay(chip.autoPopupDurationMs)
                            if (currentShownPopupChipId == chip.chipId) {
                                showPopup(null)
                            }
                        }
                    }
                    // Any other call, such as one placed from the dialer, opens its card for a
                    // moment the first time it shows in the island, even beside other activities.
                    if (request == null && heldPopupId == null) {
                        chips.firstOrNull {
                            it.isCall() && it.chipId in visibleIds && it.chipId !in expandedCalls
                        }?.let { call ->
                            expandedCalls += call.chipId
                            showPopup(call.chipId)
                            autoPopupJob = launch {
                                delay(CALL_AUTO_EXPAND_MS)
                                if (currentShownPopupChipId == call.chipId) showPopup(null)
                            }
                        }
                    }
                }
            }
            launch {
                // A swiped-away chip comes back once it ends or shows something new.
                snapshotFlow { presentChips().associate { it.chipId to it.hideKey() } }
                    .collect { present ->
                        hiddenChips.keys.toList().forEach { id ->
                            if (id !in present || present[id] != hiddenChips[id]) {
                                hiddenChips.remove(id)
                            }
                        }
                    }
            }
            launch { systemEventChips.activate() }
            launch { mediaControlChip.activate() }
            launch { screenRecordChip.activate() }
            launch { liveScoreChip.activate() }
            launch { flashlightChip.activate() }
            launch { stopwatchChip.activate() }
            launch { alarmChip.activate() }
            launch { liveActivityChips.activate() }
            launch {
                snapshotFlow { islandClaims }
                    .collect { IslandChipClaims.update(it) }
            }
            try {
                awaitCancellation()
            } finally {
                showPopup(null)
                IslandChipClaims.update(IslandChipClaims.Claims())
                TaskStackChangeListeners.getInstance().unregisterTaskStackListener(taskStackListener)
                userTracker.removeCallback(userChangedCallback)
                context.contentResolver.unregisterContentObserver(dynamicIslandObserver)
            }
        }
    }

    private data class PopupChipBundle(
        val media: PopupChipModel = PopupChipModel.Hidden(chipId = PopupChipId.MediaControl),
        val screenRecord: PopupChipModel =
            PopupChipModel.Hidden(chipId = PopupChipId.ScreenRecord),
        val liveScore: PopupChipModel = PopupChipModel.Hidden(chipId = PopupChipId.LiveScore),
        val flashlight: PopupChipModel = PopupChipModel.Hidden(chipId = PopupChipId.Flashlight),
        val stopwatch: PopupChipModel = PopupChipModel.Hidden(chipId = PopupChipId.Stopwatch),
        val alarm: PopupChipModel = PopupChipModel.Hidden(chipId = PopupChipId.Alarm),
    )

    private fun readDynamicIslandEnabled(): Boolean {
        return Settings.System.getIntForUser(
            context.contentResolver,
            Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND,
            1,
            UserHandle.USER_CURRENT,
        ) != 0
    }

    @AssistedFactory
    interface Factory {
        fun create(): DynamicIslandChipsViewModel
    }
}

/** How long a call that is not ringing keeps its card open when it first shows in the island. */
private const val CALL_AUTO_EXPAND_MS = 5_000L

private fun PopupChipModel.Shown.isCall(): Boolean =
    (popupContent as? PopupContentModel.SystemEvent)?.kind == SystemEventKind.Call

/** [com.android.systemui.islandevents.model.IslandEvent.Call] IDs: this prefix and the key. */
private const val CALL_EVENT_PREFIX = "call_"
