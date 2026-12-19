/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.popups.ui.compose

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.common.ui.compose.Icon
import com.android.systemui.statusbar.quickactions.popups.shared.model.PopupActionModel

private val CardShape = RoundedCornerShape(32.dp)
private val AppIconShape = RoundedCornerShape(12.dp)
private val ButtonShape = RoundedCornerShape(22.dp)
private val Secondary = Color.White.copy(alpha = 0.62f)
private val Tertiary = Color.White.copy(alpha = 0.45f)
private val ButtonFill = Color.White.copy(alpha = 0.12f)
private val Track = Color.White.copy(alpha = 0.14f)

/**
 * An app's live activity in the island, laid out like an iOS Live Activity: the app's own icon,
 * what is going on and the one value that matters at a glance, then progress and its actions.
 * Every app's activity gets the same clean layout; the app only supplies the data.
 */
@Composable
fun AppActivityCard(
    appName: String?,
    appIcon: Icon?,
    title: String,
    subtitle: String?,
    value: String?,
    accent: Color?,
    progress: Float?,
    indeterminate: Boolean,
    actions: List<PopupActionModel>,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val tint = readableAccent(accent)
    PopupSurface(
        shape = CardShape,
        modifier =
            modifier.widthIn(min = 320.dp, max = 400.dp).pressScale(
                enabled = onClick != null,
                pressedScale = 0.98f,
            ) {
                onClick?.invoke()
            },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 20.dp, top = 18.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(appIcon, tint)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (!appName.isNullOrBlank() && appName != title) {
                        Text(
                            text = appName,
                            style = TextStyle(fontSize = 12.sp, lineHeight = 15.sp),
                            color = Tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = title,
                        style = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    subtitle?.takeIf { it.isNotBlank() && it != title }?.let {
                        Text(
                            text = it,
                            style = TextStyle(fontSize = 14.sp, lineHeight = 19.sp),
                            color = Secondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                value?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = it,
                        style =
                            TextStyle(
                                fontSize = if (it.length <= 6) 28.sp else 20.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                        color = tint,
                        maxLines = 1,
                        modifier = Modifier.widthIn(max = 140.dp),
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            when {
                indeterminate -> ActivityProgress(null, tint)
                progress != null -> ActivityProgress(progress, tint)
            }
            if (actions.isNotEmpty()) ActivityActions(actions.take(3), tint)
        }
    }
}

/** The app's own colourful icon; a monochrome notification glyph gets an accent badge. */
@Composable
private fun AppIcon(icon: Icon?, tint: Color) {
    val size = Modifier.size(44.dp)
    when (icon) {
        null ->
            Box(size.clip(AppIconShape).background(tint.copy(alpha = 0.2f)))
        else -> Icon(icon = icon, modifier = size.clip(AppIconShape), tint = Color.Unspecified)
    }
}

@Composable
private fun ActivityProgress(progress: Float?, tint: Color) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Track)
    ) {
        if (progress != null) {
            Box(
                Modifier.fillMaxHeight()
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .clip(CircleShape)
                    .background(tint)
            )
        } else {
            // Unknown progress: a short segment sweeps across the track.
            val sweep = rememberInfiniteTransition(label = "activity_sweep")
            val x by
                sweep.animateFloat(
                    initialValue = -0.35f,
                    targetValue = 1f,
                    animationSpec =
                        infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
                    label = "activity_sweep_x",
                )
            val width = maxWidth * 0.35f
            Box(
                Modifier.offset(x = maxWidth * x)
                    .width(width)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(tint)
            )
        }
    }
}

/** Up to three equal pill buttons; the first carries the activity's colour. */
@Composable
private fun ActivityActions(actions: List<PopupActionModel>, tint: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        actions.forEachIndexed { index, action ->
            val primary = index == 0 || action.emphasized
            Row(
                modifier =
                    Modifier.weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(ButtonShape)
                        .background(if (primary) tint.copy(alpha = 0.22f) else ButtonFill)
                        .pressScale(onClick = action.onClick)
                        .semantics { contentDescription = action.label }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val color = if (primary) tint else Color.White
                action.vector?.let {
                    MaterialIcon(it, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = action.label,
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                    color = color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * The app's colour made readable on a black card: too dark a colour is lifted towards white, a
 * missing one falls back to the iOS system blue.
 */
internal fun readableAccent(color: Color?): Color {
    val base = color?.copy(alpha = 1f) ?: return DefaultAccent
    val l = base.luminance()
    return if (l >= 0.28f) base else lerp(base, Color.White, ((0.28f - l) / 0.28f * 0.6f).coerceIn(0f, 0.6f))
}

private val DefaultAccent = Color(0xFF0A84FF)
