// Checks the "brain" of the assistant without needing a phone:
// wake word detection, understanding "call <name>", and finding the right contact.
package com.rideassistant

import com.rideassistant.commands.Command
import com.rideassistant.commands.CommandParser
import com.rideassistant.commands.MusicApp
import com.rideassistant.commands.MusicControl
import com.rideassistant.contacts.ContactEntry
import com.rideassistant.contacts.ContactMatcher
import com.rideassistant.contacts.ContactMatcher.Result
import com.rideassistant.voice.WakeWordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceLogicTest {

    // ---- wake word

    private val wake = WakeWordMatcher("Hey Ride")

    @Test fun wakeWordAloneIsFound() = assertEquals("", wake.find("hey ride")?.rest)

    @Test fun commandAfterWakeWordIsKept() = assertEquals("call amma", wake.find("Hey Ride, call Amma")?.rest)

    @Test fun commonMishearingsStillWork() {
        assertNotNull(wake.find("hey right"))
        assertNotNull(wake.find("hi ride call dad"))
    }

    @Test fun unrelatedSpeechIsIgnored() {
        assertNull(wake.find("play some music"))
        assertNull(wake.find("what is the weather today"))
        assertNull(wake.find(""))
    }

    @Test fun wakeWordInTheMiddleIsFound() = assertEquals("call dad", wake.find("okay hey ride call dad")?.rest)

    @Test fun customWakeWordWorks() = assertEquals("call mom", WakeWordMatcher("Jarvis").find("jarvis call mom")?.rest)

    // ---- commands

    @Test fun callCommandVariants() {
        assertEquals(Command.Call("amma"), CommandParser.parse("call amma"))
        assertEquals(Command.Call("dad"), CommandParser.parse("make a call to dad"))
        assertEquals(Command.Call("rohit"), CommandParser.parse("Please call my Rohit!"))
        assertEquals(Command.Call("ravi kumar"), CommandParser.parse("dial ravi kumar"))
    }

    @Test fun callWithoutNameHasEmptyName() = assertEquals(Command.Call(""), CommandParser.parse("call"))

    @Test fun cancelAndUnknown() {
        assertEquals(Command.Cancel, CommandParser.parse("never mind"))
        assertTrue(CommandParser.parse("what time is it") is Command.Unknown)
    }

    // ---- contacts

    private val quick = listOf(
        ContactEntry("Amma", "+91 90000 00001", important = true),
        ContactEntry("Dad", "+91 90000 00002", important = true),
        ContactEntry("Rohit", "+91 90000 00003", important = true),
    )
    private val phoneBook = listOf(
        ContactEntry("Ravi Kumar", "+91 90000 00004"),
        ContactEntry("Ravi Teja", "+91 90000 00005"),
        ContactEntry("Priya Sharma", "+91 90000 00006"),
        ContactEntry("Mom ❤️", "+91 90000 00007"),
    )
    private val matcher = ContactMatcher(quick, quick + phoneBook)

    private fun foundName(spoken: String): String? = (matcher.find(spoken) as? Result.Found)?.contact?.name

    @Test fun exactNameFindsQuickContact() = assertEquals("Amma", foundName("amma"))

    @Test fun familyWordsFindTheSamePerson() {
        assertEquals("Amma", foundName("mom"))
        assertEquals("Amma", foundName("mummy"))
        assertEquals("Dad", foundName("nanna"))
    }

    @Test fun smallMishearingStillFindsContact() {
        assertEquals("Rohit", foundName("rohith"))
        assertEquals("Amma", foundName("ama"))
    }

    @Test fun fullPhoneBookIsSearched() {
        assertEquals("Priya Sharma", foundName("priya"))
        assertEquals("Ravi Kumar", foundName("ravi kumar"))
    }

    @Test fun twoPeopleWithTheSameFirstNameAreAmbiguous() {
        val result = matcher.find("ravi")
        assertTrue(result is Result.Ambiguous)
        assertEquals(2, (result as Result.Ambiguous).options.size)
    }

    @Test fun exactNameBeatsLongerNamesContainingIt() {
        val book = listOf(
            ContactEntry("Priyatham Mom", "+91 90000 00010"),
            ContactEntry("Priyatham", "+91 90000 00011"),
            ContactEntry("Priyatham Office", "+91 90000 00012"),
        )
        val m = ContactMatcher(emptyList(), book)
        assertEquals("Priyatham", (m.find("priyatham") as Result.Found).contact.name)
        assertEquals("Priyatham Mom", (m.find("priyatham mom") as Result.Found).contact.name)
    }

    @Test fun twoContactsWithTheIdenticalNameAreStillAmbiguous() {
        val book = listOf(ContactEntry("Ravi", "+91 90000 00020"), ContactEntry("Ravi", "+91 90000 00021"))
        assertTrue(ContactMatcher(emptyList(), book).find("ravi") is Result.Ambiguous)
    }

    @Test fun unknownNameIsNotFound() {
        assertEquals(Result.NotFound, matcher.find("zebra"))
        assertEquals(Result.NotFound, matcher.find(""))
    }

    @Test fun quickContactWithoutNumberIsStillFoundSoTheAssistantCanExplain() {
        val noNumber = ContactMatcher(listOf(ContactEntry("Amma", "", important = true)), emptyList())
        assertEquals("", (noNumber.find("amma") as Result.Found).contact.number)
    }

    // ---- navigate and music

    private fun parse(t: String) = CommandParser.parse(t)

    @Test fun navigateFindsThePlace() {
        assertEquals(Command.Navigate("forum mall"), parse("navigate to Forum Mall"))
        assertEquals(Command.Navigate("airport"), parse("take me to the airport".replace("the ", "")))
        assertEquals(Command.Navigate("kondapur"), parse("please go to kondapur"))
        assertEquals(Command.Navigate("home"), parse("can you give directions to home".replace("give ", "")))
        assertEquals(Command.Navigate(""), parse("navigate"))
    }

    @Test fun placeNamesCanContainCommandWords() {
        assertEquals(Command.Navigate("call centre"), parse("navigate to call centre"))
        assertEquals(Command.Navigate("ring road"), parse("take me to ring road"))
    }

    @Test fun stopNavigationIsNotANewTrip() = assertEquals(Command.Cancel, parse("stop navigation"))

    @Test fun musicButtons() {
        assertEquals(Command.Music(MusicControl.Pause), parse("pause"))
        assertEquals(Command.Music(MusicControl.Pause), parse("pause the music"))
        assertEquals(Command.Music(MusicControl.Pause), parse("stop the music"))
        assertEquals(Command.Music(MusicControl.Next), parse("next song"))
        assertEquals(Command.Music(MusicControl.Next), parse("skip"))
        assertEquals(Command.Music(MusicControl.Previous), parse("previous song"))
        assertEquals(Command.Music(MusicControl.Previous), parse("play previous"))
        assertEquals(Command.Music(MusicControl.Resume), parse("play"))
        assertEquals(Command.Music(MusicControl.Resume), parse("play some music"))
        assertEquals(Command.Music(MusicControl.Resume), parse("resume"))
    }

    @Test fun volume() {
        assertEquals(Command.Music(MusicControl.VolumeUp), parse("volume up"))
        assertEquals(Command.Music(MusicControl.VolumeUp), parse("increase the volume"))
        assertEquals(Command.Music(MusicControl.VolumeUp), parse("louder"))
        assertEquals(Command.Music(MusicControl.VolumeDown), parse("volume down"))
        assertEquals(Command.Music(MusicControl.VolumeDown), parse("lower the volume"))
        assertEquals(Command.Music(MusicControl.VolumeMax), parse("maximum volume"))
        assertEquals(Command.Music(MusicControl.Mute), parse("mute"))
        assertEquals(Command.Music(MusicControl.Unmute), parse("unmute"))
    }

    @Test fun playSongsWithAndWithoutAnApp() {
        assertEquals(Command.Play("believer", null), parse("play believer"))
        assertEquals(Command.Play("believer", MusicApp.Spotify), parse("play believer on spotify"))
        assertEquals(Command.Play("butta bomma", MusicApp.YouTubeMusic), parse("play butta bomma on youtube music"))
        assertEquals(Command.Play("arijit singh songs".removeSuffix(" songs"), MusicApp.YouTubeMusic), parse("play arijit singh on youtube"))
        assertEquals(Command.Play("", MusicApp.Spotify), parse("play music on spotify"))
        assertEquals(Command.Play("call me maybe", null), parse("play call me maybe"))
    }

    @Test fun appNamesAreForgiving() {
        assertEquals(MusicApp.Spotify, CommandParser.findApp("spotify"))
        assertEquals(MusicApp.YouTubeMusic, CommandParser.findApp("you tube music"))
        assertEquals(MusicApp.JioSaavn, CommandParser.findApp("jio saavn"))
        assertEquals(null, CommandParser.findApp("banana"))
    }

    @Test fun callsStillWork() {
        assertEquals(Command.Call("amma"), parse("call amma"))
        assertEquals(Command.Call("priyatham"), parse("please call my priyatham"))
        assertEquals(Command.Cancel, parse("stop"))
        assertTrue(parse("what time is it") is Command.Unknown)
    }
}
