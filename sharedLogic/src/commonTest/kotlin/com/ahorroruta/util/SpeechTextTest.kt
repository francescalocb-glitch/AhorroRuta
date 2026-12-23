package com.ahorroruta.util

import kotlin.test.Test
import kotlin.test.assertEquals

class SpeechTextTest {
    @Test fun carreteraConPuntoKilometrico() {
        assertEquals("A-1, kilómetro 187", SpeechText.forSpeech("A-1 km. 187"))
        assertEquals("A-1, kilómetro 187, Burgos", SpeechText.forSpeech("A-1 km. 187, Burgos"))
        assertEquals("AP-7, kilómetro 12", SpeechText.forSpeech("AP-7, km 12"))
        assertEquals("N-II, kilómetro 30", SpeechText.forSpeech("N-II Km. 30"))
    }

    @Test fun puntoKilometricoSinCarretera() {
        assertEquals("Ctra. de Burgos, kilómetro 5", SpeechText.forSpeech("Ctra. de Burgos, km. 5"))
    }

    @Test fun distancias() {
        assertEquals("a 5 kilómetros", SpeechText.forSpeech("a 5 km"))
        assertEquals("a 1 kilómetro", SpeechText.forSpeech("a 1 km"))
        assertEquals("a 1,5 kilómetros", SpeechText.forSpeech("a 1,5 km"))
    }

    @Test fun textoSinKilometrosNoCambia() {
        assertEquals("Repsol Alcalá de Henares", SpeechText.forSpeech("Repsol Alcalá de Henares"))
        assertEquals("kilómetros de autonomía", SpeechText.forSpeech("kilómetros de autonomía"))
    }
}
