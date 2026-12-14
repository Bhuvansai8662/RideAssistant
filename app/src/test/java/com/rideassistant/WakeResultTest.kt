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
    fun grammarContainsOnlyThePhraseAndUnknown() {
        assertEquals("""["hey ride", "[unk]"]""", WakeResult.grammarFor("  Hey, Ride! "))
    }
}
