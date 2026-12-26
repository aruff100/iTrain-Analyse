package com.example.itrain_analyse;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Blockplan einer iTrain-Anlage: Blöcke mit ihren beiden Enden ("prev"/"next"), die Verbindungen
 * dazwischen (aus den side-block-Bäumen der Blöcke, über Weichen) und die Lage im iTrain-Gleisbild
 * (aus control-items/switchboards). Wird von {@link BlockplanLeser} aus einer .tcdz gebaut und nur
 * gelesen.
 */
public final class Blockplan {

    /** Blockende. PREV/NEXT entsprechen den Elementen &lt;prev&gt;/&lt;next&gt; eines Blocks. */
    public enum Seite {
        PREV("prev"), NEXT("next");

        public final String xml;

        Seite(String xml) {
            this.xml = xml;
        }

        public Seite andere() {
            return this == PREV ? NEXT : PREV;
        }

        public static Seite ausXml(String s) {
            return "prev".equals(s) ? PREV : "next".equals(s) ? NEXT : null;
        }
    }

    public record Endpunkt(String block, Seite seite) {
        @Override
        public String toString() {
            return block + "." + seite.xml;
        }
    }

    /** Verbindung zweier Blockenden über eine Kette von Weichen (kann leer sein). */
    public record Verbindung(Endpunkt a, Endpunkt b, List<String> weichen, List<Integer> lagen) {

        public Verbindung(Endpunkt a, Endpunkt b, List<String> weichen) {
            this(a, b, weichen, List.of());
        }

        /**
         * Lage der i-ten Weiche auf dem Weg von a nach b: Platz des Zweigs im side-block-Baum (0 = erster Zweig,
         * 1 = zweiter; Attribut offset überschreibt), -1 = unbekannt. Bei Weichen mit zwei Lagen ist 0 „gerade“ und
         * 1 „Abzweig“.
         */
        public int lage(int i) {
            return i < lagen.size() ? lagen.get(i) : -1;
        }
        public boolean beruehrt(String block) {
            return a.block().equals(block) || b.block().equals(block);
        }

        public Endpunkt gegenueber(Endpunkt e) {
            return a.equals(e) ? b : b.equals(e) ? a : null;
        }
    }

    /** Lage eines Blocks in einem Gleisbild: Rasterzellen der Strecke und Richtung des Blocksymbols. */
    /**
     * Lage eines Blocks in einem Gleisbild. {@code zellen} ist der durchgehende Hauptstrang (daraus Enden
     * und Blocksymbol), {@code striche} sind die Gleiskacheln als kurze Linienzüge in Rasterkoordinaten
     * (x1, y1, x2, y2, …), so wie iTrain sie im Gleisbild zeichnet.
     */
    /** Ein Blocksymbol im Gleisbild: Bereich in {@code Lage.zellen} und Richtung der Kachel. */
    public record Symbol(int start, int ende, String richtung) {
        public boolean waagerecht() {
            return richtung == null || !("N".equals(richtung) || "S".equals(richtung));
        }
    }

    public record Lage(List<int[]> zellen, int blockStart, int blockEnde, String richtung, List<double[]> striche,
                       List<Symbol> symbole, int[] ersatzPrev, int[] ersatzNext, List<int[]> links, List<Lage> teile) {

        public Lage(List<int[]> zellen, int blockStart, int blockEnde, String richtung, List<double[]> striche,
                    List<Symbol> symbole) {
            this(zellen, blockStart, blockEnde, richtung, striche, symbole, null, null, List.of(), List.of());
        }
        /**
         * Alle Blocksymbole dieses Blocks (iTrain erlaubt mehrere in einem Block, z. B. an beiden Enden
         * einer langen Strecke); mindestens eines.
         */
        public List<Symbol> alleSymbole() {
            return symbole == null || symbole.isEmpty() ? List.of(new Symbol(blockStart, blockEnde, richtung)) : symbole;
        }

        /** Mitte eines Blocksymbols in Rasterkoordinaten. */
        public double[] mitte(Symbol s) {
            int von = Math.max(0, Math.min(zellen.size() - 1, s.start()));
            int bis = Math.max(von, Math.min(zellen.size() - 1, s.ende()));
            int[] a = zellen.get(von);
            int[] b = zellen.get(bis);
            return new double[]{(a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0};
        }

        /** Länge eines Blocksymbols in Rasterzellen (mindestens 3). */
        public int symbolZellen(Symbol s) {
            return Math.max(3, s.ende() - s.start() + 1);
        }

        /** Mitte des Blocksymbols in Rasterkoordinaten. */
        public double[] mitte() {
            int von = Math.max(0, blockStart);
            int bis = Math.max(von, Math.min(zellen.size() - 1, blockEnde));
            int[] a = zellen.get(von);
            int[] b = zellen.get(bis);
            return new double[]{(a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0};
        }

        /** Länge des Blocksymbols in Rasterzellen (mindestens 3). */
        public int symbolZellen() {
            return Math.max(3, blockEnde - blockStart + 1);
        }

        public boolean waagerecht() {
            return richtung == null || !("N".equals(richtung) || "S".equals(richtung));
        }

        /** Erste Zelle der Strecke = Ende "prev", letzte = Ende "next" (Fahrrichtung des Blocks). */
        public int[] ende(Seite s) {
            // Liegt ein Ende an einem Link (Gleisverknüpfung), geht der Block am anderen Teil weiter
            // (Anwender 12.12.2026, Walter BL39: zwei Teile, verbunden über zwei Link-Kreise)
            if (s == Seite.PREV && ersatzPrev != null) {
                return ersatzPrev;
            }
            if (s == Seite.NEXT && ersatzNext != null) {
                return ersatzNext;
            }
            return s == Seite.PREV ? zellen.get(0) : zellen.get(zellen.size() - 1);
        }
    }

    /**
     * Rückmelder in einem Block, in der Reihenfolge der Datei. position = Abstand des Melderbeginns vom
     * Blockende "prev" in cm, laenge in cm (0 = unbekannt), seite = Angabe "side" des Rückmelders
     * (left/center/right oder leer), typ = Rückmeldertyp (occupancy, …).
     */
    public record Melder(String name, double position, double laenge, String seite, String typ) {
        /** Ende des Melders ab Blockende "prev" in cm. */
        public double bis() {
            return position + laenge;
        }

        /**
         * Melder mit eigenem Offset an Lok und Wagen, der nur einen Punkt meldet (Lichtschranke, Reedkontakt,
         * Hallsensor): iTrain kennt dafür nur eine Position, keine Länge (Handbuch S. 115; Marc, 26.12.2026).
         */
        public static boolean punktTyp(String typ) {
            return "light_barrier".equals(typ) || "reed".equals(typ) || "hall".equals(typ);
        }

        /** Ohne Länge gezeichneter Melder: eine Länge haben in iTrain nur Belegtmelder. */
        public boolean punkt() {
            return laenge <= 0 && typ != null && !typ.isBlank() && !"occupancy".equals(typ);
        }

        /** Typ in der Sprache der Oberfläche. */
        public String typText() {
            return typText(typ);
        }

        public static String typText(String typ) {
            return switch (typ == null ? "" : typ) {
                case "light_barrier" -> Tr.t("Lichtschranke", "light barrier");
                case "reed" -> Tr.t("Reedkontakt", "reed contact");
                case "hall" -> Tr.t("Hallsensor", "Hall sensor");
                case "button" -> Tr.t("Taster", "button");
                case "", "occupancy" -> Tr.t("Belegtmelder", "occupancy detector");
                default -> typ;
            };
        }
    }

    public static final class Block {
        public final String name;
        public String typ = "";
        public String richtung = "";
        public double laenge;
        public final List<String> melder = new ArrayList<>();
        public final List<Double> melderPositionen = new ArrayList<>();
        /** Rückmelder mit Lage im Block (siehe {@link Melder}), aufsteigend nach Position. */
        public final List<Melder> melderListe = new ArrayList<>();
        public Double rangierabstand;
        /**
         * Positionen je Fahrtrichtung aus &lt;prev&gt;/&lt;next&gt;/&lt;positions&gt; in cm: {Grenzzeichen, Bremsen,
         * Stopp}; einzelne Werte null, wenn nicht gesetzt. Index 0 = prev, 1 = next.
         */
        public final Double[][] positionen = new Double[2][];
        public String polaritaet = "";
        public String beschreibung = "";
        /** Blockoptionen aus &lt;options&gt; (z. B. hidden, short, electrified; Anwender 17.12.2026). */
        public final Set<String> optionen = new LinkedHashSet<>();
        /** Halten in dieser Fahrtrichtung nicht erlaubt (nostop="true" an &lt;prev&gt;/&lt;next&gt;); Index 0 = prev, 1 = next. */
        public final boolean[] keinHalt = new boolean[2];
        /** Lage je Gleisbild-Titel. */
        public final Map<String, Lage> lagen = new LinkedHashMap<>();

        public Block(String name) {
            this.name = name;
        }

        public int melderAnzahl() {
            return melder.size();
        }
    }

    /** Bahnhof aus control-items/stations: Typ (shadow, passengers …), Gleiswahl und Gleise mit Seite. */
    public record Bahnhof(String name, String typ, String auswahl, Map<String, String> gleise) {
    }

    public static final class Zug {
        public final String name;
        public String gattung = "";
        public double laenge;
        public final List<String> routen = new ArrayList<>();
        /** Zugriffsart der Erlaubnisse ("forbidden"/"allowed") oder null. */
        public String erlaubnisArt;
        public final Set<String> erlaubnisBloecke = new LinkedHashSet<>();

        public Zug(String name) {
            this.name = name;
        }
    }

    final Map<String, Block> bloecke = new LinkedHashMap<>();
    /** Weichenlage je Gleisbild: Titel → Weichenname → Rasterzelle. */
    final Map<String, Map<String, int[]>> weichen = new LinkedHashMap<>();
    final List<String> gleisbilder = new ArrayList<>();
    final Map<String, List<double[]>> freieGleise = new LinkedHashMap<>();
    final Map<String, List<Drehscheibe>> drehscheiben = new LinkedHashMap<>();
    final Map<String, List<double[]>> bruecken = new LinkedHashMap<>();

    /**
     * Drehscheibe im Gleisbild: Mitte und Radius in Rasterzellen, Länge der Anschlussstummel und deren
     * Winkel in Grad (im Uhrzeigersinn, 0° = Osten); {@code enden} = offene Gleisenden rund um die Scheibe
     * (Rasterkoordinaten der Zellkante), die an die Stummel angeschlossen werden.
     */
    public record Drehscheibe(String name, double x, double y, double radius, double stummel, List<Double> winkel,
                              List<double[]> enden, String block) {
    }
    final List<Verbindung> verbindungen = new ArrayList<>();
    final Map<String, Zug> zuege = new LinkedHashMap<>();
    final List<String> hinweise = new ArrayList<>();
    /** Vorhandene Namen je Kategorie (stations, train-routes, actions) mit ihrer Beschreibung. */
    final Map<String, Map<String, String>> namen = new LinkedHashMap<>();

    public Map<String, Block> bloecke() {
        return bloecke;
    }

    public Block block(String name) {
        return bloecke.get(name);
    }

    public List<String> gleisbilder() {
        return gleisbilder;
    }

    /** Brückenkacheln (Attribut "layer"): werden über allen anderen Gleisen gezeichnet. */
    /** Schiebebühnen und Zugmagazine (shift-table) je Gleisbild: {x, y, Breite, Höhe} in Rasterzellen. */
    final Map<String, List<double[]>> schiebebuehnen = new LinkedHashMap<>();
    /** Namen von Relais und Schiebebühnen: stehen in Blockverbindungen, sind aber keine Weichen. */
    final java.util.Set<String> keineWeichen = new java.util.HashSet<>();
    final java.util.Set<String> schiebebuehnenNamen = new java.util.HashSet<>();

    /** Link-Elemente (Gleisverknüpfung) je Block über alle Gleisbilder, und je Gleisbild die ohne Block. */
    final Map<String, Integer> linksJeBlock = new LinkedHashMap<>();
    final Map<String, Integer> linksOhneBlock = new LinkedHashMap<>();

    public Map<String, Integer> linksJeBlock() {
        return linksJeBlock;
    }

    public Map<String, Integer> linksOhneBlock() {
        return linksOhneBlock;
    }

    /** Gezeichnete Bahnsteige (platform-item) je Gleisbild: {x, y, Breite, Höhe} in Rasterzellen. */
    final Map<String, List<double[]>> bahnsteige = new LinkedHashMap<>();

    public List<double[]> bahnsteige(String gleisbild) {
        return bahnsteige.getOrDefault(gleisbild, List.of());
    }

    public List<double[]> schiebebuehnen(String gleisbild) {
        return schiebebuehnen.getOrDefault(gleisbild, List.of());
    }

    public boolean keineWeiche(String name) {
        return keineWeichen.contains(name);
    }

    public boolean schiebebuehne(String name) {
        return schiebebuehnenNamen.contains(name);
    }

    public List<double[]> bruecken(String gleisbild) {
        return bruecken.getOrDefault(gleisbild, List.of());
    }

    public List<Drehscheibe> drehscheiben(String gleisbild) {
        return drehscheiben.getOrDefault(gleisbild, List.of());
    }

    /** Gleisstücke eines Gleisbilds, die zu keinem Block gehören (Weichen, Bögen, Verbindungsgleise). */
    public List<double[]> freieGleise(String gleisbild) {
        return freieGleise.getOrDefault(gleisbild, List.of());
    }

    public Map<String, int[]> weichen(String gleisbild) {
        return weichen.getOrDefault(gleisbild, Map.of());
    }

    public List<Verbindung> verbindungen() {
        return verbindungen;
    }

    public Map<String, Zug> zuege() {
        return zuege;
    }

    /** Hinweise beim Lesen (z. B. Blöcke ohne Gleisbild, einseitige Verbindungen). */
    public List<String> hinweise() {
        return hinweise;
    }

    /** Vorhandene Einträge einer Kategorie (z. B. "actions"): Name → Beschreibung ("" wenn keine). */
    final Map<String, Bahnhof> bahnhoefe = new LinkedHashMap<>();

    public Map<String, Bahnhof> bahnhoefe() {
        return bahnhoefe;
    }

    /** Vorhandener iTrain-Bahnhof, der genau diese Gleise enthält, oder null. */
    public Bahnhof bahnhofMitGleisen(java.util.Collection<String> gleise) {
        Set<String> soll = new java.util.HashSet<>(gleise);
        for (Bahnhof b : bahnhoefe.values()) {
            if (!soll.isEmpty() && b.gleise().keySet().equals(soll)) {
                return b;
            }
        }
        return null;
    }

    public Map<String, String> namen(String kategorie) {
        return namen.getOrDefault(kategorie, Map.of());
    }

    /** Alle Verbindungen, die an diesem Blockende ansetzen. */
    public List<Verbindung> an(Endpunkt e) {
        List<Verbindung> out = new ArrayList<>();
        for (Verbindung v : verbindungen) {
            if (v.a().equals(e) || v.b().equals(e)) {
                out.add(v);
            }
        }
        return out;
    }

    /** Die Blockenden, die von diesem Blockende aus direkt (über Weichen) erreichbar sind. */
    public List<Endpunkt> nachbarn(Endpunkt e) {
        List<Endpunkt> out = new ArrayList<>();
        for (Verbindung v : an(e)) {
            Endpunkt g = v.gegenueber(e);
            if (g != null && !out.contains(g)) {
                out.add(g);
            }
        }
        return out;
    }

    /** Verbindung zwischen zwei Blöcken (egal welche Enden) oder null. */
    public Verbindung zwischen(String a, String b) {
        for (Verbindung v : verbindungen) {
            if ((v.a().block().equals(a) && v.b().block().equals(b))
                    || (v.a().block().equals(b) && v.b().block().equals(a))) {
                return v;
            }
        }
        return null;
    }
}
