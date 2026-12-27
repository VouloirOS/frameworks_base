/*
 * Copyright (C) 2026 VouloirOS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.miuix.volume

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class MiuixAppVolume(val uid: Int, val label: String, val volume: Float)

/**
 * Per-app volume on top of the stream volume, applied to each of the app's players. Levels live as
 * long as the SystemUI process and are re-applied to players the app creates later.
 */
internal object MiuixAppVolumes {
    private val _apps = MutableStateFlow<List<MiuixAppVolume>>(emptyList())
    val apps: StateFlow<List<MiuixAppVolume>> = _apps.asStateFlow()

    private val volumes = mutableMapOf<Int, Float>()
    private val labels = mutableMapOf<Int, String>()
    private var appContext: Context? = null
    private var audioManager: AudioManager? = null

    private val callback =
        object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
                update(configs)
            }
        }

    /** Must be called on the main thread. */
    fun start(context: Context) {
        if (audioManager == null) {
            appContext = context.applicationContext
            audioManager =
                context.getSystemService(AudioManager::class.java)!!.also {
                    it.registerAudioPlaybackCallback(callback, Handler(Looper.getMainLooper()))
                }
        }
        update(audioManager!!.activePlaybackConfigurations)
    }

    fun setVolume(uid: Int, volume: Float) {
        volumes[uid] = volume.coerceIn(0f, 1f)
        update(audioManager?.activePlaybackConfigurations ?: return)
    }

    private fun update(configs: List<AudioPlaybackConfiguration>) {
        val playing = linkedSetOf<Int>()
        for (config in configs) {
            val uid = config.clientUid
            if (uid < Process.FIRST_APPLICATION_UID || !isMedia(config)) continue
            volumes[uid]?.let { apply(config, it) }
            if (config.playerState == AudioPlaybackConfiguration.PLAYER_STATE_STARTED) {
                playing.add(uid)
            }
        }
        _apps.value = playing.map { MiuixAppVolume(it, label(it), volumes[it] ?: 1f) }
    }

    private fun apply(config: AudioPlaybackConfiguration, volume: Float) {
        try {
            config.playerProxy?.setVolume(volume)
        } catch (e: IllegalStateException) {
            // The player was released in the meantime.
        }
    }

    private fun isMedia(config: AudioPlaybackConfiguration): Boolean =
        when (config.audioAttributes.usage) {
            AudioAttributes.USAGE_MEDIA,
            AudioAttributes.USAGE_GAME,
            AudioAttributes.USAGE_UNKNOWN -> true
            else -> false
        }

    private fun label(uid: Int): String =
        labels.getOrPut(uid) {
            val pm = appContext!!.packageManager
            val packageName = pm.getPackagesForUid(uid)?.firstOrNull() ?: return@getOrPut "$uid"
            runCatching {
                    pm.getApplicationLabel(
                            pm.getApplicationInfoAsUser(packageName, 0, uid / 100000)
                        )
                        .toString()
                }
                .getOrDefault(packageName)
        }
}
