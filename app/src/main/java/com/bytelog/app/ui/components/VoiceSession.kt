package com.bytelog.app.ui.components

/**
 * One voice recording the user controls, not the recognizer: it keeps listening through pauses until [stop] (finger
 * lifted off the + button, or the stop button tapped), then hands over everything said.
 *
 * Android's recognizer ends a turn on its own after a short silence; when that happens while still recording, what it
 * heard is kept and it starts listening again, so a pause to think never sends half a sentence.
 */
class VoiceSession(
    /** Starts one recognizer turn reporting to [Turn]; returns a way to stop or drop it. */
    private val startTurn: (Turn) -> Handle,
    /** Called once, after [stop], with everything heard ("" when nothing was). */
    private val onFinished: (String) -> Unit,
    /** Shows the words so far while recording. */
    private val onText: (String) -> Unit = {},
) {
    interface Handle { fun stop(); fun cancel() }

    /** What a recognizer turn reports. */
    interface Turn {
        fun partial(text: String)
        /** The turn ended with [text] (maybe blank): on its own after silence, or because it was asked to stop. */
        fun finished(text: String)
        /** The turn ended without words (no match, speech timeout, busy). [fatal]: no point starting another. */
        fun failed(fatal: Boolean)
    }

    private val heard = mutableListOf<String>()
    private var partial = ""
    private var turn: Handle? = null
    private var turnId = 0

    var recording = false
        private set
    private var done = false

    val text: String get() = (heard + partial).filter { it.isNotBlank() }.joinToString(" ").trim()

    fun start() {
        if (recording || done) return
        recording = true
        next()
    }

    /** Stops recording and, once the last words are in, finishes. */
    fun stop() {
        if (!recording) return
        recording = false
        val t = turn
        if (t == null) finish() else t.stop()
    }

    /** Drops the recording without finishing (sheet closed). */
    fun cancel() {
        recording = false
        done = true
        turn?.cancel()
        turn = null
    }

    /** Call when [stop]'s last turn doesn't answer in time: finishes with what's already heard. */
    fun stopTimedOut() { if (!recording && !done) { turn?.cancel(); turn = null; finish() } }

    private fun next() {
        val id = ++turnId
        partial = ""
        turn = startTurn(object : Turn {
            override fun partial(text: String) {
                if (id != turnId || done) return
                partial = text
                onText(this@VoiceSession.text)
            }
            override fun finished(text: String) {
                if (id != turnId || done) return
                partial = ""
                if (text.isNotBlank()) heard += text.trim()
                onText(this@VoiceSession.text)
                turnEnded(fatal = false)
            }
            override fun failed(fatal: Boolean) {
                if (id != turnId || done) return
                // A turn that ends without a final result keeps what it showed
                if (partial.isNotBlank()) heard += partial.trim()
                partial = ""
                turnEnded(fatal)
            }
        })
    }

    private fun turnEnded(fatal: Boolean) {
        turn = null
        if (recording && !fatal) next()
        else { recording = false; finish() }
    }

    private fun finish() {
        if (done) return
        done = true
        onFinished(text)
    }
}
