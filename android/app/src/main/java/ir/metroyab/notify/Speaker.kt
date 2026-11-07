package ir.metroyab.notify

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

    enum class Phrase(val file: String) { DESTINATION("p_dest"), TRANSFER("p_transfer"), NEXT("p_next") }

    /** @param alarmStream play on the alarm volume (comes through a silent ringer) instead of the media volume. */
    fun say(stationId: Int, phrase: Phrase? = null, alarmStream: Boolean = true, volumePercent: Int = 100) {
        val clips = listOfNotNull(phrase?.file, "s$stationId").filter { exists(it) }
        if (clips.isEmpty()) return
        stop()
        // The voice plays on the alarm stream at the app's own loudness, not the phone's media or ringer level.
        volume.apply(volumePercent, holdMs = 15_000L)
        play(clips, 0, Notifications.alarmAudio, AppVolume.gain(volumePercent))
    }

    private fun exists(name: String) = runCatching { context.assets.openFd("voice/$name.mp3").close() }.isSuccess

    private fun play(clips: List<String>, index: Int, attrs: AudioAttributes, gain: Float) {
        if (index >= clips.size) { stop(); return }
        runCatching {
            val fd = context.assets.openFd("voice/${clips[index]}.mp3")
            val mp = MediaPlayer()
            mp.setAudioAttributes(attrs)
            mp.setVolume(gain, gain)
            mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            fd.close()
            mp.setOnCompletionListener { done -> done.release(); if (player === done) { player = null; play(clips, index + 1, attrs, gain) } }
            mp.setOnErrorListener { bad, _, _ -> bad.release(); if (player === bad) player = null; true }
            mp.setOnPreparedListener { it.start() }
            player = mp
            mp.prepareAsync()
        }.onFailure { stop() }
    }

    fun stop() {
        player?.runCatching { release() }
        player = null
        volume.restore()
    }

    fun release() = stop()
}
