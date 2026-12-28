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

    /** Ludwigs Test_GF_5 (Forum t=30703, 12.12.2026): absichtlich falsch gruppierte Gleisfelder. */
    @Test
    void falscheGruppierungWirdErkannt() throws IOException {
        Anlage a = lies("gruppierung_falsch");
        java.util.Set<String> f = new java.util.TreeSet<>();
        a.blockFeldFremd.forEach(r -> f.add(r[0] + "@" + r[2] + "/" + r[3] + ">" + r[5]));
        assertEquals(java.util.Set.of("C@28/3>G", "E@33/3>G", "I@45/5>J"), f);
        assertTrue(a.gleisLuecken.contains("Ks-Signale|52|2"));
        Vorpruefung.Ergebnis e = Vorpruefung.pruefe(a, true, false, false);
        assertTrue(hat(e, "Gleisfeld in der falschen Blockgruppe"));
        assertTrue(hat(e, "Lücke in einer Blockgruppe"));
        Vorpruefung.Befund b = e.befunde().stream()
                .filter(x -> x.titel().equals("Blockverbindung nur in einer Richtung")).findFirst().orElseThrow();
        assertTrue(b.text().contains("falsch gruppiertes Gleisfeld"));
    }

    /** Uwe 22.12.2026 (Steinthal): Weiche über 5 Felder hat einen Abzweig; Melder ohne Gleisanschluss ist kein Gleis. */
    @Test
    void langeWeicheUndFreierMelder(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        Path f = dir.resolve("w.tcd");
        java.nio.file.Files.writeString(f, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<train-control xmlns=\"http://www.berros.eu/xml/train\" version=\"6.0.5\"><control-items/><switchboards>"
                + "<switchboard title=\"T\"><track><grid gridX=\"5\" gridY=\"5\"/><straight-item direction=\"E\"/>"
                + "<turnout-item size=\"5\" direction=\"E\" type=\"left\"><turnout name=\"W\"/></turnout-item>"
                + "<feedback-item direction=\"E\"/><grid gridX=\"7\" gridY=\"8\"/><feedback-item direction=\"E\"/>"
                + "</track></switchboard></switchboards></train-control>");
        java.util.List<double[]> frei = BlockplanLeser.lies(XmlNode.aus(Anlage.lies(f).wurzel)).freieGleise.get("T");
        assertEquals(1, frei.stream().filter(k -> k.length == 6).count());
        assertTrue(frei.stream().noneMatch(k -> k[1] > 6));
        // Gleis, 5 gerade Felder der Weiche und der angeschlossene Melder
        assertEquals(7, frei.stream().filter(k -> k.length == 4).count());
    }

    /** Uwe 23.12.2026 (J & S Eisenbahn): Drehscheibe direkt im Gleisbild, das Gleis daneben schließt an. */
    @Test
    void drehscheibeOhneGruppe(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        Path f = dir.resolve("d.tcd");
        java.nio.file.Files.writeString(f, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<train-control xmlns=\"http://www.berros.eu/xml/train\" version=\"6.0.5\"><control-items/><switchboards>"
                + "<switchboard title=\"T\"><track><grid gridX=\"21\" gridY=\"15\"/>"
                + "<turntable-item gridWidth=\"4\" gridHeight=\"3\" offset=\"1\" side=\"left\"><turntable name=\"TT\"/>"
                + "</turntable-item><grid gridX=\"24\" gridY=\"15\"/><straight-item direction=\"SW\"/>"
                + "</track></switchboard></switchboards></train-control>");
        java.util.List<Blockplan.Drehscheibe> s = BlockplanLeser.lies(XmlNode.aus(Anlage.lies(f).wurzel))
                .drehscheiben("T");
        assertEquals(1, s.size());
        assertEquals("TT", s.get(0).name());
        assertEquals(1, s.get(0).enden().size());
    }

    /** Forum p=286424 (Freddy): Weichen ohne Objekt, veraltete Verbindung, Block mit sich selbst verbunden. */
    private static Vorpruefung.Ergebnis verbindungen(Path dir, String track, String weiche, String bNext)
            throws IOException {
        String x = "<train-control version=\"6.0.5\"><control-items><blocks>"
                + "<block name=\"A\"><length unit=\"cm\">100</length><prev/><next><side-block>" + weiche
                + "<block name=\"B\" side=\"prev\"/></turnout></side-block></next></block>"
                + "<block name=\"B\"><length unit=\"cm\">100</length><prev><side-block>" + weiche
                + "<block name=\"A\" side=\"next\"/></turnout></side-block></prev><next>" + bNext + "</next></block>"
                + "</blocks></control-items><switchboards><switchboard title=\"Haupt\"><track>" + track
                + "</track></switchboard></switchboards></train-control>";
        Path f = dir.resolve("t.tcd");
        java.nio.file.Files.writeString(f, x);
        return Vorpruefung.pruefe(Anlage.lies(f), true, false, false);
    }

    private static Vorpruefung.Befund titel(Vorpruefung.Ergebnis e, String t) {
        return e.befunde().stream().filter(b -> b.titel().equals(t)).findFirst().orElse(null);
    }

    @Test
    void weicheOhneNamen(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        String grid = "<grid gridX=\"5\" gridY=\"2\"/><turnout-item direction=\"E\" type=\"left\"";
        Vorpruefung.Befund b = titel(verbindungen(dir, grid + "/>", "<turnout>", ""),
                "Weichen ohne Namen im Gleisbild");
        assertEquals(Vorpruefung.Art.FEHLER, b.art());
        assertTrue(b.text().contains("Spalte 6, Zeile 3"));
        assertEquals(java.util.List.of("A", "Nächste", "B"), b.tabelle().zeilen().get(0));
        String mitName = grid + "><turnout name=\"W1\"/></turnout-item>";
        Vorpruefung.Ergebnis veraltet = verbindungen(dir, mitName, "<turnout>", "");
        assertTrue(!hat(veraltet, "Weichen ohne Namen im Gleisbild"));
        assertTrue(hat(veraltet, "Weiche ohne Namen in der Blockverbindung"));
        Vorpruefung.Ergebnis gut = verbindungen(dir, mitName, "<turnout name=\"W1\">", "");
        assertTrue(!hat(gut, "Weiche ohne Namen in der Blockverbindung"));
        assertTrue(!hat(gut, "Block mit sich selbst verbunden"));
    }

    @Test
    void blockMitSichSelbstVerbunden(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        Vorpruefung.Befund b = titel(verbindungen(dir, "", "<turnout name=\"W1\">",
                "<side-block name=\"B\" side=\"prev\"/>"), "Block mit sich selbst verbunden");
        assertEquals(java.util.List.of(java.util.List.of("B", "Nächste")), b.tabelle().zeilen());
        // Oval aus einem einzigen Block: an beiden Enden mit sich selbst verbunden, kein Befund
        String oval = "<train-control version=\"6.0.5\"><control-items><blocks><block name=\"A\">"
                + "<prev><side-block name=\"A\" side=\"next\"/></prev><next><side-block name=\"A\" side=\"prev\"/>"
                + "</next></block></blocks></control-items></train-control>";
        Path f = dir.resolve("oval.tcd");
        java.nio.file.Files.writeString(f, oval);
        assertTrue(!hat(Vorpruefung.pruefe(Anlage.lies(f), true, false, false), "Block mit sich selbst verbunden"));
    }

    /** Blöcke, Rückmelder und Signale ohne Objekt; Routen-Elemente im Block sind ohne Namen richtig. */
    @Test
    void elementeOhneNamen(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        String g = "<grid gridX=\"3\" gridY=\"4\"/>";
        Vorpruefung.Ergebnis e = verbindungen(dir, g + "<block-item direction=\"E\"/>"
                + "<block name=\"A\"><grid gridX=\"9\" gridY=\"9\"/><block-item direction=\"E\"/>"
                + "<route-item direction=\"E\"/><signal-item direction=\"E\"/>"
                + "<feedback-item direction=\"E\"/></block>", "<turnout name=\"W1\">", "");
        assertEquals(java.util.List.of(java.util.List.of("Block", "Haupt", "4", "5"),
                java.util.List.of("Rückmelder", "Haupt", "13", "10")),
                titel(e, "Blöcke oder Rückmelder ohne Namen im Gleisbild").tabelle().zeilen());
        assertEquals(1, titel(e, "Signale oder Entkuppler ohne Namen im Gleisbild").tabelle().zeilen().size());
        assertTrue(titel(e, "Blöcke ohne Rückmelder").text().contains("A"));
    }

    /**
     * Die Regeln bauen aufeinander auf (Anwender 28.12.2026): Jede Prüfung der Kurzprüfung (Einsteiger und
     * Fortgeschritten) steht auch im aktuellen KI-Prompt, deutsch und englisch.
     */
    @Test
    void promptNenntAlleRegelnDerKurzpruefung() throws IOException {
        String quelle = java.nio.file.Files.readString(
                Path.of("src/main/java/com/example/itrain_analyse/Vorpruefung.java"));
        java.util.Properties mf = new java.util.Properties();
        Path ordner = Path.of("server/analyse-daten");
        try (var r = java.nio.file.Files.newBufferedReader(ordner.resolve("manifest.properties"))) {
            mf.load(r);
        }
        String de = java.nio.file.Files.readString(ordner.resolve(mf.getProperty("DE_NL.datei")));
        String en = java.nio.file.Files.readString(ordner.resolve(mf.getProperty("EN_FR_ES_IT.datei")));
        var m = java.util.regex.Pattern.compile("\\b(?:befund|doppelt)\\((?:[^;{]*?)\\bt\\(\\s*"
                + "\"((?:[^\"\\\\]|\\\\.)*)\",\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\)").matcher(quelle);
        java.util.List<String> fehlt = new java.util.ArrayList<>();
        int n = 0;
        while (m.find()) {
            n++;
            if (!de.contains(m.group(1).replace("\\\"", "\""))) {
                fehlt.add(m.group(1));
            }
            if (!en.contains(m.group(2).replace("\\\"", "\""))) {
                fehlt.add(m.group(2));
            }
        }
        assertTrue(n >= 90, "nur " + n + " Prüfungen gefunden");
        assertEquals(java.util.List.of(), fehlt);
    }

    /** Zwei gerade Elemente derselben Richtung im selben Feld; quer dazu ist es eine Brücke (Handbuch S. 91). */
    @Test
    void elementeUebereinander(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        String unten = "<grid gridX=\"3\" gridY=\"4\"/><straight-item direction=\"E\" size=\"3\"/>"
                + "<grid gridX=\"4\" gridY=\"4\"/>";
        Vorpruefung.Befund b = titel(verbindungen(dir, unten + "<feedback-item direction=\"W\" layer=\"1\">"
                + "<feedback name=\"R\"/></feedback-item>", "<turnout name=\"W1\">", ""),
                "Gleisbildelemente übereinander");
        assertEquals(java.util.List.of(java.util.List.of("Haupt", "5 / 5", "Rückmelder", "Gleisstück")),
                b.tabelle().zeilen());
        assertTrue(!hat(verbindungen(dir, unten + "<straight-item direction=\"N\" layer=\"1\"/>",
                "<turnout name=\"W1\">", ""), "Gleisbildelemente übereinander"));
    }

    @Test
    void routenWartenUndAktionOhneZug(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        String warten = "<block name=\"A\"><wait duration=\"5\" unit=\"s\"/></block>";
        String halb = "<block name=\"A\"><wait duration=\"5\" unit=\"s\" chance=\"50\"/></block>";
        String ohne = "<block name=\"A\"/>";
        String melder = "<condition><feedback name=\"R\" change=\"on\"/></condition>";
        String x = "<train-control version=\"6.0.5\"><control-items><accessories><signal name=\"S1\"/>"
                + "<signal name=\"S2\"/></accessories><blocks><block name=\"A\"><prev/><next>"
                + "<signal name=\"S1\"/></next></block></blocks><train-routes>"
                + "<route name=\"gut\"><items>" + ohne + warten + "</items></route>"
                + "<route name=\"halb\"><items>" + ohne + halb + "</items></route>"
                + "<route name=\"kein\"><items>" + warten + ohne + "</items></route></train-routes><actions>"
                + "<action name=\"leer\">" + melder + "<items><train-shunt action=\"stop\"/></items></action>"
                + "<action name=\"gesetzt\">" + melder + "<items><block-actual><block name=\"A\"/></block-actual>"
                + "<train-shunt action=\"stop\"/></items></action>"
                + "<action name=\"genannt\">" + melder + "<items><train-shunt action=\"stop\"><train name=\"Z\"/>"
                + "</train-shunt></items></action><action name=\"block\"><condition><and><block name=\"A\" "
                + "change=\"wait\"/><feedback name=\"R\"/></and></condition><items><train-shunt action=\"stop\"/>"
                + "</items></action></actions></control-items></train-control>";
        Path f = dir.resolve("r.tcd");
        java.nio.file.Files.writeString(f, x);
        Anlage a = Anlage.lies(f);
        assertEquals(java.util.List.of("halb", "kein"), a.routenOhneWartenAmEnde);
        assertEquals(java.util.List.of("kein"), a.routenWartenAmAnfang);
        assertEquals(java.util.List.of("leer"), a.aktionenOhneZug.stream().map(z -> z[0]).toList());
        Vorpruefung.Ergebnis e = Vorpruefung.pruefe(a, true, false, false);
        assertTrue(titel(e, "Signale ohne Zuordnung").text().endsWith("S2."));
        assertTrue(hat(e, "Aktion kennt keinen Zug"));
    }

    /** Pendelfahrt: Der Zug wendet im Block des Eintrags selbst (Stefan, Kaltenberg_12-2026, 28.12.2026). */
    @Test
    void wendenImBlockDesRouteneintrags(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        String x = "<train-control version=\"6.0.5\"><control-items><blocks>"
                + "<block name=\"A\"><prev/><next><side-block name=\"B\" side=\"prev\"/></next></block>"
                + "<block name=\"B\"><prev><side-block name=\"A\" side=\"next\"/></prev><next/>OPT</block></blocks>"
                + "<train-routes><route name=\"P\"ROUTE><items><block name=\"A\" side=\"next\"/>"
                + "<block name=\"B\" side=\"next\"/><block name=\"A\" side=\"prev\"/></items></route>"
                + "</train-routes></control-items></train-control>";
        Path f = dir.resolve("w.tcd");
        java.nio.file.Files.writeString(f, x.replace("OPT", "").replace("ROUTE", ""));
        assertTrue(!hat(Vorpruefung.pruefe(Anlage.lies(f), true, false, false), "Routen vermutlich nicht durchführbar"));
        java.nio.file.Files.writeString(f, x.replace("ROUTE", "")
                .replace("OPT", "<options><option>no_dir_change</option></options>"));
        assertTrue(hat(Vorpruefung.pruefe(Anlage.lies(f), true, false, false), "Routen vermutlich nicht durchführbar"));
    }
}
