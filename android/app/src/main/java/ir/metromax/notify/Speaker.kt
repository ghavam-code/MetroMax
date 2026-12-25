package ir.metromax.notify

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * Says a station's name from the voice clips packed in the app (assets/voice): nothing is
 * downloaded and the phone's own speech engine is not needed, so it sounds the same everywhere.
 * A phrase clip ("destination", "change line at") may come first. Clips play one after another.
 */
class Speaker(private val context: Context) {
    private var player: MediaPlayer? = null
    private val volume = AppVolume(context)

    enum class Phrase(val file: String) { DESTINATION("p_dest"), TRANSFER("p_transfer"), NEXT("p_next"), WALK("p_walk") }

    /** @param alarmStream play on the alarm volume (comes through a silent ringer) instead of the media volume. */
    fun say(
        stationId: Int,
        phrase: Phrase? = null,
        alarmStream: Boolean = true,
        volumePercent: Int = 100,
        towards: Int? = null,
        walkTo: Int? = null,
    ) {
        val clips = buildList {
            phrase?.file?.takeIf(::exists)?.let { add(it) }
            if (exists("s$stationId")) add("s$stationId")
            if (walkTo != null && exists("s$walkTo") && exists("p_walk")) {
                add("p_walk")
                add("s$walkTo")
            }
            if (towards != null && exists("s$towards") && exists("p_towards")) {
                add("p_towards")
                add("s$towards")
            }
        }
        if (clips.isEmpty()) return
        stop()
        // The voice plays on the alarm stream at the app's own loudness, not the phone's media or ringer level.
        if (alarmStream) volume.apply(volumePercent, holdMs = 15_000L)
        val attributes = if (alarmStream) Notifications.alarmAudio else AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        play(clips, 0, attributes, AppVolume.gain(volumePercent))
    }

    private fun exists(name: String) =
        runCatching { context.assets.openFd("voice/$name.mp3").close() }.isSuccess

    private fun play(clips: List<String>, index: Int, attrs: AudioAttributes, gain: Float) {
        if (index >= clips.size) {
            stop(); return
        }
        var mp: MediaPlayer? = null
        runCatching {
            val fd = context.assets.openFd("voice/${clips[index]}.mp3")
            val made = MediaPlayer().also { mp = it }
            made.setAudioAttributes(attrs)
            made.setVolume(gain, gain)
            try {
                made.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            } finally {
                fd.close()
            }
            val mp = made
            mp.setOnCompletionListener { done ->
                done.release(); if (player === done) {
                player = null; play(clips, index + 1, attrs, gain)
            }
            }
            mp.setOnErrorListener { bad, _, _ ->
                bad.release(); if (player === bad) player = null; true
            }
            mp.setOnPreparedListener { it.start() }
            player = mp
            mp.prepareAsync()
        }.onFailure { mp?.runCatching { release() }; stop() }
    }

    fun stop() {
        player?.runCatching { release() }
        player = null
        volume.restore()
    }

    fun release() = stop()
}
