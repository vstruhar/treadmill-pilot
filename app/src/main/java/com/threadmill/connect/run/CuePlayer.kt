package com.threadmill.connect.run

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class CuePlayer(context: Context) {
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private val volume = audio?.let { manager ->
        RunVolume(
            current = { manager.getStreamVolume(AudioManager.STREAM_MUSIC) },
            maximum = { manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) },
            set = { manager.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) },
        )
    }
    private val handler = Handler(Looper.getMainLooper())
    private var sequence = 0L
    private var lastCue: String? = null
    private var restoreAfter: String? = null
    private val restoreVolume = Runnable {
        restoreAfter = null
        volume?.restore()
    }
    private val tones = ToneGenerator(AudioManager.STREAM_MUSIC, 90)
    private var ready = false
    private var speech: TextToSpeech? = null

    init {
        val engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                speech?.language = Locale.US
                ready = true
            }
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit
            override fun onDone(id: String) = cueEnded(id)
            override fun onError(id: String) = cueEnded(id)
            override fun onStop(id: String, interrupted: Boolean) = cueEnded(id)
        })
        speech = engine
        if (ready) engine.language = Locale.US
    }
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        .build()

    private fun cueEnded(id: String) {
        handler.post {
            if (id == restoreAfter) {
                handler.removeCallbacks(restoreVolume)
                restoreVolume.run()
            }
        }
    }

    fun beginRun(boostVolume: Boolean) {
        // A new countdown can interrupt the previous completion announcement.
        handler.removeCallbacks(restoreVolume)
        restoreVolume.run()
        lastCue = null
        volume?.begin(boostVolume && audio?.isVolumeFixed == false)
    }

    fun endRun(waitForSpeech: Boolean) {
        restoreAfter = lastCue.takeIf { waitForSpeech }
        if (restoreAfter == null) {
            restoreVolume.run()
        } else {
            // Some speech engines never report completion.
            handler.postDelayed(restoreVolume, 5_000L)
        }
    }

    fun speak(text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audio?.requestAudioFocus(focus)
        }
        val id = "cue-${++sequence}"
        lastCue = id.takeIf {
            ready && speech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS
        }
    }

    fun beep() {
        tones.startTone(ToneGenerator.TONE_PROP_BEEP, 160)
    }
}
