package com.example.itrain_analyse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import org.junit.jupiter.api.Test;

class ProgrammUpdateTest {

    /** Feste Sprache: Titel und Texte sind deutsch, auch auf englischen Build-Rechnern (GitHub Actions). */
    @org.junit.jupiter.api.BeforeAll
    static void deutsch() {
        I18n.setSprache("de");
    }

    @Test
    void versionAusText() throws IOException {
        assertEquals("2.0.1", ProgrammUpdate.ausText("# iTrain-Analyse\nversion=2.0.1\n").toString());
        assertEquals("2.0.1", ProgrammUpdate.ausText("version = 2.0.1 \n").toString());
    }

    @Test
    void ohneVersion() throws IOException {
        assertNull(ProgrammUpdate.ausText("# leer\n"));
        assertNull(ProgrammUpdate.ausText("version=\n"));
        assertNull(ProgrammUpdate.ausText(null));
    }

    @Test
    void quelleAufItrainplus() {
        assertEquals("https://itrainplus.de/analyse-daten/programm.properties", ProgrammUpdate.QUELLE.toString());
    }

    @Test
    void vergleich() {
        assertTrue(Version.aus("v1.1").compareTo(Version.aus("1.0")) > 0);
        assertTrue(Version.aus("v1.10").compareTo(Version.aus("1.9")) > 0);
        assertTrue(Version.aus("2.0.1").compareTo(Version.aus("2.0")) > 0);
        assertEquals(0, Version.aus("v1.1").compareTo(Version.aus("1.1")));
    }
}
