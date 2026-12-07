package com.example.itrain_analyse;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Testdateien von Andre (07.12.2026): Weiche einzeln, mit Gleis gruppiert, Gruppierung aufgehoben, Zweig. */
class GleisbildTest {

    private static Anlage lies(String n) throws IOException {
        return Anlage.lies(Path.of("src/test/resources/gleisbild/" + n + ".tcd"));
    }

    private static boolean hat(Vorpruefung.Ergebnis e, String titel) {
        return e.befunde().stream().anyMatch(b -> b.titel().equals(titel));
    }

    @Test
    void einzelneWeicheOhneBefund() throws IOException {
        Anlage a = lies("weiche_einzeln");
        assertTrue(a.gleisbildVorhanden);
        assertTrue(a.weichenGruppeOhneGleis.isEmpty());
        assertTrue(a.gleiseOhneGruppe.isEmpty());
    }

    @Test
    void gruppierteWeicheMitGleisOhneBefund() throws IOException {
        Anlage a = lies("weiche_gruppiert");
        assertTrue(a.weichenGruppeOhneGleis.isEmpty());
        assertTrue(a.gleiseOhneGruppe.isEmpty());
    }

    @Test
    void aufgehobeneGruppierungIstEinzelweiche() throws IOException {
        Anlage a = lies("weiche_aufgehoben");
        assertTrue(a.weichenGruppeOhneGleis.isEmpty());
    }

    @Test
    void freieGleiseWerdenInFeldernGezaehlt() throws IOException {
        // 1 Gleis + 5 Gleise (size="5") ohne Gruppe, Bogen am Zweig gruppiert
        Anlage a = lies("weiche_zweig_gruppiert");
        assertEquals(6, a.gleiseOhneGruppe.get("Haupt"));
        assertTrue(a.weichenGruppeOhneGleis.isEmpty());
        Anlage b = lies("weiche_spitz_und_zweig");
        assertEquals(5, b.gleiseOhneGruppe.get("Haupt"));
        assertTrue(b.weichenGruppeOhneGleis.isEmpty());
        assertTrue(hat(Vorpruefung.pruefe(b, true, false, false), "Gleise ohne Gruppe im Gleisbild"));
    }
}
