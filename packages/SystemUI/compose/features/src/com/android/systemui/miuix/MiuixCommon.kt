/*
 * Copyright (C) 2026 VouloirOS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.miuix

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.animation.scene.ContentScope
import com.android.systemui.res.R
import com.android.systemui.shade.ui.composable.MiuixStatusRow
import com.android.systemui.shade.ui.viewmodel.ShadeHeaderViewModel
import java.util.Date

/** Colors and shapes of the MIUI 13 (crux) Control Center. */
internal object Miuix {
    val Blue = Color(0xFF0D84FF)
    val Fill = Color.White.copy(alpha = 0.16f)
    val FillDisabled = Color.White.copy(alpha = 0.08f)
    val Content = Color.White
    val ContentSecondary = Color.White.copy(alpha = 0.65f)
    val ContentOnWhite = Color(0xFF1A1A1A)
    val CardShape = RoundedCornerShape(18.dp)
    /** Dim over the (window-blurred) wallpaper. */
    val Backdrop = Color(0x66101216)
    /** Used when window blur is unavailable, so the content stays readable. */
    val BackdropOpaque = Color(0xF2202329)

    fun backdrop(blurSupported: Boolean) = if (blurSupported) Backdrop else BackdropOpaque

    val ClockFont =
        FontFamily(Font(DeviceFontFamilyName("vouloir-sans"), weight = FontWeight.Light))
}

/** Observes a boolean `Settings.Secure` value of the current user. */
@Composable
internal fun rememberSecureBoolean(key: String, default: Boolean): Boolean {
    val context = LocalContext.current
    val resolver = context.contentResolver
    fun read() =
        Settings.Secure.getIntForUser(
            resolver,
            key,
            if (default) 1 else 0,
            UserHandle.USER_CURRENT,
        ) != 0

    var value by remember(key) { mutableStateOf(read()) }
    DisposableEffect(key) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    value = read()
                }
            }
        resolver.registerContentObserver(
            Settings.Secure.getUriFor(key),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        value = read()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return value
}

/** Calls [onReceive] for each matching broadcast while composed. */
@Composable
internal fun BroadcastEffect(vararg actions: String, onReceive: (Intent) -> Unit) {
    val context = LocalContext.current
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) = onReceive(intent)
            }
        val filter = IntentFilter()
        actions.forEach(filter::addAction)
        // Returns the current value for sticky broadcasts.
        context
            .registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            ?.let(onReceive)
        onDispose { context.unregisterReceiver(receiver) }
    }
}

/**
 * The shared reachability header: carrier and status icons on top, then the large clock with the
 * date on its baseline and the [actions] at the end.
 */
@Composable
fun ContentScope.MiuixHeader(
    viewModel: ShadeHeaderViewModel,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit,
) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    BroadcastEffect(
        Intent.ACTION_TIME_TICK,
        Intent.ACTION_TIME_CHANGED,
        Intent.ACTION_TIMEZONE_CHANGED,
    ) {
        now = Date()
    }
    val locale = context.resources.configuration.locales[0]
    val timePattern = if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"
    val time = DateFormat.format(timePattern, now).toString()
    val date =
        DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), now).toString()

    Column(modifier = modifier.fillMaxWidth()) {
        MiuixStatusRow(viewModel)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp),
        ) {
            Text(
                text = time,
                color = Miuix.Content,
                fontSize = 40.sp,
                fontFamily = Miuix.ClockFont,
                fontWeight = FontWeight.Light,
                modifier = Modifier.alignByBaseline().clickable { viewModel.onClockClicked() },
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = date,
                color = Miuix.Content,
                fontSize = 13.sp,
                maxLines = 1,
                modifier = Modifier.alignByBaseline(),
            )
            Spacer(Modifier.weight(1f))
            actions()
        }
    }
}

@Composable
internal fun MiuixIconButton(iconRes: Int, label: Int, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = stringResource(label),
            tint = Miuix.Content,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Floating "clear all" button of the notification shade. */
@Composable
fun MiuixClearButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.clear_all_notifications_text)
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(onClickLabel = label, onClick = onClick),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_miuix_close),
            contentDescription = label,
            tint = Miuix.ContentOnWhite,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Keeps the header actions visually grouped. */
@Composable
internal fun MiuixActions(content: @Composable RowScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), content = content)
}
