package com.example.itrain_analyse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Diagnosetexte derselben Anlagen in vier Sprachen müssen dasselbe Ergebnis liefern (Anwender 28.11.2026). */
class DiagnoseTextTest {

    /** Feste Sprache: Titel und Texte sind deutsch, auch auf englischen Build-Rechnern (GitHub Actions). */
    @org.junit.jupiter.api.BeforeAll
    static void deutsch() {
        I18n.setSprache("de");
    }

    private static String lade(String name) throws IOException {
        try (InputStream in = DiagnoseTextTest.class.getResourceAsStream("/diagnose/" + name + ".txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Art + Stufe + Objekt je Zeile, sortiert: sprachunabhängiger Fingerabdruck. */
    private static Map<String, Integer> abdruck(List<DiagnoseText.Meldung> l) {
        Map<String, Integer> m = new TreeMap<>();
        for (DiagnoseText.Meldung x : l) {
            m.merge(x.art() + "|" + x.stufe() + "|" + x.objekt() + "|" + x.objekte(), 1, Integer::sum);
        }
        return m;
    }

    @Test
    void vierSprachenGleich() throws IOException {
        Map<String, Integer> de = abdruck(DiagnoseText.lies(lade("kurz_de")));
        for (String s : List.of("kurz_en", "kurz_nl", "kurz_fr")) {
            assertEquals(de, abdruck(DiagnoseText.lies(lade(s))), s);
        }
        assertEquals(18, DiagnoseText.lies(lade("kurz_de")).size());
    }

    @Test
    void keineUnbekanntenArten() throws IOException {
        for (String s : List.of("kurz_de", "kurz_en", "kurz_nl", "kurz_fr", "lang_de", "lang_fr")) {
            for (DiagnoseText.Meldung m : DiagnoseText.lies(lade(s))) {
                assertFalse(m.art() == DiagnoseText.Art.SONSTIGE, s + ": " + m.text());
                assertTrue(m.objekt() != null && !m.objekt().isBlank(), s + ": " + m.text());
            }
        }
    }

    @Test
    void langDeutschUndFranzoesischGleich() throws IOException {
        List<DiagnoseText.Meldung> de = DiagnoseText.lies(lade("lang_de"));
        List<DiagnoseText.Meldung> fr = DiagnoseText.lies(lade("lang_fr"));
        assertEquals(153, de.size());
        assertEquals(abdruck(de), abdruck(fr));
        assertEquals(41, DiagnoseText.anzahl(de, DiagnoseText.Stufe.FEHLER));
        assertEquals(101, DiagnoseText.anzahl(fr, DiagnoseText.Stufe.WARNUNG));
    }

    @Test
    void apostropheUndAdressen() {
        DiagnoseText.Meldung a = DiagnoseText.zeile("A:Accessoire\tL'adresse '17' est affectée à plusieurs accessoires.\t'w!17_Art._>17<', 'w-17'");
        assertEquals("17", a.objekt());
        assertEquals(List.of("w!17_Art._>17<", "w-17"), a.objekte());
        assertEquals(DiagnoseText.Art.ZUBEHOER_ADRESSE_DOPPELT, a.art());
        DiagnoseText.Meldung d = DiagnoseText.zeile("W:Zubehör\tZubehör-Adresse 17 mehrfach verwendet.\t'w!17_Art._>17<', 'w-17'");
        assertEquals("17", d.objekt());
        DiagnoseText.Meldung q = DiagnoseText.zeile("A:Canton: Positions\tLe quai n'est pas défini dans le canton 'Gleis 1'.");
        assertEquals("Gleis 1", q.objekt());
        assertEquals("Canton: Positions", q.kategorie());
        assertEquals(DiagnoseText.Art.BAHNSTEIGSEITE_FEHLT, q.art());
    }

    @Test
    void gruppenZaehlenDoppelteEinmal() throws IOException {
        List<DiagnoseText.Gruppe> g = DiagnoseText.gruppiere(DiagnoseText.lies(lade("lang_de")));
        DiagnoseText.Gruppe stopp = g.stream().filter(x -> x.art() == DiagnoseText.Art.STOPP_FEHLT).findFirst()
                .orElseThrow();
        assertEquals(30, stopp.meldungen().size());
        assertEquals(25, stopp.objekte().size());
        assertEquals(DiagnoseText.Stufe.FEHLER, g.get(0).stufe());
    }

    @Test
    void testkreisMeldungen() throws IOException {
        // Durchlauf Testkreis 1–11 (Anwender 30.11.2026)
        List<DiagnoseText.Meldung> m = DiagnoseText.lies(lade("testkreis_de"));
        assertEquals(DiagnoseText.Art.SCHNITTSTELLE_FEHLT, m.get(0).art());
        assertEquals(DiagnoseText.Art.BLOCK_OHNE_LAENGE, m.get(1).art());
        assertEquals(DiagnoseText.Art.STOPP_HINTER_GRENZZEICHEN, m.get(2).art());
        assertEquals(DiagnoseText.Art.STOPP_FEHLT, m.get(3).art());
        assertEquals(DiagnoseText.Art.MELDER_OHNE_LAENGE, m.get(4).art());
        assertEquals("Gleis2", m.get(2).objekt());
    }

    /** Loks öffnet man im Lokeditor, nicht im Gleisbild-Editor (22.12.2026). */
    @Test
    void schnittstelleFehltNenntDenRichtigenEditor() {
        I18n.setSprache("de");
        java.util.Set<String> loks = java.util.Set.of("BR80");
        String lok = AnfaengerRunde.schnittstelleFehlt(List.of("BR80"), loks);
        assertTrue(lok.contains("Lokeditor") && !lok.contains("Gleisbild-Editor"), lok);
        String weiche = AnfaengerRunde.schnittstelleFehlt(List.of("W1"), loks);
        assertTrue(!weiche.contains("Lokeditor") && weiche.contains("Gleisbild-Editor"), weiche);
        String beide = AnfaengerRunde.schnittstelleFehlt(List.of("BR80", "W1"), loks);
        assertTrue(beide.contains("Loks (BR80)") && beide.contains("Gleisbild-Editor"), beide);
    }
}
