package com.example.itrain_analyse;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Vorschlag Reaktionsverzögerung aus der nachgemessenen Abweichung (Anwender 19.12.2026). */
class BremsmessungReaktionTest {

    @Test
    void zuWeitErhoehtReaktion() {
        Bremsmessung b = new Bremsmessung("Z", "B", true, 60.0, 54.0);
        b.halt = 54.0;               // iTrain: 6 cm vor dem Ende
        b.gemessenVorEnde = 1.0;     // gemessen: 1 cm vor dem Ende, also 5 cm zu weit
        b.einfahrt = 30;             // km/h
        b.lokReaktionMs = 1000.0;
        b.massstab = 160.0;
        // 30 km/h in 1:160 = 5,208 cm/s; 5 cm = 0,96 s -> 1000 + 960 = 1960 ms
        assertEquals(1960.0, b.neueReaktionMs());
        b.gemessenVorEnde = 5.5;     // nur 0,5 cm Abweichung: kein Vorschlag
        assertNull(b.neueReaktionMs());
    }
}
