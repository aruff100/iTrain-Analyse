package com.example.itrain_analyse;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Eine Bremsmessung auf der Anlage über iTrains XML TrainControl (Anwender 17.12.2026).
 *
 * <p>Aufgezeichnet wird, was iTrain während der Einfahrt in einen Block sendet: jede Änderung der Geschwindigkeit
 * ({@code actual} = Stufe der Geschwindigkeitstabelle) mit der von iTrain berechneten Position der Zugspitze, gezählt
 * vom Einfahrende in Fahrtrichtung. Gemessen an iTrain 6.0.5 (Mitschnitte SVT137, BR 221_N): die Position stimmt beim
 * Halt mit der Stopp-Position überein, beim Auslösen eines Melders setzt iTrain sie neu (Sprung nach vorn).
 *
 * <p>Die Messungen gelten nur für die laufende Sitzung; der Blockanzeiger zeichnet daraus die Treppe über dem
 * Bremsdreieck.
 */
public final class Bremsmessung {

    /** Ein Punkt: Zeit (ms ab Einfahrt), Position (cm ab Einfahrende), Ist- und Sollgeschwindigkeit (km/h). */
    public record Punkt(long t, double pos, double v, double soll) {
    }

    /** Positionskorrektur von iTrain (vermutlich am Melder): von → nach (cm ab Einfahrende). */
    public record Korrektur(long t, double von, double nach) {
        double sprung() {
            return nach - von;
        }
    }

    /**
     * Schwelle für „Sprung zu groß“ in km/h je Stufe beim Bremsen. Annahme (Anwender 17.12.2026, noch nicht an
     * Anlagen bestätigt): bis 8 km/h je Stufe wirkt das Bremsen noch gleichmäßig.
     */
    public static final double SPRUNG_GROSS = 8.0;

    /** Ab dieser Korrektur (cm) lag iTrains Rechnung vor dem Melder deutlich daneben. */
    public static final double KORREKTUR_GROSS = 3.0;

    public final String zug;
    public final String block;
    /** true = Fahrt nach „Nächste“. */
    public final boolean nachNext;
    public final double blockLaenge;
    /** Stopp-Position aus iTrain (cm ab Einfahrende, wie iTrain sie für die Einfahrt meldet), null = unbekannt. */
    public final Double stoppAbEinfahrt;
    public final LocalDateTime zeit;
    /** Geschwindigkeit beim Überfahren der Blockgrenze. */
    public double einfahrt;
    public final List<Punkt> punkte = Collections.synchronizedList(new ArrayList<>());
    public final List<Korrektur> korrekturen = Collections.synchronizedList(new ArrayList<>());
    /** Halt laut iTrain (cm ab Einfahrende); null = noch nicht gehalten. */
    public Double halt;
    /** Von Hand gemessen: Abstand der Zugspitze vom Blockende (cm); null = nicht nachgemessen. */
    public Double gemessenVorEnde;
    /** Abbruchgrund, null = in Ordnung. */
    public String abbruch;
    /** Zuglänge laut iTrain (cm), gekoppelte Züge eingeschlossen; null = unbekannt. */
    public Double zugLaenge;
    /** Bahnsteig dieser Fahrtrichtung oder null. */
    public Bremsweg.Bahnsteig bahnsteig;

    /** Wo iTrain hält. */
    public enum HaltArt { STOPP, BAHNSTEIG, ANDERS }

    /**
     * Erwartete Zugspitze beim Halt am Bahnsteig (cm ab Einfahrende): Zugmitte auf der Bahnsteigmitte, aber nicht
     * über das Bahnsteigende und nicht mit dem Zugende vor den Bahnsteiganfang; längere Züge halten am Bahnsteigende.
     * Wie {@link Bremsweg} und an Andres Anlage bestätigt (Gleis 3: BR 221_N 36,0/35,8 cm, SVT137 44,3/44,6 cm).
     */
    public Double bahnsteigHalt() {
        if (bahnsteig == null || zugLaenge == null || zugLaenge <= 0) {
            return null;
        }
        if (zugLaenge > bahnsteig.laenge()) {
            return bahnsteig.ende();
        }
        return Math.max(bahnsteig.anfang() + zugLaenge, Math.min(bahnsteig.ende(), bahnsteig.ausgang() + zugLaenge / 2));
    }

    /** Hielt iTrain an der Stopp-Position oder am Bahnsteig ausgerichtet? Toleranz 3 cm. */
    public HaltArt haltArt() {
        if (halt == null) {
            return HaltArt.ANDERS;
        }
        Double bs = bahnsteigHalt();
        double dStopp = stoppAbEinfahrt == null ? Double.MAX_VALUE : Math.abs(halt - stoppAbEinfahrt);
        double dBs = bs == null ? Double.MAX_VALUE : Math.abs(halt - bs);
        if (Math.min(dStopp, dBs) > 3) {
            return HaltArt.ANDERS;
        }
        return dBs < dStopp ? HaltArt.BAHNSTEIG : HaltArt.STOPP;
    }

    /** Satz zur Art des Halts. */
    public String haltText() {
        if (halt == null) {
            return "";
        }
        Double bs = bahnsteigHalt();
        return switch (haltArt()) {
            case BAHNSTEIG -> Tr.t("iTrain hat am Bahnsteig ausgerichtet gehalten (Zugmitte auf Bahnsteigmitte, Zuglänge ",
                    "iTrain stopped aligned at the platform (train centre on platform centre, train length ")
                    + z(zugLaenge) + Tr.t(" cm): erwartet ", " cm): expected ") + z(bs) + Tr.t(" cm, gemeldet ",
                    " cm, reported ") + z(halt) + Tr.t(" cm ab Blockanfang.", " cm from the block start.");
            case STOPP -> Tr.t("iTrain hat an der Stopp-Position gehalten (", "iTrain stopped at the stop position (")
                    + z(stoppAbEinfahrt) + Tr.t(" cm ab Blockanfang, gemeldet ", " cm from the block start, reported ")
                    + z(halt) + " cm).";
            case ANDERS -> (bs == null ? Tr.t("iTrain hat nicht an der Stopp-Position", "iTrain did not stop at the stop "
                    + "position") : Tr.t("iTrain hat weder an der Stopp-Position", "iTrain stopped neither at the stop position"))
                    + (stoppAbEinfahrt == null ? "" : " (" + z(stoppAbEinfahrt) + " cm)")
                    + (bs == null ? "" : Tr.t(" noch am Bahnsteig (", " nor at the platform (") + z(bs) + " cm)")
                    + Tr.t(" gehalten, sondern bei ", bs == null ? " but at " : " but at ") + z(halt) + Tr.t(" cm. Vermutlich hält der Zug "
                    + "wegen einer Wartezeit oder eines Signals früher.", " cm. The train probably stops earlier because "
                    + "of a waiting time or a signal.");
        };
    }

    /**
     * Neue Stopp-Position (Wert wie in iTrain: negativ vom Blockende), damit der Zug trotz der gemessenen Abweichung
     * an der gewünschten Stelle hält; null, wenn nicht sinnvoll (Halt am Bahnsteig, keine Messung, unter 1 cm).
     */
    public Double neueStoppPosition() {
        Double a = abweichung();
        if (a == null || Math.abs(a) < 1.0 || stoppAbEinfahrt == null || haltArt() != HaltArt.STOPP) {
            return null;
        }
        double neu = Math.max(1, Math.min(blockLaenge, stoppAbEinfahrt - a));
        return -(Math.round((blockLaenge - neu) * 10) / 10.0);
    }

    public Bremsmessung(String zug, String block, boolean nachNext, double blockLaenge, Double stoppAbEinfahrt) {
        this(zug, block, nachNext, blockLaenge, stoppAbEinfahrt, LocalDateTime.now().withNano(0));
    }

    Bremsmessung(String zug, String block, boolean nachNext, double blockLaenge, Double stoppAbEinfahrt,
                 LocalDateTime zeit) {
        this.zeit = zeit;
        this.zug = zug;
        this.block = block;
        this.nachNext = nachNext;
        this.blockLaenge = blockLaenge;
        this.stoppAbEinfahrt = stoppAbEinfahrt;
    }

    // ------------------------------------------------------------------ Ablage für den Blockanzeiger

    private static final Map<String, Bremsmessung> ABLAGE = new ConcurrentHashMap<>();

    /** s wie im Blockanzeiger: 1 = Fahrt nach „Nächste“, 0 = nach „Vorherige“. */
    public static Bremsmessung zu(String block, int s) {
        return ABLAGE.get(block + "|" + s);
    }

    public static void ablegen(Bremsmessung m) {
        ABLAGE.put(m.block + "|" + (m.nachNext ? 1 : 0), m);
    }

    public static void loeschen(String block, int s) {
        ABLAGE.remove(block + "|" + s);
    }

    // ------------------------------------------------------------------ Datei (Anwender 17.12.2026)

    /** Name der Anlage für den Unterordner; gesetzt beim Öffnen der Visuellen Blockprüfung. */
    public static volatile String anlage = "Anlage";

    /** Gespeicherte Datei dieser Messung (wird beim Nachtragen des Messwerts überschrieben). */
    public java.nio.file.Path datei;

    private static String sicher(String s) {
        return s.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
    }

    /** Ordner der Anlage unter dem Messordner der Voreinstellungen. */
    public static java.nio.file.Path ordner() {
        return Einstellungen.messOrdner().resolve(sicher(anlage));
    }

    /** Speichert die Messung als Textdatei „Block_Richtung_Datum.txt“; Fehler werden still übergangen. */
    public void speichern() {
        try {
            java.nio.file.Path o = ordner();
            java.nio.file.Files.createDirectories(o);
            if (datei == null) {
                datei = o.resolve(sicher(block) + "_" + (nachNext ? "next" : "prev") + "_"
                        + zeit.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".txt");
            }
            StringBuilder sb = new StringBuilder("# iTrain-Analyse: Bremsmessung auf der Anlage\n");
            java.util.function.BiConsumer<String, Object> w = (k, v) -> {
                if (v != null) {
                    sb.append(k).append('=').append(v).append('\n');
                }
            };
            w.accept("anlage", anlage);
            w.accept("block", block);
            w.accept("richtung", nachNext ? "next" : "prev");
            w.accept("zug", zug);
            w.accept("zeit", zeit);
            w.accept("blockLaenge", blockLaenge);
            w.accept("stoppAbEinfahrt", stoppAbEinfahrt);
            w.accept("einfahrt", einfahrt);
            w.accept("zugLaenge", zugLaenge);
            if (bahnsteig != null) {
                w.accept("bahnsteig", bahnsteig.anfang() + ";" + bahnsteig.laenge() + ";"
                        + (bahnsteig.zentriert() == null ? "" : bahnsteig.zentriert()));
            }
            w.accept("halt", halt);
            w.accept("gemessenVorEnde", gemessenVorEnde);
            w.accept("abbruch", abbruch);
            for (Punkt p : punkteKopie()) {
                sb.append("punkt=").append(p.t()).append(';').append(p.pos()).append(';').append(p.v()).append(';')
                        .append(p.soll()).append('\n');
            }
            synchronized (korrekturen) {
                for (Korrektur k : korrekturen) {
                    sb.append("korrektur=").append(k.von()).append(';').append(k.nach()).append('\n');
                }
            }
            sb.append("# Bewertung\n");
            for (String b : bewertung()) {
                sb.append("# ").append(b).append('\n');
            }
            java.nio.file.Files.writeString(datei, sb.toString(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException | RuntimeException ex) {
            // Speichern ist Zusatz; die Messung bleibt in der Sitzung
        }
    }

    /** Liest eine gespeicherte Messung; null bei Fehler. */
    static Bremsmessung lies(java.nio.file.Path f) {
        try {
            java.util.Map<String, String> m = new java.util.HashMap<>();
            List<Punkt> pk = new ArrayList<>();
            List<Korrektur> ko = new ArrayList<>();
            for (String z : java.nio.file.Files.readAllLines(f, java.nio.charset.StandardCharsets.UTF_8)) {
                int i = z.indexOf('=');
                if (z.startsWith("#") || i < 0) {
                    continue;
                }
                String k = z.substring(0, i);
                String v = z.substring(i + 1);
                if (k.equals("punkt")) {
                    String[] t = v.split(";");
                    pk.add(new Punkt(Long.parseLong(t[0]), Double.parseDouble(t[1]), Double.parseDouble(t[2]),
                            Double.parseDouble(t[3])));
                } else if (k.equals("korrektur")) {
                    String[] t = v.split(";");
                    ko.add(new Korrektur(0, Double.parseDouble(t[0]), Double.parseDouble(t[1])));
                } else {
                    m.put(k, v);
                }
            }
            java.util.function.Function<String, Double> d = k -> m.get(k) == null ? null : Double.valueOf(m.get(k));
            Bremsmessung b = new Bremsmessung(m.get("zug"), m.get("block"), "next".equals(m.get("richtung")),
                    d.apply("blockLaenge"), d.apply("stoppAbEinfahrt"), LocalDateTime.parse(m.get("zeit")));
            b.einfahrt = d.apply("einfahrt") == null ? 0 : d.apply("einfahrt");
            b.zugLaenge = d.apply("zugLaenge");
            if (m.get("bahnsteig") != null) {
                String[] t = m.get("bahnsteig").split(";", -1);
                b.bahnsteig = new Bremsweg.Bahnsteig(Double.parseDouble(t[0]), Double.parseDouble(t[1]),
                        t[2].isEmpty() ? null : Double.valueOf(t[2]));
            }
            b.halt = d.apply("halt");
            b.gemessenVorEnde = d.apply("gemessenVorEnde");
            b.abbruch = m.get("abbruch");
            b.punkte.addAll(pk);
            b.korrekturen.addAll(ko);
            b.datei = f;
            return b;
        } catch (java.io.IOException | RuntimeException ex) {
            return null;
        }
    }

    /** Lädt für die Anlage je Block und Richtung die jüngste gültige Messung in die Ablage. */
    public static void ladeAlle() {
        ABLAGE.clear();
        java.nio.file.Path o = ordner();
        if (!java.nio.file.Files.isDirectory(o)) {
            return;
        }
        try (java.util.stream.Stream<java.nio.file.Path> st = java.nio.file.Files.list(o)) {
            st.filter(p -> p.toString().endsWith(".txt")).sorted().forEach(p -> {
                Bremsmessung b = lies(p);
                if (b != null && b.abbruch == null && b.block != null) {
                    ablegen(b);   // sortiert nach Datum im Namen: die jüngste bleibt
                }
            });
        } catch (java.io.IOException ex) {
            // ohne gespeicherte Messungen weiter
        }
    }

    // ------------------------------------------------------------------ Auswertung

    public List<Punkt> punkteKopie() {
        synchronized (punkte) {
            return new ArrayList<>(punkte);
        }
    }

    /** Stufen beim Bremsen: Differenzen aufeinanderfolgender Istwerte, solange die Geschwindigkeit sinkt. */
    public List<double[]> bremsStufen() {
        List<double[]> l = new ArrayList<>();
        List<Punkt> p = punkteKopie();
        for (int i = 1; i < p.size(); i++) {
            double d = p.get(i - 1).v() - p.get(i).v();
            if (d > 0.05) {
                // [Sprung km/h, Zeitabstand ms, von km/h, Position]
                l.add(new double[]{d, p.get(i).t() - p.get(i - 1).t(), p.get(i - 1).v(), p.get(i).pos()});
            }
        }
        return l;
    }

    /** Größter Sprung beim Bremsen ohne den letzten Schritt auf 0 (der ist immer ein Sprung). */
    public double groessterSprung() {
        double m = 0;
        for (double[] s : bremsStufen()) {
            if (s[2] - s[0] > 0.05) {
                m = Math.max(m, s[0]);
            }
        }
        return m;
    }

    public double kleinsterSprung() {
        double m = Double.MAX_VALUE;
        for (double[] s : bremsStufen()) {
            if (s[2] - s[0] > 0.05) {
                m = Math.min(m, s[0]);
            }
        }
        return m == Double.MAX_VALUE ? 0 : m;
    }

    /** Mittlerer Befehlstakt beim Bremsen (Median, ms). */
    public double takt() {
        List<Double> t = new ArrayList<>();
        for (double[] s : bremsStufen()) {
            if (s[1] > 0 && s[1] < 2000) {
                t.add(s[1]);
            }
        }
        if (t.isEmpty()) {
            return 0;
        }
        Collections.sort(t);
        return t.get(t.size() / 2);
    }

    public double groessteKorrektur() {
        double m = 0;
        synchronized (korrekturen) {
            for (Korrektur k : korrekturen) {
                m = Math.max(m, Math.abs(k.sprung()));
            }
        }
        return m;
    }

    /** Halt laut iTrain als Abstand vom Blockende (cm). */
    public Double haltVorEnde() {
        return halt == null ? null : blockLaenge - halt;
    }

    /** Positiv = Zug steht weiter vorn (näher am Blockende) als iTrain rechnet. */
    public Double abweichung() {
        Double h = haltVorEnde();
        return h == null || gemessenVorEnde == null ? null : h - gemessenVorEnde;
    }

    /** Kurzfassung für Statuszeilen. */
    public String kurz() {
        return Tr.t("Messung ", "Measurement ") + zug + ", " + zeit.toLocalTime().withNano(0);
    }

    /** Bewertung mit Empfehlungen, eine Aussage je Zeile. */
    public List<String> bewertung() {
        List<String> r = new ArrayList<>();
        if (abbruch != null) {
            r.add(abbruch);
            return r;
        }
        List<double[]> st = bremsStufen();
        if (st.isEmpty()) {
            r.add(Tr.t("Keine Bremsstufen aufgezeichnet.", "No braking steps recorded."));
            return r;
        }
        double g = groessterSprung();
        double k = kleinsterSprung();
        if (halt != null) {
            r.add(haltText());
        }
        r.add(Tr.t("Einfahrt mit ", "Entry at ") + z(einfahrt) + " km/h, " + st.size()
                + Tr.t(" Bremsstufen, Takt etwa ", " braking steps, interval about ") + Math.round(takt()) + " ms"
                + (halt == null ? "" : Tr.t(", Halt laut iTrain ", ", stop according to iTrain ") + z(haltVorEnde())
                + Tr.t(" cm vor dem Blockende", " cm before the block end")) + ".");
        if (g > SPRUNG_GROSS) {
            r.add(Tr.t("Sprünge zu groß: bis ", "Steps too large: up to ") + z(g) + Tr.t(" km/h je Stufe. Der Zug "
                    + "bremst ruckartig. Abhilfe: Einfahrgeschwindigkeit („Halt erwarten“) senken oder mehr Platz zum "
                    + "Bremsen; im Decoder 126 statt 28 Fahrstufen; in iTrain die Schrittweite der Massesimulation "
                    + "verkleinern.", " km/h per step. The train brakes jerkily. Remedy: lower the entry speed (“expect "
                    + "stop”) or give more room to brake; use 126 instead of 28 speed steps in the decoder; reduce the "
                    + "step size of iTrain's inertia simulation."));
        } else {
            r.add(Tr.t("Stufen gleichmäßig genug (größter Sprung ", "Steps even enough (largest step ") + z(g)
                    + " km/h).");
        }
        if (k > 0 && g > 2 && g / k >= 5) {
            r.add(Tr.t("Geschwindigkeitstabelle ungleichmäßig: Stufen zwischen ", "Speed table uneven: steps between ")
                    + z(k) + Tr.t(" und ", " and ") + z(g) + Tr.t(" km/h. Lok in iTrain neu einmessen.",
                    " km/h. Measure the locomotive again in iTrain."));
        }
        double kor = groessteKorrektur();
        if (kor >= KORREKTUR_GROSS) {
            r.add(Tr.t("iTrain hat die Position am Melder um bis zu ", "iTrain corrected the position at a feedback by up to ")
                    + z(kor) + Tr.t(" cm korrigiert. Geschwindigkeitstabelle, Reaktionszeit oder Melder-Offset der Lok "
                    + "stimmen vermutlich nicht.", " cm. Speed table, reaction delay or feedback offset of the "
                    + "locomotive are probably wrong."));
        }
        Double a = abweichung();
        if (a != null) {
            if (Math.abs(a) < 1.0) {
                r.add(Tr.t("Nachgemessen: Der Zug steht da, wo iTrain rechnet (Abweichung ", "Measured: the train stands "
                        + "where iTrain calculates (deviation ") + z(Math.abs(a)) + " cm).");
            } else {
                r.add(Tr.t("Nachgemessen: Der Zug steht ", "Measured: the train stands ") + z(Math.abs(a))
                        + (a > 0 ? Tr.t(" cm weiter vorn als gerechnet.", " cm further ahead than calculated.")
                        : Tr.t(" cm früher als gerechnet.", " cm earlier than calculated.")));
                Double neu = neueStoppPosition();
                if (neu != null) {
                    r.add(Tr.t("Schnelle Abhilfe nur für diesen Block: Stopp-Position auf ", "Quick fix for this block only: "
                            + "set the stop position to ") + z(neu) + Tr.t(" cm setzen (Knopf „Übernehmen“), dann erneut "
                            + "fahren und messen.", " cm (button “Apply”), then drive and measure again."));
                } else if (haltArt() == HaltArt.BAHNSTEIG) {
                    r.add(Tr.t("Der Zug hält am Bahnsteig: Die Stopp-Position wirkt hier nicht. Abhilfe über die Lok.",
                            "The train stops at the platform: the stop position has no effect here. Fix it at the loco."));
                }
                r.add(a > 0 ? Tr.t("Richtige Abhilfe für alle Blöcke: Ist die Abweichung bei jedem Tempo gleich, den "
                        + "Melder-Offset der Lok korrigieren; wächst sie mit dem Tempo, Geschwindigkeitstabelle oder "
                        + "Reaktionszeit prüfen; rollt der Zug nach, die Bremsverzögerung im Decoder (CV 4) verkleinern.",
                        "Proper fix for all blocks: if the deviation is the same at every speed, correct the loco's "
                        + "feedback offset; if it grows with speed, check speed table or reaction delay; if the train "
                        + "rolls on, reduce the decoder deceleration (CV 4).")
                        : Tr.t("Richtige Abhilfe für alle Blöcke: Ist die Abweichung bei jedem Tempo gleich, den "
                        + "Melder-Offset der Lok korrigieren; wächst sie mit dem Tempo, Geschwindigkeitstabelle (zu hohe "
                        + "Werte) oder Reaktionszeit prüfen.", "Proper fix for all blocks: if the deviation is the same "
                        + "at every speed, correct the loco's feedback offset; if it grows with speed, check the speed "
                        + "table (values too high) or the reaction delay."));
            }
        }
        return r;
    }

    static String z(double v) {
        return String.format(Locale.GERMANY, "%.1f", v).replace(",0", "");
    }
}
