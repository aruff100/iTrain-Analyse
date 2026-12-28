package com.example.itrain_analyse;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Properties;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Anfänger-Modus ohne KI (Anwender 28.11.2026): prüft die Layout-Datei mit der Vorprüfung, liest den eingefügten
 * Text der iTrain-Diagnose und zeigt die Punkte in Runden, höchstens drei je Runde, Fehler zuerst. Ab Runde 2 wird
 * mit der vorigen Runde verglichen ("erledigt", "noch offen"). Anlagen mit mehr als {@link #GRENZE_BLOECKE} Blöcken
 * gelten als zu groß für den Anfänger-Modus; das Programm empfiehlt dann den Fortgeschrittenen-Modus.
 */
final class AnfaengerRunde {

    static final int GRENZE_BLOECKE = 30;
    static final int MAX_PUNKTE = 3;
    private static final int MAX_NAMEN = 8;

    enum Stufe { FEHLER, WARNUNG, INFO }

    /** Ein Punkt einer Runde. {@code objekte}: betroffene Namen, für den Vergleich mit der nächsten Runde. */
    record Punkt(String schluessel, boolean ausDiagnose, Stufe stufe, String titel, String befund,
            String erklaerung, List<String> objekte) {
    }

    /** Vergleich eines Punktes der Vorrunde mit dem neuen Stand. */
    record Kontrolle(String titel, boolean erledigt, int vorher, int jetzt) {
    }

    record Ergebnis(int runde, String datei, int bloecke, int loks, int aktionen, int diagnoseZeilen,
            boolean zuGross, boolean diagnoseUnveraendert, List<Kontrolle> kontrolle, List<Punkt> punkte,
            int offen, long fehler, long warnungen, long infos) {
    }

    /** Eine abgeschlossene Runde für die Übersicht "Bisherige Runden". */
    record Eintrag(int runde, String zeit, String datei, int gezeigt, int offen, List<String> titel,
            List<Punkt> punkte) {
    }

    private int runde;
    private List<Punkt> vorige = List.of();
    private String vorigeDiagnose;
    private final List<Eintrag> verlauf = new ArrayList<>();

    int runde() {
        return runde;
    }

    List<Eintrag> verlauf() {
        return Collections.unmodifiableList(verlauf);
    }

    /**
     * Neu beginnen ("Von vorn beginnen"). Eine andere Layout-Datei setzt die Runden nicht zurück: Anwender speichern
     * ihren Stand oft unter neuem Namen (Testkreis_Analyse_2, _3 …) und arbeiten weiter (Anwender 30.11.2026).
     */
    void zuruecksetzen() {
        runde = 0;
        vorige = List.of();
        vorigeDiagnose = null;
        verlauf.clear();
    }

    /** Stand der Runden aus einer früheren Sitzung lesen; fehlt die Datei, beginnt es mit Runde 1. */
    void laden(Path datei) {
        zuruecksetzen();
        if (datei == null || !Files.isRegularFile(datei)) {
            return;
        }
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(datei, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException | IllegalArgumentException ex) {
            return;
        }
        try {
            runde = Integer.parseInt(p.getProperty("runde", "0"));
        } catch (NumberFormatException ex) {
            runde = 0;
        }
        vorigeDiagnose = p.getProperty("diagnose", null);
        vorige = punkteLesen(p, "vorige.");
        for (int i = 0; p.containsKey("verlauf." + i); i++) {
            String[] t = p.getProperty("verlauf." + i).split("\t", -1);
            if (t.length < 6) {
                continue;
            }
            try {
                verlauf.add(new Eintrag(Integer.parseInt(t[0]), t[1], t[2], Integer.parseInt(t[3]),
                        Integer.parseInt(t[4]), t[5].isEmpty() ? List.of() : List.of(t[5].split(" \\| ")),
                        punkteLesen(p, "verlauf." + i + ".punkt.")));
            } catch (NumberFormatException ex) {
                // Zeile übergehen
            }
        }
    }

    private static List<Punkt> punkteLesen(Properties p, String praefix) {
        List<Punkt> v = new ArrayList<>();
        for (int i = 0; p.containsKey(praefix + i); i++) {
            String[] t = p.getProperty(praefix + i).split("\t", -1);
            if (t.length < 3) {
                continue;
            }
            int n;
            try {
                n = Integer.parseInt(t[2]);
            } catch (NumberFormatException ex) {
                n = 0;
            }
            v.add(new Punkt(t[0], t[0].startsWith("D|"), Stufe.FEHLER, t[1], "", "", Collections.nCopies(n, "")));
        }
        return v;
    }

    private static void punkteSchreiben(Properties p, String praefix, List<Punkt> l) {
        for (int i = 0; i < l.size(); i++) {
            Punkt x = l.get(i);
            p.setProperty(praefix + i, x.schluessel() + "\t" + x.titel() + "\t" + x.objekte().size());
        }
    }

    /**
     * Die nächste Prüfung als Runde {@code n} durchführen (1 bis nächste Runde): Runden ab {@code n} fallen aus der
     * Übersicht, verglichen wird mit den Punkten der Runde {@code n-1} (Anwender 30.11.2026).
     */
    void zurueckAuf(int n) {
        if (n > runde || n < 1) {
            return;
        }
        verlauf.removeIf(e -> e.runde() >= n);
        runde = n - 1;
        vorige = verlauf.isEmpty() ? List.of() : List.copyOf(verlauf.get(verlauf.size() - 1).punkte());
        vorigeDiagnose = null;
    }

    /** Stand der Runden speichern, damit es nach einem Neustart mit der nächsten Runde weitergeht. */
    void speichern(Path datei) throws IOException {
        Files.createDirectories(datei.getParent());
        Properties p = new Properties();
        p.setProperty("runde", String.valueOf(runde));
        if (vorigeDiagnose != null) {
            p.setProperty("diagnose", vorigeDiagnose);
        }
        punkteSchreiben(p, "vorige.", vorige);
        for (int i = 0; i < verlauf.size(); i++) {
            Eintrag e = verlauf.get(i);
            p.setProperty("verlauf." + i, e.runde() + "\t" + e.zeit() + "\t" + e.datei() + "\t" + e.gezeigt()
                    + "\t" + e.offen() + "\t" + String.join(" | ", e.titel()));
            punkteSchreiben(p, "verlauf." + i + ".punkt.", e.punkte());
        }
        try (Writer w = Files.newBufferedWriter(datei, StandardCharsets.UTF_8)) {
            p.store(w, "iTrain-Analyse, Einsteiger-Modus: Stand der Runden");
        }
    }

    /** Prüft die Datei, liest die Diagnose und stellt die nächste Runde zusammen. */
    Ergebnis naechste(Path layout, String diagnose, Path arbeitsordner) throws IOException {
        Path ziel = arbeitsordner.resolve("anfaenger");
        Files.createDirectories(ziel);
        Projektdatei.Ergebnis pd = Projektdatei.entpacke(layout, ziel, false);
        Anlage a = Anlage.lies(pd.tcd());
        boolean deutsch = List.of("de", "nl").contains(I18n.sprache());
        Vorpruefung.Ergebnis vp = Vorpruefung.pruefe(a, deutsch, false, false);
        List<DiagnoseText.Meldung> meldungen = DiagnoseText.lies(diagnose);
        List<Punkt> alle = punkte(DiagnoseText.gruppiere(meldungen), vp, a.loks.keySet());
        return weiter(a, alle, meldungen.size(), diagnose);
    }

    /** Teil ohne Dateizugriff, damit er sich prüfen lässt. */
    Ergebnis weiter(Anlage a, List<Punkt> alle, int diagnoseZeilen, String diagnose) {
        String d = diagnose == null ? "" : diagnose.strip();
        boolean unveraendert = runde > 0 && !d.isEmpty() && d.equals(vorigeDiagnose);
        List<Kontrolle> kontrolle = new ArrayList<>();
        Map<String, Punkt> jetzt = new LinkedHashMap<>();
        alle.forEach(p -> jetzt.put(p.schluessel(), p));
        for (Punkt p : vorige) {
            Punkt n = jetzt.get(p.schluessel());
            kontrolle.add(new Kontrolle(p.titel(), n == null, p.objekte().size(),
                    n == null ? 0 : n.objekte().size()));
        }
        runde++;
        // Fehler und Warnungen kommen in die Runden; Informationen erst, wenn sonst nichts mehr offen ist.
        List<Punkt> handeln = alle.stream().filter(p -> p.stufe() != Stufe.INFO).toList();
        List<Punkt> quelle = handeln.isEmpty() ? alle : handeln;
        List<Punkt> diese = quelle.subList(0, Math.min(MAX_PUNKTE, quelle.size()));
        vorige = List.copyOf(diese);
        vorigeDiagnose = d;
        verlauf.add(new Eintrag(runde, LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")),
                a.datei, diese.size(), quelle.size(), diese.stream().map(Punkt::titel).toList(), List.copyOf(diese)));
        long f = alle.stream().filter(p -> p.stufe() == Stufe.FEHLER).count();
        long w = alle.stream().filter(p -> p.stufe() == Stufe.WARNUNG).count();
        return new Ergebnis(runde, a.datei, a.bloecke.size(),
                (int) a.loks.values().stream().filter(Anlage.Lok::aktiv).count(), a.aktionen, diagnoseZeilen,
                a.bloecke.size() > GRENZE_BLOECKE, unveraendert, kontrolle, diese, quelle.size(), f, w,
                alle.size() - f - w);
    }

    /**
     * Alle Punkte: Diagnose und Vorprüfung, sortiert nach Fehler, Warnung, Information; bei gleicher Stufe die
     * Diagnose zuerst. Befunde der Vorprüfung, die eine Meldung der Diagnose schon abdeckt, entfallen.
     */
    static List<Punkt> punkte(List<DiagnoseText.Gruppe> gruppen, Vorpruefung.Ergebnis vp, Set<String> loks) {
        List<Punkt> liste = new ArrayList<>();
        Set<DiagnoseText.Art> arten = new java.util.HashSet<>();
        for (DiagnoseText.Gruppe g : gruppen) {
            arten.add(g.art());
            liste.add(ausDiagnose(g, loks));
        }
        if (vp != null) {
            for (Vorpruefung.Befund b : vp.befunde()) {
                DiagnoseText.Art gleich = DOPPELT.get(b.titel());
                if (gleich != null && arten.contains(gleich)) {
                    continue;
                }
                liste.add(ausVorpruefung(b));
            }
        }
        // Lernpfad (Anwender 30.11.2026, Testkreise 3–9): Einmessen ist erst sinnvoll, wenn Blöcke, Melder und
        // Positionen stimmen; innerhalb der Warnungen kommt es deshalb zuletzt.
        liste.sort((x, y) -> x.stufe() != y.stufe() ? x.stufe().compareTo(y.stufe())
                : spaeter(x) != spaeter(y) ? Boolean.compare(spaeter(x), spaeter(y))
                : Boolean.compare(!x.ausDiagnose(), !y.ausDiagnose()));
        return liste;
    }

    private static final Set<String> NUR_INFO = Set.of("Keine Bahnsteige eingetragen", "No platforms entered");

    /** Befunde der Vorprüfung (deutscher und englischer Titel), die dieselbe Ursache wie eine Diagnosemeldung haben. */
    private static final Map<String, DiagnoseText.Art> DOPPELT = Map.ofEntries(
            Map.entry("Stopp-Position fehlt", DiagnoseText.Art.STOPP_FEHLT),
            Map.entry("Blöcke ohne Rückmelder", DiagnoseText.Art.BLOCK_OHNE_MELDER),
            Map.entry("Blocks without feedback", DiagnoseText.Art.BLOCK_OHNE_MELDER),
            Map.entry("Rückmelder in Block und Weiche zugleich", DiagnoseText.Art.MELDER_BLOCK_UND_WEICHE),
            Map.entry("Feedback in block and turnout", DiagnoseText.Art.MELDER_BLOCK_UND_WEICHE),
            Map.entry("Rückmelder ohne Länge", DiagnoseText.Art.MELDER_OHNE_LAENGE),
            Map.entry("Feedbacks without length", DiagnoseText.Art.MELDER_OHNE_LAENGE),
            Map.entry("Weichen ohne Länge", DiagnoseText.Art.WEICHE_OHNE_LAENGE),
            Map.entry("Turnouts without length", DiagnoseText.Art.WEICHE_OHNE_LAENGE),
            Map.entry("Belegtmelder ohne Zuordnung", DiagnoseText.Art.MELDER_OHNE_ZUORDNUNG),
            Map.entry("Occupancy feedbacks without assignment", DiagnoseText.Art.MELDER_OHNE_ZUORDNUNG),
            Map.entry("Signale ohne Zuordnung", DiagnoseText.Art.SIGNAL_OHNE_ZUORDNUNG),
            Map.entry("Signals without assignment", DiagnoseText.Art.SIGNAL_OHNE_ZUORDNUNG),
            Map.entry("Route wartet im letzten Element nicht immer", DiagnoseText.Art.ROUTE_WARTEN_ENDE),
            Map.entry("Route does not always wait in the last item", DiagnoseText.Art.ROUTE_WARTEN_ENDE),
            Map.entry("Route mit Wartezeit im ersten Element", DiagnoseText.Art.ROUTE_WARTEN_ANFANG),
            Map.entry("Route with waiting time in the first item", DiagnoseText.Art.ROUTE_WARTEN_ANFANG),
            Map.entry("Booster ohne Blöcke", DiagnoseText.Art.BOOSTER_UNBENUTZT),
            Map.entry("Boosters without blocks", DiagnoseText.Art.BOOSTER_UNBENUTZT),
            Map.entry("Blöcke ohne Länge", DiagnoseText.Art.BLOCK_OHNE_LAENGE),
            Map.entry("Blocks without length", DiagnoseText.Art.BLOCK_OHNE_LAENGE),
            Map.entry("Stopp-Position hinter dem Grenzzeichen der Gegenrichtung",
                    DiagnoseText.Art.STOPP_HINTER_GRENZZEICHEN),
            Map.entry("Stop position beyond the clearance of the opposite direction",
                    DiagnoseText.Art.STOPP_HINTER_GRENZZEICHEN),
            Map.entry("Stop position missing", DiagnoseText.Art.STOPP_FEHLT),
            Map.entry("Rückmelder in mehreren Blöcken", DiagnoseText.Art.MELDER_MEHRERE_BLOECKE),
            Map.entry("Feedback in several blocks", DiagnoseText.Art.MELDER_MEHRERE_BLOECKE),
            Map.entry("Aktive Loks ohne Rückmeldungs-Offset", DiagnoseText.Art.LOK_NICHT_DETEKTIERT),
            Map.entry("Active locomotives without feedback offset", DiagnoseText.Art.LOK_NICHT_DETEKTIERT),
            Map.entry("Aktive Loks ohne Länge", DiagnoseText.Art.LOK_OHNE_LAENGE),
            Map.entry("Active locomotives without length", DiagnoseText.Art.LOK_OHNE_LAENGE),
            Map.entry("Aktive Loks ohne Geschwindigkeitsprofil", DiagnoseText.Art.LOK_NICHT_EINGEMESSEN),
            Map.entry("Active locomotives without speed profile", DiagnoseText.Art.LOK_NICHT_EINGEMESSEN),
            Map.entry("Hauptsignal in mehreren Blöcken oder Richtungen", DiagnoseText.Art.SIGNAL_MEHRERE_BLOECKE),
            Map.entry("Home signal in several blocks or directions", DiagnoseText.Art.SIGNAL_MEHRERE_BLOECKE));

    /** „Schnittstelle fehlt“: Loks öffnet man im Lokeditor, alles andere im Gleisbild-Editor (BR80, Testkreis 1). */
    static String schnittstelleFehlt(List<String> objekte, Set<String> loks) {
        List<String> l = objekte.stream().filter(loks::contains).toList();
        if (l.isEmpty()) {
            return I18n.t("diag.schnittstelle_fehlt.text");
        }
        return l.size() == objekte.size() ? I18n.t("diag.schnittstelle_fehlt.lok")
                : I18n.t("diag.schnittstelle_fehlt.text") + "\n" + I18n.t("diag.schnittstelle_fehlt.auchlok",
                        String.join(", ", l));
    }

    private static Punkt ausDiagnose(DiagnoseText.Gruppe g, Set<String> loks) {
        Stufe s = switch (g.stufe()) {
            case FEHLER -> Stufe.FEHLER;
            case WARNUNG -> Stufe.WARNUNG;
            case INFO -> Stufe.INFO;
        };
        String k = g.art().schluessel();
        String titel = g.art() == DiagnoseText.Art.SONSTIGE ? g.kategorie() : I18n.t(k + ".titel");
        String erklaerung = g.art() == DiagnoseText.Art.SONSTIGE ? I18n.t("diag.sonstige.text") : I18n.t(k + ".text");
        List<String> objekte = g.objekte();
        if (g.art() == DiagnoseText.Art.SCHNITTSTELLE_FEHLT) {
            erklaerung = schnittstelleFehlt(objekte, loks);
        }
        StringBuilder befund = new StringBuilder(I18n.t("anf2.befund.diagnose", objekte.size()))
                .append(' ').append(namen(objekte));
        // Mit Objektliste (z. B. die Blöcke eines Signals) oder unbekannter Art: die Zeilen wörtlich.
        List<String> zeilen = g.einzelheiten();
        if (g.art() == DiagnoseText.Art.SONSTIGE || g.meldungen().stream().anyMatch(m -> !m.objekte().isEmpty())) {
            befund.append('\n');
            zeilen.stream().limit(5).forEach(z -> befund.append("\n• ").append(z));
            if (zeilen.size() > 5) {
                befund.append("\n• ").append(I18n.t("anf2.weitere", zeilen.size() - 5));
            }
        }
        String schluessel = "D|" + g.art() + "|" + g.stufe() + (g.art() == DiagnoseText.Art.SONSTIGE ? "|" + g.kategorie() : "");
        return new Punkt(schluessel, true, s, titel, befund.toString(), erklaerung, objekte);
    }

    private static Punkt ausVorpruefung(Vorpruefung.Befund b) {
        Stufe s = switch (b.art()) {
            case FEHLER -> Stufe.FEHLER;
            case HINWEIS -> Stufe.WARNUNG;
            case ANMERKUNG -> Stufe.INFO;
        };
        // Für den Anfang ohne Belang: nur als Information (Anwender 28.11.2026, Testkreise).
        if (NUR_INFO.contains(b.titel())) {
            s = Stufe.INFO;
        }
        List<String> objekte = new ArrayList<>();
        StringBuilder befund = new StringBuilder();
        if (b.tabelle() != null && !b.tabelle().zeilen().isEmpty()) {
            for (List<String> z : b.tabelle().zeilen()) {
                if (!z.isEmpty()) {
                    objekte.add(z.get(0));
                }
            }
            befund.append(I18n.t("anf2.befund.programm", b.tabelle().zeilen().size()));
            // Spaltenköpfe, damit die Werte lesbar sind (z. B. Block | Richtung | Stopp-Position)
            befund.append("\n").append(String.join("  |  ", b.tabelle().kopf()));
            b.tabelle().zeilen().stream().limit(5)
                    .forEach(z -> befund.append("\n• ").append(String.join("  |  ", z)));
            if (b.tabelle().zeilen().size() > 5) {
                befund.append("\n• ").append(I18n.t("anf2.weitere", b.tabelle().zeilen().size() - 5));
            }
        }
        String text = b.text() + (b.quelle() == null || b.quelle().isBlank() ? "" : " (" + b.quelle() + ")");
        return new Punkt("V|" + b.titel(), false, s, b.titel(), befund.toString(), text, objekte);
    }

    private static boolean spaeter(Punkt p) {
        return p.schluessel().startsWith("D|" + DiagnoseText.Art.LOK_NICHT_EINGEMESSEN + "|")
                || p.schluessel().equals("V|Aktive Loks ohne Geschwindigkeitsprofil")
                || p.schluessel().equals("V|Active locomotives without speed profile");
    }

    /** Höchstens acht Namen, danach "und n weitere". */
    static String namen(List<String> l) {
        if (l.isEmpty()) {
            return "";
        }
        String auf = I18n.t("zitat.auf"), zu = I18n.t("zitat.zu");
        String s = auf + String.join(zu + ", " + auf, l.subList(0, Math.min(MAX_NAMEN, l.size()))) + zu;
        return l.size() > MAX_NAMEN ? s + " " + I18n.t("anf2.undWeitere", l.size() - MAX_NAMEN) : s;
    }
}
