package com.example.itrain_analyse;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Auswertung echter XTC-Mitschnitte vom 15.12.2026 (Buero_N_Anlage). */
class XtcMessungTest {

    private static List<XtcMessung.Halt> auswerten(String ressource, String zug) throws Exception {
        XtcMessung.Auswerter a = new XtcMessung.Auswerter(zug);
        List<XtcMessung.Halt> h = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                XtcMessungTest.class.getResourceAsStream(ressource), StandardCharsets.UTF_8))) {
            String z;
            while ((z = r.readLine()) != null) {
                if (z.startsWith("#")) {
                    continue;
                }
                int t = z.indexOf('\t');
                XtcMessung.Halt x = a.zeile(Long.parseLong(z.substring(0, t)), z.substring(t + 1));
                if (x != null) {
                    h.add(x);
                }
            }
        }
        return h;
    }

    @Test
    void gueter1() throws Exception {
        List<XtcMessung.Halt> h = auswerten("/xtc/gueter1.log", "Güter1");
        assertEquals(3, h.size());
        XtcMessung.Halt g1 = h.get(0);
        assertEquals("Gleis 1", g1.block());
        assertEquals(0.0, g1.bremse(), 1e-9);
        assertEquals(34.7, g1.posStand(), 1e-9);
        assertEquals(31.7, g1.posHaltBeginn(), 1e-9);
        assertEquals(3.7, g1.posBremsbeginn(), 1e-9);
        for (XtcMessung.Halt x : h) {
            assertEquals(9.9, x.verzoegerung(), 0.4, x.block());
        }
    }

    @Test
    void gueter1Dynamisch() throws Exception {
        List<XtcMessung.Halt> h = auswerten("/xtc/gueter1_1436.log", "Güter1");
        XtcMessung.Halt g2 = h.get(0);
        assertEquals("Gleis 2", g2.block());
        assertNull(g2.bremse());
        assertEquals(46.0, g2.stopp(), 1e-9);
        assertEquals(44.2, g2.posStand(), 1e-9);
        assertEquals(41.7, g2.posHaltBeginn(), 1e-9);
        assertEquals(36.2, g2.posBremsbeginn(), 1e-9);
        // Schritte hier alle 170 ms statt 205 ms (Rechnerlast): 11,7 statt 9,9 km/h je s
        assertEquals(11.7, g2.verzoegerung(), 0.3);
    }

    @Test
    void svt137OhneHandfahrt() throws Exception {
        List<XtcMessung.Halt> h = auswerten("/xtc/svt137.log", "SVT137");
        assertFalse(h.isEmpty());
        for (XtcMessung.Halt x : h) {
            assertTrue(x.posStand() <= x.laenge() + 1);
            assertEquals(3.9, x.verzoegerung(), 0.3, x.block());
        }
    }

    @Test
    void speichernLadenUndHaltweg() throws Exception {
        Path d = Files.createTempDirectory("xtc").resolve("Bremsmessungen").resolve("a.properties");
        XtcMessung.speichern(d, Map.of("BR 221_N", List.of(11.0, 11.2, 11.4)));
        XtcMessung.speichern(d, Map.of("SVT137", List.of(4.4)));
        Map<String, Double> m = XtcMessung.laden(d);
        assertEquals(11.2, m.get("BR 221_N"), 1e-9);
        assertEquals(4.4, m.get("SVT137"), 1e-9);
        XtcMessung.entfernen(d, List.of("SVT137"));
        assertFalse(XtcMessung.laden(d).containsKey("SVT137"));
        // 20 km/h mit 11,2 km/h je s im Maßstab 1:160: 400 / (7,2 · 11,2) m = 4,96 m → 3,1 cm
        Bremsweg.Lok l = new Bremsweg.Lok("x", new java.util.TreeMap<>(), 100.0, 1, 0, 0, 0, false, null, null, 1,
                11.2);
        assertEquals(3.1, l.haltweg(20, 160), 0.05);
        assertEquals("G&#252;ter1", XtcMessung.maskiere("Güter1"));
        assertEquals("Güter1", XtcMessung.entities("G&#252;ter1"));
    }
}
