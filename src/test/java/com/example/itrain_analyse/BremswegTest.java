package com.example.itrain_analyse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Bremsweg im Block (Forum t=30642, Ludwig 10.12.2026). */
class BremswegTest {

    @BeforeAll
    static void deutsch() {
        I18n.setSprache("de");
    }

    /** Strecke V – H; Halt in H Richtung "Nächste". Lok: 126 Stufen linear bis 126 km/h, 200 ms je 2 Stufen. */
    private static String tcd(double laengeH, double stopp, String brake, String version) {
        StringBuilder profil = new StringBuilder();
        for (int i = 1; i <= 126; i++) {
            profil.append("<speed step=\"").append(i).append("\" forward=\"").append(i).append(".0\" backward=\"")
                    .append(i).append(".0\"/>");
        }
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <train-control xmlns="http://www.berros.eu/xml/train" version="%s">
                  <settings><scale>87.0</scale><train gauge="n">
                    <speeds max="100.0" expected-stop="60.0" restricted="40.0" brake="15.0" unit="km_h"/></train></settings>
                  <control-items>
                    <feedbacks count="3">
                      <feedback name="MV" type="occupancy"><length unit="cm">100.0</length></feedback>
                      <feedback name="MH1" type="occupancy"><length unit="cm">%s</length></feedback>
                      <feedback name="MH2" type="occupancy"><length unit="cm">8.0</length></feedback>
                    </feedbacks>
                    <blocks count="2">
                      <block name="V"><length unit="cm">100.0</length>
                        <feedbacks count="1" unit="cm"><feedback name="MV" position="0.0"/></feedbacks>
                        <prev><side-block/></prev>
                        <next><side-block name="H" side="prev"/></next>
                      </block>
                      <block name="H"><length unit="cm">%s</length>
                        <feedbacks count="2" unit="cm"><feedback name="MH1" position="0.0"/><feedback name="MH2" position="%s"/></feedbacks>
                        <prev><side-block name="V" side="next"/></prev>
                        <next><positions unit="cm" clearance="0.0" %s stop="%s"/><side-block/></next>
                      </block>
                    </blocks>
                    <train-routes count="1">
                      <route name="R"><items count="2"><block name="V" side="next"/><block name="H" side="next"/></items></route>
                    </train-routes>
                    <locomotives count="1">
                      <locomotive name="L1" gauge="n"><length unit="cm">20.0</length>
                        <feedback count="1" unit="cm"><offset type="occupancy" front="2.0" rear="2.0"/></feedback>
                        <delay forward="300" backward="300" unit="ms"/>
                        <deceleration delay="200" unit="ms" step="2"/>
                        <speed-control count="127" unit="km_h">%s</speed-control>
                      </locomotive>
                    </locomotives>
                    <trains count="1">
                      <train name="Z1"><composition count="1"><locomotive name="L1" main="true"/></composition>
                        <routes count="1"><route name="R"/></routes></train>
                    </trains>
                  </control-items>
                </train-control>
                """.formatted(version, String.valueOf(laengeH - 8), String.valueOf(laengeH), String.valueOf(laengeH - 8),
                brake, String.valueOf(stopp), profil);
    }

    private static Bremsweg.Ergebnis rechne(Path dir, String inhalt) throws IOException {
        Path f = dir.resolve("B.tcd");
        Files.writeString(f, inhalt, StandardCharsets.UTF_8);
        return Bremsweg.analysiere(XmlNode.aus(Anlage.lies(f).wurzel));
    }

    @Test
    void bremswegLinear(@TempDir Path dir) throws IOException {
        Bremsweg.Ergebnis e = rechne(dir, tcd(200, -5, "brake=\"0.0\"", "6.0.4"));
        Bremsweg.Fall f = e.richtungen("H").get(0).schlechtester();
        assertTrue(f.e().nachNext());
        assertEquals("V", f.e().vorblock());
        assertEquals(60, f.e().v(), 0.01);
        assertEquals(15, f.e().vb(), 0.01);
        // 15 km/h -> 0 in 8 Schritten zu 200 ms, Mittel je Schritt; Modellgeschwindigkeit km/h / 3,6 * 100 / 87
        double erwartet = 0;
        for (int s = 15; s > 0; s -= 2) {
            erwartet += (s + Math.max(0, s - 2)) / 2.0 / 3.6 * 100 / 87 * 0.2;
        }
        assertEquals(erwartet, f.wegVb(), 0.01);
        assertEquals(195, f.platz(), 0.01);
        assertNull(f.art());
    }

    @Test
    void kurzerBlockGibtHinweisUndVorschlag(@TempDir Path dir) throws IOException {
        Bremsweg.Ergebnis e = rechne(dir, tcd(9, -4, "brake=\"0.0\"", "6.0.4"));
        Bremsweg.Fall f = e.richtungen("H").get(0).schlechtester();
        assertEquals(Vorpruefung.Art.HINWEIS, f.art());
        assertEquals(Bremsweg.Grund.STOPP, f.grund());
        assertNotNull(f.vorschlagBremse());
        assertTrue(f.vorschlagBremse() < 15);
        Vorpruefung.Ergebnis v = Vorpruefung.pruefe(Anlage.lies(dir.resolve("B.tcd")), true, false, false);
        assertTrue(v.befunde().stream().anyMatch(b -> b.titel().equals("Bremsweg bis zum Halt zu kurz")));
    }

    /** Ein Wert für beides (Anwender 22.12.2026): fehlt mehr als die Varianz, Hinweis (rot), sonst Anmerkung (orange). */
    @Test
    void varianzEntscheidetRotOderOrange(@TempDir Path dir) throws IOException {
        double bedarf = rechne(dir, tcd(200, -5, "brake=\"0.0\"", "6.0.4")).richtungen("H").get(0).schlechtester()
                .bedarfStopp();
        double v = Bremsweg.varianz();
        for (double anteil : new double[]{1.5, 0.5}) {
            double bremse = 200 - 5 - bedarf * (1 - anteil * v);
            Bremsweg.Fall f = rechne(dir, tcd(200, -5, "brake=\"" + bremse + "\"", "6.0.4")).richtungen("H").get(0)
                    .schlechtester();
            assertEquals(Bremsweg.Grund.STOPP, f.grund());
            assertEquals(anteil > 1 ? Vorpruefung.Art.HINWEIS : Vorpruefung.Art.ANMERKUNG, f.art());
        }
    }

    @Test
    void verschobeneBremspositionZuruecksetzen(@TempDir Path dir) throws IOException {
        // Bremsbeginn bei 70 cm, Stopp 5 cm vor dem Ende eines 80-cm-Blocks: 5 cm Platz
        Bremsweg.Ergebnis e = rechne(dir, tcd(80, -5, "brake=\"70.0\"", "6.0.4"));
        Bremsweg.Fall f = e.richtungen("H").get(0).schlechtester();
        assertTrue(f.verschoben());
        assertEquals(5, f.platz(), 0.01);
        assertEquals(75, f.platz0(), 0.01);
        assertEquals(Bremsweg.Grund.STOPP, f.grund());
        Vorpruefung.Ergebnis v = Vorpruefung.pruefe(Anlage.lies(dir.resolve("B.tcd")), true, false, false);
        Vorpruefung.Befund b = v.befunde().stream().filter(x -> x.titel().equals("Bremsweg bis zum Halt zu kurz"))
                .findFirst().orElseThrow();
        assertEquals("70 cm", b.tabelle().zeilen().get(0).get(4));
        assertTrue(b.tabelle().zeilen().get(0).get(7).startsWith("Bremsposition auf 0 zurücksetzen"));
    }

    @Test
    void letzterMelderAb606(@TempDir Path dir) throws IOException {
        // Letzter Melder 8 cm, Stopp 2 cm vor dem Ende: 6 cm auf dem Melder, Halt aus 15 km/h braucht mehr
        Bremsweg.Ergebnis e = rechne(dir, tcd(200, -2, "brake=\"0.0\"", "6.0.6-b313"));
        assertTrue(e.ab606());
        assertTrue(e.richtungen("H").get(0).schlechtester().letzterZuKurz());
        Vorpruefung.Ergebnis v = Vorpruefung.pruefe(Anlage.lies(dir.resolve("B.tcd")), true, false, false);
        assertTrue(v.befunde().stream().anyMatch(b -> b.titel().startsWith("Halt auf dem letzten Rückmelder")));
        Bremsweg.Ergebnis alt = rechne(dir, tcd(200, -2, "brake=\"0.0\"", "6.0.5"));
        assertTrue(!alt.ab606());
    }

    @Test
    void stumpfgleisOhneEinfahrtWirdNichtGerechnet(@TempDir Path dir) throws IOException {
        Bremsweg.Ergebnis e = rechne(dir, tcd(200, -5, "brake=\"0.0\"", "6.0.4"));
        // V hat an "prev" keinen Nachbarn: Fahrt nach "Nächste" in V hat keine Einfahrt
        assertTrue(e.richtungen("V").stream().noneMatch(Bremsweg.Richtung::nachNext));
    }

    @Test
    void offsetVornUndHinten(@TempDir Path dir) throws IOException {
        Bremsweg.Ergebnis e = rechne(dir, tcd(200, -5, "brake=\"0.0\"", "6.0.4"));
        Bremsweg.Lok lok = e.richtungen("H").get(0).schlechtester().e().zug().lok();
        assertEquals(2.0, lok.offsetVorn(), 1e-9);
        assertEquals(2.0, lok.offsetHinten(), 1e-9);
        assertTrue(lok.offsetEingetragen());
        assertTrue(BlockpruefungFenster.offsetText("L", 0, 1.5).startsWith("Offset 0 kann es nicht geben")
                || BlockpruefungFenster.offsetText("L", 0, 1.5).startsWith("An offset of 0"));
        assertEquals("", BlockpruefungFenster.offsetText("L", 1.5, 1.5));
    }

    /** Reaktionsverzögerung in beiden Schreibweisen von iTrain (Anwender 19.12.2026: value="1000" wurde 0 ms). */
    @Test
    void reaktionsverzoegerungAlleSchreibweisen(@TempDir Path dir) throws IOException {
        String basis = tcd(200, -5, "brake=\"0.0\"", "6.0.4");
        String alt = "<delay forward=\"300\" backward=\"300\" unit=\"ms\"/>";
        assertTrue(basis.contains(alt));
        Bremsweg.Lok a = rechne(dir, basis.replace(alt, "<delay value=\"1000\" unit=\"ms\"/>"))
                .richtungen("H").get(0).schlechtester().e().zug().lok();
        assertEquals(1000, a.reaktion(true), 0.01);
        assertEquals(1000, a.reaktion(false), 0.01);
        Bremsweg.Lok b = rechne(dir, basis.replace(alt, "<delay forward=\"400\" backward=\"100\" unit=\"ms\"/>"))
                .richtungen("H").get(0).schlechtester().e().zug().lok();
        assertEquals(400, b.reaktion(true), 0.01);
        assertEquals(100, b.reaktion(false), 0.01);
        Bremsweg.Lok c = rechne(dir, basis.replace(alt, "<delay value=\"0.5\" unit=\"s\"/>"))
                .richtungen("H").get(0).schlechtester().e().zug().lok();
        assertEquals(500, c.reaktion(true), 0.01);
    }

    /** Uwe, 22.12.2026: ohne Stopp-Position (0) stürzte „Was wäre wenn“ ab, „Empfehlungen“ überging den Block. */
    @Test
    void wasWaereWennOhneStoppPosition(@TempDir Path ordner) throws IOException {
        Path f = ordner.resolve("ohneStopp.tcd");
        Files.writeString(f, tcd(150, 0, "brake=\"0.0\"", "6.0.6"), StandardCharsets.UTF_8);
        Bremsweg.Fall fall = Bremsweg.analysiere(XmlNode.aus(Anlage.lies(f).wurzel)).richtungen("H").getFirst()
                .schlechtester();
        Bremsweg.Eingabe e = fall.e();
        Bremsweg.Fall neu = BlockpruefungFenster.probeRechnen(e, e.offset(), true, 0, 0, e.v(), e.vb(), e.verzMs(),
                e.reaktionMs(), new BlockpruefungFenster.Grenze(Double.MAX_VALUE, null), e.grenz(), e.schritt());
        assertNull(neu.e().stopp());
    }

    /** Ludwig, 22.12.2026: Sperre der Zuggattung zählt nur bei Routen mit „Gattungserlaubnis verwenden“ (S. 162). */
    @Test
    void gattungssperreNurMitRoutenoption(@TempDir Path ordner) throws IOException {
        String gattung = "<train-types count=\"1\"><train-type name=\"GS\"><permissions access-type=\"forbidden\">"
                + "<block name=\"H\"/></permissions></train-type></train-types><locomotives count=\"1\">";
        String ohne = tcd(150, -10, "brake=\"0.0\"", "6.0.6").replace("<locomotives count=\"1\">", gattung)
                .replace("<train name=\"Z1\">", "<train name=\"Z1\"><train-type name=\"GS\"/>");
        String mit = ohne.replace("</items></route>",
                "</items><options><option>use_type_permissions</option></options></route>");
        String zugGesperrt = ohne.replace("<train-type name=\"GS\"/>", "<train-type name=\"GS\"/>"
                + "<permissions access-type=\"forbidden\"><block name=\"H\"/></permissions>");
        assertEquals(1, zuegeInH(ordner, "ohne", ohne));
        assertEquals(0, zuegeInH(ordner, "mit", mit));
        assertEquals(0, zuegeInH(ordner, "zug", zugGesperrt));
    }

    private static long zuegeInH(Path ordner, String name, String xml) throws IOException {
        Path f = ordner.resolve(name + ".tcd");
        Files.writeString(f, xml, StandardCharsets.UTF_8);
        return Bremsweg.analysiere(XmlNode.aus(Anlage.lies(f).wurzel)).richtungen("H").stream()
                .mapToLong(r -> r.faelle().size()).sum();
    }

    /** Block mit Bahnsteig: neue Stopp-Position zählt als Änderung, auch wenn der Zug am Bahnsteig hält (22.12.2026). */
    @Test
    void stoppAenderungTrotzHaltAmBahnsteig(@TempDir Path dir) throws IOException {
        Bremsweg.Eingabe e = rechne(dir, tcd(200, -5, "brake=\"0.0\"", "6.0.4")).richtungen("H").get(0).schlechtester().e();
        Bremsweg.Zug z = new Bremsweg.Zug(e.zug().name(), e.zug().lok(), e.zug().limit(), e.zug().routenBloecke(), 50.0, true);
        Bremsweg.Bahnsteig bs = new Bremsweg.Bahnsteig(0, 200, 100.0);
        Bremsweg.Fall[] f = new Bremsweg.Fall[2];
        Double[] stopp = {null, -21.0};
        for (int i = 0; i < 2; i++) {
            f[i] = Bremsweg.rechne(new Bremsweg.Eingabe(e.block(), e.nachNext(), e.laenge(), e.ein(), 0.0, stopp[i], e.v(),
                    e.vQuelle(), e.vorblock(), e.vb(), e.letzterMelder(), z, e.verzMs(), e.schritt(), e.reaktionMs(),
                    e.offset(), e.massstab(), e.grenz(), bs, e.melderAnfaenge()), true);
        }
        assertEquals(f[0].stopp(), f[1].stopp(), 0.01);
        assertTrue(BlockpruefungFenster.stoppGeaendert(f[0], f[1]));
    }

    private static Bremsweg.Fahrzeug fz(String name, boolean lok, double laenge, boolean rueck, Map<String, double[]> off) {
        return new Bremsweg.Fahrzeug(name, lok, laenge, off, rueck, false);
    }

    private static Bremsweg.Zug zug(Bremsweg.Lok lok, List<Bremsweg.Fahrzeug> l, boolean vorwaerts, boolean lokVorwaerts) {
        return new Bremsweg.Zug("Z", lok, null, java.util.Set.of(), null, false, java.util.Set.of(), null, l, vorwaerts,
                lokVorwaerts);
    }

    /** Offset je Meldertyp und Fahrtrichtung, vom vordersten Fahrzeug (Marc, 26.12.2026). */
    @Test
    void offsetNachMeldertypUndFahrtrichtung(@TempDir Path dir) throws IOException {
        Bremsweg.Lok lok = rechne(dir, tcd(200, -5, "brake=\"0.0\"", "6.0.4")).richtungen("H").get(0).schlechtester()
                .e().zug().lok();
        List<Bremsweg.Fahrzeug> l = List.of(
                fz("Lok", true, 20, false, Map.of("occupancy", new double[]{2, 3}, "light_barrier", new double[]{0.5, 0.7})),
                fz("Wagen", false, 25, false, Map.of("occupancy", new double[]{1, 1.5})),
                fz("Holzwagen", false, 10, false, Map.of()));
        Bremsweg.Zug vor = zug(lok, l, true, true);
        assertEquals(2, vor.offset("occupancy").cm(), 1e-9);
        assertEquals(0.5, vor.offset("light_barrier").cm(), 1e-9);
        Bremsweg.Zug rueck = zug(lok, l, false, false);
        // Rückwärts läuft der nicht erkannte Wagen voraus: seine Länge zählt mit, dann der Wagen hinten
        assertEquals(11.5, rueck.offset("occupancy").cm(), 1e-9);
        assertEquals("Wagen", rueck.offset("occupancy").fahrzeug());
        // Die Lichtschranke unterbricht jedes Fahrzeug, auch ohne eingetragenen Offset
        assertEquals(0, rueck.offset("light_barrier").cm(), 1e-9);
        assertFalse(rueck.offset("light_barrier").eingetragen());
        // Lok im Zug umgekehrt eingestellt: bei Vorwärtsfahrt liegt ihr hinteres Ende vorn
        assertEquals(3, zug(lok, List.of(fz("Lok", true, 20, true, Map.of("occupancy", new double[]{2, 3}))), true, false)
                .offset("occupancy").cm(), 1e-9);
    }

    /** Lichtschranken haben nur eine Position, der Belegtmelder ohne Länge reicht über sie hinweg (Marc, 26.12.2026). */
    @Test
    void lichtschrankeOhneLaenge() {
        Blockplan plan = BlockplanLeser.lies(XmlNode.aus(lesen("""
                <iTrain version="6.0.6"><control-items>
                <feedbacks><feedback name="BM" type="occupancy"/>
                <feedback name="LS" type="light_barrier"/>
                <feedback name="EM" type="occupancy"><length unit="cm">7.0</length></feedback></feedbacks>
                <blocks><block name="B" type="station"><length unit="cm">124.0</length>
                <feedbacks><feedback name="BM" position="0.0"/><feedback name="LS" position="8.0"/>
                <feedback name="EM" position="117.0"/></feedbacks></block></blocks>
                </control-items></iTrain>""")));
        List<Blockplan.Melder> l = plan.bloecke().get("B").melderListe;
        assertEquals(117, l.get(0).laenge(), 1e-9);
        assertTrue(l.get(1).punkt());
        assertEquals(8, l.get(1).bis(), 1e-9);
        assertFalse(l.get(2).punkt());
    }

    private static org.w3c.dom.Element lesen(String xml) {
        try {
            return javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(new java.io.ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))).getDocumentElement();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
