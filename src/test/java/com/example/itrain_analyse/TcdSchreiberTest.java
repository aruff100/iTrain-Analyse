package com.example.itrain_analyse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** „Parameter in die iTrain-Datei schreiben“ (Anwender 15.12.2026): nur die betroffenen Attribute ändern. */
class TcdSchreiberTest {

    private static String datei() throws IOException {
        try (var in = TcdSchreiberTest.class.getResourceAsStream("/gleisbild/gruppierung_falsch.tcd")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void blockWeicheUndLokWerdenGeaendert() throws IOException {
        String alt = datei();
        List<String> prot = new ArrayList<>();
        String neu = TcdSchreiber.anwenden(alt, List.of(
                new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_POSITION, "H", "prev", "stop", -12.0, "a"),
                new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_POSITION, "H", "prev", "brake", null, "b"),
                new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_POSITION, "H", "next", "clearance", 2.5, "c"),
                new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_TEMPO, "H", "next", "brake", 10.0, "d"),
                new TcdSchreiber.Aenderung(TcdSchreiber.Art.WEICHE_TEMPO, "A1", "straight", null, 4.0, "e"),
                new TcdSchreiber.Aenderung(TcdSchreiber.Art.WEICHE_TEMPO, "A1", "branch", null, null, "f")), prot);
        assertTrue(neu.contains("<positions unit=\"cm\" clearance=\"10.0\" stop=\"-12.0\"/>"), neu);
        assertTrue(neu.contains("<positions unit=\"cm\" clearance=\"2.5\" brake=\"0.0\" stop=\"-10.0\"/>"));
        assertTrue(neu.contains("<speeds expected-stop=\"50.0\" restricted=\"40.0\" brake=\"10.0\" unit=\"km_h\"/>"));
        int a1 = neu.indexOf("<turnout name=\"A1\"");
        String w = neu.substring(a1, neu.indexOf("</turnout>", a1));
        assertTrue(w.contains("<speeds count=\"1\">") && w.contains("<speed state=\"straight\" value=\"4\"/>"), w);
        assertEquals(6, prot.size());
        // Rest der Datei unverändert: nur wenige Zeilen sind neu
        java.util.Map<String, Integer> zaehl = new java.util.HashMap<>();
        for (String z : alt.split("\n")) {
            zaehl.merge(z, 1, Integer::sum);
        }
        int anders = 0;
        for (String z : neu.split("\n")) {
            Integer c = zaehl.get(z);
            if (c == null || c == 0) {
                anders++;
            } else {
                zaehl.put(z, c - 1);
            }
        }
        assertTrue(anders <= 7, "geänderte Zeilen: " + anders);
    }

    @Test
    void unbekanntesObjektSchreibtNichts() {
        assertThrows(IOException.class, () -> TcdSchreiber.anwenden(datei(), List.of(new TcdSchreiber.Aenderung(
                TcdSchreiber.Art.BLOCK_POSITION, "GibtEsNicht", "prev", "stop", -1.0, "x")), new ArrayList<>()));
    }

    @Test
    void sicherungTraegtInhaltImNamenUndWirdGezaehlt(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp)
            throws IOException {
        java.nio.file.Path d = tmp.resolve("Anlage.tcd");
        java.nio.file.Files.writeString(d, datei());
        java.nio.file.Path ordner = tmp.resolve("Sicherungen");
        List<TcdSchreiber.Aenderung> l = List.of(
                new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_POSITION, "H", "prev", "stop", -12.0, "a"),
                new TcdSchreiber.Aenderung(TcdSchreiber.Art.WEICHE_TEMPO, "A1", "straight", null, 4.0, "e"));
        java.nio.file.Path s1 = TcdSchreiber.sicherungsName(d, ordner, l);
        assertTrue(s1.getFileName().toString().matches("Anlage_Sicherung_\\d{8}_\\d{6}_Block-H_Weiche-A1\\.tcd"),
                s1.toString());
        TcdSchreiber.schreiben(d, l, s1);
        assertEquals(1, TcdSchreiber.sicherungen(d, ordner).size());
        assertTrue(java.nio.file.Files.readString(d).contains("stop=\"-12.0\""));
        assertEquals(datei(), java.nio.file.Files.readString(s1));
    }

    /** Reaktionsverzögerung je Fahrtrichtung (Anwender 19.12.2026); value wird in forward/backward aufgeteilt. */
    @Test
    void reaktionNurEineRichtung() throws IOException {
        String d = "<train-control><control-items><locomotives>\n<locomotive name=\"L\">\n"
                + "  <delay value=\"1000\" unit=\"ms\"/>\n</locomotive>\n</locomotives></control-items></train-control>";
        String neu = TcdSchreiber.anwenden(d, List.of(new TcdSchreiber.Aenderung(TcdSchreiber.Art.LOK_REAKTION, "L",
                null, "backward", 400.0, "r")), new ArrayList<>());
        assertTrue(neu.contains("<delay unit=\"ms\" forward=\"1000\" backward=\"400\"/>"), neu);
        String zwei = TcdSchreiber.anwenden(neu, List.of(new TcdSchreiber.Aenderung(TcdSchreiber.Art.LOK_REAKTION, "L",
                null, "forward", 800.0, "r")), new ArrayList<>());
        assertTrue(zwei.contains("forward=\"800\" backward=\"400\""), zwei);
    }

    /** Stufenschrittweite der Trägheitssimulation (Anwender 19.12.2026). */
    @Test
    void stufenschrittweite() throws IOException {
        String d = "<train-control><control-items><locomotives>\n<locomotive name=\"L\">\n"
                + "  <deceleration delay=\"100\" step=\"1\" unit=\"ms\"/>\n</locomotive>\n</locomotives></control-items></train-control>";
        String neu = TcdSchreiber.anwenden(d, List.of(new TcdSchreiber.Aenderung(TcdSchreiber.Art.LOK_VERZOEGERUNG, "L",
                null, "step", 3.0, "s"), new TcdSchreiber.Aenderung(TcdSchreiber.Art.LOK_VERZOEGERUNG, "L", null, null,
                250.0, "v")), new ArrayList<>());
        assertTrue(neu.contains("<deceleration delay=\"250\" step=\"3\" unit=\"ms\"/>"), neu);
    }

    /** Globale Geschwindigkeiten in den Einstellungen (Anwender 19.12.2026). */
    @Test
    void globaleGeschwindigkeit() throws IOException {
        String d = "<train-control><settings><scale>87.0</scale><train gauge=\"n\"><speeds max=\"100.0\" "
                + "expected-stop=\"60.0\" unit=\"km_h\"/></train></settings><control-items/></train-control>";
        String neu = TcdSchreiber.anwenden(d, List.of(
                new TcdSchreiber.Aenderung(TcdSchreiber.Art.GLOBAL_TEMPO, "x", null, "expected-stop", 40.0, "a"),
                new TcdSchreiber.Aenderung(TcdSchreiber.Art.GLOBAL_TEMPO, "x", null, "brake", 10.0, "b")),
                new ArrayList<>());
        assertTrue(neu.contains("<speeds max=\"100.0\" expected-stop=\"40.0\" unit=\"km_h\" brake=\"10.0\"/>"), neu);
        String ohne = TcdSchreiber.anwenden("<train-control><settings><train gauge=\"n\"/></settings></train-control>",
                List.of(new TcdSchreiber.Aenderung(TcdSchreiber.Art.GLOBAL_TEMPO, "x", null, "brake", 10.0, "b")),
                new ArrayList<>());
        assertTrue(ohne.contains("<train gauge=\"n\"><speeds brake=\"10.0\" unit=\"km_h\"/></train>"), ohne);
    }
}
