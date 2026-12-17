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
    public final LocalDateTime zeit = LocalDateTime.now();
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

    public Bremsmessung(String zug, String block, boolean nachNext, double blockLaenge, Double stoppAbEinfahrt) {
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
            } else if (a > 0) {
                r.add(Tr.t("Nachgemessen: Der Zug steht ", "Measured: the train stands ") + z(a) + Tr.t(" cm weiter "
                        + "vorn als gerechnet. Bremst der Decoder selbst nach, Bremsverzögerung (CV 4) verkleinern, "
                        + "damit iTrains Massesimulation das Bremsen übernimmt; sonst Geschwindigkeitstabelle prüfen.",
                        " cm further ahead than calculated. If the decoder brakes on its own, reduce the deceleration "
                        + "(CV 4) so that iTrain's inertia simulation does the braking; otherwise check the speed table."));
            } else {
                r.add(Tr.t("Nachgemessen: Der Zug steht ", "Measured: the train stands ") + z(-a) + Tr.t(" cm früher "
                        + "als gerechnet. Geschwindigkeitstabelle (zu hohe Werte) oder Reaktionszeit der Lok prüfen.",
                        " cm earlier than calculated. Check the speed table (values too high) or the reaction delay."));
            }
        }
        return r;
    }

    static String z(double v) {
        return String.format(Locale.GERMANY, "%.1f", v).replace(",0", "");
    }
}
