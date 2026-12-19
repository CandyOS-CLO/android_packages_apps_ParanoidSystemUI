/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.systemui

import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.statusbar.featurepods.popups.data.repository.DynamicIslandStateRepository
import com.android.systemui.statusbar.notification.collection.NotificationEntry
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionDecisionProvider
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionFilter
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionType
import javax.inject.Inject

/** Shows a call once: the island call card replaces the heads-up card while it can show calls. */
@SysUISingleton
class IslandCallHeadsUpStartable
@Inject
constructor(
    private val interruptionDecisionProvider: VisualInterruptionDecisionProvider,
    private val islandState: DynamicIslandStateRepository,
) : CoreStartable {
    override fun start() {
        interruptionDecisionProvider.addFilter(
            object :
                VisualInterruptionFilter(
                    types = setOf(VisualInterruptionType.PEEK),
                    reason = "call shown in the dynamic island",
                ) {
                override fun shouldSuppress(entry: NotificationEntry) =
                    islandState.shouldSuppressCallHeadsUp(entry.sbn)
            }
        )
    }
}
