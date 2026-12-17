package com.example.itrain_analyse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * Mitschnitte von XML TrainControl an Andres Anlage (iTrain 6.0.5, 17.12.2026): je Zeile Sekunden seit Beginn und die
 * Meldung von iTrain.
 */
class XtcMessungTest {

    private static XtcMessung abspielen(String datei, XtcMessung m) throws Exception {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                XtcMessungTest.class.getResourceAsStream("/xtc/" + datei), StandardCharsets.UTF_8))) {
            String z;
            while ((z = r.readLine()) != null && m.stand() != XtcMessung.Stand.FERTIG) {
                int k = z.indexOf(' ');
                m.verarbeite(z.substring(k + 1), Math.round(Double.parseDouble(z.substring(0, k)) * 1000));
            }
        }
        return m;
    }

    @Test
    void br221HaltInGleis3() throws Exception {
        XtcMessung x = abspielen("br221.log", new XtcMessung("BR 221_N", "Gleis 3", true, 61, null));
        Bremsmessung m = x.messung();
        assertNotNull(m);
        assertNull(m.abbruch);
        // Erster Halt im Zustand am Anfang zählt nicht; die zweite Einfahrt hält bei 35,8 cm (am Bahnsteig)
        assertEquals(35.8, m.halt, 0.01);
        assertEquals(19.5, m.einfahrt, 0.01);
        assertEquals(2.2, m.groessterSprung(), 0.05);
        assertTrue(m.takt() > 140 && m.takt() < 170, "Takt " + m.takt());
    }

    @Test
    void br221KorrekturAmMelder() throws Exception {
        // „Streck o außen links“ in Richtung „Vorherige“ verlässt der Zug ohne Halt: Abbruch, aber die Korrektur
        // 49,6 → 67,0 cm ist vorher aufgezeichnet
        XtcMessung x = abspielen("br221.log", new XtcMessung("BR 221_N", "Streck o außen links", false, 66, null));
        Bremsmessung m = x.messung();
        assertNotNull(m.abbruch);
        assertEquals(17.4, m.groessteKorrektur(), 0.05);
    }

    @Test
    void svt137KurzerBlockGrosseSpruenge() throws Exception {
        XtcMessung x = abspielen("svt137c.log", new XtcMessung("SVT137", "Gleis 3", true, 61, null));
        Bremsmessung m = x.messung();
        assertNull(m.abbruch);
        assertEquals(44.6, m.halt, 0.01);
        assertEquals(55.0, m.stoppAbEinfahrt, 0.01);
        assertTrue(m.bremsStufen().size() > 30);
    }
}
