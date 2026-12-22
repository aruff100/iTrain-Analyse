package com.example.itrain_analyse;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Fortlaufende Liste aller Runden im Anfänger-Modus mit vollständigem Inhalt (Anwender 30.11.2026): Jede Runde wird
 * als eigene Datei {@code archiv/NNNN.properties} gespeichert und lässt sich im Fenster "Bisherige Runden" wieder
 * ansehen. "Von vorn beginnen" und die Rundenwahl ändern das Archiv nicht; nur "Bisherige Inhalte löschen" leert es.
 */
final class AnfaengerArchiv {

    /** Kopfzeile eines gespeicherten Eintrags für die Liste. */
    record Kopf(int nr, int runde, String zeit, String datei, int gezeigt, int offen, Path pfad) {
    }

    private final Path ordner;

    AnfaengerArchiv(Path ordner) {
        this.ordner = ordner;
    }

    /** Speichert eine Runde als nächsten Eintrag und gibt dessen Nummer zurück. */
    int speichern(AnfaengerRunde.Ergebnis r) throws IOException {
        Files.createDirectories(ordner);
        int nr = liste().stream().mapToInt(Kopf::nr).max().orElse(0) + 1;
        Properties p = new Properties();
        p.setProperty("nr", String.valueOf(nr));
        p.setProperty("zeit", LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")));
        p.setProperty("runde", String.valueOf(r.runde()));
        p.setProperty("datei", r.datei());
        p.setProperty("bloecke", String.valueOf(r.bloecke()));
        p.setProperty("loks", String.valueOf(r.loks()));
        p.setProperty("aktionen", String.valueOf(r.aktionen()));
        p.setProperty("diagnoseZeilen", String.valueOf(r.diagnoseZeilen()));
        p.setProperty("zuGross", String.valueOf(r.zuGross()));
        p.setProperty("diagnoseUnveraendert", String.valueOf(r.diagnoseUnveraendert()));
        p.setProperty("offen", String.valueOf(r.offen()));
        p.setProperty("fehler", String.valueOf(r.fehler()));
        p.setProperty("warnungen", String.valueOf(r.warnungen()));
        p.setProperty("infos", String.valueOf(r.infos()));
        for (int i = 0; i < r.kontrolle().size(); i++) {
            AnfaengerRunde.Kontrolle k = r.kontrolle().get(i);
            String b = "kontrolle." + i + ".";
            p.setProperty(b + "titel", k.titel());
            p.setProperty(b + "erledigt", String.valueOf(k.erledigt()));
            p.setProperty(b + "vorher", String.valueOf(k.vorher()));
            p.setProperty(b + "jetzt", String.valueOf(k.jetzt()));
        }
        for (int i = 0; i < r.punkte().size(); i++) {
            AnfaengerRunde.Punkt x = r.punkte().get(i);
            String b = "punkt." + i + ".";
            p.setProperty(b + "schluessel", x.schluessel());
            p.setProperty(b + "diagnose", String.valueOf(x.ausDiagnose()));
            p.setProperty(b + "stufe", x.stufe().name());
            p.setProperty(b + "titel", x.titel());
            p.setProperty(b + "befund", x.befund());
            p.setProperty(b + "erklaerung", x.erklaerung());
            p.setProperty(b + "objekte", String.join("\u001f", x.objekte()));
        }
        Path ziel = ordner.resolve(String.format("%04d.properties", nr));
        try (Writer w = Files.newBufferedWriter(ziel, StandardCharsets.UTF_8)) {
            p.store(w, "iTrain-Analyse, Einsteiger-Modus: Runde " + r.runde());
        }
        return nr;
    }

    /** Alle Einträge, älteste zuerst. */
    List<Kopf> liste() {
        List<Kopf> l = new ArrayList<>();
        if (!Files.isDirectory(ordner)) {
            return l;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(ordner, "*.properties")) {
            for (Path f : ds) {
                Properties p = lies(f);
                if (p != null) {
                    l.add(new Kopf(zahl(p, "nr"), zahl(p, "runde"), p.getProperty("zeit", ""),
                            p.getProperty("datei", ""), anzahl(p, "punkt."), zahl(p, "offen"), f));
                }
            }
        } catch (IOException ex) {
            return l;
        }
        l.sort((a, b) -> Integer.compare(a.nr(), b.nr()));
        return l;
    }

    /** Vollständiger Inhalt eines Eintrags, wie er nach der Prüfung angezeigt wurde. */
    AnfaengerRunde.Ergebnis laden(Kopf k) {
        Properties p = lies(k.pfad());
        if (p == null) {
            return null;
        }
        List<AnfaengerRunde.Kontrolle> kontrolle = new ArrayList<>();
        for (int i = 0; p.containsKey("kontrolle." + i + ".titel"); i++) {
            String b = "kontrolle." + i + ".";
            kontrolle.add(new AnfaengerRunde.Kontrolle(p.getProperty(b + "titel"),
                    Boolean.parseBoolean(p.getProperty(b + "erledigt")), zahl(p, b + "vorher"), zahl(p, b + "jetzt")));
        }
        List<AnfaengerRunde.Punkt> punkte = new ArrayList<>();
        for (int i = 0; p.containsKey("punkt." + i + ".titel"); i++) {
            String b = "punkt." + i + ".";
            AnfaengerRunde.Stufe s;
            try {
                s = AnfaengerRunde.Stufe.valueOf(p.getProperty(b + "stufe", "INFO"));
            } catch (IllegalArgumentException ex) {
                s = AnfaengerRunde.Stufe.INFO;
            }
            String o = p.getProperty(b + "objekte", "");
            punkte.add(new AnfaengerRunde.Punkt(p.getProperty(b + "schluessel", ""),
                    Boolean.parseBoolean(p.getProperty(b + "diagnose")), s, p.getProperty(b + "titel"),
                    p.getProperty(b + "befund", ""), p.getProperty(b + "erklaerung", ""),
                    o.isEmpty() ? List.of() : List.of(o.split("\u001f", -1))));
        }
        return new AnfaengerRunde.Ergebnis(zahl(p, "runde"), p.getProperty("datei", ""), zahl(p, "bloecke"),
                zahl(p, "loks"), zahl(p, "aktionen"), zahl(p, "diagnoseZeilen"),
                Boolean.parseBoolean(p.getProperty("zuGross")),
                Boolean.parseBoolean(p.getProperty("diagnoseUnveraendert")), kontrolle, punkte, zahl(p, "offen"),
                zahl(p, "fehler"), zahl(p, "warnungen"), zahl(p, "infos"));
    }

    /** "Neu beginnen": alle gespeicherten Runden in den Ordner {@code ziel} verschieben; liefert die Anzahl. */
    int verschieben(Path ziel) throws IOException {
        List<Kopf> l = liste();
        if (l.isEmpty()) {
            return 0;
        }
        Files.createDirectories(ziel);
        for (Kopf k : l) {
            Files.move(k.pfad(), ziel.resolve(k.pfad().getFileName()));
        }
        return l.size();
    }

    /** "Bisherige Inhalte löschen": alle gespeicherten Runden entfernen. */
    int loeschen() throws IOException {
        int n = 0;
        for (Kopf k : liste()) {
            Files.deleteIfExists(k.pfad());
            n++;
        }
        return n;
    }

    private static Properties lies(Path f) {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            p.load(r);
            return p;
        } catch (IOException | IllegalArgumentException ex) {
            return null;
        }
    }

    private static int anzahl(Properties p, String praefix) {
        int n = 0;
        while (p.containsKey(praefix + n + ".titel")) {
            n++;
        }
        return n;
    }

    private static int zahl(Properties p, String k) {
        try {
            return Integer.parseInt(p.getProperty(k, "0").trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
