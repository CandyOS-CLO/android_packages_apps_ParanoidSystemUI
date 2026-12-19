/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.media.controls.shared

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Seek bar style placeholder kept minimal without custom Penguin seekbar views. */
enum class MediaSeekBarStyle {
    DEFAULT;

    companion object {
        fun observe(@Suppress("UNUSED_PARAMETER") context: Context): Flow<MediaSeekBarStyle> =
            flowOf(DEFAULT)
    }
}
