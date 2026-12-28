package studio.halohome.halokids

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.IOException

internal enum class VoiceEvent(val title: String, val detail: String) {
    OPEN("打开应用", "播报本段可用时间"),
    RETURN("回到儿童首页", "播报本段与今日余额"),
    SOON("即将到点", "最后一分钟提醒收尾"),
    REST("时间到", "提醒休息，有挑战时提示怎么答题"),
    QUIZ("1–3 岁答题朗读", "读题，也读出点选的答案"),
}

/** Individual events inherit the original reminder choice until a parent changes them. */
internal class TimeVoice(context: Context) {
    var spokenQuestion: Pair<Long, Int>? = null
    private val assets = context.applicationContext.assets
    private val prefs = context.getSharedPreferences("time_voice", Context.MODE_PRIVATE)
    private val attributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    private var player: MediaPlayer? = null
    private var nowPlaying: VoiceEvent? = null
    private var closed = false
    private var previewListener: ((Boolean) -> Unit)? = null

    fun enabled(event: VoiceEvent): Boolean {
        val legacy = event == VoiceEvent.QUIZ || prefs.getBoolean("enabled", true)
        return prefs.getBoolean(event.name, legacy)
    }

    val isSpeaking: Boolean
        get() = player != null

    fun set(event: VoiceEvent, enabled: Boolean) {
        prefs.edit().putBoolean(event.name, enabled).apply()
        if (!enabled && event == nowPlaying) stop()
    }

    fun speak(event: VoiceEvent, clips: List<String>) {
        if (!Household.adult) queue(event, clips)
    }

    // Only reached by a deliberate tap in the parent's question preview.
    fun previewQuestion(clip: String) {
        if (enabled(VoiceEvent.QUIZ)) queue(null, listOf(clip))
    }

    fun preview(onPlayback: ((Boolean) -> Unit)? = null) {
        queue(null, listOf("preview"))
        // MediaPlayer delivers prepare and completion on this same looper.
        if (player == null) onPlayback?.invoke(false) else previewListener = onPlayback
    }

    private fun allowed(event: VoiceEvent?) = !closed && (event == null || !Household.adult && enabled(event))

    private fun queue(event: VoiceEvent?, clips: List<String>) {
        if (!allowed(event) || clips.isEmpty()) return
        stop()
        playNext(clips.iterator(), event)
    }

    private fun playNext(clips: Iterator<String>, event: VoiceEvent?) {
        if (!allowed(event) || !clips.hasNext()) return
        val name = "voice-d/" + clips.next() + ".m4a"
        try {
            val next = MediaPlayer()
            player = next
            nowPlaying = event
            next.setAudioAttributes(attributes)
            next.setVolume(1f, 1f)
            assets.openFd(name).use {
                next.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            next.setOnPreparedListener {
                if (player === it) {
                    if (allowed(event)) {
                        it.start()
                        previewListener?.invoke(true)
                    } else stop()
                }
            }
            next.setOnCompletionListener {
                if (player === it) {
                    stop()
                    playNext(clips, event)
                }
            }
            next.setOnErrorListener { failed, _, _ ->
                if (player === failed) {
                    stop()
                    playNext(clips, event)
                }
                true
            }
            next.prepareAsync()
        } catch (_: IOException) {
            stop()
            playNext(clips, event)
        } catch (_: RuntimeException) {
            stop()
            playNext(clips, event)
        }
    }

    fun stop() {
        val previous = player
        player = null
        nowPlaying = null
        previous?.release()
        val listener = previewListener
        previewListener = null
        listener?.invoke(false)
    }

    fun close() {
        closed = true
        stop()
    }
}
