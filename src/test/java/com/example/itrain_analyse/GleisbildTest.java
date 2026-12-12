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

    @Test
    void verlaengerterMelderZeigtSymbolNurImErstenFeld() throws IOException {
        // B1: Melder mit 3 Feldern vor und 1 Feld hinter dem Block (3 Felder): je 2 Gleisstücke Abstand
        // B2: Melder mit 1 Feld unmittelbar vor dem Blocksymbol
        Anlage a = lies("melder_verlaengert");
        assertTrue(!a.melderNebenBlock.containsKey("B1"));
        assertEquals(java.util.List.of("R3"), a.melderNebenBlock.get("B2"));
    }

    @Test
    void bahnhofOhneBloeckeUndRahmenNebenDenGleisen() throws IOException {
        // S1: Rahmen umfasst B1; S2: Rahmen liegt neben B2; S3: Bahnhof ohne Blöcke
        Anlage a = lies("bahnhof_rahmen");
        assertTrue(a.bahnhofRahmenBloecke.get("S1").contains("B1"));
        assertTrue(a.bahnhofRahmenBloecke.get("S2").isEmpty());
        Vorpruefung.Ergebnis e = Vorpruefung.pruefe(a, true, false, false);
        assertTrue(e.befunde().stream().anyMatch(b -> b.titel().equals("Bahnhof ohne Blöcke")
                && b.text().contains("S3") && !b.text().contains("S1")));
        assertTrue(e.befunde().stream().anyMatch(b -> b.titel().equals("Bahnhofsrahmen umfasst keinen Block des Bahnhofs")
                && b.text().contains("S2") && !b.text().contains("S1")));
    }

    @Test
    void drehscheibeUndSchiebebuehneOhnePfeilUndEndpositionsmelder() throws IOException {
        Anlage a = lies("drehscheibe_schiebebuehne");
        assertTrue(a.bloeckeBuehne.containsAll(java.util.List.of("Scheibe", "Schiebebühne")));
        assertTrue(a.zubehoerMelder.contains("Endpos"));
        Vorpruefung.Ergebnis e = Vorpruefung.pruefe(a, true, false, false);
        Vorpruefung.Befund pfeil = e.befunde().stream().filter(b -> b.titel().equals("Blöcke ohne Richtungspfeil"))
                .findFirst().orElseThrow();
        assertTrue(!pfeil.text().contains("Scheibe") && !pfeil.text().contains("Schiebebühne"));
        assertTrue(e.ohneBefund().stream().noneMatch(z -> z.contains("Belegtmelder: Endpos")));
    }

    @Test
    void weicheImBlockWegOhneBlockUndDoppelterAnschluss() throws IOException {
        // B1: Gleisgruppe links und rechts der Weiche sfsdfsdf; Weg von B1 endet an W9; Z1 und Z2 an COM3
        Anlage a = lies("blockgrenzen");
        assertEquals(java.util.Set.of("sfsdfsdf"), a.weichenImBlock.get("B1"));
        Vorpruefung.Ergebnis e = Vorpruefung.pruefe(a, true, false, false);
        assertTrue(e.befunde().stream().anyMatch(b -> b.titel().equals("Weiche innerhalb eines Blocks")
                && b.tabelle().zeilen().get(0).subList(0, 2).equals(java.util.List.of("B1", "sfsdfsdf"))
                && b.tabelle().kopf().size() == 3));
        // Das Element hinter der Weiche wird mit Gleisbild, Spalte und Zeile genannt (Forum t=30703, Ludwig)
        assertTrue(!a.weichenImBlockDetail.isEmpty());
        assertTrue(e.befunde().stream().anyMatch(b -> b.titel().equals("Weichenweg endet ohne Block")
                && b.tabelle().zeilen().get(0).get(0).equals("W9")));
        assertTrue(e.befunde().stream().anyMatch(b -> b.titel().equals("Mehrere Schnittstellen am selben Anschluss")
                && b.text().contains("COM3: Z1, Z2")));
    }

    @Test
    void bahnsteigKeinerWirdNichtAlsBahnsteigGelesen() throws IOException {
        // gleiche Datei, einmal Bahnsteig rechts, einmal „keiner“ (iTrain lässt Start und Länge stehen, ohne side)
        boolean rechts = lies("bahnsteig_rechts").bloecke.values().stream()
                .anyMatch(b -> b.prev().bahnsteig() != null || b.next().bahnsteig() != null);
        boolean keiner = lies("bahnsteig_keiner").bloecke.values().stream()
                .anyMatch(b -> b.prev().bahnsteig() != null || b.next().bahnsteig() != null);
        assertTrue(rechts);
        assertTrue(!keiner);
    }
}
