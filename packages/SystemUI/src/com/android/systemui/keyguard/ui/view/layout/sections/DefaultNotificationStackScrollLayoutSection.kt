/*
 * Copyright (C) 2023 The Android Open Source Project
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
 *
 */

package com.android.systemui.keyguard.ui.view.layout.sections

import android.content.Context
import androidx.constraintlayout.widget.Barrier
import androidx.constraintlayout.widget.ConstraintSet
import androidx.constraintlayout.widget.ConstraintSet.BOTTOM
import androidx.constraintlayout.widget.ConstraintSet.END
import androidx.constraintlayout.widget.ConstraintSet.PARENT_ID
import androidx.constraintlayout.widget.ConstraintSet.START
import androidx.constraintlayout.widget.ConstraintSet.TOP
import com.android.systemui.keyguard.shared.model.MiuiClocks
import com.android.systemui.keyguard.ui.viewmodel.KeyguardClockViewModel
import com.android.systemui.plugins.keyguard.ui.clocks.ClockViewIds
import com.android.systemui.res.R
import com.android.systemui.shade.LargeScreenHeaderHelper
import com.android.systemui.shade.NotificationPanelView
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.statusbar.notification.stack.ui.view.SharedNotificationContainer
import com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder
import com.android.systemui.statusbar.notification.stack.ui.viewmodel.SharedNotificationContainerViewModel
import dagger.Lazy
import javax.inject.Inject

/** Single column format for notifications (default for phones) */
class DefaultNotificationStackScrollLayoutSection
@Inject
constructor(
    @ShadeDisplayAware context: Context,
    notificationPanelView: NotificationPanelView,
    sharedNotificationContainer: SharedNotificationContainer,
    sharedNotificationContainerViewModel: SharedNotificationContainerViewModel,
    sharedNotificationContainerBinder: SharedNotificationContainerBinder,
    private val largeScreenHeaderHelperLazy: Lazy<LargeScreenHeaderHelper>,
    private val keyguardClockViewModel: KeyguardClockViewModel,
) :
    NotificationStackScrollLayoutSection(
        context,
        notificationPanelView,
        sharedNotificationContainer,
        sharedNotificationContainerViewModel,
        sharedNotificationContainerBinder,
    ) {
    override fun applyConstraints(constraintSet: ConstraintSet) {
        constraintSet.apply {
            val bottomMargin =
                context.resources.getDimensionPixelSize(R.dimen.keyguard_status_view_bottom_margin)
            val useLargeScreenHeader =
                context.resources.getBoolean(R.bool.config_use_large_screen_shade_header)
            val marginTopLargeScreen =
                largeScreenHeaderHelperLazy.get().getLargeScreenHeaderHeight()
            connect(
                R.id.nssl_placeholder,
                TOP,
                R.id.smart_space_barrier_bottom,
                BOTTOM,
                bottomMargin +
                    if (useLargeScreenHeader) {
                        marginTopLargeScreen
                    } else {
                        0
                    },
            )
            connect(R.id.nssl_placeholder, START, PARENT_ID, START)
            connect(R.id.nssl_placeholder, END, PARENT_ID, END)

            // Drop a MIUI clock's barrier left in the cloned layout after a switch. Stock never
            // includes the large clock in it, and SmartspaceSection refills it when enabled.
            val barrierViews =
                getConstraint(R.id.smart_space_barrier_bottom)?.layout?.mReferenceIds
            if (barrierViews?.contains(ClockViewIds.LOCKSCREEN_CLOCK_VIEW_LARGE) == true) {
                createBarrier(R.id.smart_space_barrier_bottom, Barrier.BOTTOM, 0)
            }

            if (MiuiClocks.isMiui(keyguardClockViewModel.currentClock.value?.config?.id)) {
                // SmartspaceSection adds the smartspace card to this barrier when it is enabled.
                createBarrier(
                    R.id.smart_space_barrier_bottom,
                    Barrier.BOTTOM,
                    0,
                    ClockViewIds.LOCKSCREEN_CLOCK_VIEW_LARGE,
                )
                connect(
                    R.id.nssl_placeholder,
                    TOP,
                    R.id.smart_space_barrier_bottom,
                    BOTTOM,
                    (MiuiClocks.NOTIFICATION_GAP_DP * context.resources.displayMetrics.density)
                        .toInt(),
                )
            }

            addNotificationPlaceholderBarrier(this)
        }
    }
}
