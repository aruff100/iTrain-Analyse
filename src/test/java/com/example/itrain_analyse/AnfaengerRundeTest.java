package com.example.itrain_analyse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Anwender 30.11.2026: Runden laufen über neue Dateinamen und Neustart hinweg weiter. */
class AnfaengerRundeTest {

    /** Feste Sprache: Titel und Texte sind deutsch, auch auf englischen Build-Rechnern (GitHub Actions). */
    @org.junit.jupiter.api.BeforeAll
    static void deutsch() {
        I18n.setSprache("de");
    }

    private static Path datei(int n) {
        return Path.of("src/test/resources/testkreis/Testkreis_Analyse_" + n + ".tcdz");
    }

    @Test
    void rundenUeberDateiUndNeustartFortfuehren(@TempDir Path dir) throws IOException {
        AnfaengerRunde r = new AnfaengerRunde();
        AnfaengerRunde.Ergebnis e1 = r.naechste(datei(8), "", dir);
        assertEquals(1, e1.runde());
        assertTrue(e1.punkte().stream().anyMatch(p -> p.titel().equals("Stopp-Position fehlt")));
        Path stand = dir.resolve("runden.properties");
        r.speichern(stand);

        // "Neustart" und neue Datei: Runde 2 mit Kontrolle der Runde 1
        AnfaengerRunde neu = new AnfaengerRunde();
        neu.laden(stand);
        assertEquals(1, neu.runde());
        AnfaengerRunde.Ergebnis e2 = neu.naechste(datei(9), "", dir);
        assertEquals(2, e2.runde());
        assertTrue(e2.kontrolle().stream().anyMatch(k -> k.titel().equals("Stopp-Position fehlt") && k.erledigt()));
        assertEquals(2, neu.verlauf().size());

        neu.zuruecksetzen();
        assertEquals(0, neu.runde());
    }

    @Test
    void soAendernSieEsAbgesetzt() {
        assertEquals("Text.\n\nSo ändern Sie es:\nBlock öffnen.",
                Vorpruefung.aenderungAbsetzen("Text. Handlung: Block öffnen.", true));
        assertEquals("Text.\n\nHow to change it:\nOpen block.",
                Vorpruefung.aenderungAbsetzen("Text. Action: Open block.", false));
    }

    @Test
    void rundeWaehlen(@TempDir Path dir) throws IOException {
        // Datei umbenannt, Runde 2 versehentlich mit derselben Datei geprüft: Runde 2 neu mit Datei 9
        AnfaengerRunde r = new AnfaengerRunde();
        r.naechste(datei(8), "", dir);
        r.naechste(datei(8), "", dir);
        assertEquals(2, r.runde());
        Path stand = dir.resolve("runden.properties");
        r.speichern(stand);
        AnfaengerRunde neu = new AnfaengerRunde();
        neu.laden(stand);
        neu.zurueckAuf(2);
        assertEquals(1, neu.runde());
        AnfaengerRunde.Ergebnis e = neu.naechste(datei(9), "", dir);
        assertEquals(2, e.runde());
        assertTrue(e.kontrolle().stream().anyMatch(k -> k.titel().equals("Stopp-Position fehlt") && k.erledigt()));
        assertEquals(2, neu.verlauf().size());
    }

    @Test
    void archivSpeichertVollstaendigenInhalt(@TempDir Path dir) throws IOException {
        AnfaengerArchiv archiv = new AnfaengerArchiv(dir.resolve("archiv"));
        AnfaengerRunde r = new AnfaengerRunde();
        AnfaengerRunde.Ergebnis e1 = r.naechste(datei(8), "", dir);
        archiv.speichern(e1);
        r.zuruecksetzen();
        archiv.speichern(r.naechste(datei(9), "", dir));
        assertEquals(2, archiv.liste().size());
        AnfaengerRunde.Ergebnis gelesen = archiv.laden(archiv.liste().get(0));
        assertEquals(e1.punkte(), gelesen.punkte());
        assertEquals(e1.datei(), gelesen.datei());
        assertEquals(2, archiv.loeschen());
        assertEquals(0, archiv.liste().size());
    }
}
