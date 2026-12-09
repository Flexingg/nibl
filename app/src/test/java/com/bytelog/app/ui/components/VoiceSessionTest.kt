package com.bytelog.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Voice logging records until the user says it's done, never stopping on a pause. */
class VoiceSessionTest {
    private val turns = mutableListOf<VoiceSession.Turn>()
    private var stops = 0
    private var cancels = 0
    private val finished = mutableListOf<String>()
    private var shown = ""

    private val session = VoiceSession(
        startTurn = { t ->
            turns += t
            object : VoiceSession.Handle {
                override fun stop() { stops++ }
                override fun cancel() { cancels++ }
            }
        },
        onFinished = { finished += it },
        onText = { shown = it },
    )

    @Test fun aPauseDoesNotSendItKeepsListening() {
        session.start()
        turns.last().partial("two eggs")
        assertEquals("two eggs", shown)
        // The recognizer ends its turn after a silence: what it heard is kept, and it listens again
        turns.last().finished("two eggs")
        assertEquals(2, turns.size)
        assertTrue(session.recording)
        assertTrue("nothing sent on a pause", finished.isEmpty())
        // A long think: the recognizer times out with nothing new, and listens again
        turns.last().failed(fatal = false)
        assertEquals(3, turns.size)
        turns.last().partial("and toast")
        assertEquals("two eggs and toast", shown)
        assertTrue(finished.isEmpty())
    }

    @Test fun stoppingWaitsForTheLastWordsThenSendsEverything() {
        session.start()
        turns.last().finished("two eggs")
        turns.last().partial("and a coff")
        session.stop()
        assertFalse(session.recording)
        assertEquals(1, stops)
        assertTrue("waits for the turn's final words", finished.isEmpty())
        turns.last().finished("and a coffee")
        assertEquals(listOf("two eggs and a coffee"), finished)
        assertEquals("no new turn after stopping", 2, turns.size)
    }

    @Test fun aTurnThatNeverAnswersStillSendsWhatWasHeard() {
        session.start()
        turns.last().finished("a banana")
        turns.last().partial("and yog")
        session.stop()
        session.stopTimedOut()
        assertEquals(listOf("a banana and yog"), finished)
        // A late answer changes nothing
        turns.last().finished("and yogurt")
        assertEquals(1, finished.size)
    }

    @Test fun aBrokenRecognizerEndsWithWhatItHad() {
        session.start()
        turns.last().partial("oatmeal")
        turns.last().failed(fatal = true)
        assertFalse(session.recording)
        assertEquals(listOf("oatmeal"), finished)
    }

    @Test fun closingTheSheetSendsNothing() {
        session.start()
        turns.last().partial("pizza")
        session.cancel()
        assertEquals(1, cancels)
        turns.last().finished("pizza")
        assertTrue(finished.isEmpty())
    }

    @Test fun holdingLongerThanTheTapWindowSendsOnRelease() {
        assertEquals(700L, HOLD_TO_SEND_MS)
    }
}
