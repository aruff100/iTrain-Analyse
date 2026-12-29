package com.example.itrain_analyse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Vorprüfung im Programm (Anwender 18.11.2026, Weg 3, Variante A mit Prüfbericht B als Option): alles aus dem
 * Prüfkatalog des Prompts, was sich nach festen Regeln aus der Projektdatei rechnen lässt. Das Ergebnis geht als
 * {@code Vorpruefung.txt} an die KI (Regel P12 ab Prompt 2.7) und auf Wunsch als PDF an den Anwender
 * ({@link Pruefbericht}). Bewertung und Wortlaut folgen dem Prompt; die KI kann einen Befund mit Begründung anders
 * einstufen. Texte deutsch oder englisch nach der Sprachgruppe des Prompts.
 */
public final class Vorpruefung {

    public enum Art { FEHLER, HINWEIS, ANMERKUNG }

    /** stufe 1–4, 0 = Anmerkungen. */
    public record Befund(int stufe, Art art, String titel, String text, String quelle, boolean vermutlich,
            Tabelle tabelle) {
    }

    public record Tabelle(List<String> kopf, List<List<String>> zeilen) {
    }

    /** Ergebnis: Eingangscheck (Bezeichnung, Wert), Befunde, Sätze "ohne Befund", Zusätze. */
    public record Ergebnis(boolean deutsch, String datei, String version, List<String[]> eingangscheck,
            List<Befund> befunde, List<String> ohneBefund, Tabelle zugtabelle, List<String> zugHinweise,
            Tabelle bahnsteige, List<String> bahnsteigHinweise, int routenGeprueft) {

        public long anzahl(Art art) {
            return befunde.stream().filter(b -> b.art() == art).count();
        }
    }

    public static final String DATEINAME = "Vorpruefung.txt";
    public static final String DATEINAME_EN = "Pre-check.txt";

    private final Anlage a;
    private final boolean de;
    private final List<Befund> befunde = new ArrayList<>();
    private final List<String> ohne = new ArrayList<>();

    /** Schnittstellen vom Typ "demo": Objekte daran brauchen keine Adresse. */
    private final Set<String> demo = new HashSet<>();

    private Vorpruefung(Anlage a, boolean deutsch) {
        this.a = a;
        this.de = deutsch;
        a.schnittstellen.stream().filter(s -> "demo".equals(s.typ())).forEach(s -> demo.add(s.name()));
    }

    private boolean brauchtAdresse(String schnittstelle) {
        return schnittstelle != null && !demo.contains(schnittstelle);
    }

    /** Reaktionsverzögerung (ms): darüber Fehler bzw. Hinweis (Anwender 18.11.2026, Hinweis ab 1500 ms seit 20.11.2026). */
    /** Ausschaltverzögerung (ms): üblicher Bereich laut Handbuch S. 34 (Anwender 21.11.2026). */
    static final int AUS_MIN = 100;
    static final int AUS_MAX = 500;
    static final int REAKTION_FEHLER = 2000;
    static final int REAKTION_HINWEIS = 1500;

    private static String ms(Integer w) {
        return w == null ? "–" : String.valueOf(w);
    }

    public static Ergebnis pruefe(Anlage a, boolean deutsch, boolean zugtabelle, boolean bahnsteige) {
        Vorpruefung v = new Vorpruefung(a, deutsch);
        v.verzoegerungen();
        v.melder();
        v.zubehoer();
        v.bloecke();
        v.pruefungGrundangaben();
        v.fahrzeuge();
        v.signalfelder();
        v.weiterePruefungen();
        v.pruefungenAusKatoAnalyse();
        v.pruefungBooster();
        v.pruefungStoppPositionen();
        v.pruefungMessungen();
        v.pruefungFunktionAmRoutenende();
        v.pruefungGleisbild();
        v.pruefungBahnhoefe();
        v.pruefungFreigabeDurchMelder();
        v.pruefungBlockgrenzen();
        v.pruefungBremswege();
        v.pruefungLinks();
        int routen = v.routen();
        Tabelle zt = null;
        List<String> zh = new ArrayList<>();
        if (zugtabelle) {
            zt = v.zugtabelle(zh);
        }
        Tabelle bt = null;
        List<String> bh = new ArrayList<>();
        if (bahnsteige) {
            bt = v.bahnsteige(bh);
        }
        v.verknuepfeBlockverbindungen();
        v.verknuepfeGruppierung();
        List<Befund> sortiert = new ArrayList<>(v.befunde);
        // je Stufe zuerst die Fehler, dann Hinweise (Forum t=30703: Ralph übersah Fehler Nr. 6 zwischen Hinweisen)
        sortiert.sort(Comparator.comparingInt((Befund b) -> b.stufe() == 0 ? 9 : b.stufe())
                .thenComparingInt(b -> b.art().ordinal()));
        return new Ergebnis(deutsch, a.datei, a.version, v.eingangscheck(), sortiert, v.ohne, zt, zh, bt, bh,
                routen);
    }

    // --- Eingangscheck --------------------------------------------------------------------------------------------

    private List<String[]> eingangscheck() {
        List<String[]> l = new ArrayList<>();
        l.add(new String[] {t("Projektdatei", "Project file"), a.datei + ", iTrain " + a.version + ", "
                + t("Maßstab", "scale") + " 1:" + (a.massstab == null ? "?" : zahl(Anlage.dezimal(a.massstab)))});
        l.add(new String[] {t("Schnittstellen", "Interfaces"), a.schnittstellen.isEmpty() ? "–"
                : a.schnittstellen.stream().map(s -> s.name() + (s.typ() == null || s.typ().isEmpty() ? ""
                        : " (" + s.typ() + ")")).collect(Collectors.joining(", "))});
        long aktiveLoks = a.loks.values().stream().filter(Anlage.Lok::aktiv).count();
        long aktiveZuege = a.zuege.stream().filter(Anlage.Zug::aktiv).count();
        l.add(new String[] {t("Blöcke / Rückmelder / Zubehör", "Blocks / feedbacks / accessories"),
                a.bloecke.size() + " / " + a.melder.size() + " / " + a.zubehoer.size() + " ("
                        + t("davon Signale ", "signals ") + a.signale() + ")"});
        l.add(new String[] {t("Loks / Wagen / Züge", "Locomotives / wagons / trains"),
                a.loks.size() + " (" + t("aktiv ", "active ") + aktiveLoks + ") / " + a.wagen.size() + " / "
                        + a.zuege.size() + " (" + t("aktiv ", "active ") + aktiveZuege + ")"});
        l.add(new String[] {t("Bahnhöfe / Routen / Aktionen", "Stations / routes / actions"),
                a.bahnhoefe.size() + " / " + a.routen.size() + " / " + a.aktionen});
        String sp = a.spurweite == null ? "n" : a.spurweite;
        // Im Klartext: das Kürzel "n" las ein N-Bahner als Spur N (Stefan, 28.12.2026)
        l.add(new String[] {t("Spurweite (Voreinstellung)", "Gauge (default)"), switch (sp) {
            case "n" -> t("Normalspur", "Standard gauge");
            case "m" -> t("Meterspur", "Metre gauge");
            case "e" -> t("Schmalspur (e)", "Narrow gauge (e)");
            default -> sp;
        }});
        return l;
    }

    // --- Rückmelder-Verzögerungen ---------------------------------------------------------------------------------

    private void verzoegerungen() {
        Map<String, Anlage.Schnittstelle> si = new HashMap<>();
        a.schnittstellen.forEach(s -> si.put(s.name(), s));
        Map<List<String>, List<String>> kurz = new LinkedHashMap<>();
        Map<List<String>, List<String>> lang = new LinkedHashMap<>();
        Map<List<String>, List<String>> ein = new LinkedHashMap<>();
        Map<String, Integer> unbekannt = new LinkedHashMap<>();
        boolean einFehlt = false;
        int geprueft = 0;
        for (Anlage.Melder m : a.melder) {
            Anlage.Schnittstelle s = m.schnittstelle() == null ? null : si.get(m.schnittstelle());
            Integer e;
            Integer aus;
            if (m.eigeneVerzoegerung()) {
                e = m.ein();
                aus = m.aus() != null ? m.aus() : (s == null ? null : s.aus());
                einFehlt |= m.ein() == null;
            } else {
                e = s == null ? null : s.ein();
                aus = s == null ? null : s.aus();
                einFehlt |= s != null && s.ein() == null;
            }
            int einWert = e == null ? 0 : e;
            geprueft++;
            List<String> z = List.of(m.schnittstelle() == null ? "–" : m.schnittstelle(),
                    m.eigeneVerzoegerung() ? t("ja", "yes") : t("nein", "no"), String.valueOf(einWert),
                    aus == null ? "?" : String.valueOf(aus));
            if (aus == null) {
                unbekannt.merge(m.schnittstelle() == null ? "–" : m.schnittstelle(), 1, Integer::sum);
            } else if (aus < AUS_MIN) {
                kurz.computeIfAbsent(z, k -> new ArrayList<>()).add(m.name());
            } else if (aus > AUS_MAX) {
                lang.computeIfAbsent(z, k -> new ArrayList<>()).add(m.name());
            }
            if (einWert >= 50) {
                ein.computeIfAbsent(z, k -> new ArrayList<>()).add(m.name());
            }
        }
        List<String> kopf = List.of(t("Schnittstelle", "Interface"), t("eigener Wert", "own value"),
                t("Ein (ms)", "On (ms)"), t("Aus (ms)", "Off (ms)"), t("Anzahl", "Count"),
                t("Rückmelder", "Feedbacks"));
        String ort = t("Handlung: \"Bearbeiten\" > \"Schnittstellen\" > Schnittstelle > \"Allgemein\", Abschnitt \"Rückmeldungen\" "
                + "(nicht \"Zubehör\"); eigener Wert im Rückmelder-Dialog.",
                "Action: \"Edit\" > \"Interfaces\" > interface > \"General\", section \"Feedbacks\" (not \"Accessories\"); "
                        + "own value in the feedback dialog.");
        if (!kurz.isEmpty()) {
            befund(1, Art.FEHLER, t("Ausschaltverzögerung unter 100 ms", "Switch-off delay below 100 ms"),
                    t(anzahl(kurz) + " Rückmelder haben eine Ausschaltverzögerung unter 100 ms. Das Handbuch nennt "
                            + "100–500 ms als übliche Werte (Standard 250 ms); kürzere Werte melden schon bei kurzem "
                            + "Kontaktverlust einen Block frei. ",
                            anzahl(kurz) + " feedbacks have a switch-off delay below 100 ms. The manual gives "
                                    + "100–500 ms as usual values (default 250 ms); shorter values report a block "
                                    + "free even on a brief loss of contact. ") + ort,
                    "S. 34, S. 94", false, new Tabelle(kopf, gruppen(kurz)));
        }
        if (!lang.isEmpty()) {
            befund(2, Art.HINWEIS, t("Ausschaltverzögerung über 500 ms", "Switch-off delay above 500 ms"),
                    t(anzahl(lang) + " Rückmelder haben eine Ausschaltverzögerung über 500 ms. Das Handbuch nennt "
                            + "100–500 ms als übliche Werte (Standard 250 ms); längere Werte geben Blöcke spät frei. ",
                            anzahl(lang) + " feedbacks have a switch-off delay above 500 ms. The manual gives "
                                    + "100–500 ms as usual values (default 250 ms); longer values release blocks "
                                    + "late. ") + ort,
                    "S. 34, S. 94", false, new Tabelle(kopf, gruppen(lang)));
        }
        if (!ein.isEmpty()) {
            befund(2, Art.HINWEIS, t("Einschaltverzögerung ab 50 ms", "Switch-on delay of 50 ms or more"),
                    t(anzahl(ein) + " Rückmelder haben eine Einschaltverzögerung ab 50 ms; sie verzögert das "
                            + "Auslösen von Aktionen. Das Handbuch empfiehlt 0 oder unter 50 ms. ",
                            anzahl(ein) + " feedbacks have a switch-on delay of 50 ms or more; it delays the "
                                    + "triggering of actions. The manual recommends 0 or below 50 ms. ") + ort,
                    "S. 34", false, new Tabelle(kopf, gruppen(ein)));
        }
        if (!unbekannt.isEmpty()) {
            List<String> l = new ArrayList<>();
            unbekannt.forEach((s, n) -> l.add(s + " (" + n + t(" Rückmelder)", " feedbacks)")));
            befund(0, Art.ANMERKUNG, t("Ausschaltverzögerung nicht in der Datei",
                    "Switch-off delay not in the file"),
                    t("Bei diesen Schnittstellen steht keine Ausschaltverzögerung in der Datei; der Wert ist aus "
                            + "der Datei nicht sicher erkennbar (Standard 250 ms): ",
                            "For these interfaces the file contains no switch-off delay; the value cannot be "
                                    + "determined with certainty from the file (default 250 ms): ") + liste(l)
                            + t(". Im Dialog der Schnittstelle, Abschnitt \"Rückmeldungen\", nachsehen.",
                                    ". Check in the interface dialog, section \"Feedbacks\"."),
                    "S. 34", false, null);
        }
        ohne.add(t("Rückmelder-Verzögerungen: " + geprueft + " Rückmelder einzeln geprüft (wirksamer Wert = "
                + "eigener Wert, sonst Wert der Schnittstelle).",
                "Feedback delays: " + geprueft + " feedbacks checked individually (effective value = own value, "
                        + "otherwise the interface value).")
                + (einFehlt ? t(" Wo die Einschaltverzögerung in der Datei fehlt, gilt 0 ms (iTrain schreibt 0 "
                        + "nicht in jede Datei; Handbuch S. 34). Kein Befund.",
                        " Where the switch-on delay is missing in the file, it is 0 ms (iTrain does not write 0 "
                                + "into every file; manual p. 34). No finding.") : ""));
    }

    private static int anzahl(Map<List<String>, List<String>> m) {
        return m.values().stream().mapToInt(List::size).sum();
    }

    /** Gleiche Werte zusammenfassen: Werte, Anzahl, Namen der Rückmelder. */
    private static List<List<String>> gruppen(Map<List<String>, List<String>> m) {
        List<List<String>> z = new ArrayList<>();
        m.forEach((werte, namen) -> {
            List<String> zeile = new ArrayList<>(werte);
            zeile.add(String.valueOf(namen.size()));
            zeile.add(liste(namen));
            z.add(zeile);
        });
        return z;
    }

    // --- Rückmelder -----------------------------------------------------------------------------------------------

    private void melder() {
        List<String> ohneAdresse = new ArrayList<>();
        List<String> sonstigeOhneAdresse = new ArrayList<>();
        Map<String, List<String>> adressen = new LinkedHashMap<>();
        for (Anlage.Melder m : a.melder) {
            if (m.adresse() == null) {
                if (brauchtAdresse(m.schnittstelle())) {
                    // Tasten und Sensoren ohne Adresse werden oft nur von Aktionen gesetzt
                    (m.typ() == null || m.typ().equals("occupancy") ? ohneAdresse : sonstigeOhneAdresse)
                            .add(m.typ() == null || m.typ().equals("occupancy") ? m.name()
                                    : m.name() + " (" + m.typ() + ")");
                }
            } else {
                adressen.computeIfAbsent(m.schnittstelle() + " | " + m.adresse(), k -> new ArrayList<>())
                        .add(m.name());
            }
        }
        if (!ohneAdresse.isEmpty()) {
            befund(2, Art.HINWEIS, t("Rückmelder ohne Adresse", "Feedbacks without address"),
                    t(ohneAdresse.size() + " Rückmelder haben eine Schnittstelle, aber keine Adresse: ",
                            ohneAdresse.size() + " feedbacks have an interface but no address: ")
                            + liste(ohneAdresse) + ".", "S. 93", false, null);
        }
        if (!sonstigeOhneAdresse.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Tasten und Sensoren ohne Adresse", "Buttons and sensors without address"),
                    t("Diese Rückmelder sind keine Belegtmelder und haben keine Adresse. Werden sie nur von Aktionen "
                            + "gesetzt, ist das richtig; gibt es sie auf der Anlage, die Adresse eintragen: ",
                            "These feedbacks are not occupancy feedbacks and have no address. If they are only set by "
                                    + "actions, that is correct; if they exist on the layout, enter the address: ")
                            + liste(sonstigeOhneAdresse) + ".", "S. 93", false, null);
        }
        doppelt(adressen, 2, t("Doppelte Rückmelder-Adressen", "Duplicate feedback addresses"),
                t("Rückmelder", "Feedbacks"), "S. 93");
        // Typ der Blockmelder
        Map<String, Anlage.Melder> mi = new HashMap<>();
        a.melder.forEach(m -> mi.put(m.name(), m));
        List<String> falscherTyp = new ArrayList<>();
        Set<String> imBlock = new HashSet<>();
        Map<String, List<String>> bloeckeJeMelder = new LinkedHashMap<>();
        for (Anlage.Block b : a.bloecke.values()) {
            for (Anlage.BlockMelder bm : b.melder()) {
                imBlock.add(bm.name());
                List<String> bl = bloeckeJeMelder.computeIfAbsent(bm.name(), k -> new ArrayList<>());
                if (!bl.contains(b.name())) {
                    bl.add(b.name());
                }
                Anlage.Melder m = mi.get(bm.name());
                if (m != null && m.typ() != null && !m.typ().equals("occupancy")
                        // Lichtschranke, Reedkontakt und Hallsensor sind im Block vorgesehen (Marc, 26.12.2026)
                        && !Blockplan.Melder.punktTyp(m.typ())) {
                    falscherTyp.add(bm.name() + " (" + b.name() + ", " + m.typ() + ")");
                }
            }
        }
        if (!falscherTyp.isEmpty()) {
            befund(2, Art.HINWEIS, t("Blockmelder ist kein Belegtmelder", "Block feedback is not an occupancy type"),
                    t("Diese Rückmelder stehen in einem Block, sind aber nicht vom Typ Belegtmelder: ",
                            "These feedbacks are assigned to a block but are not of the occupancy type: ")
                            + liste(falscherTyp) + ".", "S. 93, S. 115", false, null);
        }
        // Nur iTrain 5: Melder-Tutorial von Norbert B. (Forum, "Tutorials und Anleitungen"); für 6 nicht mehr
        // maßgeblich (Anwender 20.11.2026).
        if (a.version != null && a.version.startsWith("5")) {
            List<String> nurPunkt = new ArrayList<>();
            for (Anlage.Block b : a.bloecke.values()) {
                if (!b.aktiv() || b.melder().isEmpty()) {
                    continue;
                }
                boolean belegt = b.melder().stream().map(bm -> mi.get(bm.name()))
                        .anyMatch(m -> m == null || m.typ() == null || m.typ().equals("occupancy"));
                if (!belegt) {
                    nurPunkt.add(b.name());
                }
            }
            if (!nurPunkt.isEmpty()) {
                befund(2, Art.HINWEIS, t("Blöcke nur mit Punktmeldern", "Blocks with point feedbacks only"),
                        t("In diesen Blöcken gibt es keinen Belegtmelder. Punktmelder (Reed, Hall, Lichtschranke) "
                                + "melden nur \"ich bin hier\"; ein abgekuppelter Wagen oder ein außerhalb liegen "
                                + "gebliebener Zug wird nicht erkannt. Punktmelder nur zusätzlich zu einem Belegtmelder "
                                + "einsetzen: ", "These blocks have no occupancy feedback. Point feedbacks (reed, "
                                + "Hall, light barrier) only report \"I am here\"; an uncoupled wagon or a train "
                                + "stopped elsewhere is not detected. Use point feedbacks only in addition to an "
                                + "occupancy feedback: ") + liste(nurPunkt) + ".",
                        t("Tutorial \"Melder in iTrain\" (Norbert B., iTrain 5)",
                                "Tutorial \"Melder in iTrain\" (Norbert B., iTrain 5)"), false, null);
            }
        }
        List<String> freieBelegtmelder = a.melder.stream()
                .filter(m -> !imBlock.contains(m.name()) && !a.zubehoerMelder.contains(m.name())
                        && (m.typ() == null || m.typ().equals("occupancy")))
                .map(Anlage.Melder::name).toList();
        List<List<String>> mehrfach = new ArrayList<>();
        bloeckeJeMelder.forEach((m, bl) -> {
            if (bl.size() > 1) {
                mehrfach.add(List.of(m, String.join(", ", bl)));
            }
        });
        if (!mehrfach.isEmpty()) {
            befund(2, Art.FEHLER, t("Rückmelder in mehreren Blöcken", "Feedback in several blocks"),
                    t("Diese Rückmelder sind mehreren Blöcken zugeordnet. Wird der Rückmelder belegt, melden alle "
                            + "diese Blöcke belegt, und iTrain kann den Zug nicht eindeutig zuordnen. Vermutlich ist "
                            + "in einem der Blöcke der falsche Rückmelder eingetragen.",
                            "These feedbacks are assigned to several blocks. When the feedback is occupied, all "
                                    + "these blocks report occupied and iTrain cannot place the train. Probably the "
                                    + "wrong feedback is entered in one of the blocks.")
                            + (freieBelegtmelder.isEmpty() ? ""
                                    : t(" Keinem Block zugeordnete Belegtmelder (vielleicht der gemeinte): ",
                                            " Occupancy feedbacks not assigned to any block (perhaps the intended "
                                                    + "one): ") + liste(freieBelegtmelder) + "."),
                    "S. 115", false, new Tabelle(List.of(t("Rückmelder", "Feedback"), t("Blöcke", "Blocks")),
                            mehrfach));
        }
        long ohneBlock = a.melder.stream().filter(m -> !imBlock.contains(m.name())).count();
        ohne.add(t("Rückmelder: Adressen und doppelte Adressen je Schnittstelle geprüft; " + ohneBlock
                + " Rückmelder ohne Block (kein Fehler bei Rückmeldern, die nicht vom Typ Belegtmelder sind, z. B. "
                + "Taste oder Sonstige, und bei Rückmeldern, die beim Zubehör eingetragen sind, z. B. Endposition "
                + "einer Drehscheibe)"
                + (freieBelegtmelder.isEmpty() ? "" : ", davon Belegtmelder: " + liste(freieBelegtmelder)) + ".",
                "Feedbacks: addresses and duplicate addresses per interface checked; " + ohneBlock
                        + " feedbacks without block (no error for feedbacks that are not of type occupancy, e.g. "
                        + "button or other, and for feedbacks entered at an accessory, e.g. end position of a "
                        + "turntable)"
                        + (freieBelegtmelder.isEmpty() ? "" : ", of which occupancy feedbacks: "
                                + liste(freieBelegtmelder)) + "."));
    }

    // --- Zubehör --------------------------------------------------------------------------------------------------

    private void zubehoer() {
        List<String> ohneAdresse = new ArrayList<>();
        List<String> relaisOhneAdresse = new ArrayList<>();
        List<String> handweichen = new ArrayList<>();
        Map<String, List<String>> adressen = new LinkedHashMap<>();
        Map<String, List<String>> haelften = new HashMap<>();
        Set<String> doppeltErlaubt = new HashSet<>();
        for (Anlage.Zubehoer z : a.zubehoer) {
            if (z.adresse() == null) {
                if (z.schnittstelle() == null) {
                    if (z.art().equals("turnout")) {
                        handweichen.add(z.name());
                    }
                } else if (brauchtAdresse(z.schnittstelle()) && !z.art().equals("signal")
                        && !z.art().equals("aspect") && !z.datei() && !"cross-fixed".equals(z.typ())) {
                    // Sound mit Audiodatei und feste Kreuzung brauchen nie eine Adresse; die Schnittstelle trägt
                    // iTrain bei jedem Objekt selbst ein (LudwigR, Forum 20.11.2026).
                    // Relais ohne Adresse sind meist Merker für Aktionen (Anwender 20.11.2026)
                    (z.art().equals("relay") ? relaisOhneAdresse : ohneAdresse).add(z.name() + " (" + z.art() + ")");
                }
            } else {
                String k = z.schnittstelle() + " | " + z.adresse();
                adressen.computeIfAbsent(k, x -> new ArrayList<>()).add(z.name() + " (" + z.art()
                        + (z.haelfte() == null ? "" : ", " + z.haelfte()) + ")");
                haelften.computeIfAbsent(k, x -> new ArrayList<>()).add(z.haelfte());
                // Option "Doppelte Adresse erlaubt" gesetzt: Doppelbelegung ist gewollt (Anwender 20.11.2026)
                if (z.optionen().contains("addr_duplicate")) {
                    doppeltErlaubt.add(k);
                }
            }
        }
        doppeltErlaubt.forEach(adressen::remove);
        // Halbe DCC-Adressen: <interface connected="red|green"> belegt nur diesen Ausgang der Adresse (Feld
        // „Angeschlossen“). Zwei Objekte auf verschiedenen Hälften sind keine Doppelbelegung (Forum t=30438,
        // WalterHz, an seiner Datei geprüft). Ohne Angabe gilt die ganze Adresse.
        adressen.keySet().removeIf(k -> {
            List<String> l = haelften.get(k);
            for (int i = 0; i < l.size(); i++) {
                for (int j = i + 1; j < l.size(); j++) {
                    String x = l.get(i), y = l.get(j);
                    if (x == null || y == null || x.equals(y)) {
                        return false;
                    }
                }
            }
            return l.size() > 1;
        });
        if (!relaisOhneAdresse.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Relais ohne Adresse", "Relays without address"),
                    t(relaisOhneAdresse.size() + " Relais haben eine Schnittstelle, aber keine Adresse. Meist sind "
                            + "das Merker für Aktionen; virtuelle Objekte brauchen keine Adresse: ",
                            relaisOhneAdresse.size() + " relays have an interface but no address. Usually these are "
                                    + "flags for actions; virtual objects need no address: ")
                            + liste(relaisOhneAdresse) + ".", "S. 95", false, null);
        }
        if (!ohneAdresse.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Zubehör ohne Adresse", "Accessories without address"),
                    t("Zubehör braucht nur dann eine Adresse, wenn es Hardware auf der Anlage schaltet. Die "
                            + "Schnittstelle trägt iTrain bei jedem Objekt selbst ein. Gibt es diese Objekte auf der "
                            + "Anlage, die Adresse eintragen: ",
                            "Accessories only need an address if they switch hardware on the layout. iTrain enters "
                                    + "the interface for every object itself. If these objects exist on the layout, "
                                    + "enter the address: ") + liste(ohneAdresse) + ".", "S. 95", false, null);
        }
        if (!handweichen.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Weichen ohne Schnittstelle", "Turnouts without interface"),
                    t("Diese Weichen haben weder Schnittstelle noch Adresse (Handweichen?): ",
                            "These turnouts have neither interface nor address (manual turnouts?): ")
                            + liste(handweichen) + t(". Bei Handweichen die Optionen dafür prüfen.",
                                    ". For manual turnouts check the options for them."), "S. 95", true, null);
        }
        doppelt(adressen, 4, t("Doppelte Zubehör-Adressen", "Duplicate accessory addresses"),
                t("Zubehör", "Accessories"), "S. 95, S. 99");
        // Blockmelder als Weichen-Belegtmelder: in der Datei nicht sicher zuordenbar, bleibt bei der KI.
    }

    private void doppelt(Map<String, List<String>> adressen, int stufe, String titel, String was, String quelle) {
        List<List<String>> z = new ArrayList<>();
        adressen.forEach((k, v) -> {
            if (v.size() > 1) {
                String[] t = k.split(" \\| ", 2);
                z.add(List.of(t[0].equals("null") ? "–" : t[0], t[1], String.join(", ", v)));
            }
        });
        if (!z.isEmpty()) {
            befund(stufe, Art.HINWEIS, titel, t(z.size() + " Adressen sind je Schnittstelle mehrfach vergeben. "
                    + "Das kann gewollt sein (z. B. Vorsignal mit derselben Decoderadresse wie das Hauptsignal, "
                    + "Handbuch S. 99, oder mehrere Objekte an einem Ausgang); sonst Adresse korrigieren.",
                    z.size() + " addresses are used more than once per interface. This may be intended (e.g. a "
                            + "distant signal with the same decoder address as the home signal, manual p. 99, or "
                            + "several objects on one output); otherwise correct the address."), quelle, false,
                    new Tabelle(List.of(t("Schnittstelle", "Interface"), t("Adresse", "Address"), was), z));
        }
    }

    // --- Blöcke ---------------------------------------------------------------------------------------------------

    private void bloecke() {
        List<String> ohneLaenge = new ArrayList<>();
        List<Double> laengen = a.bloecke.values().stream().map(Anlage.Block::laenge)
                .filter(l -> l != null && l > 0).sorted().toList();
        double median = laengen.isEmpty() ? 0 : laengen.get(laengen.size() / 2);
        List<String> ausreisser = new ArrayList<>();
        List<List<String>> summen = new ArrayList<>();
        List<String> positionen = new ArrayList<>();
        List<List<String>> einseitig = new ArrayList<>();
        List<List<String>> selbst = new ArrayList<>();
        List<String> unbekannt = new ArrayList<>();
        List<String> haltepunkte = new ArrayList<>();
        List<String> bahnsteigTyp = new ArrayList<>();
        Map<String, Anlage.Melder> mi = new HashMap<>();
        a.melder.forEach(m -> mi.put(m.name(), m));
        for (Anlage.Block b : a.bloecke.values()) {
            Double l = b.laenge();
            // Typ "Weiche": Blockausgang versorgt nur eine Weiche (Dinamo), Länge ohne Bedeutung (Handbuch S. 111)
            boolean weichenblock = "turnout".equals(b.typ());
            if (l == null || l <= 0) {
                if (!weichenblock) {
                    ohneLaenge.add(b.name());
                }
            } else if (median > 0 && l >= 10 * median && l >= 500) {
                ausreisser.add(b.name() + " (" + zahl(l) + " cm)");
            }
            // Summe der Melderlängen. Das Handbuch verlangt keine gleiche Summe: Kurze Belegtabschnitte oder
            // Kontaktgleise in einem langen Block sind zulässig (S. 115–116). Die gleiche Summe ist nur nötig,
            // damit "Ausfüllen" bei drei und mehr Meldern die Positionen einträgt (S. 115; Forum 06.12.2026).
            // Befund daher nur, wenn die Melder zusammen länger sind als der Block, oder wenn bei drei und mehr
            // Meldern Positionen fehlen und die Summe nicht passt.
            // Übergabeblock (Typ "handover", Handbuch S. 111): Jede Seite meldet denselben Abschnitt mit eigenem
            // Melder, die Längen überlappen (Forum t=30438, WalterHz). Ebenso Melder an verschiedenen Schnittstellen.
            long schnittstellen = b.melder().stream().map(bm -> mi.get(bm.name()))
                    .filter(m -> m != null && m.schnittstelle() != null).map(Anlage.Melder::schnittstelle)
                    .distinct().count();
            boolean uebergabe = "handover".equals(b.typ()) || schnittstellen > 1;
            if (l != null && l > 0 && !b.melder().isEmpty() && !weichenblock && !uebergabe) {
                double summe = 0;
                boolean alle = true;
                boolean ohnePosition = false;
                for (Anlage.BlockMelder bm : b.melder()) {
                    Anlage.Melder m = mi.get(bm.name());
                    if (m != null && m.laenge() == null && Blockplan.Melder.punktTyp(m.typ())) {
                        // Punktmelder haben keine Länge
                    } else if (m == null || m.laenge() == null) {
                        alle = false;
                    } else {
                        summe += m.laenge();
                    }
                    if (bm.position() == null) {
                        ohnePosition = true;
                    }
                }
                boolean zuLang = summe > l + 1.0;
                boolean ausfuellenNichtMoeglich = b.melder().size() > 2 && ohnePosition && Math.abs(summe - l) > 1.0;
                if (alle && (zuLang || ausfuellenNichtMoeglich)) {
                    summen.add(List.of(b.name(), zahl(l), zahl(summe), b.melder().stream()
                            .map(Anlage.BlockMelder::name).collect(Collectors.joining(", "))));
                }
                if (b.melder().size() > 1) {
                    for (Anlage.BlockMelder bm : b.melder()) {
                        if (bm.position() == null) {
                            positionen.add(b.name() + ": " + bm.name() + " " + t("ohne Position", "without position"));
                        } else if (bm.position() > l + 0.5) {
                            positionen.add(b.name() + ": " + bm.name() + " " + t("bei", "at") + " "
                                    + zahl(bm.position()) + " cm > " + zahl(l) + " cm");
                        }
                    }
                }
            }
            for (Anlage.Richtung r : List.of(b.prev(), b.next())) {
                for (Anlage.Nachbar n : r.nachbarn()) {
                    Anlage.Block nb = a.bloecke.get(n.block());
                    if (nb == null) {
                        unbekannt.add(b.name() + " (" + r.seite() + ") → " + n.block());
                        continue;
                    }
                    if (n.block().equals(b.name())) {
                        // Nur ein Oval aus einem einzigen Block ist an beiden Enden mit sich selbst verbunden
                        boolean oval = n.seite() != null && !n.seite().equals(r.seite())
                                && List.of(b.prev(), b.next()).stream().allMatch(x -> x.nachbarn().stream()
                                        .anyMatch(y -> y.block().equals(b.name())));
                        if (!oval) {
                            selbst.add(List.of(b.name(), seite(r.seite())));
                        }
                        continue;
                    }
                    boolean zurueck = false;
                    for (Anlage.Richtung nr : List.of(nb.prev(), nb.next())) {
                        if ((n.seite() == null || n.seite().equals("both") || n.seite().equals(nr.seite()))
                                && nr.nachbarn().stream().anyMatch(x -> x.block().equals(b.name()))) {
                            zurueck = true;
                        }
                    }
                    if (!zurueck) {
                        einseitig.add(List.of(b.name(), seite(r.seite()), n.block()
                                + (n.seite() == null ? t(" (ohne Seite)", " (no side)") : " (" + seite(n.seite()) + ")"),
                                n.seite() == null || n.seite().equals("both")
                                        ? t(n.block() + " nennt " + b.name() + " in keiner Richtung",
                                                n.block() + " does not name " + b.name() + " in any direction")
                                        : t(n.block() + " nennt " + b.name() + " in Richtung " + seite(n.seite())
                                                + " nicht", n.block() + " does not name " + b.name()
                                                        + " in direction " + seite(n.seite()))));
                    }
                }
                if (l != null && l > 0) {
                    if (r.stopp() != null && Math.abs(r.stopp()) > l + 0.5) {
                        haltepunkte.add(b.name() + " " + seite(r.seite()) + ": " + t("Stopp", "stop") + " "
                                + zahl(r.stopp()) + " cm, " + t("Block", "block") + " " + zahl(l) + " cm");
                    }
                    if (r.grenzzeichen() != null && r.grenzzeichen() > l + 0.5) {
                        haltepunkte.add(b.name() + " " + seite(r.seite()) + ": " + t("Grenzzeichen", "clearance")
                                + " " + zahl(r.grenzzeichen()) + " cm, " + t("Block", "block") + " " + zahl(l)
                                + " cm");
                    }
                }
                if (r.bahnsteig() != null && !"station".equals(b.typ())) {
                    bahnsteigTyp.add(b.name() + " (" + (b.typ() == null ? "free" : b.typ()) + ")");
                }
            }
        }
        if (!ohneLaenge.isEmpty()) {
            befund(2, Art.HINWEIS, t("Blöcke ohne Länge", "Blocks without length"),
                    t(ohneLaenge.size() + " Blöcke haben keine Länge: ", ohneLaenge.size()
                            + " blocks have no length: ") + liste(ohneLaenge) + ".", "S. 115", false, null);
        }
        if (!ausreisser.isEmpty()) {
            befund(2, Art.HINWEIS, t("Ungewöhnlich lange Blöcke", "Unusually long blocks"),
                    t("Diese Blöcke sind mindestens zehnmal so lang wie der typische Block der Anlage ("
                            + zahl(median) + " cm), vermutlich ein Tippfehler: ",
                            "These blocks are at least ten times as long as the typical block of the layout ("
                                    + zahl(median) + " cm), probably a typo: ") + liste(ausreisser) + ".",
                    "S. 115", true, null);
        }
        if (!summen.isEmpty()) {
            befund(2, Art.HINWEIS, t("Melderlängen passen nicht zur Blocklänge",
                    "Feedback lengths do not match the block length"),
                    t("Bei " + summen.size() + " Blöcken sind die Rückmelder zusammen länger als der Block, oder "
                            + "bei drei und mehr Rückmeldern fehlen Positionen und die Summe der Melderlängen passt "
                            + "nicht zur Blocklänge; dann trägt „Ausfüllen“ die Positionen nicht ein. Kürzere "
                            + "Belegtabschnitte oder Kontaktgleise in einem längeren Block sind kein Befund. Bei "
                            + "Kontaktgleisen mit nicht gemeldeten Abschnitten dazwischen (oft 3-Leiter) die Positionen "
                            + "von Hand eintragen; „Ausfüllen“ geht dort nicht. „Automatisches Ausfüllen“ der "
                            + "Blockeinstellungen ist davon nicht betroffen.",
                            "For " + summen.size() + " blocks the feedbacks together are longer than the block, or "
                                    + "with three or more feedbacks positions are missing and the sum of the feedback "
                                    + "lengths does not match the block length; then “Fill” does not enter the "
                                    + "positions. Shorter occupancy sections or contact tracks in a longer block are "
                                    + "not a finding. With contact tracks and unreported sections between them (often "
                                    + "3-rail) enter the positions by hand; “Fill” does not work there. “Automatic "
                                    + "fill” of the block settings is not affected."), "S. 115–116", false,
                    new Tabelle(List.of(t("Block", "Block"), t("Block (cm)", "Block (cm)"),
                            t("Summe Melder (cm)", "Sum feedbacks (cm)"), t("Rückmelder", "Feedbacks")), summen));
        }
        if (!positionen.isEmpty()) {
            befund(2, Art.HINWEIS, t("Melderpositionen", "Feedback positions"),
                    t("In Blöcken mit mehreren Rückmeldern fehlt die Position oder liegt hinter dem Blockende: ",
                            "In blocks with several feedbacks the position is missing or lies beyond the block "
                                    + "end: ") + liste(positionen) + ".", "S. 115–116", false, null);
        }
        if (!unbekannt.isEmpty()) {
            befund(2, Art.HINWEIS, t("Nachbarblock existiert nicht", "Neighbouring block does not exist"),
                    t("Diese Blockverbindungen nennen einen Block, den es nicht gibt: ",
                            "These block connections name a block that does not exist: ") + liste(unbekannt) + ".",
                    "S. 120", false, null);
        }
        if (!selbst.isEmpty()) {
            befund(1, Art.FEHLER, t("Block mit sich selbst verbunden", "Block connected to itself"),
                    t("Diese Blöcke nennen auf einer Seite sich selbst als Nachbarblock. Züge finden über diese Seite "
                            + "keinen Weg weiter. Meist besteht der Block im Gleisbild aus mehreren Teilen, und ein "
                            + "Gleisstück dazwischen gehört nicht zur Blockgruppe, oder die Teile kreuzen ein anderes "
                            + "Gleis in einem Bogen. Handlung: Kreuzt der Block ein anderes Gleis im Bogen, die "
                            + "Kreuzung gerade zeichnen (im Forum bestätigt). Sonst im Gleisbildeditor das "
                            + "Blocksymbol auswählen, dann die fehlenden Gleisstücke auswählen und „G“ drücken. Danach "
                            + "„Automatisches Ausfüllen“ und „Verknüpfen“.",
                            "These blocks name themselves as the neighbouring block on one side. Trains find no way on "
                                    + "over this side. Usually the block consists of several parts in the track plan "
                                    + "and a track between them does not belong to the block group, or the parts "
                                    + "cross another track in a curve. Action: if the block crosses another track in "
                                    + "a curve, draw the crossing straight (confirmed in the forum). Otherwise in the "
                                    + "track plan editor select the block symbol, then the missing tracks and press "
                                    + "“G”. Then use “Automatic fill” and “Connect”."), "S. 107, S. 120–121", false,
                    new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction")), selbst));
        }
        if (!einseitig.isEmpty()) {
            befund(2, Art.HINWEIS, t("Blockverbindung nur in einer Richtung", "Block connection in one direction only"),
                    t("Ein Block nennt in einer Richtung einen Nachbarblock, der Nachbarblock nennt ihn aber nicht "
                            + "zurück. Meist fehlt die Verbindung auf einer Seite oder führt zum falschen Block. Bei "
                            + "Drehscheiben vermutlich ohne Bedeutung. Routen über diese Verbindung sind dann nicht "
                            + "möglich. Handlung: im Gleisbildeditor „Verknüpfen“ (Magnet) und danach in beiden "
                            + "Blöcken „Automatisches Ausfüllen“.",
                            "A block names a neighbouring block in one direction, but the neighbour does not name it "
                                    + "back. Usually the connection is missing on one side or leads to the wrong "
                                    + "block. Probably irrelevant for turntables. Routes over this connection are then "
                                    + "not possible. Action: “Connect” (magnet) in the track plan editor, then "
                                    + "“Automatic fill” in both blocks."), "S. 120", true,
                    new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction"),
                            t("nennt als Nachbarn", "names as neighbour"), t("Gegenseite", "Other side")),
                            einseitig));
        } else {
            ohne.add(t("Blockverbindungen: alle in beiden Richtungen stimmig.",
                    "Block connections: all consistent in both directions."));
        }
        if (!haltepunkte.isEmpty()) {
            befund(2, Art.HINWEIS, t("Haltepunkte außerhalb des Blocks", "Stop points outside the block"),
                    t("Stopp-Position oder Grenzzeichen liegen hinter dem Blockende: ",
                            "Stop position or clearance point lie beyond the block end: ") + liste(haltepunkte)
                            + ".", "S. 117", false, null);
        }
        boolean irgendeinBahnsteig = a.bloecke.values().stream()
                .anyMatch(b -> b.prev().bahnsteig() != null || b.next().bahnsteig() != null);
        if (!irgendeinBahnsteig) {
            long bahnhofsbloecke = a.bloecke.values().stream().filter(b -> "station".equals(b.typ())).count();
            List<String> ausrichten = a.gattungen.values().stream()
                    .filter(g -> g.optionen().contains("platform_align")).map(Anlage.Gattung::name).toList();
            befund(2, Art.HINWEIS, t("Keine Bahnsteige eingetragen", "No platforms entered"),
                    t("In der Datei ist kein Bahnsteig eingetragen (" + bahnhofsbloecke + (bahnhofsbloecke == 1 ? " Bahnhofsblock). " : " Bahnhofsblöcke). ")
                            + "Ohne Bahnsteig halten Züge an der Stopp-Position, die Option \"Zug am Bahnsteig "
                            + "ausrichten\" der Zuggattung bleibt wirkungslos, und die Bahnsteigprüfung (Zusatz 2) "
                            + "kann keine Werte berechnen.",
                            "No platform is entered in the file (" + bahnhofsbloecke + (bahnhofsbloecke == 1 ? " station block). Without a " : " station blocks). Without a ")
                            + "platform trains stop at the stop position, the train type option \"Align train at "
                            + "platform\" has no effect, and the platform check (extra 2) cannot calculate values.")
                            + (ausrichten.isEmpty() ? ""
                                    : t(" Zuggattungen mit dieser Option: ", " Train types with this option: ")
                                            + liste(ausrichten) + "."),
                    "S. 55, S. 121", false, null);
        }
        if (!bahnsteigTyp.isEmpty()) {
            befund(2, Art.HINWEIS, t("Bahnsteig in einem Block, der kein Bahnhofsblock ist",
                    "Platform in a block that is not a station block"),
                    t("Ein Bahnsteig gehört in einen Block vom Typ \"Bahnhof\": ",
                            "A platform belongs in a block of type \"Station\": ") + liste(bahnsteigTyp) + ".",
                    "S. 121", false, null);
        }
    }

    // --- Fahrzeuge, Züge, Spurweite -------------------------------------------------------------------------------

    private void fahrzeuge() {
        String vorgabe = a.spurweite == null ? "n" : a.spurweite;
        List<String> ohneAdresse = new ArrayList<>();
        List<String> ohneLaenge = new ArrayList<>();
        List<String> ohneProfil = new ArrayList<>();
        List<String> inaktiv = new ArrayList<>();
        List<List<String>> reaktionFehler = new ArrayList<>();
        List<List<String>> reaktionHoch = new ArrayList<>();
        List<List<String>> traegheitKurz = new ArrayList<>();
        List<String> decoderAbv = new ArrayList<>();
        List<String> ohneOffset = new ArrayList<>();
        Map<String, List<String>> lokAdressen = new LinkedHashMap<>();
        for (Anlage.Lok l : a.loks.values()) {
            // Reaktionsverzögerung auch bei inaktiven Loks: Beim Aktivieren stimmt der Wert sonst nicht (Anwender
            // 20.11.2026, Befund aus einer KI-Analyse).
            Integer rm = l.reaktionMax();
            if (rm != null && rm > REAKTION_HINWEIS) {
                List<String> zeile = List.of(l.name() + (l.aktiv() ? "" : t(" (inaktiv)", " (inactive)")),
                        ms(l.reaktionVor()), ms(l.reaktionRueck()));
                (rm > REAKTION_FEHLER ? reaktionFehler : reaktionHoch).add(zeile);
            }
            if (!l.aktiv()) {
                inaktiv.add(l.name());
                continue;
            }
            // Hexadezimale Werte (BiDiB, IFnet) sind die Knotenkennung, nicht die Lokadresse.
            if (l.adresse() != null && l.schnittstelle() != null && !l.adresse().startsWith("0x")) {
                lokAdressen.computeIfAbsent(l.schnittstelle() + " | " + l.adresse(), k -> new ArrayList<>())
                        .add(l.name());
            }
            // Analoge Loks (Dinamo) haben keine Adresse, nur optional eine Pseudo-Adresse (Handbuch S. 44)
            if (l.adresse() == null && !l.analog() && brauchtAdresse(l.schnittstelle())) {
                ohneAdresse.add(l.name());
            }
            if (l.laenge() == null || l.laenge() <= 0) {
                ohneLaenge.add(l.name());
            }
            if (l.fahrstufen() == 0) {
                ohneProfil.add(l.name());
            }
            if (!l.offsetVorhanden()) {
                ohneOffset.add(l.name());
            }
            // Trägheitssimulation: unter 100 ms nicht brauchbar (S. 49). Die Stufenschrittweite prüfen wir nicht:
            // 1 oder 2 ist üblich, 4 oder 5 nur bei hoher Last durch viele Fahrzeuge (Anwender 20.11.2026).
            boolean anKurz = l.traegheitAnfahren() != null && l.traegheitAnfahren() > 0 && l.traegheitAnfahren() < 100;
            boolean brKurz = l.traegheitBremsen() != null && l.traegheitBremsen() > 0 && l.traegheitBremsen() < 100;
            if (anKurz || brKurz) {
                traegheitKurz.add(List.of(l.name(), ms(l.traegheitAnfahren()), ms(l.traegheitBremsen())));
            }
            // Anfahr-/Bremsverzögerung im Decoder (CV3/CV4) möglichst minimal; ESU-Sound 11 (Anwender 20.11.2026)
            if ((l.cv3() != null && l.cv3() > 11) || (l.cv4() != null && l.cv4() > 11)) {
                decoderAbv.add(l.name() + " (CV3=" + (l.cv3() == null ? "?" : l.cv3()) + ", CV4="
                        + (l.cv4() == null ? "?" : l.cv4()) + ")");
            }
        }
        if (!traegheitKurz.isEmpty()) {
            befund(3, Art.HINWEIS, t("Trägheitssimulation unter 100 ms", "Inertia simulation below 100 ms"),
                    t("Werte unter 100 ms sind laut Handbuch nicht brauchbar: Die Lok verarbeitet die einzelnen "
                            + "Fahrbefehle nicht, bevor der nächste kommt. Gute Werte liegen zwischen 100 und 500 ms. "
                            + "Im Lok-Editor unter \"Optionen\" ändern.",
                            "According to the manual values below 100 ms are not usable: the locomotive does not "
                                    + "process the individual speed commands before the next one arrives. Good "
                                    + "values are between 100 and 500 ms. Change them in the locomotive editor "
                                    + "under \"Options\"."),
                    "S. 49", false, new Tabelle(List.of(t("Lok", "Locomotive"), t("Anfahren (ms)",
                            "Accelerate (ms)"), t("Bremsen (ms)", "Brake (ms)")), traegheitKurz));
        }
        if (!decoderAbv.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Hohe Anfahr- und Bremsverzögerung im Decoder",
                    "High acceleration and deceleration in the decoder"),
                    t("Die Wegberechnung arbeitet am besten, wenn CV3 und CV4 im Decoder auf dem Minimum stehen und die "
                            + "Einmesskurve linear ist; bei ESU-Sounddecodern genügt 11. Wer die Herstellerwerte "
                            + "behält, gleicht die Haltepunkte mit der Reaktionsverzögerung und der Trägheitssimulation "
                            + "aus. Gespeicherte Werte: ",
                            "Position calculation works best when CV3 and CV4 are at their minimum and the speed curve "
                                    + "is linear; 11 is enough for ESU sound decoders. If you keep the manufacturer's "
                                    + "values, adjust the stop points with the reaction delay and the inertia "
                                    + "simulation. Stored values: ") + liste(decoderAbv) + ".",
                    "S. 49, S. 118", false, null);
        }
        if (!ohneOffset.isEmpty()) {
            befund(3, Art.FEHLER, t("Aktive Loks ohne Rückmeldungs-Offset", "Active locomotives without feedback offset"),
                    t("Bei diesen Loks ist kein Rückmeldungs-Offset eingetragen (alle Werte 0). Der Offset gibt den "
                            + "Abstand vom Puffer bis zur ersten bzw. letzten meldenden Achse an; ohne ihn stimmen "
                            + "Position und Haltepunkt nicht. Im Lok-Editor unter \"Optionen\" eintragen: ",
                            "No feedback offset is entered for these locomotives (all values 0). The offset is the "
                                    + "distance from the buffer to the first or last detecting axle; without it "
                                    + "position and stop point are wrong. Enter it in the locomotive editor under "
                                    + "\"Options\": ") + liste(ohneOffset) + ".", "S. 49–50", false, null);
        }
        if (!ohneAdresse.isEmpty()) {
            befund(3, Art.HINWEIS, t("Aktive Loks ohne Adresse", "Active locomotives without address"),
                    liste(ohneAdresse) + ".", "S. 42", false, null);
        }
        if (!ohneLaenge.isEmpty()) {
            befund(3, Art.HINWEIS, t("Aktive Loks ohne Länge", "Active locomotives without length"),
                    liste(ohneLaenge) + t(". Ohne Länge kann iTrain Zuglängen und Haltepunkte nicht richtig "
                            + "berechnen.", ". Without a length iTrain cannot calculate train lengths and stop "
                                    + "points correctly."), "S. 42", false, null);
        }
        if (!ohneProfil.isEmpty()) {
            befund(3, Art.HINWEIS, t("Aktive Loks ohne Geschwindigkeitsprofil",
                    "Active locomotives without speed profile"),
                    liste(ohneProfil) + t(". In der Datei steht keine Geschwindigkeitstabelle.",
                            ". The file contains no speed table."), "S. 46", true, null);
        }
        List<List<String>> doppelLok = new ArrayList<>();
        lokAdressen.forEach((k, v) -> {
            if (v.size() > 1) {
                String[] t0 = k.split(" \\| ", 2);
                doppelLok.add(List.of(t0[0], t0[1], String.join(", ", v)));
            }
        });
        if (!doppelLok.isEmpty()) {
            befund(3, Art.HINWEIS, t("Gleiche Decoderadresse bei mehreren aktiven Loks",
                    "Same decoder address on several active locomotives"),
                    t("Diese aktiven Loks haben an derselben Schnittstelle dieselbe Adresse. Fahren sie gleichzeitig, "
                            + "steuert iTrain beide Decoder gemeinsam. Gewollt ist das nur bei einem Decoder, den "
                            + "mehrere Lok-Einträge teilen; sonst Adresse korrigieren oder eine Lok deaktivieren.",
                            "These active locomotives have the same address on the same interface. If they run at "
                                    + "the same time, iTrain controls both decoders together. This is only intended "
                                    + "for one decoder shared by several locomotive entries; otherwise correct the "
                                    + "address or deactivate one locomotive."),
                    "S. 42", false, new Tabelle(List.of(t("Schnittstelle", "Interface"), t("Adresse", "Address"),
                            t("Loks", "Locomotives")), doppelLok));
        }
        List<String> reaktionKopf = List.of(t("Lok", "Locomotive"), t("vorwärts (ms)", "forward (ms)"),
                t("rückwärts (ms)", "backward (ms)"));
        if (!reaktionFehler.isEmpty()) {
            befund(3, Art.FEHLER, t("Reaktionsverzögerung über 2000 ms", "Reaction delay above 2000 ms"),
                    t("Die Reaktionsverzögerung korrigiert die Positionsberechnung im Block; voreingestellt sind "
                            + "200 ms. Werte über 2000 ms sind möglicherweise Eingabefehler, bitte manuell prüfen. Die Lok "
                            + "hält damit deutlich zu früh, Halte- und Bremspositionen stimmen nicht. Im Lok-Editor "
                            + "unter \"Optionen\" prüfen und gegebenenfalls korrigieren.",
                            "The reaction delay corrects the position calculation in the block; the default is "
                            + "200 ms. Values above 2000 ms may be input errors, please check manually. The "
                            + "locomotive then stops far too early, stop and brake positions are wrong. Check and, if "
                            + "necessary, correct it in the locomotive editor under \"Options\"."),
                    "S. 50, S. 118", false, new Tabelle(reaktionKopf, reaktionFehler));
        }
        if (!reaktionHoch.isEmpty()) {
            befund(3, Art.HINWEIS, t("Reaktionsverzögerung über 1500 ms", "Reaction delay above 1500 ms"),
                    t("Voreingestellt sind 200 ms; der Wert wird durch Ausprobieren ermittelt und liegt in der Praxis "
                            + "höher, üblich sind 400 bis 1000 ms, bei schweren Loks bis 1500 ms. Je höher er ist, desto "
                            + "früher hält die Lok. Prüfen, ob die Lok an der gewünschten Position hält.",
                            "The default is 200 ms; the value is found by trial and is higher in practice, usually "
                            + "400 to 1000 ms, up to 1500 ms for heavy locomotives. The higher it is, the earlier the "
                            + "locomotive stops. Check whether it stops at the intended position."),
                    "S. 50, S. 118", false, new Tabelle(reaktionKopf, reaktionHoch));
        }
        if (!inaktiv.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Inaktive Loks", "Inactive locomotives"),
                    inaktiv.size() + ": " + liste(inaktiv) + t(". Kein Fehler.", ". Not an error."), "S. 42",
                    false, null);
        }
        // Züge
        List<String> unbekannt = new ArrayList<>();
        List<String> spurweite = new ArrayList<>();
        List<String> leer = new ArrayList<>();
        List<String> wagenOhneLaenge = new ArrayList<>();
        for (Anlage.Zug z : a.zuege) {
            String zs = z.spurweite() == null ? vorgabe : z.spurweite();
            if (z.teile().isEmpty()) {
                leer.add(z.name());
            }
            for (Anlage.Teil teil : z.teile()) {
                String fs = null;
                if (teil.art().equals("LOK")) {
                    Anlage.Lok l = a.loks.get(teil.name());
                    if (l == null) {
                        unbekannt.add(z.name() + ": " + teil.name());
                    } else {
                        fs = l.spurweite();
                    }
                } else if (teil.art().equals("WAGEN")) {
                    Anlage.Wagen w = a.wagen.get(teil.name());
                    if (w == null) {
                        unbekannt.add(z.name() + ": " + teil.name());
                    } else {
                        fs = w.spurweite();
                        if (z.aktiv() && (w.laenge() == null || w.laenge() <= 0)) {
                            wagenOhneLaenge.add(w.name());
                        }
                    }
                }
                if (fs != null && !fs.equals(zs)) {
                    spurweite.add(z.name() + " (" + zs + "): " + teil.name() + " (" + fs + ")");
                }
            }
        }
        if (!unbekannt.isEmpty()) {
            befund(3, Art.FEHLER, t("Zug nennt ein Fahrzeug, das es nicht gibt",
                    "Train names a vehicle that does not exist"), liste(unbekannt) + ".", "S. 57", false, null);
        }
        if (!spurweite.isEmpty()) {
            befund(3, Art.HINWEIS, t("Spurweite von Zug und Fahrzeug verschieden",
                    "Gauge of train and vehicle differs"), liste(spurweite) + ".", "S. 27, S. 57", false, null);
        }
        Set<String> wol = new TreeSet<>(wagenOhneLaenge);
        if (!wol.isEmpty()) {
            befund(3, Art.HINWEIS, t("Wagen in aktiven Zügen ohne Länge", "Wagons in active trains without length"),
                    liste(new ArrayList<>(wol)) + ".", "S. 52", false, null);
        }
        if (!leer.isEmpty()) {
            ohne.add(t("Leere Züge oder Wagenzüge ohne Lok sind kein Fehler: ",
                    "Empty trains or wagon trains without locomotive are not an error: ") + liste(leer) + ".");
        }
        // Spurweite Blöcke
        Set<String> sp = new TreeSet<>();
        a.bloecke.values().forEach(b -> sp.add(b.spurweite() == null ? vorgabe : b.spurweite()));
        ohne.add(t("Spurweiten der Blöcke: ", "Gauges of the blocks: ") + String.join(", ", sp) + ".");
    }

    // --- Routen ---------------------------------------------------------------------------------------------------

    private record Knoten(String block, String seite) {
    }

    private int routen() {
        List<List<String>> zeilen = new ArrayList<>();
        List<List<String>> vermutlich = new ArrayList<>();
        List<List<String>> erlaubnisFehler = new ArrayList<>();
        List<List<String>> erlaubnisTeil = new ArrayList<>();
        List<String> wiederholung = new ArrayList<>();
        List<String> marker = new ArrayList<>();
        List<String> kritischWarten = new ArrayList<>();
        List<String> spurweite = new ArrayList<>();
        String vorgabe = a.spurweite == null ? "n" : a.spurweite;
        int geprueft = 0;
        List<String> inaktiveRouten = new ArrayList<>();
        for (Anlage.Route r : a.routen.values()) {
            if (!r.aktiv()) {
                inaktiveRouten.add(r.name());
                continue;
            }
            if (r.eintraege().isEmpty()) {
                continue;
            }
            geprueft++;
            List<Anlage.Eintrag> e = r.eintraege();
            // (a) Blöcke vorhanden
            for (Anlage.Eintrag x : e) {
                for (Anlage.BlockSeite bs : x.bloecke()) {
                    if (!a.bloecke.containsKey(bs.block())) {
                        zeilen.add(List.of(r.name(), x.name(), t("Block existiert nicht", "block does not exist"),
                                bs.block()));
                    }
                }
                if (x.bloecke().isEmpty()) {
                    zeilen.add(List.of(r.name(), x.name(), t("Eintrag ohne Block", "item without block"), "–"));
                }
            }
            // (b), (c)
            boolean wechsel = r.rangieren() || !"forbidden".equals(r.richtungswechsel());
            for (int i = 0; i + 1 < e.size(); i++) {
                List<Anlage.BlockSeite> von = vorhanden(e.get(i).bloecke());
                List<Anlage.BlockSeite> nach = vorhanden(e.get(i + 1).bloecke());
                if (von.isEmpty() || nach.isEmpty()) {
                    continue;
                }
                boolean strikt = e.get(i + 1).optionen().contains("strict");
                if (strikt) {
                    boolean direkt = von.stream().anyMatch(v -> nach.stream()
                            .anyMatch(n -> benachbart(v.block(), n.block())));
                    if (!direkt) {
                        List<String> weg = wegUngerichtet(blocke(von), blocke(nach));
                        zeilen.add(List.of(r.name(), e.get(i + 1).name(), t("\"Strikt\", aber nicht direkt "
                                + "benachbart", "\"Strict\", but not directly adjacent"),
                                weg == null ? "–" : String.join(" → ", weg)));
                    }
                }
                if (wegUngerichtet(blocke(von), blocke(nach)) == null) {
                    zeilen.add(List.of(r.name(), e.get(i).name() + " → " + e.get(i + 1).name(),
                            t("keine Verbindung im Gleisplan", "no connection in the track plan"), "–"));
                } else if (!erreichbar(r, von, nach, wechsel)) {
                    vermutlich.add(List.of(r.name(), e.get(i).name() + " → " + e.get(i + 1).name(),
                            wechsel ? t("kein Weg in der angegebenen Richtung",
                                    "no path in the given direction")
                                    : t("kein Weg ohne Richtungswechsel", "no path without direction change"),
                            "–"));
                }
            }
            // (d)
            if (r.wiederholung() != 1) {
                boolean mitMarker = e.stream().anyMatch(x -> x.marker() != null);
                if (!mitMarker) {
                    Set<String> erst = blocke(e.get(0).bloecke());
                    Set<String> letzt = blocke(e.get(e.size() - 1).bloecke());
                    if (erst.stream().noneMatch(letzt::contains)) {
                        wiederholung.add(r.name() + " (" + e.get(0).name() + " … " + e.get(e.size() - 1).name()
                                + ")");
                    }
                }
            }
            // "Kritisch" an einem Eintrag mit Wartezeit ist wirkungslos (Handbuch S. 158; bestätigt im Forum,
            // LudwigR 18.11.2026)
            for (Anlage.Eintrag x : e) {
                if (x.warten() && x.optionen().contains("critical")) {
                    kritischWarten.add(r.name() + ": " + x.name());
                }
            }
            // Markierungen
            boolean startErst = "start".equals(e.get(0).marker());
            boolean endeLetzt = "finish".equals(e.get(e.size() - 1).marker());
            boolean hatMarker = e.stream().anyMatch(x -> x.marker() != null);
            if (hatMarker && (r.wiederholung() == 1 || startErst && endeLetzt)) {
                marker.add(r.name());
            }
            // (f)
            Set<String> sp = new TreeSet<>();
            e.forEach(x -> vorhanden(x.bloecke()).forEach(bs -> {
                String g = a.bloecke.get(bs.block()).spurweite();
                sp.add(g == null ? vorgabe : g);
            }));
            if (sp.size() > 1) {
                spurweite.add(r.name() + " (" + String.join(", ", sp) + ")");
            }
            // (g) Erlaubnisse
            erlaubnisse(r, erlaubnisFehler, erlaubnisTeil);
        }
        List<String> kopf = List.of(t("Route", "Route"), t("Eintrag", "Item"), t("Problem", "Problem"),
                t("dazwischen / fehlend", "in between / missing"));
        if (!zeilen.isEmpty()) {
            befund(1, Art.FEHLER, t("Routen nicht durchführbar", "Routes not runnable"),
                    t("Diese Routen sind nach der Routenprüfung (a)–(c) sicher nicht durchführbar.",
                            "According to the route check (a)–(c) these routes are certainly not runnable."),
                    "S. 155, S. 158", false, new Tabelle(kopf, zeilen));
        }
        if (!vermutlich.isEmpty()) {
            befund(4, Art.HINWEIS, t("Routen vermutlich nicht durchführbar", "Routes probably not runnable"),
                    t("Die Blöcke sind im Gleisplan verbunden, aber nicht in der Richtung, die die Route angibt "
                            + "(side = Seite, über die der Zug den Block verlässt; die Bedeutung ist aus der Datei "
                            + "nicht sicher erkennbar).",
                            "The blocks are connected in the track plan, but not in the direction given by the route "
                                    + "(side = side by which the train leaves the block; the meaning cannot be "
                                    + "determined with certainty from the file)."),
                    "S. 155, S. 159, S. 161", true, new Tabelle(kopf, vermutlich));
        }
        List<String> ekopf = List.of(t("Route", "Route"), t("Zug", "Train"), t("Eintrag", "Item"),
                t("gesperrter Block", "blocked block"), t("frei bleibt", "remains free"),
                t("Erlaubnis von", "Permission of"));
        erlaubnisFehler = new ArrayList<>(new LinkedHashSet<>(erlaubnisFehler));
        erlaubnisTeil = new ArrayList<>(new LinkedHashSet<>(erlaubnisTeil));
        boolean nurEiner = erlaubnisTeil.stream().anyMatch(z -> !z.get(4).contains(","));
        if (!erlaubnisFehler.isEmpty()) {
            befund(1, Art.FEHLER, t("Route durch Erlaubnis gesperrt", "Route blocked by permission"),
                    t("Für diese Züge sind alle Blöcke eines Routeneintrags durch Erlaubnisse gesperrt. Die Route "
                            + "findet keinen Weg. Erlaubnisse, die Gleise nur für eine Richtung freigeben, führen "
                            + "leicht dazu, dass sich Züge gegenseitig blockieren. Handlung: Erlaubnis im Dialog des "
                            + "genannten Objekts auf der Registerkarte \"Erlaubnis\" anpassen oder die Route ändern.",
                            "For these trains all blocks of a route item are blocked by permissions. The route finds "
                                    + "no path. Permissions that open tracks for one direction only easily cause "
                                    + "trains to block each other. Action: adjust the permission in the dialog of the "
                                    + "named object on the tab \"Permission\", or change the route."),
                    "S. 50, S. 54, S. 56, S. 60, S. 159, S. 162", false, new Tabelle(ekopf, erlaubnisFehler));
        }
        if (!erlaubnisTeil.isEmpty()) {
            // Lorenz, 20.12.2026: meist gewollt, deshalb nur Anmerkung (zur Information)
            befund(0, Art.ANMERKUNG, t("Routenauswahl durch Erlaubnis eingeschränkt",
                    "Route selection restricted by permission"),
                    t("Zur Information: Ein Teil der Alternativen eines Routeneintrags ist für diese Züge gesperrt. "
                            + "Ist das so gewollt, ist nichts zu tun.",
                            "For information: some of the alternatives of a route item are blocked for these trains. "
                                    + "If this is intended, nothing needs to be done.")
                            + (nurEiner ? t(" Bleibt nur ein Block frei, wartet der Zug, solange dieser Block "
                                    + "belegt ist, und startet die Route scheinbar nicht. Die Blocklänge spielt dabei "
                                    + "keine Rolle; bei der Auswahl \"Reihenfolge\" prüft iTrain keine Längen.",
                                    " If only one block remains free, the train waits as long as this block is "
                                            + "occupied and the route seems not to start. The block length plays no "
                                            + "role; with the selection \"Order\" iTrain does not check lengths.")
                                    : ""),
                    "S. 50, S. 54, S. 56, S. 60, S. 159, S. 162", false, new Tabelle(ekopf, erlaubnisTeil));
        }
        if (!wiederholung.isEmpty()) {
            befund(4, Art.HINWEIS, t("Wiederholte Route endet nicht am Anfang", "Repeated route does not end at its start"),
                    liste(wiederholung) + ".", "S. 155", false, null);
        }
        if (!spurweite.isEmpty()) {
            befund(4, Art.HINWEIS, t("Routenblöcke mit verschiedener Spurweite", "Route blocks with different gauges"),
                    liste(spurweite) + ".", "S. 111", false, null);
        }
        if (!kritischWarten.isEmpty()) {
            befund(4, Art.HINWEIS, t("\"Kritisch\" an Routeneinträgen mit Wartezeit ist wirkungslos",
                    "\"Critical\" on route items with a waiting time has no effect"),
                    t("\"Kritisch\" ist nur an Einträgen ohne Wartezeit möglich; hier läuft die Route, die Option "
                            + "bewirkt aber nichts: ", "\"Critical\" is only possible on items without waiting "
                                    + "time; the route runs here, but the option does nothing: ")
                            + liste(kritischWarten) + t(". Handlung: \"Kritisch\" dort entfernen und, falls die "
                                    + "Reservierung gebraucht wird, an einen Eintrag ohne Wartezeit davor oder im "
                                    + "Blockeditor setzen.", ". Action: remove \"Critical\" there and, if the "
                                    + "reservation is needed, set it on an item without waiting time before it or in "
                                    + "the block editor."), "S. 158, S. 119", false, null);
        }
        if (!marker.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Überflüssige Markierungen in Routen", "Superfluous markers in routes"),
                    t(marker.size() + " Routen haben Markierungen, obwohl sie nicht wiederholt werden oder die "
                            + "Markierungen die ganze Route umfassen. Markierungen braucht man nur, wenn ein Teil der "
                            + "Route wiederholt wird: ",
                            marker.size() + " routes have markers although they are not repeated or the markers "
                                    + "cover the whole route. Markers are only needed if part of the route is "
                                    + "repeated: ") + liste(marker) + ".", "S. 158, S. 161", false, null);
        }
        if (zeilen.isEmpty() && vermutlich.isEmpty() && erlaubnisFehler.isEmpty()) {
            ohne.add(t("Routen überprüft (" + geprueft + " Routen), keine Befunde.",
                    "Routes checked (" + geprueft + " routes), no findings."));
        }
        if (!inaktiveRouten.isEmpty()) {
            // Regel P10: nicht geprüfte Routen mit Namen nennen (Anwender 20.11.2026)
            ohne.add(t(inaktiveRouten.size() + " inaktive Routen nicht geprüft: ",
                    inaktiveRouten.size() + " inactive routes not checked: ") + liste(inaktiveRouten) + ".");
        }
        return geprueft;
    }

    /** (g): Erlaubnisse von Zug, Loks, Wagen und ggf. Zuggattung für die Züge, die die Route fahren. */
    private void erlaubnisse(Anlage.Route r, List<List<String>> fehler, List<List<String>> teil) {
        boolean gattung = r.optionen().contains("use_type_permissions");
        for (Anlage.Zug z : a.zuege) {
            if (!z.aktiv() || !z.routen().contains(r.name())) {
                continue;
            }
            Map<String, Anlage.Erlaubnis> erl = new LinkedHashMap<>();
            if (z.erlaubnis() != null) {
                erl.put(t("Zug ", "train ") + z.name(), z.erlaubnis());
            }
            for (Anlage.Teil teil0 : z.teile()) {
                Anlage.Erlaubnis e = teil0.art().equals("LOK")
                        ? (a.loks.get(teil0.name()) == null ? null : a.loks.get(teil0.name()).erlaubnis())
                        : teil0.art().equals("WAGEN")
                                ? (a.wagen.get(teil0.name()) == null ? null : a.wagen.get(teil0.name()).erlaubnis())
                                : null;
                if (e != null) {
                    erl.put((teil0.art().equals("LOK") ? t("Lok ", "loco ") : t("Wagen ", "wagon ")) + teil0.name(),
                            e);
                }
            }
            if (gattung && z.gattung() != null && a.gattungen.get(z.gattung()) != null
                    && a.gattungen.get(z.gattung()).erlaubnis() != null) {
                erl.put(t("Zuggattung ", "train type ") + z.gattung(), a.gattungen.get(z.gattung()).erlaubnis());
            }
            if (erl.isEmpty()) {
                continue;
            }
            for (Anlage.Eintrag x : r.eintraege()) {
                List<Anlage.BlockSeite> bl = vorhanden(x.bloecke());
                if (bl.isEmpty()) {
                    continue;
                }
                List<String> gesperrt = new ArrayList<>();
                Set<String> von = new LinkedHashSet<>();
                for (Anlage.BlockSeite bs : bl) {
                    // Ohne Seite in der Route ist der Block frei, wenn eine der beiden Richtungen erlaubt ist.
                    boolean frei = false;
                    Set<String> sperrend = new LinkedHashSet<>();
                    for (String seite : seiten(bs.seite())) {
                        boolean richtungFrei = true;
                        for (var en : erl.entrySet()) {
                            if (!en.getValue().erlaubt(bs.block(), seite)) {
                                richtungFrei = false;
                                sperrend.add(en.getKey());
                            }
                        }
                        frei |= richtungFrei;
                    }
                    if (!frei) {
                        gesperrt.add(bs.block());
                        von.addAll(sperrend);
                    }
                }
                if (gesperrt.isEmpty()) {
                    continue;
                }
                List<String> frei = bl.stream().map(Anlage.BlockSeite::block).filter(b -> !gesperrt.contains(b))
                        .distinct().toList();
                List<String> zeile = List.of(r.name(), z.name(), x.name(), String.join(", ", gesperrt),
                        frei.isEmpty() ? "–" : String.join(", ", frei), String.join(", ", von));
                (gesperrt.size() == bl.size() ? fehler : teil).add(zeile);
            }
        }
    }

    // --- Prüfungen aus der Analyse der Kato-Anlage (Forum, Anwender 23.11.2026) -------------------------------------

    /** "side-warning-signal:Name" als "Name (Vorsignal, Abschnitt Block)". */
    private String signalfeld(String eintrag) {
        int k = eintrag.indexOf(':');
        if (k < 0) {
            return eintrag;
        }
        String feld = switch (eintrag.substring(0, k)) {
            case "signal" -> t("Hauptsignal", "main signal");
            case "shunt-signal" -> t("Rangiersignal", "shunt signal");
            case "warning-signal" -> t("Vorsignal, Abschnitt Signal", "distant signal, section Signal");
            case "side-warning-signal" -> t("Vorsignal, Abschnitt Block", "distant signal, section Block");
            default -> eintrag.substring(0, k);
        };
        return eintrag.substring(k + 1) + " (" + feld + ")";
    }

    /**
     * Booster, die beim Speichern ausgeschaltet waren, während andere eingeschaltet waren (Forum t=30619:
     * Route startete in der Simulation nicht, weil Booster 1 aus war). Ein ausgeschalteter Booster verhindert, dass
     * Blöcke seines Abschnitts reserviert werden (Handbuch S. 131). Sind alle Booster aus, war meist die ganze
     * Anlage abgeschaltet; das ist kein Befund. Korpus: in rund 10 % der Dateien gemischt, deshalb nur Anmerkung.
     */
    void pruefungBooster() {
        List<String> aus = new ArrayList<>();
        boolean einerAn = false;
        for (var e : a.boosterZustand.entrySet()) {
            if ("on".equals(e.getValue())) {
                einerAn = true;
            } else if ("off".equals(e.getValue()) || "alarm".equals(e.getValue())) {
                aus.add(e.getKey());
            }
        }
        if (aus.isEmpty() || !einerAn) {
            return;
        }
        List<List<String>> zeilen = new ArrayList<>();
        for (String b : aus) {
            List<String> bl = a.boosterBloecke.getOrDefault(b, List.of());
            zeilen.add(List.of(b, "alarm".equals(a.boosterZustand.get(b)) ? t("Alarm", "alarm") : t("aus", "off"),
                    String.valueOf(bl.size()), bl.isEmpty() ? "–" : liste(bl)));
        }
        befund(0, Art.ANMERKUNG, t("Booster beim Speichern ausgeschaltet", "Booster switched off when saved"),
                t("Diese Booster waren beim Speichern aus, andere eingeschaltet. Solange ein Booster aus ist, "
                        + "reserviert iTrain keine Blöcke in seinem Abschnitt; Züge dort starten keine Route, auch "
                        + "in der Simulation. War das beim Speichern gewollt, ist es kein Fehler. Handlung: Booster "
                        + "im Boostermonitor oder im Gleisbild einschalten.",
                        "These boosters were off when the file was saved while others were on. As long as a booster "
                        + "is off, iTrain does not reserve blocks in its section; trains there do not start a "
                        + "route, also in simulation. If this was intended when saving, it is not an error. Action: "
                        + "switch the booster on in the booster monitor or in the switchboard."),
                "S. 131, S. 193", false, new Tabelle(List.of(t("Booster", "Booster"), t("Zustand", "State"),
                        t("Blöcke", "Blocks"), t("Blocknamen", "Block names")), zeilen));
    }

    /**
     * Stopp-Positionen nach Prompt für Anfänger T3 (Anwender 28.11.2026, Testkreis 8): (a) Stopp-Position 0 oder
     * leer in einer Richtung, in der Züge ankommen können (Gegenseite hat einen Nachbarn, Richtung befahrbar, kein
     * "Stopp verboten", keine Drehscheibe); (b) Stopp-Position hinter dem Grenzzeichen der Gegenrichtung
     * (positiv: höchstens Blocklänge minus Grenzzeichen der Gegenrichtung; negativ: mindestens dessen Betrag).
     */
    void pruefungStoppPositionen() {
        List<List<String>> fehlt = new ArrayList<>();
        List<List<String>> hinter = new ArrayList<>();
        for (Anlage.Block b : a.bloecke.values()) {
            // Drehscheibe, Schiebebühne und Zugmagazin halten mittig, ohne Stopp-Position (Christoph, 21.12.2026)
            if (!b.aktiv() || "turntable".equals(b.typ()) || "transfer".equals(b.typ())
                    || "transfer_table".equals(b.typ()) || "shift_table".equals(b.typ())) {
                continue;
            }
            for (Anlage.Richtung r : List.of(b.prev(), b.next())) {
                Anlage.Richtung gegen = "prev".equals(r.seite()) ? b.next() : b.prev();
                boolean befahrbar = !(b.nurNaechste() && "prev".equals(r.seite()));
                boolean ankunft = befahrbar && !r.stoppVerboten() && !gegen.nachbarn().isEmpty();
                Double st = r.stopp();
                if (ankunft && (st == null || st == 0)) {
                    fehlt.add(List.of(b.name(), seite(r.seite()), st == null ? t("leer", "empty") : "0"));
                    continue;
                }
                Double l = b.laenge();
                Double g = gegen.grenzzeichen();
                if (st == null || st == 0 || l == null || l <= 0 || g == null || g <= 0 || Math.abs(st) > l + 0.5) {
                    continue;
                }
                boolean zuWeit = st > 0 ? st > l - g + 0.5 : -st < g - 0.5;
                if (zuWeit) {
                    hinter.add(List.of(b.name(), seite(r.seite()), zahl(st), zahl(l), zahl(g),
                            st > 0 ? zahl(l - g) : zahl(-g)));
                }
            }
        }
        if (!fehlt.isEmpty()) {
            befund(2, Art.HINWEIS, t("Stopp-Position fehlt", "Stop position missing"),
                    t("In diesen Blockrichtungen können Züge ankommen, die Stopp-Position ist aber 0 oder leer. Sie "
                            + "ist die letzte Stelle, an der ein Zug im Block halten darf, kurz vor dem Signal am "
                            + "Blockende. Handlung: Gleisbild-Editor öffnen (Menü „Bearbeiten“ → „Gleisbild“) und dort den Block doppelklicken und die Stopp-Position eintragen, z. B. als "
                            + "negativen Wert vom Blockende aus.",
                            "Trains can arrive in these block directions, but the stop position is 0 or empty. It is "
                                    + "the last point where a train may stop in the block, shortly before the signal "
                                    + "at the end of the block. Action: open the switchboard editor (menu “Edit” → “Switchboard”) and double-click the block there and enter the stop "
                                    + "position, e.g. as a negative value from the end of the block."),
                    "S. 117", false, new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction"),
                            t("Stopp-Position", "Stop position")), fehlt));
        }
        if (!hinter.isEmpty()) {
            befund(2, Art.HINWEIS, t("Stopp-Position hinter dem Grenzzeichen der Gegenrichtung",
                    "Stop position beyond the clearance of the opposite direction"),
                    t("Das Grenzzeichen einer Richtung liegt am Blockende der Gegenrichtung. Hält ein Zug dahinter, "
                            + "ragt er in den Bereich vor dem Grenzzeichen, etwa in die Weiche. Handlung: Stopp-Position "
                            + "höchstens bis zum angegebenen Wert eintragen.",
                            "The clearance of one direction lies at the block end of the opposite direction. A train "
                                    + "stopping beyond it reaches into the area before the clearance, e.g. the "
                                    + "turnout. Action: enter the stop position at most up to the given value."),
                    "S. 117", false, new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction"),
                            t("Stopp (cm)", "Stop (cm)"), t("Block (cm)", "Block (cm)"),
                            t("Grenzzeichen Gegenrichtung (cm)", "Clearance opposite (cm)"),
                            t("höchstens (cm)", "at most (cm)")), hinter));
        }
    }

    /**
     * Messung mit zentralem Melder (Handbuch S. 77, Anwender 28.11.2026, Testkreis 10): Die Blöcke der Seitenmelder 1
     * und 2 müssen auf verschiedenen Seiten an den Block des zentralen Melders C grenzen; die Abstände müssen
     * mindestens die Länge von C sein. Melder ohne Block (eigene Messstrecke) werden nicht geprüft.
     */
    void pruefungMessungen() {
        Map<String, String> blockVon = new HashMap<>();
        for (Anlage.Block b : a.bloecke.values()) {
            b.melder().forEach(m -> blockVon.putIfAbsent(m.name(), b.name()));
        }
        Map<String, Double> laengen = new HashMap<>();
        a.melder.forEach(m -> {
            if (m.laenge() != null) {
                laengen.put(m.name(), m.laenge());
            }
        });
        List<List<String>> zeilen = new ArrayList<>();
        for (Anlage.Messung m : a.messungen) {
            if (!"center".equals(m.typ()) || m.melderC() == null) {
                continue;
            }
            String bc = blockVon.get(m.melderC());
            String b1 = m.melder1() == null ? null : blockVon.get(m.melder1());
            String b2 = m.melder2() == null ? null : blockVon.get(m.melder2());
            String grund = null;
            if (m.melder1() == null || m.melder2() == null) {
                grund = t("Seitenmelder fehlt", "side feedback missing");
            } else if (bc != null && b1 != null && b2 != null) {
                Anlage.Block c = a.bloecke.get(bc);
                Set<String> vor = new HashSet<>();
                Set<String> nach = new HashSet<>();
                c.prev().nachbarn().forEach(n -> vor.add(n.block()));
                c.next().nachbarn().forEach(n -> nach.add(n.block()));
                // Liegt ein Seitenmelder im selben Block wie C (Block mit mehreren Meldern), ist das zulässig.
                boolean gleich1 = b1.equals(bc);
                boolean gleich2 = b2.equals(bc);
                boolean nah1 = gleich1 || vor.contains(b1) || nach.contains(b1);
                boolean nah2 = gleich2 || vor.contains(b2) || nach.contains(b2);
                if (!nah1 || !nah2) {
                    List<String> fern = new ArrayList<>();
                    if (!nah1) {
                        fern.add(m.melder1() + " (" + b1 + ")");
                    }
                    if (!nah2) {
                        fern.add(m.melder2() + " (" + b2 + ")");
                    }
                    grund = t("grenzt nicht an den Block von C (" + bc + "): ",
                            "does not border the block of C (" + bc + "): ") + String.join(", ", fern);
                } else if (!gleich1 && !gleich2 && !((vor.contains(b1) && nach.contains(b2))
                        || (nach.contains(b1) && vor.contains(b2)))) {
                    grund = t("1 und 2 liegen auf derselben Seite von C", "1 and 2 are on the same side of C");
                }
            }
            Double lc = laengen.get(m.melderC());
            if (grund == null && lc != null && ((m.abstand1() != null && m.abstand1() < lc - 0.5)
                    || (m.abstand2() != null && m.abstand2() < lc - 0.5))) {
                grund = t("Abstand kleiner als die Länge von C (" + zahl(lc) + " cm)",
                        "distance smaller than the length of C (" + zahl(lc) + " cm)");
            }
            if (grund != null) {
                zeilen.add(List.of(m.name(), String.valueOf(m.melder1()), m.melderC(), String.valueOf(m.melder2()),
                        grund));
            }
        }
        if (!zeilen.isEmpty()) {
            befund(3, Art.HINWEIS, t("Messstrecke falsch aufgebaut", "Measurement set up incorrectly"),
                    t("Bei der Messung mit zentralem Melder müssen die drei Rückmelder nebeneinander liegen: 1 und 2 "
                            + "in den Blöcken direkt vor und hinter dem Block von C. Der Abstand ist die Länge von C "
                            + "plus eine Lücke. Sonst stimmen die gemessenen Geschwindigkeiten nicht. Handlung: Menü "
                            + "Bearbeiten > Messungen, Seitenmelder korrigieren und die Lok neu einmessen.",
                            "With the central feedback method the three feedbacks must lie next to each other: 1 and "
                                    + "2 in the blocks directly before and after the block of C. The distance is the "
                                    + "length of C plus any gap. Otherwise the measured speeds are wrong. Action: "
                                    + "menu Edit > Measurements, correct the side feedbacks and measure the "
                                    + "locomotive again."),
                    "S. 77", false, new Tabelle(List.of(t("Messung", "Measurement"), "1", "C", "2",
                            t("Problem", "Problem")), zeilen));
        }
    }

    /**
     * Anwender 29.11.2026 (Forum p=284697): Eine Aktion schaltet eine Funktion für einen Zug oder eine Lok ein und
     * startet danach eine Route für diesen Zug; die Stopp-Aktion des Zuges schaltet dieselbe Funktion aus. Am Ende
     * der Route endet für den Zug der Automatikbetrieb, iTrain führt die Stopp-Aktionen aus (Handbuch S. 58–59).
     * Gemeldet wird nur dieser Widerspruch; Stopp-Aktionen allein sind kein Befund.
     */
    void pruefungFunktionAmRoutenende() {
        Map<String, Set<String>> lokenImZug = new HashMap<>();
        for (Anlage.Zug z : a.zuege) {
            Set<String> l = new HashSet<>();
            l.add(z.name());
            z.teile().stream().filter(x -> "LOK".equals(x.art())).forEach(x -> l.add(x.name()));
            lokenImZug.put(z.name(), l);
        }
        List<List<String>> zeilen = new ArrayList<>();
        Set<String> gesehen = new HashSet<>();
        for (Map.Entry<String, List<List<String>>> ak : a.aktionSchritte.entrySet()) {
            // eingeschaltete Funktionen: Ziel (Zug- oder Lokname) -> Funktionen
            Map<String, Set<String>> ein = new HashMap<>();
            Map<String, String> routeVon = new HashMap<>();
            for (List<String> sch : ak.getValue()) {
                String art = sch.get(0);
                String ziel = sch.get(1);
                if (!"ROUTE".equals(art)) {
                    Set<String> f = ein.computeIfAbsent(ziel, k -> new HashSet<>());
                    if ("on".equals(sch.get(3))) {
                        f.add(sch.get(2));
                    } else if ("off".equals(sch.get(3))) {
                        f.remove(sch.get(2));
                    }
                    continue;
                }
                if (!sch.get(2).isEmpty()) {
                    routeVon.put(ziel, sch.get(2));
                }
                if (!"start".equals(sch.get(3)) && !sch.get(3).isEmpty()) {
                    continue;
                }
                if (sch.get(3).isEmpty() && sch.get(2).isEmpty()) {
                    continue;
                }
                // Routenauswahl ohne "starten" startet nichts; gemeldet wird beim Starten
                if (sch.get(3).isEmpty()) {
                    continue;
                }
                Set<String> aus = a.zugStoppAus.getOrDefault(ziel, Set.of());
                Set<String> beteiligte = lokenImZug.getOrDefault(ziel, Set.of(ziel));
                for (String b : beteiligte) {
                    for (String f : ein.getOrDefault(b, Set.of())) {
                        if (aus.contains(f) && gesehen.add(ak.getKey() + "|" + ziel + "|" + f)) {
                            zeilen.add(List.of(ak.getKey(), ziel, routeVon.getOrDefault(ziel, "?"), f));
                        }
                    }
                }
            }
        }
        if (!zeilen.isEmpty()) {
            befund(4, Art.HINWEIS, t("Funktion wird am Routenende durch die Stopp-Aktion des Zuges ausgeschaltet",
                    "Function switched off at route end by the train's stop action"),
                    t("Die Aktion schaltet eine Funktion ein und startet danach eine Route für den Zug. Im Zug-Editor, "
                            + "Registerkarte \"Aktionen\", schaltet die Stopp-Aktion dieselbe Funktion aus. Am Ende "
                            + "der Route endet für den Zug der Automatikbetrieb, und iTrain führt die Stopp-Aktion aus. "
                            + "Handlung: Eintrag unter \"Stopp\" beim Zug löschen oder die Funktion nach dem "
                            + "Routenende erneut einschalten.",
                            "The action switches a function on and then starts a route for the train. In the train "
                                    + "editor, tab \"Actions\", the stop action switches the same function off. At "
                                    + "the end of the route automatic operation ends for the train and iTrain runs "
                                    + "the stop action. Action: delete the entry under \"Stop\" for the train or "
                                    + "switch the function on again after the route has ended."),
                    "S. 58–59", false, new Tabelle(List.of(t("Aktion", "Action"), t("Zug", "Train"),
                            t("Route", "Route"), t("Funktion", "Function")), zeilen));
        }
    }

    void pruefungenAusKatoAnalyse() {
        // Aktion nur mit "Zufällig": reine Vergleichsbedingung, löst allein nicht aus (Handbuch S. 168)
        if (!a.aktionenNurZufall.isEmpty()) {
            befund(4, Art.HINWEIS, t("„Zufällig“ als einzige Bedingung", "“Random” as the only condition"),
                    t("„Zufällig“ ist eine Vergleichsbedingung für eine UND-Gruppe; allein löst sie die Aktion nicht "
                            + "aus. Handlung: einen Auslöser ergänzen (z. B. Bedingung „Block“ mit Zustand „Einfahren“) "
                            + "und „Zufällig“ mit ihm in eine UND-Gruppe setzen: ",
                            "“Random” is a comparison condition for an AND group; on its own it does not trigger the "
                                    + "action. Action: add a trigger (e.g. condition “Block” with state “Enter”) and "
                                    + "put “Random” in an AND group with it: ") + liste(a.aktionenNurZufall) + ".",
                    "S. 168", false, null);
        }
        // Aktion ruft sich selbst auf (Handbuch S. 180: "Aktion ausführen" fügt die Zeilen der Aktion ein)
        if (!a.aktionenSelbstaufruf.isEmpty()) {
            befund(4, Art.HINWEIS, t("Aktion ruft sich selbst auf", "Action calls itself"),
                    t("Diese Aktionen enthalten „Aktion ausführen“ mit sich selbst. Der Schritt fügt die Zeilen der "
                            + "genannten Aktion ein; eine Aktion, die sich selbst einfügt, hat keinen sinnvollen "
                            + "Ablauf. Handlung: den Schritt durch die gewünschten Schritte ersetzen: ",
                            "These actions contain “Execute action” with themselves. The step inserts the lines of "
                                    + "the named action; an action that inserts itself has no meaningful sequence. "
                                    + "Action: replace the step with the intended steps: ")
                            + liste(a.aktionenSelbstaufruf) + ".", "S. 180", false, null);
        }
        // Bahnhofsblöcke ohne Bahnsteig, wenn die Anlage Bahnsteige hat (Handbuch S. 55, S. 121)
        boolean mitBahnsteig = a.bloecke.values().stream()
                .anyMatch(b -> b.prev().bahnsteig() != null || b.next().bahnsteig() != null);
        if (mitBahnsteig) {
            List<String> ohne = new ArrayList<>();
            // Schattenbahnhof und verborgene Blöcke sind bewusst ohne Bahnsteig (Lorenz, 20.12.2026)
            Set<String> schatten = new HashSet<>();
            for (Anlage.Bahnhof bh : a.bahnhoefe) {
                if ("shadow".equals(bh.typ())) {
                    bh.bloecke().forEach(x -> schatten.add(x.block()));
                }
            }
            for (Anlage.Block b : a.bloecke.values()) {
                if (b.aktiv() && "station".equals(b.typ()) && b.prev().bahnsteig() == null
                        && b.next().bahnsteig() == null && !schatten.contains(b.name())
                        && !b.optionen().contains("hidden")) {
                    ohne.add(b.name());
                }
            }
            if (!ohne.isEmpty()) {
                befund(0, Art.ANMERKUNG, t("Bahnhofsblöcke ohne Bahnsteig", "Station blocks without platform"),
                        t("Die Anlage hat Bahnsteige, diese Blöcke vom Typ „Bahnhof“ aber in keiner Richtung. Ohne "
                                + "Bahnsteig halten die Züge an der Stopp-Position. Blöcke in Schattenbahnhöfen und verborgene "
                                + "Blöcke sind hier nicht aufgeführt; Abstellgleise können bewusst ohne Bahnsteig sein. Handlung: im Blockeditor unter „Bahnsteig“ je "
                                + "Richtung Anfang und Länge eintragen: ",
                                "The layout has platforms, but these blocks of type “Station” have none in either "
                                        + "direction. Without a platform trains stop at the stop position. Blocks in "
                                        + "fiddle yards and hidden blocks are not listed; storage tracks may be without platform on purpose. Action: enter "
                                        + "start and length under “Platform” per direction in the block editor: ")
                                + liste(ohne) + ".", "S. 55, S. 121", false, null);
            }
        }
        // Polarität "Unbekannt" bei aktiver RailCom-Korrektur (Handbuch S. 29, S. 112–113)
        if (a.railcomKorrektur) {
            List<String> unbekannt = new ArrayList<>();
            int bekannt = 0;
            for (Anlage.Block b : a.bloecke.values()) {
                if (!b.aktiv() || b.polaritaet() == null) {
                    continue;
                }
                String kl = b.name().toLowerCase(Locale.ROOT);
                boolean umgepolt = List.of("kehr", "dreieck", "dreh", "schleife", "loop", "turn", "wende")
                        .stream().anyMatch(kl::contains);
                if (b.polaritaet().equals("unknown") && !umgepolt) {
                    unbekannt.add(b.name());
                } else {
                    bekannt++;
                }
            }
            // Nur einzelne Ausreißer: Viele Blöcke mit "Unbekannt" sind meist gewollt (Kehrschleifen, Abstellgleise).
            if (!unbekannt.isEmpty() && unbekannt.size() <= 2 && bekannt > 5) {
                befund(2, Art.HINWEIS, t("Polarität „Unbekannt“ bei aktiver RailCom-Korrektur",
                        "Polarity “Unknown” with RailCom correction active"),
                        t("Die Zugoption „Korrigiere Züge basierend auf RailCom“ ist aktiv, und die meisten Blöcke "
                                + "haben eine Polarität. In diesen Blöcken steht „Unbekannt“; dort wertet iTrain die "
                                + "RailCom-Richtung nicht aus. Handlung: Verdrahtung prüfen und die Polarität im "
                                + "Blockeditor setzen, sofern der Block nicht automatisch umgepolt wird (Kehrschleife, "
                                + "Drehscheibe): ",
                                "The train option “Correct trains based on RailCom” is active and most blocks have a "
                                        + "polarity. These blocks have “Unknown”; iTrain does not evaluate the "
                                        + "RailCom direction there. Action: check the wiring and set the polarity in "
                                        + "the block editor, unless the block is switched automatically (reversing "
                                        + "loop, turntable): ") + liste(unbekannt) + ".",
                        "S. 29, S. 112–113", true, null);
            }
        }
        // Signale in der Richtung "Vorherige" von Blöcken mit Richtung "Einzeln" werden nicht geprüft: Im Korpus hat die
        // Hälfte der Anlagen solche Einträge, auch bei Rangierblöcken, die in beiden Richtungen befahren werden
        // (Korpus 23.11.2026). Die Signalprüfung der KI (Zusatz 3) bewertet sie im Zusammenhang.
        // Stumpfgleis mit "Richtungswechsel verboten" (Handbuch S. 112)
        List<String> stumpf = new ArrayList<>();
        for (Anlage.Block b : a.bloecke.values()) {
            boolean p = !b.prev().nachbarn().isEmpty();
            boolean n = !b.next().nachbarn().isEmpty();
            if (b.aktiv() && !b.nurNaechste() && b.richtungswechselVerboten() && p != n) {
                stumpf.add(b.name());
            }
        }
        if (!stumpf.isEmpty()) {
            befund(4, Art.HINWEIS, t("Stumpfgleis mit „Richtungswechsel verboten“",
                    "Dead end with “Direction change forbidden”"),
                    t("Diese Blöcke haben nur auf einer Seite Nachbarn. Ein Zug kann sie nur mit Richtungswechsel "
                            + "wieder verlassen, die Option verbietet das aber; im Automatikbetrieb bleibt er stehen. "
                            + "Handlung: die Option entfernen, wenn Züge dort wenden sollen: ",
                            "These blocks have neighbours on one side only. A train can only leave them with a "
                                    + "direction change, which the option forbids; in automatic mode it stays. "
                                    + "Action: remove the option if trains should reverse there: ") + liste(stumpf)
                            + ".", "S. 112", true, null);
        }
        // Zugposition hinter dem Blockende im gespeicherten Zustand wird nicht geprüft: Im Korpus stehen 13 % aller
        // aufgestellten Züge so, die Position ist offenbar kein Maß innerhalb des Blocks (Korpus 23.11.2026).
    }

    // --- Weitere Prüfungen aus dem Vergleich mit KI-Analysen (Anwender 20.11.2026) -----------------------------------

    /** Funktionen, die iTrain 6 beim Anlegen eines Zuges in Start und Stopp einträgt (Korpus 20.11.2026). */
    private static final Set<String> STANDARD_ZUGFUNKTIONEN = Set.of("Licht vorn", "Licht hinten",
            "Licht hinten/vorn Innenseite aus", "Innenbeleuchtung", "Nummernschild", "Zuglaufschild");

    void weiterePruefungen() {
        // Funktionen in Zug- und Routenaktionen, die kein Fahrzeug des Zuges hat (Handbuch S. 58)
        List<List<String>> fehlend = new ArrayList<>();
        for (Anlage.Zug z : a.zuege) {
            if (!z.aktiv() || z.teile().isEmpty()) {
                continue;
            }
            Set<String> hat = new HashSet<>();
            boolean bekannt = true;
            for (Anlage.Teil t0 : z.teile()) {
                Set<String> f = t0.name() == null ? null : a.fahrzeugFunktionen.get(t0.name());
                if (f == null) {
                    bekannt = t0.art().equals("ANONYM") && bekannt;
                    continue;
                }
                hat.addAll(f);
            }
            if (!bekannt || hat.isEmpty()) {
                continue;
            }
            Map<String, Set<String>> stellen = new LinkedHashMap<>();
            for (String f : a.zugFunktionen.getOrDefault(z.name(), List.of())) {
                // Die Standardaktionen, die iTrain in jeden neuen Zug schreibt, sind ohne Wirkung, aber harmlos.
                if (!hat.contains(f) && !STANDARD_ZUGFUNKTIONEN.contains(f)) {
                    stellen.computeIfAbsent(f, k -> new LinkedHashSet<>()).add(t("Start/Stopp des Zuges",
                            "train start/stop"));
                }
            }
            for (String r : z.routen()) {
                Anlage.Route ro = a.routen.get(r);
                if (ro == null || !ro.aktiv()) {
                    continue;
                }
                for (String f : a.routenFunktionen.getOrDefault(r, List.of())) {
                    if (!hat.contains(f)) {
                        stellen.computeIfAbsent(f, k -> new LinkedHashSet<>()).add(t("Route ", "route ") + r);
                    }
                }
            }
            stellen.forEach((f, st) -> fehlend.add(List.of(z.name(),
                    f.isEmpty() ? t("(ohne Namen)", "(no name)") : f, String.join(", ", st))));
        }
        // Lok-Funktionsschritte in Aktionen ("Lokomotive Funktion" mit genannter Lok)
        Map<List<String>, Set<String>> lokStellen = new LinkedHashMap<>();
        for (List<String> x : a.lokAktionFunktionen) {
            Anlage.Lok lok = a.loks.get(x.get(1));
            Set<String> hat = a.fahrzeugFunktionen.get(x.get(1));
            if (lok == null || !lok.aktiv() || hat == null || hat.isEmpty() || hat.contains(x.get(2))) {
                continue;
            }
            lokStellen.computeIfAbsent(List.of(x.get(1), x.get(2)), k -> new LinkedHashSet<>())
                    .add(t("Aktion „", "action “") + x.get(0) + t("“", "”"));
        }
        lokStellen.forEach((k, st) -> fehlend.add(List.of(t("Lok ", "Locomotive ") + k.get(0),
                k.get(1).isEmpty() ? t("(ohne Namen)", "(no name)") : k.get(1), String.join(", ", st))));
        if (!fehlend.isEmpty()) {
            befund(3, Art.HINWEIS, t("Funktionen in Aktionen, die kein Fahrzeug des Zuges hat",
                    "Functions in actions that no vehicle of the train has"),
                    t("Aktionen mit Funktionen, die in den Loks und Wagen des Zuges nicht vorhanden sind, führt iTrain "
                            + "nicht aus. Handlung: im Zug- bzw. Routeneditor die passende Funktion wählen oder sie "
                            + "der Lok bzw. dem Wagen zuweisen.",
                            "Actions with functions that the train's locomotives and wagons do not have are not "
                                    + "carried out. Action: choose the matching function in the train or route "
                                    + "editor, or assign it to the locomotive or wagon."),
                    "S. 58", false, new Tabelle(List.of(t("Zug / Lok", "Train / locomotive"),
                            t("Funktion", "Function"), t("Stelle", "Place")), fehlend));
        }
        // Bremsposition hinter oder auf der Stopp-Position (Handbuch S. 117)
        List<List<String>> bremse = new ArrayList<>();
        for (Anlage.Block b : a.bloecke.values()) {
            if (b.laenge() == null || b.laenge() <= 0) {
                continue;
            }
            for (Anlage.Richtung r : List.of(b.prev(), b.next())) {
                if (r.bremsen() == null || r.stopp() == null || r.bremsen() == 0 || r.stopp() == 0) {
                    continue;
                }
                double br = r.bremsen() > 0 ? r.bremsen() : b.laenge() + r.bremsen();
                double st = r.stopp() > 0 ? r.stopp() : b.laenge() + r.stopp();
                if (br > st - 0.5) {
                    bremse.add(List.of(b.name(), seite(r.seite()), zahl(br), zahl(st),
                            br > st + 0.5 ? t("Bremsen hinter Stopp", "brake beyond stop")
                                    : t("Bremsen = Stopp", "brake = stop")));
                }
            }
        }
        if (!bremse.isEmpty()) {
            befund(2, Art.HINWEIS, t("Bremsposition hinter oder auf der Stopp-Position",
                    "Brake position beyond or at the stop position"),
                    t("Die Bremsposition muss vor der Stopp-Position liegen, sonst bremst der Zug erst am Haltepunkt "
                            + "oder danach. Werte ab Blockanfang gerechnet.",
                            "The brake position must lie before the stop position, otherwise the train only brakes "
                                    + "at or after the stop point. Values measured from the block start."),
                    "S. 117", false, new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction"),
                            t("Bremsen (cm)", "Brake (cm)"), t("Stopp (cm)", "Stop (cm)"),
                            t("Problem", "Problem")), bremse));
        }
        // Routen mit inaktiven Blöcken (Release Notes 6.0.0: inaktive Blöcke gelten als nicht vorhanden)
        List<List<String>> inaktiv = new ArrayList<>();
        for (Anlage.Route r : a.routen.values()) {
            if (!r.aktiv()) {
                continue;
            }
            for (Anlage.Eintrag x : r.eintraege()) {
                List<String> ina = vorhanden(x.bloecke()).stream().map(Anlage.BlockSeite::block).distinct()
                        .filter(n -> !a.bloecke.get(n).aktiv()).toList();
                if (!ina.isEmpty()) {
                    long alle = vorhanden(x.bloecke()).stream().map(Anlage.BlockSeite::block).distinct().count();
                    inaktiv.add(List.of(r.name(), x.name(), String.join(", ", ina),
                            ina.size() == alle ? t("kein Block übrig", "no block left")
                                    : t("Alternativen bleiben", "alternatives remain")));
                }
            }
        }
        if (!inaktiv.isEmpty()) {
            boolean sperrt = inaktiv.stream().anyMatch(z -> z.get(3).equals(t("kein Block übrig", "no block left")));
            befund(sperrt ? 1 : 4, sperrt ? Art.FEHLER : Art.HINWEIS, t("Routen mit inaktiven Blöcken",
                    "Routes with inactive blocks"),
                    t("Seit iTrain 6 werden inaktive Blöcke in Routen ignoriert, als gäbe es sie nicht. Bleibt für einen "
                            + "Eintrag kein Block übrig, findet die Route keinen Weg. Handlung: Block aktivieren oder "
                            + "die Route ändern.",
                            "Since iTrain 6 inactive blocks in routes are ignored as if they did not exist. If no block "
                                    + "is left for an item, the route finds no path. Action: activate the block or "
                                    + "change the route."),
                    "Release Notes 6.0.0", false, new Tabelle(List.of(t("Route", "Route"), t("Eintrag", "Item"),
                            t("inaktiv", "inactive"), t("Folge", "Effect")), inaktiv));
        }
        // Bahnhofsblöcke außerhalb eines Bahnhofs, Blöcke ohne jede Verbindung
        Set<String> imBahnhof = new HashSet<>();
        a.bahnhoefe.forEach(bh -> bh.bloecke().forEach(bs -> imBahnhof.add(bs.block())));
        Set<String> inRoute = new HashSet<>();
        a.routen.values().forEach(r -> r.eintraege().forEach(x -> x.bloecke().forEach(bs -> inRoute.add(bs.block()))));
        Set<String> genannt = new HashSet<>();
        a.bloecke.values().forEach(b -> List.of(b.prev(), b.next())
                .forEach(r -> r.nachbarn().forEach(n -> genannt.add(n.block()))));
        List<String> bahnhofsblock = new ArrayList<>();
        List<String> isoliert = new ArrayList<>();
        for (Anlage.Block b : a.bloecke.values()) {
            if ("station".equals(b.typ()) && !imBahnhof.contains(b.name()) && !a.bahnhoefe.isEmpty()) {
                bahnhofsblock.add(b.name());
            }
            boolean weichenweg = a.weichenwegOhneBlock.stream().anyMatch(w -> w[0].equals(b.name()));
            if (b.prev().nachbarn().isEmpty() && b.next().nachbarn().isEmpty() && !genannt.contains(b.name())
                    && !inRoute.contains(b.name()) && !weichenweg) {
                isoliert.add(b.name());
            }
        }
        if (!bahnhofsblock.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Bahnhofsblöcke in keinem Bahnhof", "Station blocks in no station"),
                    t("Diese Blöcke haben den Typ \"Bahnhof\", gehören aber zu keinem Bahnhof: ",
                            "These blocks have the type \"Station\" but belong to no station: ")
                            + liste(bahnhofsblock) + t(". Routen mit Bahnhofseinträgen finden sie nicht.",
                                    ". Routes with station items do not find them."), "S. 111, S. 121", false, null);
        }
        if (!isoliert.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Blöcke ohne jede Verbindung", "Blocks without any connection"),
                    t("Diese Blöcke haben keinen Nachbarn, werden von keinem Block genannt und kommen in keiner Route "
                            + "vor (Rest einer Umplanung?): ", "These blocks have no neighbour, are named by no block "
                            + "and appear in no route (left over from a redesign?): ") + liste(isoliert) + ".",
                    "S. 120", true, null);
        }
        // Option "Kurzer Block" ohne NS-/NMBS-Signale (Handbuch S. 112)
        List<String> kurz = a.bloecke.values().stream().filter(b -> b.optionen().contains("short"))
                .map(Anlage.Block::name).toList();
        boolean nlBe = a.zubehoer.stream().anyMatch(z -> z.art().equals("signal") && z.typ() != null
                && (z.typ().startsWith("nl") || z.typ().startsWith("be")));
        if (!kurz.isEmpty() && !nlBe) {
            befund(0, Art.ANMERKUNG, t("Option \"Kurzer Block\" ohne NS- oder NMBS-Signale",
                    "Option \"Short block\" without NS or NMBS signals"),
                    t("Die Option wirkt nur bei den Signalsystemen NS und NMBS; hier bewirkt sie nichts (unschädlich): ",
                            "The option only has an effect with the NS and NMBS signal systems; here it does nothing "
                                    + "(harmless): ") + liste(kurz) + ".", "S. 112", false, null);
        }
        // Namen mit Leerzeichen am Anfang oder Ende
        if (!a.leerzeichenNamen.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Namen mit Leerzeichen am Anfang oder Ende",
                    "Names with spaces at the start or end"),
                    t("Solche Namen sind in Listen kaum zu unterscheiden und führen leicht zu Verwechslungen: ",
                            "Such names are hard to tell apart in lists and easily lead to mix-ups: ")
                            + liste(a.leerzeichenNamen) + ".", "S. 116", false, null);
        }
    }

    // --- Signale im Blockeditor (Signalregeln V01, Regeln 2B–2D, 3A) -------------------------------------------------

    private enum Rolle { HAUPT, MEHRFACH, VOR, RANGIER }

    /** Rolle deutscher Signaltypen; unbekannte Typen (andere Länder) bleiben ungeprüft. */
    private static Rolle rolle(String typ) {
        if (typ == null) {
            return null;
        }
        String t0 = typ.endsWith("f") ? typ.substring(0, typ.length() - 1) : typ;
        return switch (t0) {
            case "de_hp0_1", "de_hp0_2", "de_hp0_1_2" -> Rolle.HAUPT;
            case "de_hp0_1_2_sh1", "de_ks_h", "de_ks_m", "de_hl_m" -> Rolle.MEHRFACH;
            case "de_vr0_1_2", "de_ks_v" -> Rolle.VOR;
            case "de_sh0_1" -> Rolle.RANGIER;
            default -> null;
        };
    }

    /** Signal im falschen Feld des Blockeditors, z. B. Mehrfach-Signal zusätzlich im Feld Rangiersignal. */
    void signalfelder() {
        Map<String, String> typ = new HashMap<>();
        a.zubehoer.stream().filter(z -> z.art().equals("signal")).forEach(z -> typ.put(z.name(), z.typ()));
        List<List<String>> z = new ArrayList<>();
        Set<String> ungeprueft = new TreeSet<>();
        Map<String, List<String>> hauptIn = new LinkedHashMap<>();
        for (Anlage.Block b : a.bloecke.values()) {
            for (Anlage.Richtung r : List.of(b.prev(), b.next())) {
                for (String s : r.signale()) {
                    String[] f = s.split(":", 2);
                    String feld = f[0];
                    String name = f[1];
                    if (feld.equals("signal")) {
                        hauptIn.computeIfAbsent(name, k -> new ArrayList<>()).add(b.name() + " (" + seite(r.seite()) + ")");
                    }
                    Rolle ro = rolle(typ.get(name));
                    if (ro == null) {
                        if (typ.get(name) != null) {
                            ungeprueft.add(typ.get(name));
                        }
                        continue;
                    }
                    String problem = switch (feld) {
                        case "signal" -> ro == Rolle.VOR || ro == Rolle.RANGIER
                                ? t("im Feld Hauptsignal steht kein Hauptsignal", "no home signal in the home field")
                                : null;
                        case "shunt-signal" -> ro == Rolle.MEHRFACH
                                ? t("Mehrfach-Signal gehört nur in das Feld Hauptsignal",
                                        "a multiple signal belongs only in the home field")
                                : ro != Rolle.RANGIER ? t("im Feld Rangiersignal steht kein Rangiersignal",
                                        "no shunting signal in the shunting field") : null;
                        case "warning-signal", "side-warning-signal" -> ro != Rolle.VOR
                                ? t("im Feld Vorsignal steht kein Vorsignal", "no distant signal in the distant field")
                                : null;
                        default -> null;
                    };
                    if (problem != null) {
                        z.add(List.of(name, typ.get(name), b.name(), seite(r.seite()), feldName(feld), problem));
                    }
                }
            }
        }
        if (!z.isEmpty()) {
            befund(4, Art.FEHLER, t("Signal im falschen Feld des Blockeditors", "Signal in the wrong block field"),
                    t("Diese Signale stehen in einem Feld, das nicht zu ihrer Rolle passt. Ein Mehrfach-Signal "
                            + "(z. B. Ausfahrsignal mit Sh1, Ks-Signal) gehört nur in das Feld \"Hauptsignal\"; "
                            + "seine Rangier- und Vorsignalrolle ordnet iTrain selbst zu. Handlung: im Blockeditor "
                            + "auf dem Richtungs-Tab das falsche Feld leeren bzw. das Signal in das richtige Feld "
                            + "eintragen. Für die KI: gehört bei gewähltem Zusatz 3 in die Signalprüfung.",
                            "These signals are in a field that does not match their role. A multiple signal (e.g. "
                                    + "exit signal with Sh1, Ks signal) belongs only in the field \"Home signal\"; "
                                    + "iTrain assigns its shunting and distant role itself. Action: in the block "
                                    + "editor on the direction tab clear the wrong field or enter the signal in the "
                                    + "right field. For the AI: belongs in the signal check if extra 3 is chosen."),
                    "S. 118–119", false, new Tabelle(List.of(t("Signal", "Signal"), t("Typ", "Type"),
                            t("Block", "Block"), t("Richtung", "Direction"), t("Feld", "Field"),
                            t("Problem", "Problem")), z));
        } else if (!typ.isEmpty()) {
            long n = typ.values().stream().filter(x -> rolle(x) != null).count();
            if (n > 0) {
                ohne.add(t("Signale: Feld im Blockeditor passt zur Rolle (" + n + " Signale).",
                        "Signals: block field matches the role (" + n + " signals)."));
            }
        }
        List<String> mehrfach = new ArrayList<>();
        hauptIn.forEach((n, l) -> {
            if (l.size() > 1) {
                mehrfach.add(n + ": " + String.join(", ", l));
            }
        });
        if (!mehrfach.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Hauptsignal in mehreren Blöcken oder Richtungen",
                    "Home signal in several blocks or directions"),
                    t("Dasselbe Signal steht im Feld \"Hauptsignal\" mehrerer Blockrichtungen (z. B. "
                            + "Gruppenausfahrsignal; die Signalregeln behandeln das nicht): ",
                            "The same signal is in the field \"Home signal\" of several block directions (e.g. group "
                                    + "exit signal; the signal rules do not cover this): ") + String.join("; ", mehrfach)
                            + ".", "S. 118", false, null);
        }
        if (!ungeprueft.isEmpty()) {
            ohne.add(t("Signaltypen ohne Feldprüfung (Rolle nicht hinterlegt): ",
                    "Signal types without field check (role not known): ") + String.join(", ", ungeprueft) + ".");
        }
    }

    private String feldName(String feld) {
        return switch (feld) {
            case "signal" -> t("Hauptsignal", "Home signal");
            case "shunt-signal" -> t("Rangiersignal", "Shunting signal");
            case "warning-signal" -> t("Vorsignal (Signal)", "Distant signal (Signal)");
            case "side-warning-signal" -> t("Vorsignal (Block)", "Distant signal (Block)");
            default -> feld;
        };
    }

    private List<Anlage.BlockSeite> vorhanden(List<Anlage.BlockSeite> l) {
        return l.stream().filter(b -> a.bloecke.containsKey(b.block())).toList();
    }

    private static Set<String> blocke(List<Anlage.BlockSeite> l) {
        return l.stream().map(Anlage.BlockSeite::block).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private boolean benachbart(String x, String y) {
        Anlage.Block b = a.bloecke.get(x);
        Anlage.Block c = a.bloecke.get(y);
        return b != null && (nennt(b, y) || c != null && nennt(c, x));
    }

    private static boolean nennt(Anlage.Block b, String name) {
        return b.prev().nachbarn().stream().anyMatch(n -> n.block().equals(name))
                || b.next().nachbarn().stream().anyMatch(n -> n.block().equals(name));
    }

    /** Kürzester Weg im ungerichteten Blockgraphen (Liste der Blöcke) oder null. */
    private List<String> wegUngerichtet(Set<String> von, Set<String> nach) {
        Map<String, String> vor = new HashMap<>();
        Deque<String> q = new ArrayDeque<>();
        for (String v : von) {
            vor.put(v, null);
            q.add(v);
        }
        Map<String, Set<String>> adj = adjazenz();
        while (!q.isEmpty()) {
            String x = q.poll();
            if (nach.contains(x)) {
                List<String> w = new ArrayList<>();
                for (String y = x; y != null; y = vor.get(y)) {
                    w.add(0, y);
                }
                return w;
            }
            for (String n : adj.getOrDefault(x, Set.of())) {
                if (!vor.containsKey(n)) {
                    vor.put(n, x);
                    q.add(n);
                }
            }
        }
        return null;
    }

    private Map<String, Set<String>> adjazenzCache;

    private Map<String, Set<String>> adjazenz() {
        if (adjazenzCache == null) {
            adjazenzCache = new HashMap<>();
            for (Anlage.Block b : a.bloecke.values()) {
                for (Anlage.Richtung r : List.of(b.prev(), b.next())) {
                    for (Anlage.Nachbar n : r.nachbarn()) {
                        if (a.bloecke.containsKey(n.block())) {
                            adjazenzCache.computeIfAbsent(b.name(), k -> new LinkedHashSet<>()).add(n.block());
                            adjazenzCache.computeIfAbsent(n.block(), k -> new LinkedHashSet<>()).add(b.name());
                        }
                    }
                }
            }
        }
        return adjazenzCache;
    }

    /**
     * Gerichtete Erreichbarkeit: Knoten = (Block, Seite, über die der Zug den Block verlässt). Kante von (A, s) zu
     * jedem Nachbarn N in A.s; der Zug betritt N auf der Seite, die bei N angegeben ist, und verlässt ihn auf der
     * anderen. Richtungswechsel im Block, wenn die Route ihn erlaubt und der Block ihn nicht verbietet.
     */
    private boolean erreichbar(Anlage.Route r, List<Anlage.BlockSeite> von, List<Anlage.BlockSeite> nach,
            boolean wechsel) {
        Set<Knoten> ziel = new HashSet<>();
        for (Anlage.BlockSeite n : nach) {
            for (String s : seiten(n.seite())) {
                ziel.add(new Knoten(n.block(), s));
            }
        }
        Set<Knoten> gesehen = new HashSet<>();
        Deque<Knoten> q = new ArrayDeque<>();
        for (Anlage.BlockSeite v : von) {
            // Die Seite gilt beim Erreichen des Blocks (Handbuch S. 157), danach darf der Zug dort wenden
            // (Stefan, 28.12.2026: Pendelfahrt über 06–09)
            Anlage.Block vb = a.bloecke.get(v.block());
            boolean wendet = wechsel && (r.rangieren() || !vb.richtungswechselVerboten());
            for (String s : wendet ? List.of("prev", "next") : seiten(v.seite())) {
                Knoten k = new Knoten(v.block(), s);
                if (gesehen.add(k)) {
                    q.add(k);
                }
            }
        }
        while (!q.isEmpty()) {
            Knoten k = q.poll();
            Anlage.Block b = a.bloecke.get(k.block());
            if (b == null) {
                continue;
            }
            List<Knoten> weiter = new ArrayList<>();
            for (Anlage.Nachbar n : b.richtung(k.seite()).nachbarn()) {
                if (!a.bloecke.containsKey(n.block())) {
                    continue;
                }
                if (n.seite() == null || n.seite().equals("both")) {
                    weiter.add(new Knoten(n.block(), "prev"));
                    weiter.add(new Knoten(n.block(), "next"));
                } else {
                    weiter.add(new Knoten(n.block(), andere(n.seite())));
                }
            }
            for (Knoten w : weiter) {
                if (ziel.contains(w)) {
                    return true;
                }
                Anlage.Block wb = a.bloecke.get(w.block());
                List<Knoten> mit = new ArrayList<>(List.of(w));
                if (wechsel && (r.rangieren() || !wb.richtungswechselVerboten())) {
                    Knoten u = new Knoten(w.block(), andere(w.seite()));
                    if (ziel.contains(u)) {
                        return true;
                    }
                    mit.add(u);
                }
                for (Knoten m : mit) {
                    if (gesehen.add(m)) {
                        q.add(m);
                    }
                }
            }
        }
        return false;
    }

    private static List<String> seiten(String s) {
        return s == null || s.equals("both") ? List.of("prev", "next") : List.of(s);
    }

    private static String andere(String s) {
        return "prev".equals(s) ? "next" : "prev";
    }

    // --- Bremsweg im Block (Forum t=30642, Ludwig 10.12.2026, Anwender 11.12.2026) ----------------------------------

    /**
     * Links (Gleisverknüpfungen) im Gleisbild (Anwender 12.12.2026): Zwei zusammengehörende Links liegen in Teilen
     * desselben Blocks. Hat ein Block nur einen Link (oder eine ungerade Zahl), passt das Gegenstück nicht; ebenso
     * Links ohne Block, wenn ihre Zahl im Gleisbild ungerade ist.
     */
    void pruefungLinks() {
        Blockplan plan;
        try {
            plan = BlockplanLeser.lies(XmlNode.aus(a.wurzel));
        } catch (RuntimeException ex) {
            return;
        }
        List<List<String>> z = new ArrayList<>();
        plan.linksJeBlock().forEach((block, n) -> {
            if (n % 2 != 0) {
                z.add(List.of(block, String.valueOf(n), t("Gegenstück fehlt oder liegt in einem anderen Block",
                        "counterpart missing or in another block")));
            }
        });
        plan.linksOhneBlock().forEach((bild, n) -> {
            if (n % 2 != 0) {
                z.add(List.of(t("ohne Block (Gleisbild „" + bild + "“)", "without block (switchboard “" + bild + "”)"),
                        String.valueOf(n), t("ungerade Zahl, ein Link hat kein Gegenstück",
                        "odd number, one link has no counterpart")));
            }
        });
        if (!z.isEmpty()) {
            befund(4, Art.FEHLER, t("Link im Gleisbild ohne passendes Gegenstück", "Link in the switchboard without a "
                            + "matching counterpart"),
                    t("Ein Link verbindet zwei Stellen im Gleisbild. Beide Enden müssen im selben Block liegen; sonst "
                            + "passt die Verknüpfung nicht und iTrain kann den Weg nicht verfolgen. Im Gleisbildeditor "
                            + "den Link und sein Gegenstück demselben Block zuordnen oder den überzähligen Link "
                            + "entfernen.",
                            "A link connects two places in the switchboard. Both ends must lie in the same block; "
                                    + "otherwise the connection does not fit and iTrain cannot follow the path. In the "
                                    + "switchboard editor assign the link and its counterpart to the same block or "
                                    + "remove the surplus link."),
                    "–", false, new Tabelle(List.of(t("Block", "Block"), t("Links", "Links"), t("Befund", "Finding")),
                            z));
        }
    }

    /** Liegt eine Zelle des Blocks direkt am gezeichneten Bahnsteig {x, y, Breite, Höhe}? */
    private static boolean amBahnsteig(Blockplan.Lage lage, double[] r) {
        return lage != null && lage.zellen().stream().anyMatch(z -> z[0] >= r[0] - 1 && z[0] <= r[0] + r[2]
                && z[1] >= r[1] - 1 && z[1] <= r[1] + r[3]);
    }

    /** Bremsposition wie im Blockeditor (negativ = vom Blockende); „aus“ = Haken entfernt, iTrain bremst dynamisch. */
    private String bremsWert(Bremsweg.Eingabe e) {
        return e.bremse() == null ? t("aus", "off") : e.bremse() == 0 ? "0" : zahl(e.bremse()) + " cm";
    }

    void pruefungBremswege() {
        Bremsweg.Ergebnis e;
        try {
            e = Bremsweg.analysiere(XmlNode.aus(a.wurzel));
        } catch (RuntimeException ex) {
            return;
        }
        List<List<String>> stopp = new ArrayList<>();
        List<List<String>> traeg = new ArrayList<>();
        List<List<String>> letzter = new ArrayList<>();
        List<List<String>> rutsch = new ArrayList<>();
        List<List<String>> ueber = new ArrayList<>();
        List<List<String>> grenze = new ArrayList<>();
        boolean stoppHinweis = false;
        for (List<Bremsweg.Richtung> rl : e.bloecke().values()) {
            for (Bremsweg.Richtung r : rl) {
                Bremsweg.Fall f = r.schlechtester();
                String richtung = seite(r.nachNext() ? "next" : "prev");
                if (f.ueberDasEnde()) {
                    ueber.add(List.of(r.block(), richtung, zahl(f.e().laenge() - f.stopp()), zahl(f.durchrutsch()),
                            zahl(f.ueberEnde()), t("Stopp-Position auf -" + f.vorschlagStopp() + " cm",
                                    "stop position at -" + f.vorschlagStopp() + " cm")));
                }
                if (f.durchrutschGefahr()) {
                    rutsch.add(List.of(r.block(), richtung, zahl(f.e().laenge() - f.stopp()), zahl(f.durchrutsch()),
                            zahl(f.ueberEnde()), t("Stopp-Position auf -" + f.vorschlagStopp() + " cm",
                                    "stop position at -" + f.vorschlagStopp() + " cm")));
                }
                if (f.art() != null) {
                    String tipp;
                    if (f.verschoben() && f.bedarfStopp() <= f.platz0()
                            && (f.grund() == Bremsweg.Grund.STOPP || f.bedarf() * (1 - Bremsweg.varianz()) <= f.platz0())) {
                        tipp = t("Bremsposition auf 0 zurücksetzen (Platz dann " + zahl(f.platz0()) + " cm)",
                                "reset the brake position to 0 (space then " + zahl(f.platz0()) + " cm)");
                    } else if (f.grund() == Bremsweg.Grund.STOPP) {
                        tipp = f.vorschlagBremse() == null || f.vorschlagBremse() == 0
                                ? t("Stopp-Position oder Block verlängern", "move the stop position or lengthen the block")
                                : t("Bremsgeschwindigkeit von " + r.block() + " auf höchstens " + f.vorschlagBremse()
                                        + " km/h", "brake speed of " + r.block() + " at most " + f.vorschlagBremse()
                                        + " km/h");
                    } else {
                        tipp = f.e().vorblock() == null || f.vorschlag() == null || f.vorschlag() == 0
                                ? t("Trägheit der Lok prüfen", "check the inertia of the locomotive")
                                : t("„Halt erwarten“ in " + f.e().vorblock() + " auf höchstens " + f.vorschlag()
                                        + " km/h", "“Expect stop” in " + f.e().vorblock() + " at most " + f.vorschlag()
                                        + " km/h");
                    }
                    if (f.grund() == Bremsweg.Grund.STOPP) {
                        stoppHinweis |= f.art() == Art.HINWEIS;
                        stopp.add(List.of(r.block(), richtung, f.e().zug().name(),
                                zahl(Math.min(f.e().vb(), f.e().v())) + " km/h", bremsWert(f.e()), zahl(f.platz()),
                                zahl(f.bedarfStopp()), tipp));
                    } else {
                        traeg.add(List.of(r.block(), richtung, f.e().zug().name(), zahl(f.e().v()) + " km/h ("
                                + f.e().vQuelle() + ")", bremsWert(f.e()), zahl(f.platz()), zahl(f.bedarf()), tipp));
                    }
                }
                if (e.ab606()) {
                    for (Bremsweg.Fall x : r.faelle()) {
                        if (x.letzterZuKurz()) {
                            letzter.add(List.of(r.block(), richtung, x.e().zug().name(), zahl(x.platzLetzter()),
                                    zahl(x.bedarfStopp())));
                            break;
                        }
                    }
                }
            }
        }
        List<String> kopf = List.of(t("Block", "Block"), t("Richtung", "Direction"), t("Zug", "Train"),
                t("Geschwindigkeit", "Speed"), t("Bremsposition", "Brake position"), t("Platz (cm)", "Space (cm)"),
                t("Bedarf (cm)", "Needed (cm)"), t("Tipp", "Tip"));
        // Stefan, 29.12.2026: Der Wert erklärt oft allein, warum der Platz fehlt
        String platzText = t(" Der Platz zählt ab der Bremsposition; bei 0 oder „aus“ (Haken entfernt) zählt der ganze "
                + "Block ab dem Einfahrmelder.", " The space counts from the brake position; with 0 or “off” (box not "
                + "ticked) the whole block from the entry feedback counts.");
        if (!stopp.isEmpty()) {
            befund(3, stoppHinweis ? Art.HINWEIS : Art.ANMERKUNG,
                    t("Bremsweg bis zum Halt zu kurz", "Braking distance to the stop too short"),
                    t("Vom Bremsbeginn bis zur Stopp-Position reicht der Platz nicht, um aus der Bremsgeschwindigkeit "
                            + "mit der Bremsverzögerung der Lok anzuhalten (dazu Reaktionsverzögerung und "
                            + "Rückmeldungs-Offset). Der Zug hält dann zu spät. Gerechnet mit dem Geschwindigkeitsprofil "
                            + "der Hauptlok und dem Maßstab 1:" + zahl(e.massstab()) + ", Varianz " + Einstellungen.varianzProzent()
                            + " %; je Block und "
                            + "Richtung der ungünstigste Zug. Die Blockprüfung zeigt jeden Block mit Reglern.",
                            "From the start of braking to the stop position the space is not sufficient to stop from "
                                    + "the brake speed with the deceleration of the locomotive (plus reaction delay "
                                    + "and feedback offset). The train then stops too late. Calculated with the speed "
                                    + "profile of the main locomotive and scale 1:" + zahl(e.massstab())
                                    + ", variance " + Einstellungen.varianzProzent() + " %; per block and direction the least favourable train. The "
                                    + "block check shows each block with sliders.") + platzText,
                    "S. 48–49, S. 116–118, S. 122; Forum (Ludwig, Xander)", true, new Tabelle(kopf, stopp));
        }
        if (!traeg.isEmpty()) {
            befund(4, Art.ANMERKUNG, t("Trägheit reicht für die Einfahrt nicht", "Inertia not sufficient for entry"),
                    t("Mit der Trägheitssimulation der Lok käme der Zug aus „Halt erwarten“ des Vorblocks erst nach "
                            + "der Stopp-Position zum Stehen. iTrain bremst bis zur Bremsgeschwindigkeit auf dem "
                            + "vorhandenen Platz und muss dafür stärker bremsen als eingestellt; ob es das tut, ist nicht "
                            + "dokumentiert. Genannt ist je Block und Richtung der ungünstigste Zug. Abhilfe nur bei "
                            + "Bedarf: Bremsposition auf 0 setzen, bei der Lok die Stufenverzögerung beim Bremsen "
                            + "verkleinern (gilt für diese Lok in allen Blöcken) oder „Halt erwarten“ im Vorblock "
                            + "senken (gilt für alle Züge). Hält der Zug sauber, ist nichts zu tun.",
                            "With the inertia simulation of the locomotive the train would only come to a halt "
                                    + "from “Expect stop” of the previous block after the stop position. iTrain brakes "
                                    + "to the brake speed within the available space and has to brake harder than set; "
                                    + "whether it does so is not documented. The least favourable train is named per "
                                    + "block and direction. Remedy only if needed: set the brake position to 0, "
                                    + "reduce the step delay for braking of the locomotive (applies to this "
                                    + "locomotive in all blocks) or lower “Expect stop” in the previous block "
                                    + "(applies to all trains). If the train stops cleanly, nothing needs to be done.")
                            + platzText,
                    "S. 48–49, S. 122; Forum (Ludwig)", true, new Tabelle(kopf, traeg));
        }
        if (!rutsch.isEmpty()) {
            befund(2, Art.HINWEIS, t("Stopp-Position am Blockende (Durchrutschgefahr)",
                            "Stop position at the block end (risk of overrunning)"),
                    t("Die Stopp-Position ist 0 oder nicht gesetzt: Der Zug hält genau am Blockende und kann darüber "
                            + "hinausrutschen. iTrain schätzt die Position seit dem letzten Rückmelder; mit " + Einstellungen.varianzProzent() + " % Varianz dieser "
                            + "Strecke hält der Zug vor oder hinter der Stopp-Position (Durchrutschweg). Eine "
                            + "Stopp-Position 0 (Halt genau am Blockende) ist immer zu knapp. Abhilfe: Stopp-Position "
                            + "weiter vor das Blockende legen (negativer Wert vom Ende) oder einen Rückmelder kurz vor "
                            + "dem Halt einbauen.",
                            "The stop position is 0 or not set: the train stops exactly at the block end and may "
                                    + "slide beyond it. iTrain estimates the position since the last feedback; with " + Einstellungen.varianzProzent() + " % variance "
                                    + "of this distance the train stops before or behind the stop position (overrun "
                                    + "distance). A stop position 0 (stop exactly at the block end) is always too "
                                    + "tight. Remedy: move the stop position further from the block end (negative "
                                    + "value from the end) or add a feedback shortly before the stop."),
                    "S. 116–117", true,
                    new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction"),
                            t("Stopp vor dem Ende (cm)", "Stop before the end (cm)"),
                            t("Durchrutschweg ± (cm)", "Overrun ± (cm)"), t("über das Ende (cm)", "beyond the end (cm)"),
                            t("Tipp", "Tip")), rutsch));
        }
        // Grenzzeichen am Einfahrende (Handbuch S. 117): nutzbare Länge = Grenzzeichen bis Stopp-Position. Liegt das
        // Grenzzeichen auf oder hinter der Stopp-Position, passt kein Zug hinter das Grenzzeichen.
        for (Blockplan.Block b : e.plan().bloecke().values()) {
            if (b.laenge <= 0) {
                continue;
            }
            // Einrichtungsverkehr: nach „Vorherige“ fährt kein Zug, der Wert wirkt nicht (Rimbert 23.12.2026, TB32)
            for (int si = "single".equals(b.richtung) ? 1 : 0; si < 2; si++) {
                Double[] p = b.positionen[si];
                if (p == null || p[0] == null || p[0] <= 0) {
                    continue;
                }
                double l = b.laenge;
                double st = p[2] == null || p[2] == 0 ? l : p[2] > 0 ? p[2] : l + p[2];
                if (p[0] >= st - 0.05 && !(p[2] != null && p[2] != 0 && st < l / 3)) {
                    grenze.add(List.of(b.name, seite(si == 1 ? "next" : "prev"), zahl(p[0]), zahl(st),
                            t("Grenzzeichen verkleinern oder Stopp-Position prüfen",
                                    "reduce the clearance or check the stop position")));
                }
            }
        }
        // Stopp-Position im ersten Drittel des Blocks (Anwender 16.12.2026, Arbeitszimmer: stop="1.0" in fast allen
        // Blöcken): positive Werte zählen ab Blockanfang (Handbuch S. 117); der Zug soll gleich nach der Einfahrt
        // halten, Bremsen ist nicht möglich. Meist ist das Vorzeichen vertauscht.
        List<List<String>> vomAnfang = new ArrayList<>();
        for (Blockplan.Block b : e.plan().bloecke().values()) {
            if (b.laenge <= 0 || BlockplanAnsicht.unveraenderlich(b)) {
                continue;
            }
            // Einrichtungsverkehr: nach „Vorherige“ fährt kein Zug, der Wert wirkt nicht (Rimbert 23.12.2026, TB32)
            for (int si = "single".equals(b.richtung) ? 1 : 0; si < 2; si++) {
                Double[] p = b.positionen[si];
                if (p == null || p[2] == null || p[2] == 0) {
                    continue;
                }
                double l = b.laenge;
                double st = p[2] > 0 ? p[2] : l + p[2];
                if (st < l / 3) {
                    vomAnfang.add(List.of(b.name, seite(si == 1 ? "next" : "prev"), zahl(l), zahl(p[2]), zahl(st),
                            t("Stopp-Position -" + zahl(Math.max(1, st)) + " (vor dem Ende)",
                                    "stop position -" + zahl(Math.max(1, st)) + " (before the end)")));
                }
            }
        }
        // Bahnsteig im Gleisbild gezeichnet, aber im Block nicht eingetragen (Anwender 16.12.2026, Arbeitszimmer:
        // Bahnsteig zwischen BM008 und BM006): Blöcke mit einer Zelle direkt am gezeichneten Bahnsteig
        List<List<String>> bsFehlt = new ArrayList<>();
        java.util.Set<String> bsGesehen = new java.util.HashSet<>();
        for (String gb : e.plan().gleisbilder()) {
            for (double[] r : e.plan().bahnsteige(gb)) {
                // Schon bei einem Block daneben eingetragen: der Bahnsteig gehört dorthin (Christian, Forum
                // 25.12.2026, Phantasia: Block 12 neben dem Bahnsteig von Hbf Gl. 4)
                if (e.plan().bloecke().values().stream().anyMatch(b -> amBahnsteig(b.lagen.get(gb), r)
                        && (Bremsweg.bahnsteig(e.blockKnoten().get(b.name), true) != null
                        || Bremsweg.bahnsteig(e.blockKnoten().get(b.name), false) != null))) {
                    continue;
                }
                for (Blockplan.Block b : e.plan().bloecke().values()) {
                    Blockplan.Lage lage = b.lagen.get(gb);
                    if (lage == null || BlockplanAnsicht.unveraenderlich(b) || bsGesehen.contains(b.name)) {
                        continue;
                    }
                    if (!amBahnsteig(lage, r)) {
                        continue;
                    }
                    XmlNode bk = e.blockKnoten().get(b.name);
                    if (Bremsweg.bahnsteig(bk, true) == null && Bremsweg.bahnsteig(bk, false) == null) {
                        bsGesehen.add(b.name);
                        boolean bahnhof = bk != null && "station".equals(bk.getAttribute("type"));
                        bsFehlt.add(List.of(b.name, gb, bahnhof ? t("Bahnhof", "station") : t("kein Bahnhof", "no station"),
                                bahnhof ? t("Bahnsteig je Richtung eintragen (Seite, Anfang, Länge)",
                                        "enter the platform per direction (side, start, length)")
                                        : t("Typ „Bahnhof“ wählen, dann Bahnsteig eintragen",
                                        "choose type “Station”, then enter the platform")));
                    }
                }
            }
        }
        if (!bsFehlt.isEmpty()) {
            befund(2, Art.HINWEIS, t("Bahnsteig im Gleisbild gezeichnet, aber nicht im Block eingetragen",
                            "Platform drawn in the track plan but not entered in the block"),
                    t("Neben diesen Blöcken ist im Gleisbild ein Bahnsteig gezeichnet. Im Blockeditor ist aber kein "
                            + "Bahnsteig eingetragen. Die Zeichnung ist nur Dekoration; iTrain richtet Züge nur an "
                            + "einem im Block eingetragenen Bahnsteig aus (Option „Zug am Bahnsteig ausrichten“ der "
                            + "Zuggattung). Die Rubrik „Bahnsteig“ erscheint nur bei Blöcken vom Typ „Bahnhof“.",
                            "A platform is drawn next to these blocks in the track plan, but no platform is entered "
                                    + "in the block editor. The drawing is decoration only; iTrain aligns trains only at "
                                    + "a platform entered in the block (train type option “Align train at platform”). "
                                    + "The “Platform” section only appears for blocks of type “Station”."),
                    "S. 55, S. 121", true,
                    new Tabelle(List.of(t("Block", "Block"), t("Gleisbild", "Track plan"), t("Typ", "Type"),
                            t("Tipp", "Tip")), bsFehlt));
        }
        if (!vomAnfang.isEmpty()) {
            befund(2, Art.FEHLER, t("Stopp-Position am Blockanfang (vermutlich Vorzeichen vertauscht)",
                            "Stop position at the block start (sign probably swapped)"),
                    t("Positive Werte der Stopp-Position zählen ab Blockanfang, negative ab Blockende. Bei diesen "
                            + "Blockrichtungen liegt der Halt im ersten Drittel des Blocks, oft nur 1 cm nach der "
                            + "Einfahrt. Der Zug kann dann nicht bremsen und hält zu spät oder fährt in den nächsten "
                            + "Block. Vermutlich ist der Wert mit Minus gemeint (Abstand vor dem Blockende). Handlung: "
                            + "Gleisbild-Editor öffnen (Menü „Bearbeiten“ → „Gleisbild“) und dort den Block doppelklicken, Registerkarte der Fahrtrichtung, Stopp-Position mit Minus eintragen.",
                            "Positive stop positions count from the block start, negative ones from the block end. For "
                                    + "these block directions the stop lies in the first third of the block, often "
                                    + "only 1 cm after the entry. The train cannot brake and stops too late or runs "
                                    + "into the next block. The value is probably meant with a minus (distance before "
                                    + "the block end). Action: open the switchboard editor (menu “Edit” → “Switchboard”) and double-click the block there, tab of the direction, enter "
                                    + "the stop position with a minus."),
                    "S. 117", false,
                    new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction"), t("Länge (cm)", "Length (cm)"),
                            t("Stopp eingetragen", "Stop entered"), t("Halt ab Anfang (cm)", "Stop from start (cm)"),
                            t("Tipp", "Tip")), vomAnfang));
        }
        if (!grenze.isEmpty()) {
            befund(2, Art.FEHLER, t("Grenzzeichen auf oder hinter der Stopp-Position",
                            "Clearance at or beyond the stop position"),
                    t("Das Grenzzeichen gibt an, wie viel Platz am Anfang des Blocks in Fahrtrichtung frei bleiben "
                            + "muss, damit die Weiche davor freigegeben wird. Die nutzbare Länge reicht vom Grenzzeichen "
                            + "bis zur Stopp-Position. Bei diesen Blöcken ist sie 0: Kein Zug kann so halten, dass die "
                            + "Weiche davor frei wird.",
                            "The clearance states how much space must stay free at the start of the block in travel "
                                    + "direction before the turnout in front is released. The usable length runs from "
                                    + "the clearance to the stop position. For these blocks it is 0: no train can "
                                    + "stop so that the turnout in front is released."),
                    "S. 117", false,
                    new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction"),
                            t("Grenzzeichen ab Anfang (cm)", "Clearance from start (cm)"),
                            t("Stopp ab Anfang (cm)", "Stop from start (cm)"), t("Tipp", "Tip")), grenze));
        }
        if (!ueber.isEmpty()) {
            befund(2, Art.ANMERKUNG, t("Durchrutschweg reicht über das Blockende",
                            "Overrun distance reaches beyond the block end"),
                    t("iTrain schätzt die Position des Zuges seit dem letzten Rückmelder. Mit " + Einstellungen.varianzProzent() + " % Varianz dieser "
                            + "Strecke kann der Zug vor oder hinter der Stopp-Position halten. Bei diesen Blöcken reicht "
                            + "dieser Bereich über das Blockende. Abhilfe: Stopp-Position etwas weiter vor das Ende "
                            + "legen oder einen Rückmelder kurz vor dem Halt einbauen.",
                            "iTrain estimates the position of the train since the last feedback. With " + Einstellungen.varianzProzent() + " % variance "
                                    + "of this distance the train may stop before or behind the stop position. For "
                                    + "these blocks this range reaches beyond the block end. Remedy: move the stop "
                                    + "position a little further from the end or add a feedback shortly before the "
                                    + "stop."),
                    "S. 116–117", true,
                    new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction"),
                            t("Stopp vor dem Ende (cm)", "Stop before the end (cm)"),
                            t("Durchrutschweg ± (cm)", "Overrun ± (cm)"), t("über das Ende (cm)", "beyond the end (cm)"),
                            t("Tipp", "Tip")), ueber));
        }
        if (!letzter.isEmpty()) {
            befund(4, Art.ANMERKUNG, t("Halt auf dem letzten Rückmelder zu knapp (ab iTrain 6.0.6)",
                    "Stop on the last feedback too tight (from iTrain 6.0.6)"),
                    t("Ab 6.0.6 fährt iTrain bis zum letzten Rückmelder, wenn die Stopp-Position darin liegt. Die "
                            + "Bremsung aus der Bremsgeschwindigkeit muss dann auf diesem Melder Platz haben, sonst "
                            + "wirkt er nur als Nothalt. Melder verlängern oder Bremsgeschwindigkeit senken.",
                            "From 6.0.6 iTrain drives up to the last feedback if the stop position lies in it. "
                                    + "Braking from the brake speed must then fit on this feedback, otherwise it only "
                                    + "acts as an emergency stop. Lengthen the feedback or lower the brake speed."),
                    "Forum (Xander Berkhout, Ludwig)", true,
                    new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction"), t("Zug", "Train"),
                            t("Platz auf dem Melder (cm)", "Space on the feedback (cm)"),
                            t("Bedarf (cm)", "Needed (cm)")), letzter));
        }
        if (!e.ohneProfil().isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Bremsweg nicht berechenbar", "Braking distance cannot be calculated"),
                    t("Diese Hauptloks haben kein Geschwindigkeitsprofil oder keine Trägheit beim Bremsen; für ihre Züge "
                            + "rechnet die Bremswegprüfung nicht: ", "These main locomotives have no speed profile or "
                            + "no braking inertia; the braking check does not calculate their trains: ")
                            + liste(e.ohneProfil()) + ".", "S. 48–49", false, null);
        }
    }

    // --- Zusatz 1: Zugtabelle -------------------------------------------------------------------------------------

    private Tabelle zugtabelle(List<String> hinweise) {
        List<List<String>> z = new ArrayList<>();
        List<String> unsicher = new ArrayList<>();
        List<Anlage.Zug> zs = new ArrayList<>(a.zuege);
        zs.sort(Comparator.comparing((Anlage.Zug x) -> !x.aktiv()).thenComparing(x -> x.name().toLowerCase(Locale.ROOT)));
        for (Anlage.Zug x : zs) {
            String name = x.name() + (x.aktiv() ? "" : " (" + t("inaktiv", "inactive") + ")");
            String g = x.gattung() == null ? "–" : x.gattung();
            if (x.teile().isEmpty()) {
                z.add(List.of(name, g, t("leer", "empty"), "", "", "0"));
                continue;
            }
            double lok = 0;
            double wag = 0;
            boolean lokFehlt = false;
            boolean wagFehlt = false;
            for (Anlage.Teil teil : x.teile()) {
                boolean istLok = teil.art().equals("LOK");
                if (teil.laenge() == null || teil.laenge() <= 0) {
                    if (istLok) {
                        lokFehlt = true;
                    } else {
                        wagFehlt = true;
                    }
                } else if (istLok) {
                    lok += teil.laenge();
                } else {
                    wag += teil.laenge();
                }
            }
            String fehlt = t("fehlt", "missing");
            boolean fehlend = lokFehlt || wagFehlt;
            if (fehlend) {
                unsicher.add(x.name());
            }
            z.add(List.of(name, g, lokFehlt ? fehlt : zahl(lok), wagFehlt ? fehlt : zahl(wag),
                    (fehlend ? "≥ " : "") + zahl(lok + wag), String.valueOf(x.teile().size())));
        }
        if (!unsicher.isEmpty()) {
            hinweise.add(t("Wegen fehlender Längen nicht sicher bewertbar: ",
                    "Cannot be assessed with certainty because of missing lengths: ") + liste(unsicher) + ".");
        }
        hinweise.add(t("Längen über Puffer. Quellen: Handbuch S. 42, S. 52, S. 57.",
                "Lengths over buffers. Sources: manual p. 42, p. 52, p. 57."));
        return new Tabelle(List.of(t("Zug", "Train"), t("Zuggattung", "Train type"), t("Loks (cm)", "Locos (cm)"),
                t("Wagen (cm)", "Wagons (cm)"), t("Gesamt (cm)", "Total (cm)"), t("Fahrzeuge", "Vehicles")), z);
    }

    // --- Zusatz 2: Bahnsteige -------------------------------------------------------------------------------------

    private Tabelle bahnsteige(List<String> hinweise) {
        Map<String, String> bahnhof = new HashMap<>();
        for (Anlage.Bahnhof bh : a.bahnhoefe) {
            for (Anlage.BlockSeite bs : bh.bloecke()) {
                bahnhof.putIfAbsent(bs.block(), bh.name());
            }
        }
        boolean irgendeiner = a.bloecke.values().stream()
                .anyMatch(b -> b.prev().bahnsteig() != null || b.next().bahnsteig() != null);
        List<List<String>> z = new ArrayList<>();
        double maxGanz = 0;
        for (Anlage.Block b : a.bloecke.values()) {
            if (b.laenge() == null || b.laenge() <= 0) {
                continue;
            }
            for (Anlage.Richtung r : List.of(b.prev(), b.next())) {
                if (irgendeiner ? r.bahnsteig() == null : !"station".equals(b.typ())) {
                    continue;
                }
                double l = b.laenge();
                double gz = r.grenzzeichen() == null ? 0 : r.grenzzeichen();
                boolean stoppGesetzt = r.stopp() != null && r.stopp() != 0;
                double stopp = !stoppGesetzt ? l : r.stopp() > 0 ? r.stopp() : l + r.stopp();
                double nutzbar = stopp - gz;
                List<String> h = new ArrayList<>();
                if (!stoppGesetzt) {
                    h.add(t("Stopp nicht gesetzt", "stop not set"));
                }
                String bh = bahnhof.getOrDefault(b.name(), "–");
                if (!irgendeiner) {
                    z.add(List.of(bh, b.name(), seite(r.seite()), zahl(l), zahl(nutzbar)));
                    continue;
                }
                double ps = r.bahnsteig().start();
                double pe = ps + r.bahnsteig().laenge();
                double ganz = Math.max(0, Math.min(pe, stopp) - Math.max(ps, gz));
                maxGanz = Math.max(maxGanz, ganz);
                if (pe > l + 0.5) {
                    h.add(t("ragt über das Blockende", "extends beyond the block end"));
                }
                if (ps < gz - 0.5) {
                    h.add(t("beginnt vor dem Grenzzeichen", "starts before the clearance point"));
                }
                if (pe > stopp + 0.5) {
                    h.add(t("endet hinter der Stopp-Position", "ends beyond the stop position"));
                }
                if (r.bahnsteig().laenge() > nutzbar + 0.5) {
                    h.add(t("länger als nutzbar", "longer than usable"));
                }
                z.add(List.of(bh, b.name(), seite(r.seite()), zahl(l), zahl(nutzbar), zahl(ps) + "–" + zahl(pe),
                        zahl(ganz), zahl(nutzbar), String.join("; ", h)));
            }
        }
        List<String> ohneAusrichtung = a.gattungen.values().stream()
                .filter(g -> !g.optionen().contains("platform_align")).map(Anlage.Gattung::name).toList();
        if (!ohneAusrichtung.isEmpty()) {
            hinweise.add(t("Zuggattungen ohne \"Zug am Bahnsteig ausrichten\" (Züge halten am Blockende): ",
                    "Train types without \"Align train at platform\" (trains stop at the block end): ")
                    + liste(ohneAusrichtung) + t(" (Handbuch S. 55).", " (manual p. 55)."));
        }
        if (!irgendeiner) {
            hinweise.add(0, t("Keine Bahnsteige eingetragen. Die Tabelle nennt je Bahnhofsblock die nutzbare Länge.",
                    "No platforms entered. The table gives the usable length per station block."));
            return new Tabelle(List.of(t("Bahnhof", "Station"), t("Block", "Block"), t("Richtung", "Direction"),
                    t("Block (cm)", "Block (cm)"), t("max. im Block (cm)", "max. in block (cm)")), z);
        }
        if (maxGanz > 0) {
            double mg = maxGanz;
            List<String> lang = new ArrayList<>();
            for (Anlage.Zug x : a.zuege) {
                double s = x.teile().stream().filter(tt -> tt.laenge() != null).mapToDouble(Anlage.Teil::laenge).sum();
                if (x.aktiv() && s > mg + 0.5) {
                    lang.add(x.name() + " (" + zahl(s) + " cm)");
                }
            }
            if (!lang.isEmpty()) {
                hinweise.add(t("Aktive Züge, die länger sind als der längste Bahnsteigbereich (" + zahl(mg)
                        + " cm, ganz am Bahnsteig); sie können trotzdem halten, wenn sie in den Block passen: ",
                        "Active trains longer than the longest platform area (" + zahl(mg) + " cm, fully at the "
                                + "platform); they can still stop if they fit into the block: ") + liste(lang) + ".");
            }
        }
        hinweise.add(t("Quellen: Handbuch S. 117, S. 121, S. 55.", "Sources: manual p. 117, p. 121, p. 55."));
        return new Tabelle(List.of(t("Bahnhof", "Station"), t("Block", "Block"), t("Richtung", "Direction"),
                t("Block (cm)", "Block (cm)"), t("nutzbar (cm)", "usable (cm)"),
                t("Bahnsteig von–bis (cm)", "Platform from–to (cm)"),
                t("max. ganz am Bahnsteig (cm)", "max. fully at platform (cm)"),
                t("max. im Block (cm)", "max. in block (cm)"), t("Hinweis", "Note")), z);
    }

    // --- Ausgabe --------------------------------------------------------------------------------------------------

    /** Schreibt die Vorprüfung als Text für die KI. */
    public static Path schreibe(Ergebnis e, Path ordner, String programmVersion) throws IOException {
        Path ziel = ordner.resolve(e.deutsch() ? DATEINAME : DATEINAME_EN);
        Files.writeString(ziel, alsText(e, programmVersion), StandardCharsets.UTF_8);
        return ziel;
    }

    public static String alsText(Ergebnis e, String programmVersion) {
        boolean de = e.deutsch();
        StringBuilder sb = new StringBuilder();
        sb.append(de ? "VORPRÜFUNG DURCH DAS PROGRAMM iTrain-Analyse " : "PRE-CHECK BY THE PROGRAM iTrain-Analyse ")
                .append(programmVersion).append('\n');
        sb.append(de ? "Projektdatei: " : "Project file: ").append(e.datei()).append('\n');
        sb.append(de ? "Für die KI: Regel P12 des Prompts. Die Werte stammen aus der Projektdatei und sind nach dem "
                + "Prüfkatalog des Prompts berechnet. Übernimm sie, prüfe drei Befunde stichprobenhaft an den "
                + "Rohdaten und ergänze die Prüfungen, die hier nicht stehen."
                : "For the AI: rule P12 of the prompt. The values come from the project file and are calculated "
                        + "according to the checklist of the prompt. Adopt them, spot-check three findings against "
                        + "the raw data and add the checks that are not listed here.").append("\n\n");
        sb.append(de ? "EINGANGSCHECK\n" : "ENTRY CHECK\n");
        for (String[] z : e.eingangscheck()) {
            sb.append(z[0]).append(": ").append(z[1]).append('\n');
        }
        sb.append('\n').append(de ? "BEFUNDE\n" : "FINDINGS\n");
        zuerst(e).forEach(z -> sb.append(z).append('\n'));
        if (e.befunde().isEmpty()) {
            sb.append(de ? "Keine.\n" : "None.\n");
        }
        int nr = 0;
        for (Befund b : e.befunde()) {
            nr++;
            sb.append('V').append(nr).append(" | ").append(b.stufe() == 0 ? (de ? "Anmerkungen" : "Notes")
                    : (de ? "Stufe " : "Stage ") + b.stufe()).append(" | ").append(art(b.art(), de))
                    .append(b.vermutlich() ? (de ? " (vermutlich)" : " (probably)") : "").append(" | ")
                    .append(b.titel()).append('\n');
            sb.append("   ").append(b.text().replace("\n", "\n   ")).append('\n');
            if (b.tabelle() != null) {
                tabelle(sb, b.tabelle(), "   ");
            }
            sb.append("   ").append(de ? "(Quelle: Handbuch " : "(Source: manual ")
                    .append(de ? b.quelle() : b.quelle().replace("S.", "p.")).append(")\n");
        }
        sb.append('\n').append(de ? "OHNE BEFUND\n" : "NO FINDINGS\n");
        for (String o : e.ohneBefund()) {
            sb.append("- ").append(o).append('\n');
        }
        if (e.zugtabelle() != null) {
            sb.append('\n').append(de ? "ZUSATZ 1: ZUGTABELLE\n" : "EXTRA 1: TRAIN TABLE\n");
            tabelle(sb, e.zugtabelle(), "");
            e.zugHinweise().forEach(h -> sb.append(h).append('\n'));
        }
        if (e.bahnsteige() != null) {
            sb.append('\n').append(de ? "ZUSATZ 2: BAHNSTEIGE, BLOCKLÄNGEN UND HALTEPUNKTE\n"
                    : "EXTRA 2: PLATFORMS, BLOCK LENGTHS AND STOP POINTS\n");
            tabelle(sb, e.bahnsteige(), "");
            e.bahnsteigHinweise().forEach(h -> sb.append(h).append('\n'));
        }
        sb.append('\n').append(de ? "NICHT IM PROGRAMM GEPRÜFT (Aufgabe der KI): Zugoptionen und Eventintervalle, "
                + "Release Notes, Aktionen (außer Funktionen, \"Zufällig\" allein und Selbstaufruf), \"Kritisch\" an Blöcken, Blocktyp und Blockoptionen im Zusammenhang, Weichen-"
                + "Belegtmelder, Geschwindigkeitsprofile fachlich, Zusatz 3 Signale (außer Feld im Blockeditor), Zusatzauftrag.\n"
                : "NOT CHECKED BY THE PROGRAM (task of the AI): train options and event intervals, release notes, "
                        + "actions (except functions, \"Random\" alone and self-calls), \"Critical\" on blocks, block type and block options in context, turnout occupancy "
                        + "feedbacks, speed profiles, extra 3 signals (except block field), additional task.\n");
        return sb.toString();
    }

    /** Lesefassung für das Fenster der Kurzprüfung: Befunde nach Stufen, ohne Hinweise an die KI. */
    public static String uebersicht(Ergebnis e) {
        boolean de = e.deutsch();
        StringBuilder sb = new StringBuilder();
        if (e.befunde().isEmpty()) {
            sb.append(de ? "Keine Befunde.\n" : "No findings.\n");
        } else {
            zuerst(e).forEach(z -> sb.append(z).append('\n'));
            sb.append('\n');
        }
        int nr = 0;
        for (Befund b : e.befunde()) {
            nr++;
            sb.append(nr).append(". ").append(b.titel()).append("  (")
                    .append(b.stufe() == 0 ? (de ? "Anmerkung" : "note") : (de ? "Stufe " : "stage ") + b.stufe())
                    .append(", ").append(art(b.art(), de)).append(b.vermutlich() ? (de ? ", vermutlich" : ", probably")
                            : "").append(")\n");
            sb.append("   ").append(b.text().replace("\n", "\n   ")).append('\n');
            if (b.tabelle() != null) {
                tabelle(sb, b.tabelle(), "   ");
            }
            sb.append("   ").append(de ? "Quelle: Handbuch " : "Source: manual ")
                    .append(de ? b.quelle() : b.quelle().replace("S.", "p.")).append("\n\n");
        }
        sb.append(de ? "OHNE BEFUND\n" : "NO FINDINGS\n");
        for (String o : e.ohneBefund()) {
            sb.append("- ").append(o).append('\n');
        }
        return sb.toString();
    }

    private static void tabelle(StringBuilder sb, Tabelle t, String einzug) {
        sb.append(einzug).append(String.join(" | ", t.kopf())).append('\n');
        for (List<String> z : t.zeilen()) {
            sb.append(einzug).append(String.join(" | ", z)).append('\n');
        }
    }

    static String art(Art a, boolean de) {
        return switch (a) {
            case FEHLER -> de ? "Fehler" : "Error";
            case HINWEIS -> de ? "Hinweis" : "Warning";
            case ANMERKUNG -> de ? "Anmerkung" : "Note";
        };
    }

    /** Alle Handbuchseiten, die in den Befunden als Quelle stehen. */
    public static Set<Integer> seiten(Ergebnis e) {
        Set<Integer> s = new TreeSet<>();
        for (Befund b : e.befunde()) {
            s.addAll(HandbuchAuszug.seitenAus(b.quelle()));
        }
        return s;
    }

    // --- Hilfen ---------------------------------------------------------------------------------------------------

    /**
     * Weichen und Kreuzungen ohne Namen (Forum p=286424, Freddy: Züge bleiben vor solchen Weichen stehen). Zwei
     * Fälle: Das Symbol hat kein Objekt, oder die Weiche hat inzwischen einen Namen und nur die Blockverbindung ist
     * veraltet. Die Diagnose von iTrain prüft das Gleisbild nicht (S. 187).
     */
    private void weichenOhneNamen() {
        List<List<String>> wege = new ArrayList<>();
        for (String[] w : a.verbindungOhneWeichenname) {
            wege.add(List.of(w[0], seite(w[1]), w[2]));
        }
        Tabelle tabelle = wege.isEmpty() ? null : new Tabelle(List.of(t("Block", "Block"), t("Richtung", "Direction"),
                t("Weg zu Block", "path to block")), wege);
        if (!a.weichenOhneNamen.isEmpty()) {
            List<String> orte = new ArrayList<>();
            for (String[] w : a.weichenOhneNamen) {
                orte.add((w[3].startsWith("cross") ? t("Kreuzung", "crossing") : t("Weiche", "turnout")) + t(" in „", " in “")
                        + w[0] + t("“, Spalte ", "”, column ") + feld(w[1]) + t(", Zeile ", ", row ") + feld(w[2]));
            }
            befund(1, Art.FEHLER, t("Weichen ohne Namen im Gleisbild", "Turnouts without a name in the track plan"),
                    t("Diesen Weichen- und Kreuzungssymbolen ist kein Objekt zugeordnet: " + String.join("; ", orte)
                            + ". Laut Handbuch müssen alle Weichen einen Namen haben, damit das automatische Ausfüllen "
                            + "richtige Ergebnisse liefert. Vermutlich bleiben Züge vor diesen Weichen stehen."
                            + (wege.isEmpty() ? "" : " Die Tabelle zeigt die Blockverbindungen, die über eine Weiche "
                            + "ohne Namen führen.")
                            + " Die Diagnose von iTrain meldet das nicht, sie prüft das Gleisbild nicht. Handlung: Im "
                            + "Gleisbildeditor jedes Symbol doppelklicken und ein Objekt mit Namen anlegen, auch bei "
                            + "Weichen ohne Antrieb. Danach „Verknüpfen“.",
                            "No object is assigned to these turnout and crossing symbols: " + String.join("; ", orte)
                                    + ". According to the manual all turnouts need a name so that the automatic fill "
                                    + "gives correct results. Trains presumably stop before these turnouts."
                                    + (wege.isEmpty() ? "" : " The table shows the block connections that lead over a "
                                    + "turnout without a name.")
                                    + " The iTrain diagnosis does not report this, it does not check the track plan. "
                                    + "Action: in the track plan editor double-click each symbol and create an object "
                                    + "with a name, also for turnouts without a drive. Then use “Connect”."),
                    "S. 116, S. 187; Forum (Freddy)", true, tabelle);
        } else if (!wege.isEmpty()) {
            befund(2, Art.HINWEIS, t("Weiche ohne Namen in der Blockverbindung",
                            "Turnout without a name in the block connection"),
                    t("Diese Blockverbindungen führen über eine Weiche ohne Namen, obwohl im Gleisbild alle Weichen "
                            + "einen Namen haben. Vermutlich bekam die Weiche ihren Namen erst nach dem letzten "
                            + "„Verknüpfen“. Handlung: im Gleisbildeditor „Verknüpfen“ und danach in den "
                            + "Blockeigenschaften den Verbindungsbaum prüfen.",
                            "These block connections lead over a turnout without a name although all turnouts in the "
                                    + "track plan have one. The turnout presumably got its name after the last "
                                    + "“Connect”. Action: use “Connect” in the track plan editor, then check the "
                                    + "connection tree in the block properties."), "S. 116, S. 120–121", true, tabelle);
        }
    }

    /** Blöcke, Rückmelder und übrige Gleisbildelemente ohne zugeordnetes Objekt. */
    private void elementeOhneNamen() {
        List<List<String>> wichtig = new ArrayList<>();
        List<List<String>> rest = new ArrayList<>();
        for (String[] e : a.elementeOhneNamen) {
            String art = switch (e[3]) {
                case "block-item" -> t("Block", "Block");
                case "feedback-item", "curved-feedback-item" -> t("Rückmelder", "Feedback");
                case "turntable-item" -> t("Drehscheibe", "Turntable");
                case "transfer-table-item" -> t("Schiebebühne", "Transfer table");
                case "shift-table-item" -> t("Zugmagazin", "Train magazine");
                case "crossing-item" -> t("Bahnübergang", "Level crossing");
                case "decoupler-item" -> t("Entkuppler", "Decoupler");
                default -> t("Signal", "Signal");
            };
            boolean neben = Set.of("signal-item", "combi-signal-item", "warning-signal-item", "shunt-signal-item",
                    "crossing-item", "decoupler-item").contains(e[3]);
            (neben ? rest : wichtig).add(List.of(art, e[0], feld(e[1]), feld(e[2])));
        }
        List<String> kopf = List.of(t("Element", "Element"), t("Gleisbild", "Track plan"), t("Spalte", "Column"),
                t("Zeile", "Row"));
        if (!wichtig.isEmpty()) {
            befund(2, Art.HINWEIS, t("Blöcke oder Rückmelder ohne Namen im Gleisbild",
                            "Blocks or feedbacks without a name in the track plan"),
                    t("Diesen Elementen ist kein Objekt zugeordnet. Sie sind nur gezeichnet und ohne Funktion; "
                            + "„Automatisches Ausfüllen“ liefert dort keine richtigen Ergebnisse. Die Diagnose von "
                            + "iTrain meldet das nicht, sie prüft das Gleisbild nicht. Handlung: Element im "
                            + "Gleisbildeditor doppelklicken und ein Objekt mit Namen anlegen oder auswählen, sonst "
                            + "das Element löschen. Danach „Automatisches Ausfüllen“ und „Verknüpfen“.",
                            "No object is assigned to these elements. They are only drawn and have no function; "
                                    + "“Automatic fill” gives no correct results there. The iTrain diagnosis does not "
                                    + "report this, it does not check the track plan. Action: double-click the "
                                    + "element in the track plan editor and create or select an object with a name, "
                                    + "otherwise delete the element. Then use “Automatic fill” and “Connect”."),
                    "S. 110, S. 116, S. 187", false, new Tabelle(kopf, wichtig));
        }
        if (!rest.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Signale oder Entkuppler ohne Namen im Gleisbild",
                            "Signals or decouplers without a name in the track plan"),
                    t("Diesen Elementen ist kein Objekt zugeordnet. Sind sie nur zur Ansicht gezeichnet, ist nichts zu "
                            + "tun. Sollen sie schalten oder den Zustand anzeigen, im Gleisbildeditor doppelklicken "
                            + "und ein Objekt mit Namen anlegen.",
                            "No object is assigned to these elements. If they are only drawn for show, nothing needs "
                                    + "to be done. If they are to switch or show a state, double-click them in the "
                                    + "track plan editor and create an object with a name."), "S. 92, S. 116", false,
                    new Tabelle(kopf, rest));
        }
    }

    /**
     * Grundangaben, die bisher nur die eingefügte Diagnose von iTrain im Einsteiger-Modus lieferte (Anwender
     * 28.12.2026: Die Regeln sollen aufeinander aufbauen, jede Stufe prüft alles der vorigen).
     */
    void pruefungGrundangaben() {
        Map<String, Anlage.Melder> mi = new HashMap<>();
        a.melder.forEach(m -> mi.put(m.name(), m));
        List<String> ohneMelder = new ArrayList<>();
        Set<String> imBlock = new LinkedHashSet<>();
        Map<String, List<String>> blockJeMelder = new LinkedHashMap<>();
        for (Anlage.Block b : a.bloecke.values()) {
            if (b.aktiv() && b.melder().isEmpty() && !"turnout".equals(b.typ())) {
                ohneMelder.add(b.name());
            }
            b.melder().forEach(m -> {
                imBlock.add(m.name());
                blockJeMelder.computeIfAbsent(m.name(), k -> new ArrayList<>()).add(b.name());
            });
        }
        if (!ohneMelder.isEmpty()) {
            befund(2, Art.HINWEIS, t("Blöcke ohne Rückmelder", "Blocks without feedback"),
                    t("Diese aktiven Blöcke haben keinen Rückmelder. iTrain erkennt dort keinen Zug und kann seine "
                            + "Position nicht korrigieren. Handlung: im Blockeditor mindestens einen Rückmelder "
                            + "eintragen oder den Block abschalten, wenn er noch nicht gebaut ist: ",
                            "These active blocks have no feedback. iTrain does not detect a train there and cannot "
                                    + "correct its position. Action: enter at least one feedback in the block editor, "
                                    + "or deactivate the block if it is not built yet: ") + liste(ohneMelder) + ".",
                    "S. 115–116", false, null);
        }
        List<List<String>> beides = new ArrayList<>();
        blockJeMelder.forEach((m, bl) -> {
            if (a.weichenMelder.contains(m)) {
                beides.add(List.of(m, String.join(", ", bl)));
            }
        });
        if (!beides.isEmpty()) {
            befund(2, Art.HINWEIS, t("Rückmelder in Block und Weiche zugleich", "Feedback in block and turnout"),
                    t("Diese Rückmelder sind in einem Block und zusätzlich bei einer Weiche eingetragen. Weichen "
                            + "gehören nicht zu einem Block, sie bilden die Grenze zwischen zwei Blöcken. Handlung: den "
                            + "Rückmelder bei der Weiche oder im Block entfernen, je nachdem, wo er verdrahtet ist.",
                            "These feedbacks are entered in a block and also at a turnout. Turnouts do not belong to a "
                                    + "block, they form the border between two blocks. Action: remove the "
                                    + "feedback from the turnout or from the block, depending on how it is wired."),
                    "S. 107, S. 115", false,
                    new Tabelle(List.of(t("Rückmelder", "Feedback"), t("Blöcke", "Blocks")), beides));
        }
        List<String> ohneLaenge = imBlock.stream().map(mi::get).filter(m -> m != null && m.laenge() == null
                && (m.typ() == null || m.typ().equals("occupancy"))).map(Anlage.Melder::name).toList();
        if (!ohneLaenge.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Rückmelder ohne Länge", "Feedbacks without length"),
                    t("Bei diesen Belegtmeldern fehlt die Länge. iTrain berechnet daraus die Positionen im Block: ",
                            "The length is missing for these occupancy feedbacks. iTrain uses it to calculate the "
                                    + "positions in the block: ") + liste(ohneLaenge) + ".", "S. 93", false, null);
        }
        if (!a.weichenOhneLaenge.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Weichen ohne Länge", "Turnouts without length"),
                    t("Bei diesen Weichen fehlt die Länge. Das Handbuch empfiehlt, sie immer einzutragen, weil iTrain "
                            + "sie unter anderem für die Freigabe von Weichen und Blöcken braucht: ",
                            "The length is missing for these turnouts. The manual recommends always entering it, "
                                    + "because iTrain needs it, among other things, to release turnouts and blocks: ")
                            + liste(a.weichenOhneLaenge) + ".", "S. 100–101", false, null);
        }
        List<String> frei = a.melder.stream().filter(m -> !imBlock.contains(m.name())
                && !a.zubehoerMelder.contains(m.name()) && (m.typ() == null || m.typ().equals("occupancy")))
                .map(Anlage.Melder::name).toList();
        if (!frei.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Belegtmelder ohne Zuordnung", "Occupancy feedbacks without assignment"),
                    t("Diese Belegtmelder sind weder in einem Block noch beim Zubehör eingetragen. Werden sie nur in "
                            + "Aktionen benutzt, ist das richtig: ",
                            "These occupancy feedbacks are entered neither in a block nor at an accessory. If they are "
                                    + "only used in actions, that is correct: ") + liste(frei) + ".", "S. 115", false,
                    null);
        }
        Set<String> imBlockfeld = new HashSet<>();
        a.bloecke.values().forEach(b -> List.of(b.prev(), b.next()).forEach(r -> r.signale()
                .forEach(s -> imBlockfeld.add(s.substring(s.indexOf(':') + 1)))));
        List<String> freieSignale = a.zubehoer.stream().filter(z -> z.art().endsWith("signal")
                && !imBlockfeld.contains(z.name())).map(Anlage.Zubehoer::name).toList();
        if (!freieSignale.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Signale ohne Zuordnung", "Signals without assignment"),
                    t("Diese Signale stehen in keinem Block. iTrain stellt sie deshalb im Automatikbetrieb nicht. Sind "
                            + "es Signale an der Strecke, im Blockeditor des Blocks eintragen, vor dessen Ende sie "
                            + "stehen. Werden sie nur von Aktionen geschaltet oder dienen sie als Ausgang, ist das "
                            + "richtig: ",
                            "These signals are in no block, so iTrain does not set them in automatic operation. If "
                                    + "they are signals on the line, enter them in the block editor of the block at "
                                    + "whose end they stand. If they are only switched by actions or serve as an "
                                    + "output, that is correct: ") + liste(freieSignale) + ".", "S. 118", false, null);
        }
        if (!a.routenOhneWartenAmEnde.isEmpty()) {
            befund(4, Art.HINWEIS, t("Route wartet im letzten Element nicht immer",
                            "Route does not always wait in the last item"),
                    t("Bei diesen Routen fehlt im letzten Element die Wartezeit, oder ihre Wahrscheinlichkeit liegt "
                            + "unter 100 %. Werte unter 100 % sind laut Handbuch nur für Zwischenhalte gedacht. "
                            + "Handlung: im Routeneditor beim letzten Element eine Wartezeit mit 100 % eintragen: ",
                            "In these routes the last item has no waiting time, or its probability is below 100 %. "
                                    + "According to the manual values below 100 % are only meant for intermediate "
                                    + "stops. Action: in the route editor enter a waiting time with 100 % for the last "
                                    + "item: ") + liste(a.routenOhneWartenAmEnde) + ".", "S. 156", false, null);
        }
        if (!a.routenWartenAmAnfang.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Route mit Wartezeit im ersten Element",
                            "Route with waiting time in the first item"),
                    t("Beim Start steht der Zug schon im ersten Element, die Wartezeit ist dort meist überflüssig. "
                            + "Die Diagnose von iTrain meldet das ebenfalls: ",
                            "At the start the train is already in the first item, so the waiting time there is usually "
                                    + "superfluous. The iTrain diagnosis reports this as well: ")
                            + liste(a.routenWartenAmAnfang) + ".", "S. 156", false, null);
        }
        if (!a.aktionenOhneZug.isEmpty()) {
            befund(4, Art.HINWEIS, t("Aktion kennt keinen Zug", "Action knows no train"),
                    t("Diese Aktionen löst nur ein Rückmelder aus. Er liefert keinen „Aktuellen Zug“. Die Schritte, "
                            + "die ihn oder seine Lok ansprechen, überspringt iTrain. Handlung: als ersten Schritt "
                            + "„Aktueller Zug“ mit dem Block einfügen, oder in einer UND-Gruppe eine Blockbedingung "
                            + "vor den Rückmelder setzen.",
                            "These actions are triggered by a feedback only. It supplies no “Actual train”. iTrain "
                                    + "skips the steps that address it or its locomotive. Action: insert “Actual "
                                    + "train” with the block as the first step, or put a block condition before the "
                                    + "feedback in an AND group."), "S. 172, S. 177, S. 179", false,
                    new Tabelle(List.of(t("Aktion", "Action"), t("Rückmelder", "Feedback")),
                            a.aktionenOhneZug.stream().map(List::of).toList()));
        }
        if (!a.boosterBloecke.isEmpty()) {
            List<String> unbenutzt = a.boosterZustand.keySet().stream()
                    .filter(b -> !a.boosterBloecke.containsKey(b)).toList();
            if (!unbenutzt.isEmpty()) {
                befund(0, Art.ANMERKUNG, t("Booster ohne Blöcke", "Boosters without blocks"),
                        t("Diesen Boostern ist kein Block zugeordnet, anderen schon. Handlung: im Blockeditor unter "
                                + "„Optionen“ den Booster eintragen oder den Eintrag löschen: ",
                                "No block is assigned to these boosters, but to others there is. Action: enter the "
                                        + "booster in the block editor under “Options” or delete the entry: ")
                                + liste(unbenutzt) + ".", "S. 130", false, null);
            }
        }
    }

    /**
     * Gleisbild (Forum 06.12.2026, t=30682): Pfeil je Block (S. 109), Gleise ohne Gruppe und mehrere Weichen in einer
     * Gruppe (S. 108). Die Lage im Raster (welche Seite der Weiche, Gleise zwischen zwei Weichen) wird nicht geprüft.
     */
    void pruefungGleisbild() {
        weichenOhneNamen();
        elementeOhneNamen();
        if (!a.elementeUebereinander.isEmpty()) {
            List<List<String>> z = new ArrayList<>();
            a.elementeUebereinander.forEach(e -> z.add(List.of(e[0], feld(e[1]) + " / " + feld(e[2]),
                    elementArt(e[3]), elementArt(e[4]))));
            befund(2, Art.HINWEIS, t("Gleisbildelemente übereinander", "Track plan elements on top of each other"),
                    t("In diesen Feldern liegen zwei Elemente derselben Richtung übereinander. Das ist keine Brücke; "
                            + "laut Handbuch kann es zu Fehlern in der Steuerung kommen. Handlung: im "
                            + "Gleisbildeditor das Feld auswählen und das untere Element mit „Umschalt“ + „Entf“ "
                            + "löschen. Danach „Verknüpfen“.",
                            "In these cells two elements of the same direction lie on top of each other. This is not a "
                                    + "bridge; according to the manual it can cause control errors. Action: select the "
                                    + "cell in the track plan editor and delete the lower element with “Shift” + "
                                    + "“Del”. Then use “Connect”."), "S. 91", false,
                    new Tabelle(List.of(t("Gleisbild", "Track plan"), t("Spalte / Zeile", "Column / row"),
                            t("oben", "top"), t("unten", "bottom")), z));
        }
        if (!a.gleisbildVorhanden) {
            return;
        }
        List<String> ohnePfeil = new ArrayList<>();
        for (Anlage.Block b : a.bloecke.values()) {
            if (b.aktiv() && a.bloeckeGezeichnet.contains(b.name()) && !a.bloeckeMitPfeil.contains(b.name())
                    && !a.bloeckeBuehne.contains(b.name())) {
                ohnePfeil.add(b.name());
            }
        }
        if (!ohnePfeil.isEmpty()) {
            boolean alle = a.bloeckeMitPfeil.isEmpty();
            befund(4, Art.HINWEIS, t("Blöcke ohne Richtungspfeil", "Blocks without a direction arrow"),
                    t((alle ? "Keiner der " + ohnePfeil.size() + " Blöcke hat im Gleisbild ein Pfeilelement"
                            : ohnePfeil.size() + " Blöcke haben im Gleisbild kein Pfeilelement")
                            + " in der Blockgruppe. Das Handbuch empfiehlt den Pfeil "
                            + "für jeden Block: Er zeigt die Fahrtrichtung des Zuges an und hilft beim automatischen "
                            + "Ausfüllen der Blockeinstellungen. Handlung: Im Gleisbildeditor in jeden Block ein "
                            + "Pfeilelement setzen, mit „G“ zur Blockgruppe hinzufügen und so drehen, dass es von "
                            + "„Vorherige“ nach „Nächste“ zeigt" + (alle ? "." : ": " + liste(ohnePfeil) + "."),
                            (alle ? "None of the " + ohnePfeil.size() + " blocks has an arrow element"
                                    : ohnePfeil.size() + " blocks have no arrow element")
                                    + " in the block group in the track plan. The manual "
                                    + "recommends the arrow for every block: it shows the direction of the train "
                                    + "and helps to fill in the block settings automatically. Action: in the track "
                                    + "plan editor put an arrow element in every block, add it to the block group "
                                    + "with “G” and turn it so that it points from “Previous” to “Next”"
                                    + (alle ? "." : ": " + liste(ohnePfeil) + ".")),
                    "S. 109", false, null);
        }
        if (!a.weichenGruppenMehrfach.isEmpty()) {
            befund(4, Art.HINWEIS, t("Mehrere Weichen in einer Gruppe", "Several turnouts in one group"),
                    t("In diesen Weichengruppen stehen mehrere Weichenelemente. Das Handbuch erlaubt nicht, zwei "
                            + "oder mehr Weichen zusammen zu gruppieren. Handlung: Im Gleisbildeditor die Weiche "
                            + "auswählen, die zusätzlichen Weichen mit „Umschalt“ + „G“ aus der Gruppe nehmen: ",
                            "These turnout groups contain several turnout elements. The manual does not allow "
                                    + "grouping two or more turnouts together. Action: in the track plan editor select "
                                    + "the turnout and remove the other turnouts from the group with “Shift” + “G”: ")
                            + liste(a.weichenGruppenMehrfach) + ".", "S. 108", false, null);
        }
        if (!a.blockFeldFremd.isEmpty()) {
            List<List<String>> z = new ArrayList<>();
            for (String[] r : a.blockFeldFremd) {
                String wirkung = "1".equals(r[6])
                        ? t("Lücke in Block " + r[5] + ", Feld zeigt den Zustand von " + r[0],
                        "gap in block " + r[5] + ", cell shows the state of " + r[0])
                        : t("verbindet " + r[5] + " mit " + r[0], "connects " + r[5] + " with " + r[0]);
                z.add(List.of(r[0], r[1], feld(r[2]) + " / " + feld(r[3]), elementArt(r[4]), r[5], wirkung));
            }
            befund(1, Art.FEHLER, t("Gleisfeld in der falschen Blockgruppe", "Track cell in the wrong block group"),
                    t("Diese Gleisfelder sind einem Block zugeordnet, liegen im Gleisbild aber an der Strecke eines "
                            + "anderen Blocks und haben keine Verbindung zu ihrer eigenen Gruppe. iTrain verbindet die "
                            + "Blöcke nach der Gruppierung, nicht nach der Zeichnung. Ein falsch gruppiertes Feld "
                            + "erzeugt deshalb Blockverbindungen, die es im Gleisbild nicht gibt, oder es fehlen "
                            + "welche. Liegt das Feld mitten in einem anderen Block, hat die Zeichnung dieses Blocks "
                            + "eine Lücke (in den Blockeigenschaften unter „Gleisbildelement“ zu sehen), und das Feld "
                            + "zeigt im Betrieb den Zustand des fremden Blocks. Eine Blockverbindung zwischen beiden "
                            + "legt iTrain dabei nicht an. Eine Verbindung „Seite: Unbekannt“ in den "
                            + "Blockeigenschaften weist ebenfalls auf eine falsche Gruppierung hin. Handlung: Im Gleisbildeditor das Feld auswählen, mit „Umschalt“ + „G“ aus der "
                            + "Gruppe nehmen und dem Block zuordnen, an dessen Strecke es liegt (oder der Weiche "
                            + "davor). Danach die Blockverbindungen in den Blockeigenschaften prüfen.",
                            "These track cells are assigned to a block but lie on another block's line in the track "
                                    + "plan and have no connection to their own group. iTrain connects blocks by "
                                    + "grouping, not by the drawing. A wrongly grouped cell therefore creates block "
                                    + "connections that do not exist in the track plan, or removes existing ones. "
                                    + "If the cell lies in the middle of another block, that block's drawing has a gap "
                                    + "(visible in the block properties under “Track plan element”) and the cell shows "
                                    + "the foreign block's state during operation. iTrain does not create a block "
                                    + "connection between the two. A connection with “Side: Unknown” in the block "
                                    + "properties also points to wrong grouping. "
                                    + "Action: in the track plan editor select the cell, remove it from the group with "
                                    + "“Shift” + “G” and assign it to the block whose line it lies on (or to the "
                                    + "turnout before it). Then check the block connections in the block properties."),
                    "S. 107–108", false, new Tabelle(List.of(t("Block (Gruppe)", "Block (group)"),
                            t("Gleisbild", "Track plan"), t("Spalte / Zeile", "Column / row"), t("Element", "Element"),
                            t("liegt an Block", "lies on block"), t("Wirkung", "Effect")), z));
        }
        List<List<String>> luecken = new ArrayList<>();
        List<List<String>> freiNeben = new ArrayList<>();
        for (String[] r : a.gleiseOhneGruppeDetail) {
            String[] nb = r[3].isEmpty() ? new String[0] : r[3].split(", ");
            List<String> zeile = List.of(r[0], feld(r[1]) + " / " + feld(r[2]), r[3].isEmpty() ? "–" : r[3]);
            (nb.length == 1 && luecke(a, r) ? luecken : freiNeben).add(zeile);
        }
        if (!luecken.isEmpty()) {
            befund(2, Art.HINWEIS, t("Lücke in einer Blockgruppe", "Gap in a block group"),
                    t("Ein Gleisfeld ohne Gruppe liegt mitten in einem Block, zwischen zwei Feldern derselben "
                            + "Blockgruppe. Die Blockzeichnung ist dadurch unterbrochen; iTrain kann den Block an "
                            + "dieser Stelle nicht durchgehend anzeigen. Handlung: Im Gleisbildeditor das Feld dem "
                            + "Block zuordnen (Block und Feld auswählen, „G“).",
                            "A track cell without a group lies in the middle of a block, between two cells of the "
                                    + "same block group. The block drawing is interrupted; iTrain cannot show the "
                                    + "block continuously there. Action: in the track plan editor assign the cell to "
                                    + "the block (select block and cell, “G”)."),
                    "S. 107–108", false, new Tabelle(List.of(t("Gleisbild", "Track plan"),
                            t("Spalte / Zeile", "Column / row"), t("Block", "Block")), luecken));
        }
        if (!freiNeben.isEmpty()) {
            List<String> teile = new ArrayList<>();
            Map<String, Integer> anz = new LinkedHashMap<>();
            freiNeben.forEach(z -> anz.merge(z.get(0), 1, Integer::sum));
            anz.forEach((g, n) -> teile.add(t("„", "“") + g + t("“", "”") + ": " + n));
            befund(0, Art.ANMERKUNG, t("Gleise ohne Gruppe im Gleisbild", "Tracks without a group in the track plan"),
                    t("Diese Gleiselemente gehören weder zu einem Block noch zu einer Weiche und erscheinen im "
                            + "Editor schwarz. In einem gut definierten Gleisbild hat jedes Gleis außer den Weichen "
                            + "eine Farbe; Gleise zwischen Weichen werden einer Weiche zugeordnet, möglichst auf der "
                            + "spitzen Seite. Reine Ziergleise ohne Verbindung sind kein Fehler. Anzahl Felder je "
                            + "Gleisbild: ",
                            "These track elements belong neither to a block nor to a turnout and appear black in "
                                    + "the editor. In a well-defined track plan every track except the turnouts has a "
                                    + "colour; tracks between turnouts are assigned to a turnout, preferably on the "
                                    + "pointed side. Decorative tracks without a connection are not a fault. Number of "
                                    + "cells per track plan: ") + String.join("; ", teile) + ".", "S. 107–108", false,
                    new Tabelle(List.of(t("Gleisbild", "Track plan"), t("Spalte / Zeile", "Column / row"),
                            t("neben Block", "next to block")), freiNeben));
        }
        if (!a.weichenGruppeOhneGleis.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Weiche als gruppiert gespeichert, ohne zugeordnete Gleise",
                            "Turnout saved as grouped, without assigned tracks"),
                    t(a.weichenGruppeOhneGleis.size() + (a.weichenGruppeOhneGleis.size() == 1 ? " Weiche ist im "
                            + "Gleisbild als Gruppe gespeichert und erscheint" : " Weichen sind im Gleisbild als Gruppe "
                            + "gespeichert und erscheinen") + " im Editor lila, ohne zugeordnetes Gleis. Laut Handbuch sind "
                            + "Weichen schwarz, oder lila, wenn ihnen Gleiselemente zugeordnet sind. Handlung: Im "
                            + "Gleisbildeditor die Weiche auswählen, Umschalt + G drücken, „Übernehmen“ und speichern "
                            + "(vermutlich; danach ist die Weiche wieder als Einzelelement gespeichert): ",
                            a.weichenGruppeOhneGleis.size() + (a.weichenGruppeOhneGleis.size() == 1 ? " turnout is "
                                    + "saved as a group in the track plan and appears" : " turnouts are saved as a group "
                                    + "in the track plan and appear") + " purple in the editor, without an assigned track. According to "
                                    + "the manual turnouts are black, or purple if track elements are assigned. Action: "
                                    + "in the track plan editor select the turnout, press Shift + G, “Apply” and save "
                                    + "(presumably; the turnout is then saved as a single element again): ")
                            + liste(a.weichenGruppeOhneGleis) + ".", "S. 108", false, null);
        }
        if (!a.melderNebenBlock.isEmpty()) {
            List<String> teile = new ArrayList<>();
            a.melderNebenBlock.forEach((b, m) -> teile.add(b + " (" + String.join(", ", m) + ")"));
            befund(0, Art.ANMERKUNG, t("Rückmeldesymbol direkt neben dem Blocksymbol",
                            "Feedback symbol directly next to the block symbol"),
                    t("Bei " + teile.size() + " Blöcken liegt ein Rückmeldesymbol direkt neben dem Blocksymbol. "
                            + "Steht ein Zug im Block, kann sein Name das Symbol verdecken; in der Simulation lässt "
                            + "sich der Rückmelder dann nicht anklicken. Erfahrung aus dem Forum, nicht aus dem "
                            + "Handbuch: links und rechts des Blocksymbols zwei normale Gleise zeichnen. Handlung: Im "
                            + "Gleisbildeditor Blocksymbol oder Rückmelder um mindestens ein Feld verschieben: ",
                            "For " + teile.size() + " blocks a feedback symbol lies directly next to the block "
                                    + "symbol. When a train is in the block, its name can cover the symbol; in "
                                    + "simulation the feedback can then not be clicked. Experience from the forum, not "
                                    + "from the manual: draw two normal tracks left and right of the block symbol. "
                                    + "Action: in the track plan editor move the block symbol or the feedback by at "
                                    + "least one cell: ") + liste(teile) + ".", "S. 107", false, null);
        }
    }

    /** Bahnhöfe ohne Blöcke und Bahnhofselemente, deren Rahmen keinen Block des Bahnhofs umfasst (S. 123–124). */
    void pruefungBahnhoefe() {
        List<String> leer = a.bahnhoefe.stream().filter(b -> b.bloecke().isEmpty()).map(Anlage.Bahnhof::name)
                .toList();
        if (!leer.isEmpty()) {
            befund(4, Art.HINWEIS, t("Bahnhof ohne Blöcke", "Station without blocks"),
                    t("Diese Bahnhöfe enthalten keinen Block. Ein Bahnhof besteht aus einer Menge an Blöcken; ohne "
                            + "Block ist er ohne Funktion, Routen mit diesem Bahnhof finden kein Ziel. Handlung: Bahnhof "
                            + "öffnen und auf der Registerkarte „Blöcke“ die Blöcke eintragen oder „Automatisches "
                            + "Ausfüllen“ nutzen, oder den Bahnhof löschen: ",
                            "These stations contain no block. A station consists of a set of blocks; without a block "
                                    + "it has no function, and routes with this station find no destination. Action: "
                                    + "open the station and enter the blocks on the “Blocks” tab or use “Automatic "
                                    + "fill”, or delete the station: ") + liste(leer) + ".", "S. 123–124", false, null);
        }
        List<String> rahmen = new ArrayList<>();
        for (Anlage.Bahnhof b : a.bahnhoefe) {
            Set<String> eigene = new LinkedHashSet<>();
            b.bloecke().forEach(x -> eigene.add(x.block()));
            Set<String> gezeichnet = a.bahnhofRahmenGleisbildBloecke.getOrDefault(b.name(), Set.of());
            Set<String> drin = a.bahnhofRahmenBloecke.getOrDefault(b.name(), Set.of());
            boolean imGleisbild = eigene.stream().anyMatch(gezeichnet::contains);
            boolean imRahmen = eigene.stream().anyMatch(drin::contains);
            if (imGleisbild && !imRahmen) {
                rahmen.add(b.name());
            }
        }
        if (!rahmen.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Bahnhofsrahmen umfasst keinen Block des Bahnhofs",
                            "Station frame encloses no block of the station"),
                    t("Der Rahmen des Bahnhofselements liegt im Gleisbild neben den Gleisen und umfasst keinen der "
                            + "Blöcke dieses Bahnhofs. Der Bahnhof selbst ist davon nicht betroffen, der Rahmen zeigt "
                            + "dann aber nicht an, wo er liegt, und „Automatisches Ausfüllen“ findet keine Blöcke im "
                            + "Gebiet des Bahnhofs. Handlung: Im Gleisbildeditor das Bahnhofselement so vergrößern oder "
                            + "verschieben, dass es die Bahnhofsgleise umfasst: ",
                            "The frame of the station element lies next to the tracks in the track plan and encloses "
                                    + "none of the blocks of this station. The station itself is not affected, but the "
                                    + "frame then does not show where it is, and “Automatic fill” finds no blocks in the "
                                    + "station area. Action: in the track plan editor enlarge or move the station element "
                                    + "so that it encloses the station tracks: ") + liste(rahmen) + ".",
                    "S. 123–124", false, null);
        }
    }

    /**
     * „Freigabe durch Rückmelder“: Der Block dahinter wird erst frei, wenn der Zug einen Rückmelder erreicht, dessen
     * Position größer ist als die Zuglänge (Handbuch S. 117–118). Liegt kein Rückmelder des Blocks in Fahrtrichtung
     * hinter der Einfahrt, geschieht das nie; nur nach einem Halt im Block rechnet iTrain über die Position (Forum
     * t=30687). Dazu Rückmelder mit negativer Position (vor dem Blockanfang).
     */
    void pruefungFreigabeDurchMelder() {
        Map<String, Double> melderLaenge = new HashMap<>();
        a.melder.forEach(m -> {
            if (m.laenge() != null) {
                melderLaenge.put(m.name(), m.laenge());
            } else if (Blockplan.Melder.punktTyp(m.typ())) {
                melderLaenge.put(m.name(), 0.0);
            }
        });
        List<List<String>> ohne = new ArrayList<>();
        a.freigabeDurchMelder.forEach((name, seiten) -> {
            Anlage.Block b = a.bloecke.get(name);
            if (b == null || !b.aktiv() || b.melder().isEmpty()
                    || b.melder().stream().anyMatch(m -> m.position() == null)) {
                return;
            }
            for (String seite : seiten) {
                double weitester = Double.NEGATIVE_INFINITY;
                boolean bekannt = true;
                for (Anlage.BlockMelder m : b.melder()) {
                    if (seite.equals("next")) {
                        weitester = Math.max(weitester, m.position());
                    } else {
                        Double l = melderLaenge.get(m.name());
                        if (l == null || b.laenge() == null) {
                            bekannt = false;
                            break;
                        }
                        weitester = Math.max(weitester, b.laenge() - m.position() - l);
                    }
                }
                if (bekannt && weitester <= 0.5) {
                    ohne.add(List.of(name, seite(seite), b.melder().size() + ""));
                }
            }
        });
        if (!ohne.isEmpty()) {
            Tabelle tab = new Tabelle(List.of(t("Block", "Block"), t("Blockseite", "Block side"),
                    t("Rückmelder", "Feedbacks")), ohne);
            befund(0, Art.ANMERKUNG, t("„Freigabe durch Rückmelder“ bei Block ohne Rückmelder hinter der Einfahrt",
                            "“Release by feedback” in a block without a feedback beyond the entry"),
                    t("Bei diesen Blockseiten ist „Freigabe durch Rückmelder“ angehakt. Die Option ist laut Handbuch "
                            + "für Blöcke mit mehreren Rückmeldern gedacht: Der Block dahinter wird erst frei, wenn der "
                            + "Zug einen Rückmelder erreicht, dessen Position größer ist als die Zuglänge. Hier liegen "
                            + "alle Rückmelder des Blocks an der Einfahrt. Der Block dahinter wird deshalb erst "
                            + "freigegeben, wenn der Zug im übernächsten Block einen Rückmelder erreicht oder im Block "
                            + "anhält; das verzögert die Freigabe stark. Handlung: im Blockeditor auf dieser Seite "
                            + "„Freigabe durch Rückmelder“ abwählen oder einen Rückmelder kurz vor der Stopp-Position "
                            + "einbauen.",
                            "On these block sides “Release by feedback” is checked. According to the manual the option "
                                    + "is meant for blocks with several feedbacks: the block behind is only released "
                                    + "when the train reaches a feedback whose position is greater than the train "
                                    + "length. Here all feedbacks of the block lie at the entry. The block behind is "
                                    + "therefore only released when the train reaches a feedback in the block after "
                                    + "next or stops in the block; this delays the release considerably. Action: in the "
                                    + "block editor uncheck “Release by feedback” on this side or add a feedback "
                                    + "shortly before the stop position."), "S. 117–118; Forum (Ludwig)", false, tab);
        }
        List<String> negativ = new ArrayList<>();
        for (Anlage.Block b : a.bloecke.values()) {
            for (Anlage.BlockMelder m : b.melder()) {
                if (m.position() != null && m.position() < 0) {
                    negativ.add(b.name() + " (" + m.name() + ": " + String.format(Locale.ROOT, "%.2f", m.position())
                            + " cm)");
                }
            }
        }
        if (!negativ.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Rückmelder mit negativer Position", "Feedback with a negative position"),
                    t("Diese Rückmelder beginnen vor dem Blockanfang. Meist ist das ein Mess- oder Eingabefehler; "
                            + "iTrain rechnet die Position des Zuges ab dem Rückmelder. Handlung: Position im Blockeditor "
                            + "prüfen, in der Regel 0: ",
                            "These feedbacks start before the beginning of the block. Usually this is a measuring or "
                                    + "input error; iTrain calculates the train position from the feedback. Action: check "
                                    + "the position in the block editor, usually 0: ") + liste(negativ) + ".",
                    "S. 117", true, null);
        }
    }

    /** Weichen im Block, Weichenwege ohne Block, mehrere Schnittstellen am selben Anschluss (Forum t=30687). */
    void pruefungBlockgrenzen() {
        List<List<String>> imBlock = new ArrayList<>();
        a.weichenImBlock.forEach((b, w) -> {
            Anlage.Block bl = a.bloecke.get(b);
            if (bl == null || !"turnout".equals(bl.typ())) {
                imBlock.add(List.of(b, String.join(", ", w)));
            }
        });
        if (!imBlock.isEmpty()) {
            // Das falsch gruppierte Element mit Gleisbild und Rasterfeld nennen (Forum t=30703, Ludwig)
            Map<String, List<String>> element = new LinkedHashMap<>();
            for (String[] d : a.weichenImBlockDetail) {
                element.computeIfAbsent(d[0] + "|" + d[1], k -> new ArrayList<>()).add(elementText(d));
            }
            List<List<String>> zeilen = new ArrayList<>();
            for (List<String> z : imBlock) {
                List<String> el = new ArrayList<>();
                for (String w : z.get(1).split(", ")) {
                    el.addAll(element.getOrDefault(z.get(0) + "|" + w, List.of()));
                }
                zeilen.add(List.of(z.get(0), z.get(1), el.isEmpty() ? "–" : String.join("; ", el)));
            }
            Tabelle tab = new Tabelle(List.of(t("Block", "Block"), t("Weichen", "Turnouts"),
                    t("Falsch gruppiert (hinter der Weiche)", "Wrongly grouped (behind the turnout)")), zeilen);
            befund(2, Art.FEHLER, t("Weiche innerhalb eines Blocks", "Turnout inside a block"),
                    t("Im Gleisbild liegen diese Weichen zwischen Gleisen derselben Blockgruppe. Das Handbuch "
                            + "verlangt, dass Weichen nicht zu einem Block gehören und immer die Grenze zwischen "
                            + "zwei Blöcken bilden; sonst stimmen Belegung, Reservierung und Freigabe nicht. Oft "
                            + "gehört nur ein einzelnes Element hinter der Weiche zur Blockgruppe, z. B. ein Signal "
                            + "oder Gleisstück: iTrain lässt den Block dann erst dort enden und erkennt den Abzweig der "
                            + "Weiche nicht mehr als Verbindung, die Blockverbindung fehlt (Forum, Martin Hornis). "
                            + "Handlung: im Gleisbildeditor das Element hinter der Weiche aus der Blockgruppe nehmen "
                            + "bzw. die Gruppe so aufteilen, dass jede Weiche zwischen zwei Blöcken liegt; dann "
                            + "„Verknüpfen“ (Magnet) und in den Blöcken „Automatisches Ausfüllen“.",
                            "In the track plan these turnouts lie between tracks of the same block group. The manual "
                                    + "requires that turnouts do not belong to a block and always form the border "
                                    + "between two blocks; otherwise occupancy, reservation and release are wrong. Often "
                                    + "only a single element behind the turnout belongs to the block group, e.g. a "
                                    + "signal or track: iTrain then lets the block end there and no longer recognises "
                                    + "the branch of the turnout as a connection; the block connection is missing "
                                    + "(forum, Martin Hornis). Action: in the track plan editor remove the element "
                                    + "behind the turnout from the block group or split the group so that every turnout "
                                    + "lies between two blocks; then “Connect” (magnet) and “Automatic fill” in the "
                                    + "blocks."),
                    "S. 107", false, tab);
        }
        Map<String, Set<String>> ohneBlock = new TreeMap<>();
        for (String[] w : a.weichenwegOhneBlock) {
            ohneBlock.computeIfAbsent(w[2], k -> new TreeSet<>()).add(w[0] + " (" + seite(w[1]) + ")");
        }
        if (!ohneBlock.isEmpty()) {
            List<List<String>> zeilen = new ArrayList<>();
            ohneBlock.forEach((w, b) -> zeilen.add(List.of(w, String.join(", ", b))));
            Tabelle tab = new Tabelle(List.of(t("Weiche", "Turnout"), t("Blockseiten", "Block sides")), zeilen);
            befund(2, Art.HINWEIS, t("Weichenweg endet ohne Block", "Turnout path ends without a block"),
                    t("In den Blockverbindungen endet ein Weg an dieser Weiche, ohne dass ein Block folgt. Meist "
                            + "liegen dahinter Gleise zwischen Weichen, die zu keinem Block gehören, oder die Weichen "
                            + "führen im Kreis zurück; für iTrain kann das wie ein Kurzschluss wirken. Ein Stumpfgleis "
                            + "ist damit nicht gemeint. Handlung: zwischen den Weichen einen Block mit mindestens "
                            + "einem Rückmelder anlegen, dann „Verknüpfen“ (Magnet) und in den Blöcken „Automatisches "
                            + "Ausfüllen“.",
                            "In the block connections a path ends at this turnout without a following block. Usually "
                                    + "there are tracks between turnouts that belong to no block, or the turnouts lead "
                                    + "back in a loop; for iTrain this can act like a short circuit. A dead-end track is "
                                    + "not meant. Action: create a block with at least one feedback between the turnouts, "
                                    + "then “Connect” (magnet) and “Automatic fill” in the blocks."),
                    "S. 107; Forum (Xander Berkhout)", true,
                    tab);
        }
        List<String> doppelt = new ArrayList<>();
        a.schnittstellenJeAnschluss.forEach((an, s) -> {
            if (s.size() > 1) {
                doppelt.add(an + ": " + String.join(", ", s));
            }
        });
        if (!doppelt.isEmpty()) {
            befund(0, Art.ANMERKUNG, t("Mehrere Schnittstellen am selben Anschluss",
                            "Several interfaces on the same connection"),
                    t("Diese Schnittstellen nutzen denselben Anschluss. Aktiv kann nur eine davon arbeiten; "
                            + "doppelte Einträge sind verwirrend. Handlung: nicht benötigte Schnittstellen löschen: ",
                            "These interfaces use the same connection. Only one of them can work when active; "
                                    + "duplicate entries are confusing. Action: delete interfaces that are not needed: ")
                            + liste(doppelt) + ".", "Forum (Xander Berkhout)", false,
                    null);
        }
    }

    /** Freies Gleisfeld zwischen zwei Feldern desselben Blocks (Anlage liefert nur die Nachbarblöcke). */
    private static boolean luecke(Anlage a, String[] r) {
        return a.gleisLuecken.contains(r[0] + "|" + r[1] + "|" + r[2]);
    }

    private String elementArt(String tag) {
        return switch (tag) {
            case "straight-item", "curve-item" -> t("Gleisstück", "Track");
            case "signal-item" -> t("Signal", "Signal");
            case "feedback-item" -> t("Rückmelder", "Feedback");
            case "buffer-item" -> t("Prellbock", "Buffer stop");
            case "block-item" -> t("Blocksymbol", "Block symbol");
            case "direction-item" -> t("Richtungspfeil", "Direction arrow");
            case "combi-signal-item" -> t("Signal", "Signal");
            default -> tag.replace("-item", "");
        };
    }

    /**
     * Spalte oder Zeile wie im Lineal des Gleisbildeditors. Die Datei zählt gridX und gridY ab 0, der Editor ab 1
     * (Anwender 28.12.2026, Bildschirmfoto).
     */
    static String feld(String raster) {
        try {
            return String.valueOf(Integer.parseInt(raster) + 1);
        } catch (NumberFormatException ex) {
            return raster;
        }
    }

    /** "Signal ohne Namen in „Ebene 01“, Spalte 23, Zeile 14, unterhalb der Weiche". */
    private String elementText(String[] d) {
        String art = switch (d[2]) {
            case "signal-item" -> t("Signal", "Signal");
            case "straight-item", "curve-item" -> t("Gleisstück", "Track");
            case "feedback-item" -> t("Rückmelder", "Feedback");
            case "direction-item" -> t("Richtungspfeil", "Direction arrow");
            case "block-item" -> t("Blocksymbol", "Block symbol");
            case "text-item" -> t("Text", "Text");
            case "buffer-item" -> t("Prellbock", "Buffer stop");
            default -> d[2].replace("-item", "");
        };
        String name = d[3].isEmpty() ? t(" ohne Namen", " without name") : " „" + d[3] + "“";
        String lage = switch (d[7]) {
            case "N" -> t("oberhalb", "above");
            case "S" -> t("unterhalb", "below");
            case "E" -> t("rechts", "right of");
            case "W" -> t("links", "left of");
            default -> t("schräg neben", "diagonally next to");
        };
        return art + name + t(" in „", " in “") + d[4] + t("“, Spalte ", "”, column ") + feld(d[5])
                + t(", Zeile ", ", row ") + feld(d[6]) + ", " + lage + t(" der Weiche", " the turnout");
    }

    /**
     * Weiche im Block und einseitige Blockverbindung am selben Block hängen meist zusammen (Forum t=30703, Ralph:
     * Signal hinter der Weiche in der Blockgruppe). Beide Befunde nennen sich dann gegenseitig und rücken in
     * Stufe 1, weil Routen über diese Verbindung nicht möglich sind.
     */
    void verknuepfeBlockverbindungen() {
        String tWeiche = t("Weiche innerhalb eines Blocks", "Turnout inside a block");
        String tEinseitig = t("Blockverbindung nur in einer Richtung", "Block connection in one direction only");
        Befund w = befunde.stream().filter(b -> b.titel().equals(tWeiche)).findFirst().orElse(null);
        Befund e = befunde.stream().filter(b -> b.titel().equals(tEinseitig)).findFirst().orElse(null);
        if (w == null || e == null || w.tabelle() == null || e.tabelle() == null) {
            return;
        }
        Set<String> bloecke = new TreeSet<>();
        w.tabelle().zeilen().forEach(z -> bloecke.add(z.get(0)));
        List<String> paare = new ArrayList<>();
        for (List<String> z : e.tabelle().zeilen()) {
            String nachbar = z.get(2).replaceAll(" \\(.*\\)$", "");
            if (bloecke.contains(z.get(0)) || bloecke.contains(nachbar)) {
                paare.add(z.get(0) + " – " + nachbar);
            }
        }
        if (paare.isEmpty()) {
            return;
        }
        String folge = t("\n\nZusammenhang: Die fehlende Verbindung " + String.join(", ", paare) + " ist vermutlich "
                + "eine Folge der Weiche im Block (siehe „" + tWeiche + "“). Zuerst die Blockgruppe korrigieren.",
                "\n\nRelation: the missing connection " + String.join(", ", paare) + " is probably a consequence of "
                        + "the turnout inside the block (see “" + tWeiche + "”). Correct the block group first.");
        String ursache = t("\n\nFolge: Dadurch fehlt die Blockverbindung " + String.join(", ", paare) + " (siehe „"
                + tEinseitig + "“); Routen darüber sind nicht möglich.", "\n\nConsequence: this is why the block "
                + "connection " + String.join(", ", paare) + " is missing (see “" + tEinseitig + "”); routes over it "
                + "are not possible.");
        // Ursache vor der Folge, und der Zusammenhang vor „So ändern Sie es“
        int iw = befunde.indexOf(w);
        int ie = befunde.indexOf(e);
        Befund nw = new Befund(1, w.art(), w.titel(), vorAenderung(w.text(), ursache), w.quelle(), w.vermutlich(),
                w.tabelle());
        Befund ne = new Befund(1, Art.FEHLER, e.titel(), vorAenderung(e.text(), folge), e.quelle(), e.vermutlich(),
                e.tabelle());
        befunde.set(Math.min(iw, ie), nw);
        befunde.set(Math.max(iw, ie), ne);
    }

    /**
     * Falsch gruppiertes Gleisfeld und einseitige Blockverbindung (Forum t=30703, Ludwig Test_GF_5): Die
     * Verbindung „ohne Seite“ entsteht, weil iTrain über das fremde Feld in den Block gelangt. Ursache und Folge
     * nennen sich gegenseitig.
     */
    void verknuepfeGruppierung() {
        String tFremd = t("Gleisfeld in der falschen Blockgruppe", "Track cell in the wrong block group");
        String tEinseitig = t("Blockverbindung nur in einer Richtung", "Block connection in one direction only");
        Befund w = befunde.stream().filter(b -> b.titel().equals(tFremd)).findFirst().orElse(null);
        Befund e = befunde.stream().filter(b -> b.titel().equals(tEinseitig)).findFirst().orElse(null);
        if (w == null || e == null || w.tabelle() == null || e.tabelle() == null) {
            return;
        }
        Set<String> bloecke = new TreeSet<>();
        w.tabelle().zeilen().forEach(z -> {
            bloecke.add(z.get(0));
            bloecke.addAll(List.of(z.get(4).split(", ")));
        });
        List<String> paare = new ArrayList<>();
        for (List<String> z : e.tabelle().zeilen()) {
            String nachbar = z.get(2).replaceAll(" \\(.*\\)$", "");
            if (bloecke.contains(z.get(0)) && bloecke.contains(nachbar)) {
                paare.add(z.get(0) + " – " + nachbar);
            }
        }
        if (paare.isEmpty()) {
            return;
        }
        String folge = t("\n\nZusammenhang: Die Verbindung " + String.join(", ", paare) + " gibt es im Gleisbild "
                + "nicht. Sie entsteht durch ein falsch gruppiertes Gleisfeld (siehe „" + tFremd + "“); „ohne "
                + "Seite“ heißt, iTrain erreicht den Block nicht an einem seiner Enden. Zuerst die Gruppierung "
                + "korrigieren, dann die Blockverbindungen neu prüfen.",
                "\n\nRelation: the connection " + String.join(", ", paare) + " does not exist in the track plan. It "
                        + "comes from a wrongly grouped track cell (see “" + tFremd + "”); “without side” means "
                        + "iTrain does not reach the block at one of its ends. Correct the grouping first, then check "
                        + "the block connections again.");
        String ursache = t("\n\nFolge: Dadurch entsteht die Blockverbindung " + String.join(", ", paare)
                + " (siehe „" + tEinseitig + "“).", "\n\nConsequence: this creates the block connection "
                + String.join(", ", paare) + " (see “" + tEinseitig + "”).");
        int iw = befunde.indexOf(w);
        int ie = befunde.indexOf(e);
        Befund nw = new Befund(1, w.art(), w.titel(), vorAenderung(w.text(), ursache), w.quelle(), w.vermutlich(),
                w.tabelle());
        Befund ne = new Befund(1, Art.FEHLER, e.titel(), vorAenderung(e.text(), folge), e.quelle(), e.vermutlich(),
                e.tabelle());
        befunde.set(Math.min(iw, ie), nw);
        befunde.set(Math.max(iw, ie), ne);
    }

    private String vorAenderung(String text, String zusatz) {
        String marke = "\n\n" + (de ? "So ändern Sie es:" : "How to change it:");
        int i = text.indexOf(marke);
        return i < 0 ? text + zusatz : text.substring(0, i) + zusatz + text.substring(i);
    }

    /**
     * Kurzfassung oben im Bericht: Anzahl je Art und die Fehler mit Nummer (Forum t=30703: Ralph hat die Fehler
     * Nr. 3 und 6 zwischen den Hinweisen nicht gesehen).
     */
    public static List<String> zuerst(Ergebnis e) {
        boolean de = e.deutsch();
        List<String> l = new ArrayList<>();
        long f = e.anzahl(Art.FEHLER);
        long h = e.anzahl(Art.HINWEIS);
        long a = e.anzahl(Art.ANMERKUNG);
        l.add(de ? "Ergebnis: " + f + " Fehler, " + h + " Hinweise, " + a + " Anmerkungen."
                : "Result: " + f + " errors, " + h + " warnings, " + a + " notes.");
        if (f == 0) {
            l.add(de ? "Keine Fehler. Die Hinweise der Reihe nach abarbeiten." : "No errors. Work through the warnings "
                    + "in order.");
            return l;
        }
        l.add(de ? "Zuerst beheben:" : "Fix first:");
        int nr = 0;
        for (Befund b : e.befunde()) {
            nr++;
            if (b.art() == Art.FEHLER) {
                String bsp = b.tabelle() == null || b.tabelle().zeilen().isEmpty() ? ""
                        : " (" + String.join(", ", b.tabelle().zeilen().get(0).subList(0,
                        Math.min(2, b.tabelle().zeilen().get(0).size()))) + (b.tabelle().zeilen().size() > 1
                        ? (de ? " u. a." : " etc.") : "") + ")";
                l.add("  Nr. " + nr + ": " + b.titel() + bsp);
            }
        }
        return l;
    }

    private void befund(int stufe, Art art, String titel, String text, String quelle, boolean vermutlich,
            Tabelle tabelle) {
        befunde.add(new Befund(stufe, art, titel, aenderungAbsetzen(text, de), quelle, vermutlich, tabelle));
    }

    /**
     * "So ändern Sie es:" steht immer nach einer Leerzeile in einer eigenen Zeile, die Schritte darunter
     * (Anwender 30.11.2026). Ersetzt die früheren Einleitungen "Handlung:" und "Action:".
     */
    static String aenderungAbsetzen(String text, boolean deutsch) {
        if (text == null) {
            return null;
        }
        String marke = deutsch ? "So ändern Sie es:" : "How to change it:";
        String t = text.replaceFirst("\\s*\\b(Handlung|Action|So ändern Sie es|How to change it):\\s*",
                java.util.regex.Matcher.quoteReplacement("\n\n" + marke + "\n"));
        return t.strip();
    }

    private String t(String deutsch, String englisch) {
        return de ? deutsch : englisch;
    }

    private String seite(String s) {
        if (s == null) {
            return "–";
        }
        return switch (s) {
            case "prev" -> t("Vorherige", "Previous");
            case "next" -> t("Nächste", "Next");
            default -> s;
        };
    }

    private static String liste(List<String> l) {
        if (l.size() <= 40) {
            return String.join(", ", l);
        }
        return String.join(", ", l.subList(0, 40)) + " … (+" + (l.size() - 40) + ")";
    }

    static String zahl(Double d) {
        if (d == null) {
            return "?";
        }
        if (Math.abs(d - Math.rint(d)) < 0.05) {
            return String.valueOf((long) Math.rint(d));
        }
        return String.format(Locale.ROOT, "%.1f", d);
    }

    private static String zahl(double d) {
        return zahl(Double.valueOf(d));
    }
}
