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

package com.android.systemui.statusbar.quickactions.popups.shared

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map

object DynamicIslandFeatureSettings {
    /** Opt-in; independent of every AxDynamicBar setting. */
    const val BATTERY = "status_bar_dynamic_island_battery"
    const val UNLOCK = "status_bar_dynamic_island_unlock"
    const val BLUETOOTH = "status_bar_dynamic_island_bluetooth"
    const val CALLS = "status_bar_dynamic_island_calls"
    const val NOTIFICATIONS = "status_bar_dynamic_island_notifications"
    const val ONGOING_ACTIVITIES = "status_bar_dynamic_island_ongoing_activities"
    const val HOTSPOT = "status_bar_dynamic_island_hotspot"
    const val VPN = "status_bar_dynamic_island_vpn"
    const val RINGER = "status_bar_dynamic_island_ringer"
    const val CLIPBOARD = "status_bar_dynamic_island_clipboard"
    const val TIMER = "status_bar_dynamic_island_timer"
    const val AUDIO_RECORDING = "status_bar_dynamic_island_audio_recording"
    const val NOW_PLAYING = "status_bar_dynamic_island_now_playing"
    const val RECENT_APPS = "status_bar_dynamic_island_recent_apps"

    const val MEDIA_CONTROLS = "status_bar_dynamic_island_media_controls"
    const val REDESIGNED_MEDIA = "status_bar_dynamic_island_redesigned_media"
    const val SCREEN_RECORDING = "status_bar_dynamic_island_screen_recording"
    const val ALARMS = "status_bar_dynamic_island_alarms"
    const val FLASHLIGHT = "status_bar_dynamic_island_flashlight"
    const val STOPWATCH = "status_bar_dynamic_island_stopwatch"
    /** Ongoing apps' promoted notifications (Live Updates: timers, navigation, deliveries). */
    const val LIVE_UPDATES = "status_bar_dynamic_island_live_updates"
    const val LIVE_SCORES = "status_bar_dynamic_island_live_scores"
    const val SHOW_LYRICS = "status_bar_dynamic_island_lyrics"
    const val POPUP_COLOR_MODE = "status_bar_dynamic_island_popup_color_mode"
    const val LOCKSCREEN = "status_bar_dynamic_island_lockscreen"

    /**
     * ColorOS 17 glass cards for the island (frosted dark glass, live card layout), on by default
     * and independent of liquid glass and the shade blur switch.
     */
    const val COS_GLASS = "status_bar_dynamic_island_cos_glass"
    /** Penguin island without the ColorOS look: the card morphs out of the island (1, default). */
    const val FLUID_MOTION = "status_bar_dynamic_island_fluid_motion"
    /** Penguin island as tall as the iPhone's, for the screen width (1, default). */
    const val IOS_HEIGHT = "status_bar_dynamic_island_ios_height"
    /** The dot that stands in for status bar icons the island covers (1, default). */
    const val COVERED_ICONS_DOT = "status_bar_dynamic_island_covered_icons_dot"

    /** Open cards from the top of the capsule, over the camera cutout, instead of below it. */
    const val COVER_CUTOUT = "status_bar_dynamic_island_cover_cutout"
    /** Extra vertical offset of opened cards, in dp. */
    const val CARD_TOP_OFFSET = "status_bar_dynamic_island_card_top_offset"
    /** Space between opened cards and the left and right screen edges, in dp. */
    const val CARD_SIDE_MARGIN = "status_bar_dynamic_island_card_side_margin"
    /** Extra padding inside opened cards, in dp. */
    const val CARD_PADDING = "status_bar_dynamic_island_card_padding"

    const val CARD_TOP_OFFSET_MIN = -24
    const val CARD_TOP_OFFSET_MAX = 100
    const val CARD_SIDE_MARGIN_DEFAULT = 8
    const val CARD_SIDE_MARGIN_MAX = 48
    const val CARD_PADDING_MAX = 24

    /** Card look: ColorOS glass with the artwork glow (0, default) or iOS pitch black (1). */
    const val CARD_STYLE = "status_bar_dynamic_island_card_style"
    const val CARD_STYLE_COS = 0
    const val CARD_STYLE_IOS = 1

    /** How wide the capsule is drawn, in percent of its default (70-140). */
    const val PENGUIN_WIDTH_SCALE = "status_bar_dynamic_island_penguin_width_scale"

    const val POPUP_COLOR_MODE_DEFAULT = 0
    const val POPUP_COLOR_MODE_BLUR = 1
    const val POPUP_COLOR_MODE_SOLID_BLACK = 2

    fun ContentResolver.readDynamicIslandPopupColorMode(): Int {
        return Settings.System.getIntForUser(
            this,
            POPUP_COLOR_MODE,
            POPUP_COLOR_MODE_DEFAULT,
            UserHandle.USER_CURRENT,
        )
    }

    fun observeDynamicIslandPopupColorMode(context: Context): Flow<Int> =
        callbackFlow {
            val observer =
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        trySend(context.contentResolver.readDynamicIslandPopupColorMode())
                    }
                }
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(POPUP_COLOR_MODE),
                false,
                observer,
                UserHandle.USER_ALL,
            )
            trySend(context.contentResolver.readDynamicIslandPopupColorMode())
            awaitClose { context.contentResolver.unregisterContentObserver(observer) }
        }

    fun ContentResolver.readDynamicIslandInt(key: String, defaultValue: Int): Int =
        Settings.System.getIntForUser(this, key, defaultValue, UserHandle.USER_CURRENT)

    fun observeDynamicIslandInt(context: Context, key: String, defaultValue: Int): Flow<Int> =
        callbackFlow {
            val observer =
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        trySend(context.contentResolver.readDynamicIslandInt(key, defaultValue))
                    }
                }
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(key),
                false,
                observer,
                UserHandle.USER_ALL,
            )
            trySend(context.contentResolver.readDynamicIslandInt(key, defaultValue))
            awaitClose { context.contentResolver.unregisterContentObserver(observer) }
        }

    /** A setting kept in percent, as a factor. */
    fun observeDynamicIslandScale(context: Context, key: String): Flow<Float> =
        observeDynamicIslandInt(context, key, 100).map { it.coerceIn(70, 140) / 100f }

    fun ContentResolver.readDynamicIslandFeatureEnabled(
        key: String,
        defaultValue: Boolean = true,
    ): Boolean {
        return Settings.System.getIntForUser(
            this,
            key,
            if (defaultValue) 1 else 0,
            UserHandle.USER_CURRENT,
        ) != 0
    }

    fun observeDynamicIslandFeatureEnabled(
        context: Context,
        key: String,
        defaultValue: Boolean = true,
    ): Flow<Boolean> =
        callbackFlow {
            val observer =
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        trySend(
                            context.contentResolver.readDynamicIslandFeatureEnabled(
                                key,
                                defaultValue,
                            )
                        )
                    }
                }

            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(key),
                false,
                observer,
                UserHandle.USER_ALL,
            )
            trySend(context.contentResolver.readDynamicIslandFeatureEnabled(key, defaultValue))
            awaitClose { context.contentResolver.unregisterContentObserver(observer) }
        }
}
