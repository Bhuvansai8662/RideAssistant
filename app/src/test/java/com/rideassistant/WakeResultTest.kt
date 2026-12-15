// Tests for the wake word decision. The sample answers below were produced by the real
// Vosk engine and voice model on recordings of "hey ride" and "what is the weather today".
package com.rideassistant

import com.rideassistant.voice.WakeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeResultTest {

    private fun answer(vararg words: Pair<String, Double>): String {
        val entries = words.mapIndexed { i, (word, conf) ->
            """{"conf" : $conf, "end" : ${i + 1}.0, "start" : $i.0, "word" : "$word"}"""
        }
        return """{"result" : [${entries.joinToString(", ")}], "text" : "${words.joinToString(" ") { it.first }}"}"""
    }

    private val realHeyRide = """
        {
          "result" : [{
              "conf" : 1.000000,
              "end" : 0.090000,
              "start" : 0.000000,
              "word" : "[unk]"
            }, {
              "conf" : 1.000000,
              "end" : 0.270000,
              "start" : 0.090000,
              "word" : "hey"
            }, {
              "conf" : 1.000000,
              "end" : 0.690000,
              "start" : 0.270000,
              "word" : "ride"
            }],
          "text" : "[unk] hey ride"
        }
    """.trimIndent()

    private val realWeather = """
        {
          "result" : [{
              "conf" : 1.000000,
              "end" : 0.090000,
              "start" : 0.000000,
              "word" : "[unk]"
            }, {
              "conf" : 0.784211,
              "end" : 1.260000,
              "start" : 1.050000,
              "word" : "hey"
            }],
          "text" : "[unk] hey"
        }
    """.trimIndent()

    @Test
    fun realHeyRideRecordingWakesTheAssistant() {
        assertTrue(WakeResult.heardWake(realHeyRide, "Hey Ride"))
    }

    @Test
    fun realWeatherRecordingDoesNot() {
        assertFalse(WakeResult.heardWake(realWeather, "Hey Ride"))
    }

    @Test
    fun wakeWordFollowedByACommandStillWakes() {
        val json = answer("hey" to 1.0, "ride" to 1.0, "[unk]" to 1.0, "[unk]" to 1.0)
        assertTrue(WakeResult.heardWake(json, "hey ride"))
    }

    @Test
    fun lowConfidenceDoesNotWake() {
        val json = answer("hey" to 0.9, "ride" to 0.4)
        assertFalse(WakeResult.heardWake(json, "Hey Ride"))
    }

    @Test
    fun wordsMustBeNextToEachOther() {
        val json = answer("hey" to 1.0, "[unk]" to 1.0, "ride" to 1.0)
        assertFalse(WakeResult.heardWake(json, "Hey Ride"))
    }

    @Test
    fun otherWakeWordsWork() {
        val json = answer("[unk]" to 1.0, "jarvis" to 0.95)
        assertTrue(WakeResult.heardWake(json, "Jarvis!"))
        assertFalse(WakeResult.heardWake(json, "Hey Ride"))
    }

    @Test
    fun emptyAnswerNeverWakes() {
        assertFalse(WakeResult.heardWake("""{ "text" : "" }""", "Hey Ride"))
        assertFalse(WakeResult.heardWake("", "Hey Ride"))
        assertFalse(WakeResult.heardWake(realHeyRide, ""))
    }

    @Test
    fun callWordsAreRecognisedAndReported() {
        val calls = listOf("answer", "accept", "reject", "decline")
        assertEquals("answer", WakeResult.heardPhrase(answer("answer" to 1.0), calls))
        assertEquals("reject", WakeResult.heardPhrase(answer("[unk]" to 1.0, "reject" to 0.9, "call" to 1.0), calls))
        assertEquals("decline", WakeResult.heardPhrase(answer("decline" to 0.7), calls))
    }

    @Test
    fun decoyWordsNeverTriggerACallAction() {
        // "I like to ride my bike" with decoys in the grammar: engine heard only decoys
        val json = answer("like" to 1.0, "to" to 1.0, "ride" to 1.0, "my" to 1.0, "bike" to 1.0)
        assertEquals(null, WakeResult.heardPhrase(json, listOf("answer", "accept", "reject", "decline")))
    }

    @Test
    fun uncertainCallWordIsIgnored() {
        assertEquals(null, WakeResult.heardPhrase(answer("reject" to 0.4), listOf("reject")))
    }

    @Test
    fun grammarCanIncludeDecoys() {
        assertEquals(
            """["answer", "reject", "ride", "[unk]"]""",
            WakeResult.grammarFor(listOf("answer", "reject"), decoys = listOf("ride")),
        )
    }

    @Test
    fun partialTextWithThePhraseIsNoticed() {
        assertTrue(WakeResult.partialHas("""{"partial":"hey ride"}""", listOf("hey ride")))
        assertTrue(WakeResult.partialHas("""{"partial":"unk hey ride"}""", listOf("Hey Ride")))
        assertFalse(WakeResult.partialHas("""{"partial":"hey"}""", listOf("hey ride")))
        assertFalse(WakeResult.partialHas("""{"partial":""}""", listOf("hey ride")))
    }

    @Test
    fun endCallNeedsTheWholePhrase() {
        val phrases = listOf("hey ride end call", "hey ride hang up")
        val full = """{"result":[{"conf":0.9,"end":1.0,"start":0.5,"word":"hey"},{"conf":0.9,"end":1.3,"start":1.0,"word":"ride"},{"conf":0.9,"end":1.6,"start":1.3,"word":"end"},{"conf":0.9,"end":2.0,"start":1.6,"word":"call"}]}"""
        val onlyEnd = """{"result":[{"conf":0.9,"end":1.6,"start":1.3,"word":"end"},{"conf":0.9,"end":2.0,"start":1.6,"word":"call"}]}"""
        assertEquals("hey ride end call", WakeResult.heardPhrase(full, phrases))
        assertEquals(null, WakeResult.heardPhrase(onlyEnd, phrases))
    }

    @Test
    fun grammarContainsOnlyThePhraseAndUnknown() {
        assertEquals("""["hey ride", "[unk]"]""", WakeResult.grammarFor("  Hey, Ride! "))
    }
}
