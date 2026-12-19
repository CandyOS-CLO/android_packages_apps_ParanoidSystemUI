/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.liveactivity.ui.compose

import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.systemui.common.ui.compose.Icon
import com.android.systemui.statusbar.quickactions.liveactivity.shared.model.LiveActivityPopupModel
import com.android.systemui.statusbar.quickactions.liveactivity.shared.model.LiveActivityTime
import com.android.systemui.statusbar.quickactions.liveactivity.ui.viewmodel.LiveActivityPopupChipsViewModel
import com.android.systemui.statusbar.quickactions.popups.ui.compose.AppActivityCard
import com.android.systemui.statusbar.quickactions.popups.ui.compose.IslandAccents
import com.android.systemui.statusbar.quickactions.popups.ui.compose.IslandGlassCard
import com.android.systemui.statusbar.quickactions.popups.ui.compose.IslandGlassProgress
import com.android.systemui.statusbar.quickactions.popups.ui.compose.IslandGlyphBadge
import com.android.systemui.statusbar.quickactions.popups.ui.compose.PopupActionChips
import com.android.systemui.statusbar.quickactions.popups.ui.compose.PopupSurface
import com.android.systemui.statusbar.quickactions.popups.ui.compose.islandGlassCards
import com.android.systemui.statusbar.quickactions.popups.ui.compose.pressScale
import kotlinx.coroutines.delay

private val PopupShape = RoundedCornerShape(32.dp)

/** An app's Live Update (promoted ongoing notification) as an island card. */
@Composable
fun LiveActivityPopup(model: LiveActivityPopupModel, modifier: Modifier = Modifier) {
    val timeText = rememberLiveTimeText(model.time)
    val percent =
        model.progress?.takeIf { !model.indeterminate }?.let { "${(it * 100).toInt()}%" }
    AppActivityCard(
        appName = model.appName,
        appIcon = model.appIcon ?: model.icon,
        title = model.title ?: model.appName,
        subtitle = model.text,
        value = timeText ?: model.shortText ?: percent,
        accent = model.accent,
        progress = model.progress,
        indeterminate = model.indeterminate,
        actions = model.actions,
        modifier = modifier,
        onClick = model.onOpen,
    )
}

@Composable
private fun AppGlyph(model: LiveActivityPopupModel, accent: Color, size: Int) {
    model.icon?.let { Icon(icon = it, modifier = Modifier.size(size.dp), tint = accent) }
}

/** The chronometer of a Live Update, ticking every second; null when it has no timer. */
@Composable
private fun rememberLiveTimeText(time: LiveActivityTime?): String? {
    if (time is LiveActivityTime.Paused) {
        return DateUtils.formatElapsedTime(time.durationMs / 1_000L)
    }
    val chronometer = time as? LiveActivityTime.Chronometer ?: return null
    val text by
        produceState(LiveActivityPopupChipsViewModel.formatChronometer(chronometer), chronometer) {
            while (true) {
                value = LiveActivityPopupChipsViewModel.formatChronometer(chronometer)
                delay(1_000L - SystemClock.elapsedRealtime() % 1_000L)
            }
        }
    return text
}
