package com.example.itrain_analyse;

import com.example.itrain_analyse.Blockplan.Block;
import com.example.itrain_analyse.Blockplan.Endpunkt;
import com.example.itrain_analyse.Blockplan.Melder;
import com.example.itrain_analyse.Blockplan.Seite;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Bremsweg im Block (Forum t=30642, Entwurf mit Ludwig 10.12.2026, Anwender 11.12.2026).
 * <p>
 * Für jeden Block, jede Fahrtrichtung und jeden Zug, der den Block anfährt: Reicht der Platz vom Bremsbeginn bis
 * zur Stopp-Position für den Bremsweg des Zuges? Gerechnet wird ohne feste cm-Grenzen, weil der Bremsweg vom
 * Maßstab abhängt:
 * <ul>
 *   <li>Einfahrgeschwindigkeit = „Halt erwarten“ des Vorblocks (Wert der Richtung, sonst des Blocks, sonst der
 *       Einstellungen; höchstens dessen „Maximum“), begrenzt durch die Höchstgeschwindigkeit von Zug, Zuggattung
 *       und Lok (Handbuch S. 122: „Halt erwarten“ gilt beim Verlassen eines Blocks, wenn im nächsten ein Halt zu
 *       erwarten ist). „Maximum“ beim Halt gibt es nicht (Ludwig, PM 10.12.2026).</li>
 *   <li>Bremsweg: Trägheitssimulation der Hauptlok, je Stufenschritt die Stufenverzögerung bei der mittleren
 *       Geschwindigkeit des Schritts (Geschwindigkeitsprofil in Vorbild-km/h, geteilt durch den Maßstab), dazu
 *       Reaktionsverzögerung × Geschwindigkeit und der Rückmeldungs-Offset vorn (Handbuch S. 48–49, 116–118).
 *       Das ist der kürzeste Bremsweg; iTrain streckt den ersten Abschnitt bis zur Bremsgeschwindigkeit auf den
 *       vorhandenen Platz (Ludwig).</li>
 *   <li>Platz: Bremsposition deaktiviert oder 0 = vom Anfang des Einfahrmelders bis zur Stopp-Position; mit Wert =
 *       von der Bremsposition bis zur Stopp-Position.</li>
 * </ul>
 * Die genaue Rechnung von iTrain ist nicht dokumentiert; Abgleich LR_Stopp_2: gerechnet etwa 9 cm, laut Xander
 * 8,7 cm. Daher mit Varianz (Voreinstellungen) und nur Hinweise.
 */
public final class Bremsweg {

    /**
     * Varianz aus den Voreinstellungen (Vorgabe 10 %), ein Wert für beides (Anwender 22.12.2026, vorher feste 20 %
     * beim Bremsweg): Ungenauigkeit der Halteposition (Durchrutschweg) und des gerechneten Bremswegs, also ab wann ein
     * fehlender Bremsweg Hinweis (rot) statt Anmerkung (orange) ist.
     */
    public static double varianz() {
        return Einstellungen.varianzProzent() / 100.0;
    }

    /** Lok mit den Werten der Trägheitssimulation. */
    public record Lok(String name, TreeMap<Integer, Double> profil, Double verzoegerungMs, int schritt,
                      double reaktionMs, double offsetVorn, double offsetHinten, boolean offsetEingetragen,
                      Double limit, Double beschleunigungMs, int beschleunigungSchritt, double reaktionRueckMs,
                      TreeMap<Integer, Double> profilRueck) {

        /**
         * Dieselbe Lok mit dem Geschwindigkeitsprofil der Fahrtrichtung (Marc, 26.12.2026). Reaktionsverzögerung und
         * Offset bleiben je Richtung getrennt, siehe {@link #reaktion(boolean)} und {@link Zug#offset(String)}.
         */
        public Lok fuer(boolean vorwaerts) {
            if (vorwaerts || profilRueck == null || profilRueck.values().stream().noneMatch(w -> w > 0)) {
                return this;
            }
            return new Lok(name, profilRueck, verzoegerungMs, schritt, reaktionMs, offsetVorn, offsetHinten,
                    offsetEingetragen, limit, beschleunigungMs, beschleunigungSchritt, reaktionRueckMs, profilRueck);
        }

        /** Reaktionsverzögerung für die Fahrtrichtung der Lok (vorwärts = forward, rückwärts = backward). */
        public double reaktion(boolean vorwaerts) {
            return vorwaerts ? reaktionMs : reaktionRueckMs;
        }

        public boolean rechenbar() {
            return profil.size() > 1 && verzoegerungMs != null && verzoegerungMs > 0;
        }

        public double hoechste() {
            return profil.isEmpty() ? 0 : profil.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        }

        /** Bremsweg in cm von v (km/h, Vorbild) bis 0 mit der gegebenen Trägheit. */
        public double bremsweg(double v, double massstab, double verzMs, int schrittweite) {
            if (profil.isEmpty() || v <= 0 || massstab <= 0) {
                return 0;
            }
            int s0 = profil.lastKey();
            for (Map.Entry<Integer, Double> e : profil.entrySet()) {
                if (e.getValue() >= v - 1e-6) {
                    s0 = e.getKey();
                    break;
                }
            }
            int sw = Math.max(1, schrittweite);
            double weg = 0;
            for (int s = s0; s > 0; s -= sw) {
                int n = Math.max(0, s - sw);
                double mittel = (Math.min(v, wert(s)) + wert(n)) / 2;
                weg += mittel / 3.6 * 100 / massstab * verzMs / 1000;
            }
            return weg;
        }

        private double wert(int stufe) {
            if (stufe <= 0) {
                return 0;
            }
            Map.Entry<Integer, Double> e = profil.floorEntry(stufe);
            return e == null ? 0 : e.getValue();
        }
    }

    /**
     * Fahrzeug in der Reihenfolge der Zusammenstellung. {@code offsets} = Offset [vorn, hinten] in cm je Meldertyp,
     * {@code rueckwaerts} = Richtung im Zug, {@code erkannt} = Wagenliste mit „Detektiert“ (Handbuch S. 58).
     */
    public record Fahrzeug(String name, boolean lok, double laenge, Map<String, double[]> offsets, boolean rueckwaerts,
                           boolean erkannt) {
    }

    /** Offset in cm mit Herkunft: Meldertyp, Fahrzeug und dessen Seite; {@code eingetragen} = steht in der Datei. */
    public record Offset(double cm, String typ, String fahrzeug, boolean vorn, boolean eingetragen,
                         double unerkannt) {
        public String text() {
            return Blockplan.Melder.typText(typ) + ": " + BlockpruefungFenster.cm(cm) + " (" + fahrzeug + ", "
                    + (vorn ? Tr.t("vorn", "front") : Tr.t("hinten", "rear"))
                    + (eingetragen ? "" : Tr.t(", nicht eingetragen", ", not entered")) + ")"
                    + (unerkannt < 0.05 ? "" : Tr.t(", davon ", ", of which ") + BlockpruefungFenster.cm(unerkannt)
                    + Tr.t(" vorauslaufende Wagen, die der Melder nicht erkennt",
                    " wagons running ahead that the detector does not recognise"));
        }
    }

    /** Erster Melder ab der Einfahrt in Fahrtrichtung (null = Block ohne Melder); sein Typ bestimmt den Offset. */
    public static Melder einfahrMelder(Block b, boolean nachNext) {
        Melder best = null;
        for (Melder m : b.melderListe) {
            if (best == null || (nachNext ? m.position() < best.position() : m.bis() > best.bis())) {
                best = m;
            }
        }
        return best;
    }

    /**
     * Zug mit Hauptlok, Höchstgeschwindigkeit und den Blöcken seiner Routen; {@code laenge} = Summe der Fahrzeuge
     * (null, wenn eine Länge fehlt), {@code amBahnsteig} = Zuggattung mit „Zug am Bahnsteig ausrichten“.
     */
    public record Zug(String name, Lok lok, Double limit, Set<String> routenBloecke, Double laenge,
                      boolean amBahnsteig, Set<String> verboten, Set<String> nurErlaubt, List<Fahrzeug> fahrzeuge,
                      boolean vorwaerts, boolean lokVorwaerts) {

        public Zug(String name, Lok lok, Double limit, Set<String> routenBloecke, Double laenge, boolean amBahnsteig,
                   Set<String> verboten, Set<String> nurErlaubt) {
            this(name, lok, limit, routenBloecke, laenge, amBahnsteig, verboten, nurErlaubt, List.of(), true, true);
        }

        /**
         * Offset von der Zugspitze bis zur ersten Stelle, die ein Rückmelder dieses Typs erkennt, in der Fahrtrichtung
         * des Zugs (Marc, 26.12.2026). Vorn liegt bei Vorwärtsfahrt das erste Fahrzeug der Zusammenstellung, sonst das
         * letzte (Handbuch S. 57). Eine Lichtschranke löst das vorderste Fahrzeug aus; bei Belegtmelder, Reedkontakt
         * und Hallsensor zählt das erste Fahrzeug, das erkannt wird, davor laufende Wagen mit ihrer Länge.
         */
        public Offset offset(String melderTyp) {
            String typ = Blockplan.Melder.punktTyp(melderTyp) ? melderTyp : "occupancy";
            List<Fahrzeug> l = new ArrayList<>(fahrzeuge);
            if (!vorwaerts) {
                java.util.Collections.reverse(l);
            }
            double davor = 0;
            for (Fahrzeug f : l) {
                double[] o = f.offsets().get(typ);
                boolean vorn = vorwaerts != f.rueckwaerts();
                if (o != null) {
                    return new Offset(davor + (vorn ? o[0] : o[1]), typ, f.name(), vorn, true, davor);
                }
                if ("light_barrier".equals(typ) || "occupancy".equals(typ) && (f.lok() || f.erkannt())) {
                    return new Offset(davor, typ, f.name(), vorn, false, davor);
                }
                davor += Math.max(0, f.laenge());
            }
            boolean eigener = "occupancy".equals(typ) && lok.offsetEingetragen();
            return new Offset(!eigener ? 0 : lokVorwaerts ? lok.offsetVorn() : lok.offsetHinten(), typ, lok.name(),
                    lokVorwaerts, eigener, 0);
        }

        public Zug(String name, Lok lok, Double limit, Set<String> routenBloecke) {
            this(name, lok, limit, routenBloecke, null, false);
        }

        public Zug(String name, Lok lok, Double limit, Set<String> routenBloecke, Double laenge, boolean amBahnsteig) {
            this(name, lok, limit, routenBloecke, laenge, amBahnsteig, Set.of(), null);
        }

        /**
         * Darf der Zug in den Block? Erlaubnisse von Zug, Zuggattung, Loks und Wagen (Handbuch S. 47, S. 55; Lorenz,
         * 20.12.2026: Züge ohne Erlaubnis wurden mitgerechnet). „Keine Erlaubnis zu“ mit Seite zählt hier nicht, weil
         * die Seite nur eine Fahrtrichtung sperrt; „Nur Erlaubnis zu“ gilt für den Block in jeder Richtung.
         * Sperren der Zuggattung entfallen für Blöcke aus Routen ohne „Gattungserlaubnis verwenden“ (S. 162).
         */
        public boolean darf(String block) {
            return !verboten.contains(block) && (nurErlaubt == null || nurErlaubt.contains(block));
        }
    }

    /** Liest {@code <permissions>} eines Elements in die beiden Mengen (verboten / nur erlaubt). */
    static void erlaubnisLesen(XmlNode e, Set<String> verboten, Set<String>[] nur) {
        XmlNode p = e == null ? null : e.findChild("permissions");
        if (p == null || p.getAttribute("allowance") != null) {
            return;
        }
        boolean exklusiv = "exclusive".equals(p.getAttribute("access-type"));
        boolean verbot = "forbidden".equals(p.getAttribute("access-type"))
                || "true".equals(p.getAttribute("access-forbidden"));
        if (!exklusiv && !verbot) {
            return;
        }
        Set<String> bl = new LinkedHashSet<>();
        for (XmlNode b : p.getChildren()) {
            if ("block".equals(b.getTagName()) && b.getAttribute("name") != null) {
                if (exklusiv || b.getAttribute("side") == null) {
                    bl.add(b.getAttribute("name"));
                }
            }
        }
        if (exklusiv) {
            if (nur[0] == null) {
                nur[0] = new LinkedHashSet<>(bl);
            } else {
                nur[0].retainAll(bl);
            }
        } else {
            verboten.addAll(bl);
        }
    }

    /**
     * Bahnsteig einer Blockrichtung (Handbuch S. 121): Anfang ab Blockanfang in Fahrtrichtung, Länge und Ausgang
     * („Zentriert herum“: positiv ab Bahnsteiganfang, negativ ab Bahnsteigende; ohne Wert die Mitte).
     */
    public record Bahnsteig(double anfang, double laenge, Double zentriert) {

        public double ausgang() {
            if (zentriert == null) {
                return anfang + laenge / 2;
            }
            return zentriert >= 0 ? anfang + zentriert : anfang + laenge + zentriert;
        }

        public double ende() {
            return anfang + laenge;
        }
    }

    /** Alle Eingaben einer Rechnung; die Regler der Visuellen Blockprüfung ändern eine Kopie. */
    public record Eingabe(String block, boolean nachNext, double laenge, double ein, Double bremse, Double stopp,
                          double v, String vQuelle, String vorblock, double vb, double letzterMelder, Zug zug,
                          double verzMs, int schritt, double reaktionMs, double offset, double massstab,
                          double grenz, Bahnsteig bahnsteig, double[] melderAnfaenge, double[] melderOffsets) {

        public Eingabe(String block, boolean nachNext, double laenge, double ein, Double bremse, Double stopp,
                       double v, String vQuelle, String vorblock, double vb, double letzterMelder, Zug zug,
                       double verzMs, int schritt, double reaktionMs, double offset, double massstab,
                       double grenz, Bahnsteig bahnsteig, double[] melderAnfaenge) {
            this(block, nachNext, laenge, ein, bremse, stopp, v, vQuelle, vorblock, vb, letzterMelder, zug, verzMs,
                    schritt, reaktionMs, offset, massstab, grenz, bahnsteig, melderAnfaenge, null);
        }

        /** Offset des Zugs am Melder, der bei {@code anfang} beginnt (je nach Meldertyp verschieden). */
        public double offsetBei(double anfang) {
            if (melderAnfaenge != null && melderOffsets != null) {
                for (int i = 0; i < melderAnfaenge.length; i++) {
                    if (Math.abs(melderAnfaenge[i] - anfang) < 0.01) {
                        return melderOffsets[i];
                    }
                }
            }
            return offset;
        }

        public Eingabe(String block, boolean nachNext, double laenge, double ein, Double bremse, Double stopp,
                       double v, String vQuelle, String vorblock, double vb, double letzterMelder, Zug zug,
                       double verzMs, int schritt, double reaktionMs, double offset, double massstab,
                       double grenz, Bahnsteig bahnsteig) {
            this(block, nachNext, laenge, ein, bremse, stopp, v, vQuelle, vorblock, vb, letzterMelder, zug, verzMs,
                    schritt, reaktionMs, offset, massstab, grenz, bahnsteig, null);
        }

        /**
         * Letzter Melder, dessen Anfang (ab Einfahrt in Fahrtrichtung) vor {@code pos} liegt; -1 = keiner außer der
         * Einfahrt. Ludwig, 20.12.2026: iTrain schätzt die Position ab dem letzten belegten Melder vor dem Halt, nicht
         * ab dem letzten Melder im Block (Hbf5: Hbf5c bei 240 cm statt Hbf5n bei 392 cm hinter dem Halt).
         */
        public double letzterVor(double pos) {
            if (melderAnfaenge == null) {
                return letzterMelder >= 0 && letzterMelder < pos ? letzterMelder : -1;
            }
            double best = -1;
            for (double a : melderAnfaenge) {
                if (a > ein + 0.05 && a < pos - 0.05 && a > best) {
                    best = a;
                }
            }
            return best;
        }

        public Eingabe(String block, boolean nachNext, double laenge, double ein, Double bremse, Double stopp,
                       double v, String vQuelle, String vorblock, double vb, double letzterMelder, Zug zug,
                       double verzMs, int schritt, double reaktionMs, double offset, double massstab, double grenz) {
            this(block, nachNext, laenge, ein, bremse, stopp, v, vQuelle, vorblock, vb, letzterMelder, zug, verzMs,
                    schritt, reaktionMs, offset, massstab, grenz, null);
        }

        /** Ohne Grenzzeichen (0). */
        public Eingabe(String block, boolean nachNext, double laenge, double ein, Double bremse, Double stopp,
                       double v, String vQuelle, String vorblock, double vb, double letzterMelder, Zug zug,
                       double verzMs, int schritt, double reaktionMs, double offset, double massstab) {
            this(block, nachNext, laenge, ein, bremse, stopp, v, vQuelle, vorblock, vb, letzterMelder, zug, verzMs,
                    schritt, reaktionMs, offset, massstab, 0);
        }

        public Eingabe mit(Double bremse, Double stopp, double v, double verzMs, double reaktionMs) {
            return new Eingabe(block, nachNext, laenge, ein, bremse, stopp, v, vQuelle, vorblock, vb, letzterMelder,
                    zug, verzMs, schritt, reaktionMs, offset, massstab, grenz, bahnsteig, melderAnfaenge, melderOffsets);
        }

        public Eingabe mitZug(Zug z, double neuV, double neuVerz, int neuSchritt, double neuReak, double neuOff) {
            return new Eingabe(block, nachNext, laenge, ein, bremse, stopp, neuV, vQuelle, vorblock, vb,
                    letzterMelder, z, neuVerz, neuSchritt, neuReak, neuOff, massstab, grenz, bahnsteig, melderAnfaenge, melderOffsets);
        }
    }

    /** Grund eines Befunds: Halt aus der Bremsgeschwindigkeit passt nicht, oder die Trägheit reicht nicht. */
    public enum Grund { STOPP, TRAEGHEIT }

    /**
     * Ergebnis einer Rechnung. Strecken in cm ab dem Einfahrende in Fahrtrichtung.
     * <ul>
     *   <li>{@code bedarf}: Einfahrgeschwindigkeit bis 0 nur mit der Trägheit der Lok (kürzester Weg ohne stärkeres
     *       Bremsen) plus Reaktion und Offset.</li>
     *   <li>{@code bedarfStopp}: Bremsgeschwindigkeit bis 0 plus Reaktion und Offset; dieser letzte Abschnitt läuft
     *       immer mit der Bremsverzögerung der Lok (Ludwig, PM 10.12.2026) und muss in den Block passen.</li>
     * </ul>
     */
    public record Fall(Eingabe e, double stopp, double bremsbeginn, double platz, double platz0, double weg,
                       double reaktion, double bedarf, double wegVb, double reaktionVb, double bedarfStopp,
                       Double platzLetzter, Vorpruefung.Art art, Grund grund, Integer vorschlag,
                       Integer vorschlagBremse, boolean letzterZuKurz, double korrektur, double durchrutsch,
                       double ueberEnde, boolean durchrutschGefahr, Integer vorschlagStopp, boolean hinterGrenze,
                       double stoppWirksam, int vMaxEinfahrt, int vMaxBremse, Double bahnsteigHalt,
                       boolean laengerAlsBahnsteig) {

        /**
         * Nutzbare Länge dieser Fahrtrichtung: vom Grenzzeichen am Einfahrende bis zum Halt (Handbuch S. 117).
         * Ein längerer Zug darf halten, gibt aber die Weiche vor dem Block nicht frei.
         */
        public double nutzbar() {
            return Math.max(0, stoppEingetragen() - e.grenz());
        }

        /** Eingetragene Stopp-Position ab Einfahrende (ohne Bahnsteig). */
        public double stoppEingetragen() {
            double l = e.laenge();
            double st = e.stopp() == null || e.stopp() == 0 ? l : e.stopp() > 0 ? e.stopp() : l + e.stopp();
            return Math.max(0, Math.min(l, st));
        }

        /**
         * Positive Stopp-Position im ersten Drittel des Blocks (Anwender 16.12.2026, Arbeitszimmer: stop="1.0"):
         * positive Werte zählen ab Blockanfang (Handbuch S. 117), der Zug soll also gleich nach der Einfahrt halten.
         * Vermutlich ist das Vorzeichen vertauscht und −Wert (vor dem Ende) gemeint.
         */
        public boolean stoppVomAnfang() {
            return e.stopp() != null && e.stopp() != 0 && stoppEingetragen() < e.laenge() / 3;
        }

        /** Text zu {@link #stoppVomAnfang()}: Ursache und Abhilfe. */
        public String stoppVomAnfangText() {
            String w = String.format(java.util.Locale.GERMANY, "%.1f", stoppEingetragen());
            String ein = String.format(java.util.Locale.GERMANY, "%.1f", e.stopp());
            return Tr.t("Stopp-Position " + (e.stopp() > 0 ? "+" : "") + ein + " cm: der Zug soll schon " + w
                    + " cm nach dem Blockanfang halten (positive Werte zählen ab Anfang), für das Bremsen bleibt kein "
                    + "Platz. Vermutlich ist −" + w + " cm gemeint (" + w + " cm vor dem Ende).", "Stop position "
                    + (e.stopp() > 0 ? "+" : "") + ein + " cm: the train should stop only " + w + " cm after the block "
                    + "start (positive values count from the start), there is no room for braking. Presumably −" + w
                    + " cm is meant (" + w + " cm before the end).");
        }

        /** Zuglänge passt nicht zwischen Grenzzeichen und Halt (null, wenn die Zuglänge unbekannt ist). */
        public Boolean zuLangFuerGrenze() {
            Double zl = e.zug() == null ? null : e.zug().laenge();
            return zl == null ? null : zl > nutzbar() + 0.05;
        }

        /** Fehlender Platz in cm (positiv = zu kurz), für die Auswahl des ungünstigsten Zuges. */
        public double fehlt() {
            return Math.max(bedarfStopp - platz, (bedarf - platz) * 0.5);
        }

        /** Durchrutschweg reicht über das Blockende (Anmerkung). */
        public boolean ueberDasEnde() {
            return !durchrutschGefahr && ueberEnde > 0.05;
        }

        public boolean verschoben() {
            return e.bremse() != null && e.bremse() != 0;
        }
    }

    /** Ergebnis je Block und Fahrtrichtung: alle Züge und der ungünstigste. */
    public record Richtung(String block, boolean nachNext, List<Fall> faelle) {
        public Fall schlechtester() {
            return faelle.stream().max(Comparator.comparingDouble(Fall::fehlt)).orElse(null);
        }
    }

    /** Gesamtergebnis der Anlage. */
    public record Ergebnis(double massstab, boolean ab606, Map<String, List<Richtung>> bloecke, List<String> ohneProfil,
                           Blockplan plan, Map<String, Double> global, Map<String, XmlNode> blockKnoten,
                           Map<String, Map<String, Integer>> weichenTempo) {

        /** Weichen auf dem Weg vom Vorblock {@code vor} zur Einfahrt des Blocks, vom Vorblock aus gesehen. */
        public List<WeichenAngabe> weichenAufWeg(String block, Seite einfahrt, Endpunkt vor) {
            return Bremsweg.weichenAufWeg(plan, weichenTempo, global, blockKnoten, block, einfahrt, vor);
        }

        /** Ermäßigte Geschwindigkeit des Vorblocks an seiner Ausfahrt (gilt für Weichen mit „Ermäßigt“). */
        public double ermaessigt(Endpunkt vor) {
            return speed(global, blockKnoten.get(vor.block()), vor.seite().xml, "restricted");
        }

        /** Geschwindigkeit einer Kategorie für ein Blockende (wie in der Rechnung). */
        public double tempo(String block, Seite seite, String art) {
            return speed(global, blockKnoten.get(block), seite == null ? null : seite.xml, art);
        }

        /**
         * Woher eine Geschwindigkeit kommt: aus der Fahrtrichtung des Blocks, aus dem Block, aus den Einstellungen
         * des Programms oder die Vorgabe des Programms.
         */
        public String quelle(String block, Seite seite, String art) {
            XmlNode b = blockKnoten.get(block);
            if (b != null) {
                XmlNode r = seite == null ? null : b.findChild(seite.xml);
                XmlNode rs = r == null ? null : r.findChild("speeds");
                if (rs != null && rs.getAttribute(art) != null) {
                    return Tr.tr("im Block, Richtung „{0}“", seite == Seite.NEXT ? Tr.tr("Nächste") : Tr.tr("Vorherige"));
                }
                for (XmlNode c : b.getChildren()) {
                    if ("speeds".equals(c.getTagName()) && c.getAttribute("state") == null && c.getAttribute(art) != null) {
                        return Tr.tr("im Block");
                    }
                }
            }
            return global.containsKey(art) ? Tr.tr("im Programm (Einstellungen)") : Tr.tr("Vorgabe des Programms");
        }
        public List<Richtung> richtungen(String block) {
            return bloecke.getOrDefault(block, List.of());
        }

        /** Schwerster Befund eines Blocks über beide Richtungen, oder null; Durchrutschgefahr zählt als Hinweis. */
        public Vorpruefung.Art art(String block) {
            Vorpruefung.Art art = null;
            for (Richtung r : richtungen(block)) {
                Fall f = r.schlechtester();
                if (f != null && (f.durchrutschGefahr() || f.stoppVomAnfang())
                        && (art == null || Vorpruefung.Art.HINWEIS.ordinal() < art.ordinal())) {
                    art = Vorpruefung.Art.HINWEIS;
                }
                if (f != null && f.ueberDasEnde() && art == null) {
                    art = Vorpruefung.Art.ANMERKUNG;
                }
                if (f != null && f.art() != null && (art == null || f.art().ordinal() < art.ordinal())) {
                    art = f.art();
                }
            }
            return art;
        }
    }

    private Bremsweg() {
    }

    public static Ergebnis analysiere(XmlNode wurzel) {
        return analysiere(wurzel, null);
    }

    public static Ergebnis analysiere(XmlNode wurzel, String zugName) {
        return analysiere(wurzel, zugName, true);
    }

    /**
     * Wie {@link #analysiere(XmlNode)}, aber nur für einen Zug (Anwender 15.12.2026: Zugauswahl in der
     * Verkehrsleitung). Der Zug wird in jedem Block gerechnet, auch wenn seine Routen den Block nicht nennen.
     * {@code zugName == null}: alle Züge, je Block die Züge seiner Routen (sonst alle), ungünstigster entscheidet.
     * {@code vorwaerts} = Fahrtrichtung des Zugs (Marc, 26.12.2026): Sie bestimmt Offset, Reaktionsverzögerung und
     * Geschwindigkeitsprofil.
     */
    public static Ergebnis analysiere(XmlNode wurzel, String zugName, boolean vorwaerts) {
        Blockplan plan = BlockplanLeser.lies(wurzel);
        XmlNode settings = wurzel.findChild("settings");
        double massstab = settings == null || settings.findChild("scale") == null ? 87
                : zahl(settings.findChild("scale").getTextContent(), 87);
        XmlNode zugEinst = settings == null ? null : settings.findChild("train");
        Map<String, Double> global = speeds(zugEinst == null ? null : zugEinst.findChild("speeds"));
        boolean ab606 = abVersion(wurzel.getAttribute("version"), 6, 0, 6);
        XmlNode ci = wurzel.findChild("control-items");

        Map<String, Lok> loks = new HashMap<>();
        List<String> ohneProfil = new ArrayList<>();
        XmlNode locs = ci == null ? null : ci.findChild("locomotives");
        if (locs != null) {
            for (XmlNode l : locs.getChildren()) {
                if (!"locomotive".equals(l.getTagName()) || l.getAttribute("name") == null) {
                    continue;
                }
                loks.put(l.getAttribute("name"), lok(l));
            }
        }
        Map<String, Double> fzLaenge = new HashMap<>();
        Map<String, XmlNode> fzKnoten = new HashMap<>();
        Map<String, XmlNode> gattungKnoten = new HashMap<>();
        for (String tag : new String[]{"locomotives", "wagons"}) {
            XmlNode n = ci == null ? null : ci.findChild(tag);
            if (n != null) {
                for (XmlNode f : n.getChildren()) {
                    if (f.getAttribute("name") != null) {
                        fzKnoten.put(f.getTagName() + ":" + f.getAttribute("name"), f);
                    }
                    XmlNode ln = f.findChild("length");
                    if (f.getAttribute("name") != null && ln != null && zahl(ln.getTextContent(), 0) > 0) {
                        fzLaenge.put(f.getTagName() + ":" + f.getAttribute("name"), zahl(ln.getTextContent(), 0));
                    }
                }
            }
        }
        Set<String> gattungBahnsteig = new HashSet<>();
        Map<String, Double> gattungLimit = new HashMap<>();
        XmlNode types = ci == null ? null : ci.findChild("train-types");
        if (types != null) {
            for (XmlNode t : types.getChildren()) {
                if (t.getAttribute("name") != null) {
                    gattungKnoten.put(t.getAttribute("name"), t);
                }
                XmlNode sl = t.findChild("speed-limit");
                if (t.getAttribute("name") != null && sl != null) {
                    gattungLimit.put(t.getAttribute("name"), zahl(sl.getAttribute("value"), 0));
                }
                XmlNode opt = t.findChild("options");
                if (t.getAttribute("name") != null && opt != null) {
                    for (XmlNode o : opt.getChildren()) {
                        if ("platform_align".equals(o.getTextContent().trim())) {
                            gattungBahnsteig.add(t.getAttribute("name"));
                        }
                    }
                }
            }
        }
        Map<String, Set<String>> routen = new HashMap<>();
        // Routen ohne „Gattungserlaubnis verwenden“ beachten die Erlaubnis der Zuggattung nicht (Handbuch S. 162;
        // Ludwig, 22.12.2026: G_modern fährt durch Hbf5, obwohl die Gattung GS dort gesperrt ist)
        Map<String, Set<String>> ohneGattung = new HashMap<>();
        Map<String, Set<String>> bahnhofBloecke = new HashMap<>();
        XmlNode sts = ci == null ? null : ci.findChild("stations");
        if (sts != null) {
            for (XmlNode s : sts.getChildren()) {
                if (s.getAttribute("name") != null) {
                    Set<String> b = new LinkedHashSet<>();
                    bloeckeIn(s.findChild("blocks"), b);
                    bahnhofBloecke.put(s.getAttribute("name"), b);
                }
            }
        }
        XmlNode trs = ci == null ? null : ci.findChild("train-routes");
        if (trs != null) {
            for (XmlNode r : trs.getChildren()) {
                if (r.getAttribute("name") != null) {
                    Set<String> b = new LinkedHashSet<>();
                    bloeckeIn(r.findChild("items"), b);
                    routen.put(r.getAttribute("name"), b);
                    if (!"false".equals(r.getAttribute("active")) && !mitGattungserlaubnis(r)) {
                        Set<String> frei = new LinkedHashSet<>(b);
                        bahnhoefeIn(r.findChild("items"), bahnhofBloecke, frei);
                        ohneGattung.put(r.getAttribute("name"), frei);
                    }
                }
            }
        }
        List<Zug> zuege = new ArrayList<>();
        XmlNode trains = ci == null ? null : ci.findChild("trains");
        if (trains != null) {
            for (XmlNode t : trains.getChildren()) {
                if (!"train".equals(t.getTagName()) || "false".equals(t.getAttribute("active"))) {
                    continue;
                }
                XmlNode comp = t.findChild("composition");
                Lok haupt = null;
                boolean hauptRueck = false;
                List<Fahrzeug> fahrzeuge = new ArrayList<>();
                Double zl = 0.0;
                if (comp != null) {
                    for (XmlNode c : comp.getChildren()) {
                        Double fl = "item".equals(c.getTagName()) ? Double.valueOf(zahl(c.getAttribute("length"), 0))
                                : fzLaenge.get(c.getTagName() + ":" + c.getAttribute("name"));
                        zl = zl == null || fl == null || fl <= 0 ? null : zl + fl;
                        boolean rueck = "backward".equals(c.getAttribute("direction"));
                        boolean istLok = "locomotive".equals(c.getTagName());
                        if (istLok || "wagon".equals(c.getTagName()) || "item".equals(c.getTagName())) {
                            String fzName = c.getAttribute("name");
                            fahrzeuge.add(new Fahrzeug(fzName != null ? fzName : Tr.t("Wagenliste", "wagon list"), istLok,
                                    fl == null ? 0 : fl, offsets(fzKnoten.get(c.getTagName() + ":" + fzName)), rueck,
                                    "true".equals(c.getAttribute("detected"))));
                        }
                        if ("locomotive".equals(c.getTagName()) && loks.containsKey(c.getAttribute("name"))
                                && (haupt == null || "true".equals(c.getAttribute("main")))) {
                            haupt = loks.get(c.getAttribute("name"));
                            hauptRueck = rueck;
                        }
                    }
                }
                if (haupt == null) {
                    continue;
                }
                if (!haupt.rechenbar()) {
                    if (!ohneProfil.contains(haupt.name())) {
                        ohneProfil.add(haupt.name());
                    }
                    continue;
                }
                Double limit = haupt.limit();
                XmlNode sl = t.findChild("speed-limit");
                if (sl != null) {
                    limit = min(limit, zahl(sl.getAttribute("value"), 0));
                }
                XmlNode tt = t.findChild("train-type");
                if (tt != null && gattungLimit.containsKey(tt.getAttribute("name"))) {
                    limit = min(limit, gattungLimit.get(tt.getAttribute("name")));
                }
                Set<String> rb = new LinkedHashSet<>();
                Set<String> frei = new LinkedHashSet<>();
                XmlNode rs = t.findChild("routes");
                if (rs != null) {
                    for (XmlNode r : rs.getChildren()) {
                        rb.addAll(routen.getOrDefault(r.getAttribute("name"), Set.of()));
                        frei.addAll(ohneGattung.getOrDefault(r.getAttribute("name"), Set.of()));
                    }
                }
                boolean amBs = tt != null && gattungBahnsteig.contains(tt.getAttribute("name"));
                Set<String> verboten = new LinkedHashSet<>();
                @SuppressWarnings("unchecked")
                Set<String>[] nur = new Set[1];
                erlaubnisLesen(t, verboten, nur);
                if (tt != null) {
                    // Sperren der Gattung gelten nicht für Blöcke, die eine Route ohne die Option anfährt
                    Set<String> gVerboten = new LinkedHashSet<>();
                    @SuppressWarnings("unchecked")
                    Set<String>[] gNur = new Set[1];
                    erlaubnisLesen(gattungKnoten.get(tt.getAttribute("name")), gVerboten, gNur);
                    gVerboten.removeAll(frei);
                    verboten.addAll(gVerboten);
                    if (gNur[0] != null) {
                        gNur[0].addAll(frei);
                        if (nur[0] == null) {
                            nur[0] = gNur[0];
                        } else {
                            nur[0].retainAll(gNur[0]);
                        }
                    }
                }
                if (comp != null) {
                    for (XmlNode c : comp.getChildren()) {
                        erlaubnisLesen(fzKnoten.get(c.getTagName() + ":" + c.getAttribute("name")), verboten, nur);
                    }
                }
                boolean lokVorwaerts = vorwaerts != hauptRueck;
                zuege.add(new Zug(t.getAttribute("name"), haupt.fuer(lokVorwaerts), limit, rb, zl == null || zl <= 0 ? null : zl, amBs,
                        verboten, nur[0], fahrzeuge, vorwaerts, lokVorwaerts));
            }
        }

        // Geschwindigkeiten je Block: Block und Richtung
        Map<String, XmlNode> blockKnoten = new HashMap<>();
        XmlNode blocks = ci == null ? null : ci.findChild("blocks");
        if (blocks != null) {
            for (XmlNode b : blocks.getChildren()) {
                if ("block".equals(b.getTagName()) && b.getAttribute("name") != null) {
                    blockKnoten.put(b.getAttribute("name"), b);
                }
            }
        }

        Map<String, Map<String, Integer>> weichenTempo = new HashMap<>();
        weichen(ci, weichenTempo);
        Map<String, List<Richtung>> ergebnis = new LinkedHashMap<>();
        for (Block b : plan.bloecke().values()) {
            // Drehscheibe, Schiebebühne und Zugmagazin halten mittig: kein Bremsweg (Christoph, 21.12.2026)
            if (b.laenge <= 0 || "turnout".equals(b.typ) || "turntable".equals(b.typ)
                    || "transfer_table".equals(b.typ) || "shift_table".equals(b.typ)) {
                continue;
            }
            List<Richtung> rl = new ArrayList<>();
            for (boolean nachNext : new boolean[]{true, false}) {
                if (!nachNext && "single".equals(b.richtung)) {
                    continue;
                }
                // Halten in dieser Richtung nicht erlaubt: kein Halt, also keine Rechnung (Anwender 17.12.2026)
                if (b.keinHalt[nachNext ? 1 : 0]) {
                    continue;
                }
                Seite einfahrt = nachNext ? Seite.PREV : Seite.NEXT;
                Seite ausfahrt = einfahrt.andere();
                // Vorblöcke an der Einfahrseite; der ungünstigste (schnellste) zählt
                double v = speed(global, null, null, "expected-stop");
                String quelle = Tr.tr("Einstellungen");
                String vorblock = null;
                double best = -1;
                String weichenQuelle = null;
                for (Endpunkt nb : plan.nachbarn(new Endpunkt(b.name, einfahrt))) {
                    XmlNode vk = blockKnoten.get(nb.block());
                    double w = speed(global, vk, nb.seite().xml, "expected-stop");
                    // Weichen auf dem Weg begrenzen die Einfahrt (Handbuch S. 122, Anwender 12.12.2026)
                    WeichenAngabe g = grenze(weichenAufWeg(plan, weichenTempo, global, blockKnoten, b.name, einfahrt, nb));
                    String wq = null;
                    if (g != null && g.kmh() < w - 1e-6) {
                        w = g.kmh();
                        wq = Tr.tr("Weiche {0}, {1}: {2}", g.weiche(), g.lageText(), g.codeText());
                    }
                    if (w > best) {
                        best = w;
                        vorblock = nb.block();
                        weichenQuelle = wq;
                    }
                }
                if (vorblock == null) {
                    // Kein Nachbar an der Einfahrseite (Stumpfgleis): in dieser Richtung fährt kein Zug ein
                    continue;
                }
                {
                    v = best;
                    quelle = weichenQuelle != null ? weichenQuelle : Tr.tr("„Halt erwarten“ in {0}", vorblock);
                }
                double vb = speed(global, blockKnoten.get(b.name), ausfahrt.xml, "brake");
                Double[] p = b.positionen[nachNext ? 1 : 0];
                Double bremse = p == null ? null : p[1];
                Double stopp = p == null ? null : p[2];
                double ein = 0;
                double letzter = -1;
                double[] anfaenge = new double[b.melderListe.size()];
                for (int mi = 0; mi < b.melderListe.size(); mi++) {
                    Melder m = b.melderListe.get(mi);
                    anfaenge[mi] = nachNext ? m.position() : Math.max(0, b.laenge - m.bis());
                }
                if (!b.melderListe.isEmpty()) {
                    double minPos = Double.MAX_VALUE;
                    double maxPos = 0;
                    double maxBis = 0;
                    double minBis = Double.MAX_VALUE;
                    for (Melder m : b.melderListe) {
                        minPos = Math.min(minPos, m.position());
                        maxPos = Math.max(maxPos, m.position());
                        maxBis = Math.max(maxBis, m.bis());
                        minBis = Math.min(minBis, m.bis());
                    }
                    ein = nachNext ? minPos : Math.max(0, b.laenge - maxBis);
                    if (b.melderListe.size() > 1) {
                        letzter = nachNext ? maxPos : Math.max(0, b.laenge - minBis);
                    }
                }
                Melder einMelder = einfahrMelder(b, nachNext);
                String einTyp = einMelder == null ? "occupancy" : einMelder.typ();
                List<Fall> faelle = new ArrayList<>();
                // Ungünstigster Zug: alle Züge, die laut Erlaubnis in den Block dürfen (Lorenz, 20.12.2026), auch ohne
                // Halt laut Route – ein durchfahrender Zug muss bei Rot ebenfalls halten (Ludwig, 22.12.2026). Ein
                // ausgewählter Zug wird immer gerechnet, auch ohne Erlaubnis, damit man ihn testen kann.
                List<Zug> kandidaten = zugName == null
                        ? zuege.stream().filter(z -> z.darf(b.name)).toList()
                        : zuege.stream().filter(z -> z.name().equals(zugName)).toList();
                for (Zug z : kandidaten) {
                    double ve = Math.min(v, z.limit() == null ? v : z.limit());
                    ve = Math.min(ve, z.lok().hoechste());
                    Eingabe e = new Eingabe(b.name, nachNext, b.laenge, ein, bremse, stopp, ve,
                            ve < v - 1e-6 ? Tr.tr("Höchstgeschwindigkeit des Zuges") : quelle, vorblock, vb, letzter,
                            z, z.lok().verzoegerungMs(), z.lok().schritt(), z.lok().reaktion(z.lokVorwaerts()), z.offset(einTyp).cm(),
                            massstab, p == null || p[0] == null ? 0 : Math.max(0, p[0]),
                            bahnsteig(blockKnoten.get(b.name), nachNext), b.melderListe.size() > 1 ? anfaenge : null,
                            b.melderListe.stream().mapToDouble(m -> z.offset(m.typ()).cm()).toArray());
                    faelle.add(rechne(e, z.routenBloecke().contains(b.name)));
                }
                if (!faelle.isEmpty()) {
                    rl.add(new Richtung(b.name, nachNext, faelle));
                }
            }
            if (!rl.isEmpty()) {
                ergebnis.put(b.name, rl);
            }
        }
        return new Ergebnis(massstab, ab606, ergebnis, ohneProfil, plan, global, blockKnoten, weichenTempo);
    }

    /** Rechnet einen Fall; {@code ausRoute} = der Zug fährt den Block laut Route an (sonst nur Anmerkung). */
    public static Fall rechne(Eingabe e, boolean ausRoute) {
        double l = e.laenge();
        double st = e.stopp() == null || e.stopp() == 0 ? l : e.stopp() > 0 ? e.stopp() : l + e.stopp();
        st = Math.max(0, Math.min(l, st));
        double start;
        if (e.bremse() == null || e.bremse() == 0) {
            start = e.ein();
        } else {
            start = e.bremse() > 0 ? e.bremse() : l + e.bremse();
        }
        start = Math.max(0, Math.min(l, start));
        // Das Grenzzeichen liegt am Einfahrende dieser Fahrtrichtung (Handbuch S. 117: Platz am Anfang des Blocks,
        // bevor die Weiche davor freigegeben wird). Es begrenzt nur die nutzbare Länge, nicht das Bremsen.
        // Bahnsteig (Handbuch S. 55, S. 121): Züge mit „Zug am Bahnsteig ausrichten“ halten mit der Zugmitte am
        // Bahnsteigausgang, ganz am Bahnsteig und nie hinter der Stopp-Position. Der Halt liegt dann früher, der
        // Bremsweg wird kürzer.
        Double bsHalt = null;
        boolean laengerAlsBs = false;
        Bahnsteig bs = e.bahnsteig();
        Double zl = e.zug() == null ? null : e.zug().laenge();
        if (bs != null && bs.laenge() > 0 && e.zug() != null && e.zug().amBahnsteig() && zl != null && zl > 0) {
            double vorn;
            if (zl <= bs.laenge()) {
                vorn = Math.max(bs.anfang() + zl, Math.min(bs.ende(), bs.ausgang() + zl / 2));
            } else {
                // Zug länger als der Bahnsteig: Spitze am Bahnsteigende (vermutlich; Handbuch nennt den Fall nicht)
                vorn = bs.ende();
                laengerAlsBs = true;
            }
            bsHalt = Math.max(0, Math.min(st, vorn));
            st = bsHalt;
        }
        boolean hinterGrenze = false;
        double grenzPos = l;
        double platz = Math.max(0, st - start);
        double platz0 = Math.max(0, st - e.ein());
        Lok lok = e.zug().lok();
        double ms = e.massstab();
        double weg = lok.bremsweg(e.v(), ms, e.verzMs(), e.schritt());
        double reak = e.v() / 3.6 * 100 / ms * e.reaktionMs() / 1000;
        double bedarf = weg + reak + e.offset();
        double vb = Math.min(e.vb(), e.v());
        double wegVb = lok.bremsweg(vb, ms, e.verzMs(), e.schritt());
        double reakVb = vb / 3.6 * 100 / ms * e.reaktionMs() / 1000;
        double bedarfStopp = wegVb + reakVb + e.offset();
        double lm = e.letzterVor(st);
        Double platzLetzter = lm >= 0 ? st - lm : null;
        boolean letzterZuKurz = platzLetzter != null && wegVb + reakVb + e.offsetBei(lm) > platzLetzter;
        Vorpruefung.Art art = null;
        Grund grund = null;
        if (bedarfStopp * (1 - varianz()) > platz) {
            art = ausRoute ? Vorpruefung.Art.HINWEIS : Vorpruefung.Art.ANMERKUNG;
            grund = Grund.STOPP;
        } else if (bedarfStopp > platz) {
            art = Vorpruefung.Art.ANMERKUNG;
            grund = Grund.STOPP;
        } else if (bedarf * (1 - varianz()) > platz) {
            art = Vorpruefung.Art.ANMERKUNG;
            grund = Grund.TRAEGHEIT;
        }
        Integer vorschlag = null;
        Integer vorschlagBremse = null;
        if (art != null) {
            double ziel = Math.max(platz, platz0);
            int beste = 0;
            int besteB = 0;
            for (int v = 5; v <= Math.ceil(e.v()); v += 5) {
                double rv = v / 3.6 * 100 / ms * e.reaktionMs() / 1000 + e.offset();
                if (lok.bremsweg(v, ms, e.verzMs(), e.schritt()) + rv <= ziel) {
                    beste = v;
                    besteB = v;
                }
            }
            vorschlag = beste;
            vorschlagBremse = besteB;
        }
        // Durchrutschweg (Anwender 12.12.2026): iTrain schätzt die Position seit dem letzten Rückmelder; mit der
        // Varianz hält der Zug irgendwo zwischen Stopp − d und Stopp + d. Ragt das über das Blockende oder ist keine
        // Stopp-Position gesetzt (Halt am Blockende), besteht Durchrutschgefahr.
        double stW = Math.min(st, grenzPos);
        double lmW = e.letzterVor(stW);
        double korrektur = lmW >= 0 ? lmW : Math.min(e.ein(), stW);
        double th = varianz();
        double durch = th * Math.max(0, stW - korrektur);
        double ueber = Math.max(0, stW + durch - l);
        // Stopp 0 ist ein Hinweis (Anwender: „immer zu knapp“); reicht der Durchrutschweg (Varianz der Strecke seit dem
        // letzten Rückmelder) über das Blockende, ist das eine Anmerkung.
        // Stopp 0, nicht gesetzt oder genau am Blockende (z. B. positiver Wert = Blocklänge, Büro-N-Anlage „Abstell HBf“)
        boolean gefahr = e.stopp() == null || e.stopp() == 0 || l - st < 0.05;
        Integer vorschlagStopp = null;
        if (gefahr || ueber > 0.05) {
            // st + T·(st − k) ≤ l  →  st ≤ (l + T·k) / (1 + T); mindestens 1 cm vor dem Ende
            double stMax = (l + th * korrektur) / (1 + th);
            vorschlagStopp = (int) Math.max(1, Math.ceil(l - stMax - 1e-9));
        }
        return new Fall(e, st, start, platz, platz0, weg, reak, bedarf, wegVb, reakVb, bedarfStopp, platzLetzter,
                art, grund, vorschlag, vorschlagBremse, letzterZuKurz, korrektur, durch, ueber, gefahr, vorschlagStopp,
                hinterGrenze, stW, vMax(lok, e, platz, e.v() * 3 + 50), vMax(lok, e, platz, Math.max(e.vb(), 1) * 3 + 50),
                bsHalt, laengerAlsBs);
    }

    /**
     * Höchste Geschwindigkeit (km/h, ganze Zahl), bei der Bremsweg + Reaktion + Offset noch in {@code platz} passen;
     * zeigt bei großer Reserve, wie viel schneller der Zug sein dürfte (Anwender 12.12.2026).
     */
    static int vMax(Lok lok, Eingabe e, double platz, double obergrenze) {
        int best = 0;
        double hoechste = Math.min(obergrenze, Math.max(lok.hoechste(), 1));
        for (int v = 1; v <= hoechste; v++) {
            double rv = v / 3.6 * 100 / e.massstab() * e.reaktionMs() / 1000 + e.offset();
            if (lok.bremsweg(v, e.massstab(), e.verzMs(), e.schritt()) + rv <= platz) {
                best = v;
            } else {
                break;
            }
        }
        return best;
    }

    // --- Lesen ---------------------------------------------------------------------------------------------------

    /** Bahnsteig der Fahrtrichtung aus dem Block (ohne Attribut side: kein Bahnsteig, wie in {@link Anlage}). */
    static Bahnsteig bahnsteig(XmlNode block, boolean nachNext) {
        XmlNode r = block == null ? null : block.findChild(nachNext ? "next" : "prev");
        XmlNode pos = r == null ? null : r.findChild("positions");
        XmlNode pl = pos == null ? null : pos.findChild("platform");
        if (pl == null || pl.getAttribute("side") == null || pl.getAttribute("side").isEmpty()) {
            return null;
        }
        double len = zahl(pl.getAttribute("length"), 0);
        if (len <= 0) {
            return null;
        }
        String c = pl.getAttribute("center");
        return new Bahnsteig(zahl(pl.getAttribute("start"), 0), len,
                c == null || c.isEmpty() ? null : zahl(c, 0));
    }

    /**
     * Offsets eines Fahrzeugs je Meldertyp, [vorn, hinten] in cm. iTrain lässt den Wert 0 weg. Getrennte Werte für links
     * und rechts: der größere, weil die Seite des Melders oft fehlt.
     */
    private static Map<String, double[]> offsets(XmlNode fahrzeug) {
        Map<String, double[]> l = new HashMap<>();
        if (fahrzeug == null) {
            return l;
        }
        XmlNode fb = fahrzeug.findChild("feedback");
        List<XmlNode> knoten = fb == null ? new ArrayList<>() : new ArrayList<>(fb.getChildren());
        if (fahrzeug.findChild("offset") != null) {
            knoten.add(fahrzeug.findChild("offset"));
        }
        for (XmlNode o : knoten) {
            if ("offset".equals(o.getTagName())) {
                String typ = o.getAttribute("type") == null ? "occupancy" : o.getAttribute("type");
                l.putIfAbsent(typ, new double[]{seitenwert(o, "front"), seitenwert(o, "rear")});
            }
        }
        return l;
    }

    private static double seitenwert(XmlNode o, String seite) {
        return zahl(o.getAttribute(seite), Math.max(zahl(o.getAttribute(seite + "-left"), 0),
                zahl(o.getAttribute(seite + "-right"), 0)));
    }

    private static Lok lok(XmlNode l) {
        TreeMap<Integer, Double> profil = new TreeMap<>();
        XmlNode sc = l.findChild("speed-control");
        if (sc != null) {
            for (XmlNode s : sc.getChildren()) {
                if ("speed".equals(s.getTagName()) && s.getAttribute("step") != null) {
                    String w = s.getAttribute("forward") != null ? s.getAttribute("forward") : s.getAttribute("value");
                    profil.put((int) zahl(s.getAttribute("step"), 0), zahl(w, 0));
                }
            }
        }
        TreeMap<Integer, Double> profilRueck = new TreeMap<>();
        if (sc != null) {
            for (XmlNode s : sc.getChildren()) {
                if ("speed".equals(s.getTagName()) && s.getAttribute("step") != null) {
                    int stufe = (int) zahl(s.getAttribute("step"), 0);
                    profilRueck.put(stufe, zahl(s.getAttribute("backward"), profil.getOrDefault(stufe, 0.0)));
                }
            }
        }
        if (!profil.isEmpty()) {
            profil.put(0, 0.0);
            profilRueck.put(0, 0.0);
        }
        XmlNode dec = l.findChild("deceleration");
        Double verz = dec == null ? null : zahl(dec.getAttribute("delay"), 0);
        if (dec != null && "s".equals(dec.getAttribute("unit"))) {
            verz = verz * 1000;
        }
        int schritt = dec == null ? 1 : (int) Math.max(1, zahl(dec.getAttribute("step"), 1));
        // Reaktionsverzögerung: iTrain schreibt <delay forward backward/> oder bei gleichen Werten <delay value/>
        // (Datei des Anwenders, 19.12.2026: BR 221_N mit value="1000" wurde als 0 ms gelesen)
        XmlNode d = l.findChild("delay");
        double reak = 0;
        double reakRueck = 0;
        if (d != null) {
            double gleich = zahl(d.getAttribute("value"), 0);
            reak = zahl(d.getAttribute("forward"), gleich);
            reakRueck = zahl(d.getAttribute("backward"), d.getAttribute("forward") != null ? reak : gleich);
            if ("s".equals(d.getAttribute("unit"))) {
                reak *= 1000;
                reakRueck *= 1000;
            }
        }
        // Offset der Rückmeldung (Lok > Rückmeldung), hier der für Belegtmelder; alle Typen siehe offsets()
        double[] o = offsets(l).get("occupancy");
        double off = o == null ? 0 : o[0];
        double offHinten = o == null ? 0 : o[1];
        XmlNode sl = l.findChild("speed-limit");
        Double limit = sl == null ? null : zahl(sl.getAttribute("value"), 0);
        // Beschleunigung nur zur Anzeige (geht nicht in die Bremsrechnung ein)
        XmlNode acc = l.findChild("acceleration");
        Double besch = acc == null ? null : zahl(acc.getAttribute("delay"), 0);
        if (acc != null && "s".equals(acc.getAttribute("unit"))) {
            besch = besch * 1000;
        }
        int beschSchritt = acc == null ? 1 : (int) Math.max(1, zahl(acc.getAttribute("step"), 1));
        return new Lok(l.getAttribute("name"), profil, verz, schritt, reak, off, offHinten, o != null,
                limit == null || limit <= 0 ? null : limit, besch, beschSchritt, reakRueck, profilRueck);
    }

    /**
     * Eingetragene Geschwindigkeiten der Weichen (Weiche > Länge + Geschwindigkeit): Name → Zustand → Wert. Wert 1–13
     * = 10–130 km/h, 0 = „Ermäßigt“; ein Zustand ohne Eintrag ist „Freie Fahrt“ (Testdatei des Anwenders
     * „Weiche einzeln“, 12.12.2026). Zwei Formen: &lt;speeds&gt;&lt;speed state value/&gt;…&lt;/speeds&gt; und bei einem
     * Eintrag &lt;speeds count="1" state value/&gt;.
     */
    private static void weichen(XmlNode n, Map<String, Map<String, Integer>> out) {
        if (n == null) {
            return;
        }
        for (XmlNode c : n.getChildren()) {
            if ("turnout".equals(c.getTagName()) && c.getAttribute("name") != null) {
                XmlNode sp = c.findChild("speeds");
                Map<String, Integer> w = new HashMap<>();
                if (sp != null) {
                    if (sp.getAttribute("state") != null && sp.getAttribute("value") != null) {
                        w.put(sp.getAttribute("state"), (int) zahl(sp.getAttribute("value"), 0));
                    }
                    for (XmlNode e : sp.getChildren()) {
                        if (e.getAttribute("state") != null && e.getAttribute("value") != null) {
                            w.put(e.getAttribute("state"), (int) zahl(e.getAttribute("value"), 0));
                        }
                    }
                }
                // Verweise in Routen und Aktionen haben keine Geschwindigkeit: den Eintrag aus dem Zubehör behalten
                out.merge(c.getAttribute("name"), w, (alt, neu) -> alt.isEmpty() ? neu : alt);
            } else if (!"blocks".equals(c.getTagName())) {
                weichen(c, out);
            }
        }
    }

    /**
     * Eine Weiche auf dem Weg in den Block. {@code zustand} = Zustand auf dem Weg ("straight", "branch") oder null,
     * wenn er nicht bestimmbar ist; {@code code} = eingetragener Wert (null = Freie Fahrt); {@code kmh} = Grenze
     * (null = keine). {@code ermaessigt} = Wert für „Ermäßigt“ aus dem Vorblock bzw. den Einstellungen.
     */
    public record WeichenAngabe(String weiche, String zustand, Integer code, Double kmh, double ermaessigt) {
        public String lageText() {
            return zustand == null ? Tr.tr("Lage unbekannt") : "straight".equals(zustand) ? Tr.tr("gerade")
                    : "branch".equals(zustand) ? Tr.tr("Abzweig") : zustand;
        }

        public String codeText() {
            return codeText(code, ermaessigt);
        }

        public static String codeText(Integer code, double ermaessigt) {
            if (code == null) {
                return Tr.tr("Freie Fahrt");
            }
            if (code == 0) {
                return Tr.tr("Ermäßigt") + String.format(java.util.Locale.GERMANY, " (%.0f km/h)", ermaessigt);
            }
            return code + " = " + code * 10;
        }
    }

    /** Grenze eines Werts: null = Freie Fahrt, 0 = Ermäßigt, sonst Wert × 10 km/h. */
    public static Double kmh(Integer code, double ermaessigt) {
        return code == null ? null : code == 0 ? ermaessigt : code * 10.0;
    }

    /** Die Weiche mit der niedrigsten Grenze, oder null. */
    public static WeichenAngabe grenze(List<WeichenAngabe> weg) {
        WeichenAngabe g = null;
        for (WeichenAngabe w : weg) {
            if (w.kmh() != null && (g == null || w.kmh() < g.kmh())) {
                g = w;
            }
        }
        return g;
    }

    static List<WeichenAngabe> weichenAufWeg(Blockplan plan, Map<String, Map<String, Integer>> tempo,
                                              Map<String, Double> global, Map<String, XmlNode> knoten, String block,
                                              Seite einfahrt, Endpunkt vor) {
        List<WeichenAngabe> out = new ArrayList<>();
        Endpunkt hier = new Endpunkt(block, einfahrt);
        Blockplan.Verbindung v = null;
        for (Blockplan.Verbindung x : plan.an(hier)) {
            if (vor.equals(x.gegenueber(hier))) {
                v = x;
                break;
            }
        }
        if (v == null) {
            return out;
        }
        double erm = speed(global, knoten.get(vor.block()), vor.seite().xml, "restricted");
        boolean vomVorblock = v.a().equals(vor);
        int n = v.weichen().size();
        for (int k = 0; k < n; k++) {
            int i = vomVorblock ? k : n - 1 - k;
            String w = v.weichen().get(i);
            Map<String, Integer> codes = tempo.get(w);
            if (codes == null) {
                continue; // keine Weiche (z. B. Relais)
            }
            int lage = v.lage(i);
            boolean zweiLagen = codes.keySet().stream().allMatch(z -> z.equals("straight") || z.equals("branch"));
            String zustand = zweiLagen && lage == 0 ? "straight" : zweiLagen && lage == 1 ? "branch" : null;
            Integer code;
            Double grenze;
            if (zustand != null) {
                code = codes.get(zustand);
                grenze = kmh(code, erm);
            } else {
                // Lage nicht bestimmbar (z. B. Dreiwegweiche, Kreuzungsweiche): keine Grenze, damit die Prüfung mit
                // der höheren Einfahrt rechnet
                code = null;
                grenze = null;
            }
            out.add(new WeichenAngabe(w, zustand, code, grenze, erm));
        }
        return out;
    }

    /** Hat die Route die Option „Gattungserlaubnis verwenden“ (Handbuch S. 162)? */
    private static boolean mitGattungserlaubnis(XmlNode route) {
        XmlNode opt = route.findChild("options");
        if (opt != null) {
            for (XmlNode o : opt.getChildren()) {
                if ("use_type_permissions".equals(o.getTextContent().trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Blöcke der Bahnhöfe, die in den Einträgen einer Route stehen. */
    private static void bahnhoefeIn(XmlNode n, Map<String, Set<String>> bahnhoefe, Set<String> out) {
        if (n == null) {
            return;
        }
        for (XmlNode c : n.getChildren()) {
            if ("station".equals(c.getTagName()) && c.getAttribute("name") != null) {
                out.addAll(bahnhoefe.getOrDefault(c.getAttribute("name"), Set.of()));
            }
            bahnhoefeIn(c, bahnhoefe, out);
        }
    }

    private static void bloeckeIn(XmlNode n, Set<String> out) {
        if (n == null) {
            return;
        }
        for (XmlNode c : n.getChildren()) {
            if ("block".equals(c.getTagName()) && c.getAttribute("name") != null) {
                out.add(c.getAttribute("name"));
            }
            bloeckeIn(c, out);
        }
    }

    private static Map<String, Double> speeds(XmlNode n) {
        Map<String, Double> m = new HashMap<>();
        if (n != null) {
            for (String k : List.of("max", "expected-stop", "restricted", "brake", "station", "shunt")) {
                if (n.getAttribute(k) != null) {
                    m.put(k, zahl(n.getAttribute(k), 0));
                }
            }
        }
        return m;
    }

    /**
     * Geschwindigkeit einer Kategorie: Richtung des Blocks, sonst Block, sonst Einstellungen; höchstens das
     * "Maximum" derselben Stufe.
     */
    static double speed(Map<String, Double> global, XmlNode block, String seite, String art) {
        Map<String, Double> b = new HashMap<>(global);
        if (block != null) {
            for (XmlNode c : block.getChildren()) {
                if ("speeds".equals(c.getTagName()) && c.getAttribute("state") == null) {
                    b.putAll(speeds(c));
                }
            }
            XmlNode r = seite == null ? null : block.findChild(seite);
            if (r != null) {
                XmlNode s = r.findChild("speeds");
                if (s != null) {
                    b.putAll(speeds(s));
                }
            }
        }
        double w = b.getOrDefault(art, art.equals("brake") ? 15.0 : 60.0);
        Double max = b.get("max");
        return max != null && max > 0 ? Math.min(w, max) : w;
    }

    private static Double min(Double a, double b) {
        if (b <= 0) {
            return a;
        }
        return a == null ? b : Math.min(a, b);
    }

    static boolean abVersion(String v, int a, int b, int c) {
        if (v == null) {
            return false;
        }
        String[] t = v.split("[^0-9]+");
        int[] x = new int[3];
        for (int i = 0; i < 3 && i < t.length; i++) {
            try {
                x[i] = Integer.parseInt(t[i]);
            } catch (NumberFormatException ex) {
                return false;
            }
        }
        if (x[0] != a) {
            return x[0] > a;
        }
        if (x[1] != b) {
            return x[1] > b;
        }
        return x[2] >= c;
    }

    static double zahl(String s, double sonst) {
        if (s == null || s.isBlank()) {
            return sonst;
        }
        try {
            return Double.parseDouble(s.trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            return sonst;
        }
    }
}
