/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.systemui.keyguard.shared.model

/** The static MIUI / HyperOS clocks keep one size and position, whatever else is on screen. */
object MiuiClocks {
    /** Distance from the bottom of the status bar to the top of the clock. */
    const val TOP_OFFSET_DP = 72f

    /** Gap between the bottom of the clock (or smartspace card) and the notifications. */
    const val NOTIFICATION_GAP_DP = 16f

    fun isMiui(clockId: String?): Boolean =
        clockId != null &&
            (clockId.startsWith("DIGITAL_CLOCK_MIUI_") ||
                clockId.startsWith("DIGITAL_CLOCK_HYPER_"))
}
