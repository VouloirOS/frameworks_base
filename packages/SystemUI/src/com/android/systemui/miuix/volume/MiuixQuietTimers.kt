/*
 * Copyright (C) 2026 VouloirOS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.miuix.volume

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.service.notification.ZenModeConfig

private const val TAG = "MiuixVolume"
private const val KEY_SILENT_END = "vlx_silent_timer_end"
private const val KEY_SILENT_RESTORE = "vlx_silent_timer_restore"
private const val ACTION_SILENT_EXPIRED = "com.android.systemui.miuix.SILENT_TIMER_EXPIRED"

/** Countdown timers behind the two "Slide to set timer" rows. */
internal object MiuixQuietTimers {

    /** Wall clock time at which Silent ends, or 0 without a timer. */
    fun silentEnd(context: Context): Long =
        Settings.Secure.getLong(context.contentResolver, KEY_SILENT_END, 0L)

    fun startSilent(context: Context, minutes: Int, currentRingerMode: Int) {
        val resolver = context.contentResolver
        // Keep the original mode when an already running timer is replaced.
        if (silentEnd(context) == 0L) {
            val restore =
                if (currentRingerMode == AudioManager.RINGER_MODE_SILENT) {
                    AudioManager.RINGER_MODE_NORMAL
                } else {
                    currentRingerMode
                }
            Settings.Secure.putInt(resolver, KEY_SILENT_RESTORE, restore)
        }
        val end = System.currentTimeMillis() + minutes * 60_000L
        Settings.Secure.putLong(resolver, KEY_SILENT_END, end)
        schedule(context, end)
    }

    fun cancelSilent(context: Context) {
        context.getSystemService(AlarmManager::class.java)!!.cancel(expiryIntent(context))
        Settings.Secure.putLong(context.contentResolver, KEY_SILENT_END, 0L)
    }

    fun onSilentExpired(context: Context) {
        if (silentEnd(context) == 0L) return
        val audio = context.getSystemService(AudioManager::class.java)!!
        // Leave the ringer alone if the user already left Silent.
        if (audio.ringerModeInternal == AudioManager.RINGER_MODE_SILENT) {
            audio.ringerModeInternal =
                Settings.Secure.getInt(
                    context.contentResolver,
                    KEY_SILENT_RESTORE,
                    AudioManager.RINGER_MODE_NORMAL,
                )
        }
        Settings.Secure.putLong(context.contentResolver, KEY_SILENT_END, 0L)
    }

    fun schedule(context: Context, end: Long) {
        context
            .getSystemService(AlarmManager::class.java)!!
            .setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, expiryIntent(context))
    }

    private fun expiryIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, MiuixQuietTimerReceiver::class.java).setAction(ACTION_SILENT_EXPIRED),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** DND countdowns are native zen conditions, so the system expires them itself. */
    fun startDnd(context: Context, minutes: Int) {
        val condition =
            ZenModeConfig.toTimeCondition(context, minutes, ActivityManager.getCurrentUser())
        context
            .getSystemService(NotificationManager::class.java)!!
            .setZenMode(Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS, condition.id, TAG, true)
    }

    fun setDnd(context: Context, enabled: Boolean) {
        val mode =
            if (enabled) Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS
            else Settings.Global.ZEN_MODE_OFF
        context.getSystemService(NotificationManager::class.java)!!.setZenMode(mode, null, TAG, true)
    }

    /** Wall clock time at which manual DND ends, or 0 without a countdown. */
    fun dndEnd(context: Context): Long {
        val config =
            context.getSystemService(NotificationManager::class.java)!!.zenModeConfig ?: return 0L
        if (!config.isManualActive) return 0L
        val conditionId = config.manualRule?.conditionId ?: return 0L
        return ZenModeConfig.tryParseCountdownConditionId(conditionId)
    }
}

/** Ends the Silent countdown, also across SystemUI restarts and reboots. */
class MiuixQuietTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_SILENT_EXPIRED -> MiuixQuietTimers.onSilentExpired(context)
            Intent.ACTION_BOOT_COMPLETED -> {
                val end = MiuixQuietTimers.silentEnd(context)
                if (end > System.currentTimeMillis()) {
                    MiuixQuietTimers.schedule(context, end)
                } else {
                    MiuixQuietTimers.onSilentExpired(context)
                }
            }
        }
    }
}
