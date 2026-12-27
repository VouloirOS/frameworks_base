/*
 * Copyright (C) 2026 VouloirOS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.miuix

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Connects the floating Compose "clear all" button to the View-based notification stack, which is
 * bound by NotificationListViewBinder.
 */
object MiuixClearAll {
    val hasClearable = MutableStateFlow(false)

    @Volatile var action: (() -> Unit)? = null

    fun clearAll() {
        action?.invoke()
    }
}
