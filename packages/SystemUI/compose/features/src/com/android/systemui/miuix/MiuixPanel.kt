/*
 * Copyright (C) 2026 VouloirOS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.ElementKey
import com.android.systemui.shade.ui.composable.OverlayShade

/**
 * Full-screen replacement of [OverlayShade] used by both MIUIX shade overlays. It keeps the same
 * scrim and panel element keys, so the existing overlay transitions still apply.
 */
@Composable
fun ContentScope.MiuixOverlayPanel(
    panelElement: ElementKey,
    alignment: Alignment,
    blurSupported: Boolean,
    onScrimClicked: () -> Unit,
    onBoundsChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .element(OverlayShade.Elements.Scrim)
                .background(Miuix.backdrop(blurSupported))
                .clickable(interactionSource = null, indication = null, onClick = onScrimClicked)
        )
        Column(
            modifier =
                Modifier.align(alignment)
                    .element(panelElement)
                    .disableSwipesWhenScrolling()
                    .widthIn(max = 460.dp)
                    .fillMaxSize()
                    .onPlaced { onBoundsChanged(it.boundsInWindow()) }
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 20.dp),
            content = content,
        )
    }
}
