package com.vigneshls.mitvremote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextInputTest {
    @Test fun lettersDigitsAndSpaceMapToAndroidKeyCodes() {
        // KEYCODE_A=29, KEYCODE_Z=54, KEYCODE_0=7, KEYCODE_9=16, KEYCODE_SPACE=62
        assertEquals(listOf(29, 54, 62, 7, 16), TextInput.keyCodes("Az 09"))
        assertTrue(TextInput.fullyTypeable("Vijay songs 2024"))
    }

    @Test fun charactersWithoutKeysAreDropped() {
        assertEquals(listOf(29), TextInput.keyCodes("aதமிழ்"))
        assertFalse(TextInput.fullyTypeable("aதமிழ்"))
    }

    @Test fun adbCommandEscapesSpacesAndQuotes() {
        assertEquals("input text 'tamil%ssongs'", TextInput.adbInputTextCommand("tamil songs"))
        assertEquals("input text 'it'\\''s'", TextInput.adbInputTextCommand("it's"))
        assertEquals("input text 'a;%srm%s-rf'", TextInput.adbInputTextCommand("a; rm -rf")) // stays inside quotes
    }

    @Test fun adbCommandRefusesNonAscii() {
        assertNull(TextInput.adbInputTextCommand("தமிழ்"))
        assertNull(TextInput.adbInputTextCommand(""))
    }
}
