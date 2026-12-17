package com.example.itrain_analyse;

import com.example.itrain_analyse.Blockplan.Block;
import com.example.itrain_analyse.Blockplan.Melder;
import javafx.geometry.VPos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.List;
import java.util.Locale;

/**
 * Blockanzeiger (wie in iTrain-Logistik): ein Block maßstäblich von Ende "prev" (links) bis Ende "next"
 * (rechts). Oben die Gesamtlänge, darunter das Gleis mit den Grenzzeichen beider Enden, die Rückmelder
 * mit ihren Längen und je Fahrtrichtung der Bremsweg als schräger Balken vom Bremsbeginn bis zur
 * Stopp-Position.
 * <p>
 * Positionen wie in iTrain-Analyse gelesen: Werte &lt; 0 zählen vom Ende in Fahrtrichtung zurück, Werte
 * &gt; 0 vom Anfang; 0 bzw. leer = nicht gesetzt (beim Bremsen: iTrain rechnet selbst).
 */
public final class BlockAnzeiger {

    public static final double BREITE = 960;
    public static final double HOEHE = 850;
    /** Höhe, wenn nur eine Fahrtrichtung gezeichnet wird (Fenster „Was wäre wenn“ offen). */
    public static final double HOEHE_EINE = 460;
    private static final double RAND = 70;

    private BlockAnzeiger() {
    }

    public static void zeigen(Window owner, Block b) {
        Canvas c = new Canvas(BREITE, HOEHE);
        zeichnen(c.getGraphicsContext2D(), b);
        BorderPane root = new BorderPane(new ScrollPane(c));
        Stage s = new Stage();
        s.initOwner(owner);
        s.setTitle(Tr.tr("Blockanzeiger") + " – " + b.name);
        Scene sc = new Scene(root, BREITE + 20, HOEHE + 20);
        Farben.anwenden(sc);
        s.setScene(sc);
        Fensterlage.merken(s, "blockanzeiger");
        s.show();
    }

    private static String cm(double v) {
        return String.format(Locale.GERMANY, "%.1f cm", v);
    }

    public static void zeichnen(GraphicsContext g, Block b) {
        zeichnen(g, b, null, null);
    }

    /**
     * Wie {@link #zeichnen(GraphicsContext, Block)}, dazu je Fahrtrichtung der Vergleich mit dem berechneten
     * Bremsweg (Visuelle Blockprüfung, Anwender 11.12.2026). {@code nachNext}/{@code nachPrev} dürfen null sein.
     * Bremsbeginn und Stopp kommen dann aus der Rechnung, damit die Regler die Grafik sofort ändern.
     */
    public static void zeichnen(GraphicsContext g, Block b, Bremsweg.Fall nachNext, Bremsweg.Fall nachPrev) {
        zeichnen(g, b, nachNext, nachPrev, null);
    }

    /**
     * Wie oben; {@code grenz} überschreibt das Grenzzeichen je Richtung (Index 0 = Element prev, 1 = next) für die
     * Regler im Fenster „Was wäre wenn“. null oder ein null-Eintrag = Wert der Datei.
     */
    public static void zeichnen(GraphicsContext g, Block b, Bremsweg.Fall nachNext, Bremsweg.Fall nachPrev,
                                Double[] grenz) {
        zeichnen(g, b, nachNext, nachPrev, grenz, -1);
    }

    /**
     * Wie oben; {@code nur} = 1 zeichnet nur die Fahrt nach „Nächste“, 0 nur die Fahrt nach „Vorherige“, -1 beide
     * (Anwender 12.12.2026: bei geöffnetem „Was wäre wenn“ nur die gewählte Fahrtrichtung).
     */
    public static void zeichnen(GraphicsContext g, Block b, Bremsweg.Fall nachNext, Bremsweg.Fall nachPrev,
                                Double[] grenz, int nur) {
        zeichnen(g, b, nachNext, nachPrev, grenz, nur, null);
    }

    /**
     * Wie oben; {@code ausfahrt[s]} = in dieser Richtung (Index wie {@code positionen}: 0 = prev, 1 = next) ist nur
     * eine Ausfahrt möglich (Stumpfgleis, Anwender 12.12.2026): Bremsweg nur als gestrichelte Linie ohne Füllung,
     * Stopp-Position und Grenzzeichen werden trotzdem gezeigt.
     */
    public static void zeichnen(GraphicsContext g, Block b, Bremsweg.Fall nachNext, Bremsweg.Fall nachPrev,
                                Double[] grenz, int nur, boolean[] ausfahrt) {
        zeichnen(g, b, nachNext, nachPrev, grenz, nur, ausfahrt, false);
    }

    /**
     * Gespiegelt (Anwender 12.12.2026): liegt im Gleisbild das Ende „Vorherige“ rechts (bzw. unten), zeichnet der
     * Blockanzeiger es ebenfalls rechts, damit die Grafik so liegt wie der Block im Gleisbild.
     */
    private static boolean spiegel;

    private static double mx(double x) {
        return spiegel ? BREITE - x : x;
    }

    public static void zeichnen(GraphicsContext g, Block b, Bremsweg.Fall nachNext, Bremsweg.Fall nachPrev,
                                Double[] grenz, int nur, boolean[] ausfahrt, boolean gespiegelt) {
        zeichnen(g, b, nachNext, nachPrev, grenz, nur, ausfahrt, gespiegelt, null);
    }

    /** Stopp-Position aus „Was wäre wenn“ für Richtungen ohne Rechnung (z. B. Stumpfgleis): cm vor dem Ende, je s. */
    private static Double[] stoppVor;

    private static Double stoppWert(Double[] p, int s) {
        if (stoppVor != null && stoppVor[s] != null) {
            return stoppVor[s] < 0.05 ? null : -stoppVor[s];
        }
        return p == null ? null : p[2];
    }

    public static void zeichnen(GraphicsContext g, Block b, Bremsweg.Fall nachNext, Bremsweg.Fall nachPrev,
                                Double[] grenz, int nur, boolean[] ausfahrt, boolean gespiegelt, Double[] stopps) {
        KNOEPFE.clear();
        spiegel = gespiegelt;
        stoppVor = stopps;
        boolean dunkel = Einstellungen.dunkel();
        Color schrift = dunkel ? Color.web("#e0e0e0") : Color.web("#1a1a1a");
        Color linie = dunkel ? Color.web("#9aa5b1") : Color.web("#6b7280");
        g.setFill(dunkel ? Color.web("#262626") : Color.web("#fbfbfb"));
        g.fillRect(0, 0, BREITE, HOEHE);
        // Anwender 15.12.2026: Blockangabe und jede Fahrtrichtung in einem eigenen Feld mit 3D-Rahmen
        feld3d(g, 6, 6, BREITE - 12, 188, dunkel);
        if (nur != 0) {
            feld3d(g, 6, 200, BREITE - 12, (nur == -1 ? 518 : HOEHE_EINE - 6) - 200, dunkel);
        }
        if (nur == -1) {
            feld3d(g, 6, 526, BREITE - 12, HOEHE - 6 - 526, dunkel);
        } else if (nur == 0) {
            feld3d(g, 6, 200, BREITE - 12, HOEHE_EINE - 6 - 200, dunkel);
        }

        double laenge = b.laenge;
        for (Melder m : b.melderListe) {
            laenge = Math.max(laenge, m.bis());
        }
        if (laenge <= 0) {
            g.setFill(schrift);
            g.setFont(Font.font(13));
            g.fillText(Tr.tr("Für diesen Block ist keine Länge eingetragen."), RAND, 60);
            return;
        }
        double x0 = RAND;
        double x1 = BREITE - RAND;
        double mass = (x1 - x0) / laenge;

        // Titel
        g.setFill(schrift);
        g.setFont(Font.font(null, FontWeight.BOLD, 15));
        g.setTextAlign(TextAlignment.LEFT);
        g.setTextBaseline(VPos.BASELINE);
        g.fillText(b.name + (b.beschreibung.isBlank() ? "" : "  –  " + b.beschreibung), x0, 26);

        // Gesamtlänge oben als Maßlinie
        double ym = 56;
        g.setStroke(linie);
        g.setLineWidth(1);
        g.strokeLine(x0, ym, x1, ym);
        g.strokeLine(x0, ym - 6, x0, ym + 6);
        g.strokeLine(x1, ym - 6, x1, ym + 6);
        g.setTextAlign(TextAlignment.CENTER);
        g.setFont(Font.font(null, FontWeight.BOLD, 12));
        g.fillText(Tr.tr("Gesamtlänge") + " " + cm(b.laenge > 0 ? b.laenge : laenge), (x0 + x1) / 2, ym - 6);

        // Gleis
        // Maximale Zuglänge je Fahrtrichtung: vom Grenzzeichen am Einfahrende bis zum Halt (Handbuch S. 117);
        // verschiebt sich mit den Reglern im „Was wäre wenn“
        double ymz = 74;
        for (int sz : new int[]{1, 0}) {
            if (nur != -1 && nur != sz) {
                continue;
            }
            Bremsweg.Fall fz = sz == 1 ? nachNext : nachPrev;
            double stz;
            if (fz != null) {
                stz = fz.stoppEingetragen();
            } else {
                Double[] pz = b.positionen[sz];
                Double sp = stoppWert(pz, sz);
                stz = sp == null || sp == 0 ? laenge : sp > 0 ? sp : laenge + sp;
            }
            stz = Math.max(0, Math.min(laenge, stz));
            double gzz = Math.min(stz, grenzWert(b, grenz, sz));
            boolean rechts = (sz == 1) != spiegel;
            double xa = rechts ? x0 + gzz * mass : x1 - gzz * mass;
            double xz = rechts ? x0 + stz * mass : x1 - stz * mass;
            Color zf = Color.web("#6b4fa8");
            g.setStroke(zf);
            g.setLineWidth(1.5);
            g.strokeLine(xa, ymz, xz, ymz);
            g.strokeLine(xa, ymz - 4, xa, ymz + 4);
            g.strokeLine(xz, ymz - 4, xz, ymz + 4);
            // Pfeilspitze in Fahrtrichtung am Halt
            double pr = rechts ? -6 : 6;
            g.strokeLine(xz, ymz, xz + pr, ymz - 3);
            g.strokeLine(xz, ymz, xz + pr, ymz + 3);
            g.setLineWidth(1);
            g.setFill(zf);
            g.setFont(Font.font(null, FontWeight.BOLD, 10));
            g.setTextAlign(TextAlignment.CENTER);
            String zlText = Tr.tr("max. Zuglänge Fahrt nach „{0}“: {1}", Tr.tr(sz == 1 ? "Nächste" : "Vorherige"),
                    cm(stz - gzz));
            double zlHalb = breite(zlText, Font.font(null, FontWeight.BOLD, 10)) / 2;
            g.fillText(zlText, Math.max(12 + zlHalb, Math.min(BREITE - 12 - zlHalb, (xa + xz) / 2)), ymz - 4);
            ymz += 16;
        }

        double yg = 112;
        g.setFill(dunkel ? Color.web("#7b8794") : Color.web("#9aa5b1"));
        g.fillRect(x0, yg - 4, x1 - x0, 8);
        g.setFont(Font.font(11));
        g.setFill(schrift);
        g.setTextAlign(TextAlignment.RIGHT);
        g.fillText(Tr.tr(spiegel ? "Nächste" : "Vorherige"), x0 - 6, yg + 4);
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText(Tr.tr(spiegel ? "Vorherige" : "Nächste"), x1 + 6, yg + 4);

        // Grenzzeichen je Fahrtrichtung am Einfahrende (Handbuch S. 117): das aus <next> (Fahrt nach „Nächste“) am
        // Ende „Vorherige“, das aus <prev> am Ende „Nächste“. Es begrenzt die nutzbare Länge, nicht das Bremsen.
        for (int s = 0; s < 2; s++) {
            Double[] p = b.positionen[s];
            Double gz = grenz != null && grenz[s] != null ? grenz[s] : p == null ? null : p[0];
            if (gz == null || gz <= 0) {
                continue;
            }
            double x = mx(s == 1 ? x0 + gz * mass : x1 - gz * mass);
            grenzzeichen(g, x, yg);
            g.setFill(schrift);
            g.setTextAlign(TextAlignment.CENTER);
            g.setFont(Font.font(10));
            g.fillText(Tr.tr("Grenzzeichen") + " " + cm(gz), x, yg - 12);
        }

        // Stopp-Position je Fahrtrichtung als roter Strich auf dem Gleis (Anwender 15.12.2026), wie unten in der
        // Fahrtrichtung; folgt den Reglern im „Was wäre wenn“
        for (int sz : new int[]{1, 0}) {
            if (nur != -1 && nur != sz) {
                continue;
            }
            Bremsweg.Fall fz = sz == 1 ? nachNext : nachPrev;
            double stz;
            if (fz != null) {
                // Eingetragene Stopp-Position; der Halt am Bahnsteig steht unten in der Fahrtrichtung
                stz = fz.stoppEingetragen();
            } else if (stoppVor != null && stoppVor[sz] != null) {
                stz = laenge - stoppVor[sz];
            } else {
                Double sp = stoppWert(b.positionen[sz], sz);
                stz = sp == null || sp == 0 ? laenge : sp > 0 ? sp : laenge + sp;
            }
            stz = Math.max(0, Math.min(laenge, stz));
            boolean rechts = (sz == 1) != spiegel;
            double xs = rechts ? x0 + stz * mass : x1 - stz * mass;
            g.setStroke(Color.web("#d32f2f"));
            g.setLineWidth(3);
            g.strokeLine(xs, yg - 9, xs, yg + 9);
            g.setLineWidth(1);
            g.setFill(Color.web("#d32f2f"));
            g.setFont(Font.font(null, FontWeight.BOLD, 9));
            boolean links = xs > (x0 + x1) / 2;
            g.setTextAlign(links ? TextAlignment.RIGHT : TextAlignment.LEFT);
            // Halt im ersten Drittel: so beschriften, wie es eingetragen ist (Anwender 16.12.2026, stop="1.0")
            String stText = stz < laenge / 3 && stz > 0.05 ? Tr.tr("Stopp-Position {0} nach dem Anfang!", cm(stz))
                    : Tr.tr("Stopp-Position {0} vor dem Ende", cm(laenge - stz));
            g.fillText(stText + " " + (rechts ? "→" : "←"), links ? xs - 4 : xs + 4, yg + 17);
        }

        // Rückmelder mit Längen darunter
        double yr = 136;
        int nr = 0;
        for (Melder m : b.melderListe) {
            double a = spiegel ? mx(x0 + m.bis() * mass) : x0 + m.position() * mass;
            double e = Math.max(a + 2, spiegel ? mx(x0 + m.position() * mass) : x0 + m.bis() * mass);
            boolean kurz = b.melderListe.size() > 1 && m.laenge() > 0 && (m.laenge() <= 40 || m.laenge() <= laenge * 0.25);
            g.setFill(Color.web(kurz ? "#f6c48f" : nr % 2 == 0 ? "#9cc9ef" : "#b9dcb0"));
            g.fillRect(a + 1, yr, e - a - 2, 20);
            g.setStroke(linie);
            g.strokeRect(a + 1, yr, e - a - 2, 20);
            g.setFill(Color.web("#1a1a1a"));
            g.setTextAlign(TextAlignment.CENTER);
            g.setFont(Font.font(null, FontWeight.BOLD, 11));
            g.fillText(m.name(), (a + e) / 2, yr + 14, Math.max(10, e - a - 4));
            g.setFill(schrift);
            g.setFont(Font.font(11));
            g.fillText(m.laenge() > 0 ? cm(m.laenge()) : "–", (a + e) / 2, yr + 36);
            g.setFont(Font.font(9));
            g.fillText(cm(m.position()), spiegel ? e - 2 : a + 2, yr + 50);
            nr++;
        }
        if (b.melderListe.isEmpty()) {
            g.setFill(schrift);
            g.setTextAlign(TextAlignment.LEFT);
            g.setFont(Font.font(11));
            g.fillText(Tr.tr("Keine Rückmelder im Block."), x0, yr + 14);
        }

        // Bremsweg und Stopp je Fahrtrichtung, jeweils durch eine 3D-Linie von der Blockangabe getrennt
        if (nur != 0) {
            richtung(g, b, 1, Tr.tr(spiegel ? "← Fahrt nach „Nächste“" : "Fahrt nach „Nächste“ →"), 264, x0, x1, mass, laenge, schrift, nachNext,
                    ausfahrt != null && ausfahrt[1] || b.keinHalt[1], grenzWert(b, grenz, 1));
        }
        if (nur != 1) {
            richtung(g, b, 0, Tr.tr(spiegel ? "Fahrt nach „Vorherige“ →" : "← Fahrt nach „Vorherige“"), nur == 0 ? 264 : 590, x0, x1, mass, laenge, schrift,
                    nachPrev, ausfahrt != null && ausfahrt[0] || b.keinHalt[0], grenzWert(b, grenz, 0));
        }
        // „Was wäre wenn“ unten mittig in jedem Richtungsfeld, wo kein Vergleich gezeichnet wurde (Stumpfgleis)
        for (int sk : new int[]{1, 0}) {
            int sKnopf = sk;
            if (KNOEPFE.stream().noneMatch(k -> k.s() == sKnopf && k.art() == 1) && (nur == -1 || nur == sk)) {
                double unterkante = sk == 1 || nur == 0 ? 518 : HOEHE - 6;
                KNOEPFE.add(new Knopf(sk, 1, 0, BREITE - 16, unterkante - 18, null));
            }
        }
    }

    /** Waagerechte 3D-Trennlinie wie {@link Oberflaeche#linie3d()}: oben dunkel, unten hell. */
    private static void linie3d(GraphicsContext g, double y, boolean dunkel) {
        g.setLineWidth(1);
        g.setStroke(Color.web(dunkel ? "#1a1a1a" : "#9a9a9a"));
        g.strokeLine(12, y + 0.5, BREITE - 12, y + 0.5);
        g.setStroke(Color.web(dunkel ? "#5a5a5a" : "#ffffff"));
        g.strokeLine(12, y + 1.5, BREITE - 12, y + 1.5);
    }

    /**
     * Bremsen und Stopp einer Fahrtrichtung. s = 1: Fahrt prev → next, s = 0: Fahrt next → prev.
     * <ul>
     *   <li>Bremsposition nicht aktiviert (kein Attribut "brake"): ab dem Melder bei der Einfahrt gestrichelt
     *       bis etwa zur Mitte, dann der Bremsvorgang (iTrain bremst später, aber stärker).</li>
     *   <li>Bremsposition aktiviert mit 0: Bremsvorgang vom Melder bei der Einfahrt bis zur Stopp-Position.</li>
     *   <li>Bremsposition mit Wert: bis dahin nichts, dann der Bremsvorgang bis zur Stopp-Position.</li>
     * </ul>
     * Werte &gt; 0 zählen vom Einfahrende, Werte &lt; 0 vom Ende in Fahrtrichtung zurück.
     */
    private static double grenzWert(Block b, Double[] grenz, int s) {
        Double[] p = b.positionen[s];
        Double gz = grenz != null && grenz[s] != null ? grenz[s] : p == null ? null : p[0];
        return gz == null ? 0 : Math.max(0, gz);
    }

    private static void richtung(GraphicsContext g, Block b, int s, String titel, double y, double x0, double x1,
                                 double mass, double laenge, Color schrift, Bremsweg.Fall fall, boolean nurAusfahrt,
                                 double gzWert) {
        Double[] p = b.positionen[s];
        Double stopp = fall != null ? fall.e().stopp() : stoppWert(p, s);
        Double bremse = fall != null ? fall.e().bremse() : p == null ? null : p[1];
        // Strecke in Fahrtrichtung: 0 = Einfahrende; Umrechnung in die x-Lage
        java.util.function.DoubleUnaryOperator xAuf = d -> (s == 1) != spiegel ? x0 + d * mass : x1 - d * mass;
        double st = stopp == null || stopp == 0 ? laenge : stopp > 0 ? stopp : laenge + stopp;
        // Hält der Zug am Bahnsteig, endet die Bremslinie dort
        double stEingetragen = st;
        if (fall != null && fall.stoppWirksam() < st - 0.05) {
            st = fall.stoppWirksam();
        }
        // Melder bei der Einfahrt: Anfang des ersten Melders in Fahrtrichtung
        double ein = 0;
        if (!b.melderListe.isEmpty()) {
            double minPos = Double.MAX_VALUE;
            double maxBis = 0;
            for (Melder m : b.melderListe) {
                minPos = Math.min(minPos, m.position());
                maxBis = Math.max(maxBis, m.bis());
            }
            ein = s == 1 ? minPos : Math.max(0, laenge - maxBis);
        }

        String hinweis;
        double start;
        boolean gestrichelt = false;
        // Handbuch S. 116: Bremsposition standardmäßig 0 (Anwender 12.12.2026: „empfohlen“/„nicht empfohlen“)
        if (bremse == null) {
            hinweis = Tr.tr("Bremsposition 0 nicht aktiviert, dynamisches Bremsen: iTrain bremst später, aber stärker.");
            gestrichelt = true;
            // Anwender 15.12.2026: so spät, wie iTrain bremst – Trägheit der Lok von der Einfahrgeschwindigkeit bis
            // zum Stillstand (mit Reaktion und Offset) vor dem wirksamen Halt; ohne Rechnung symbolisch in der Mitte
            start = fall != null ? Math.max(ein, st - fall.bedarf()) : ein + (st - ein) / 2;
        } else if (bremse == 0) {
            hinweis = Tr.tr("Bremsposition ist 0 (empfohlen): Bremsen ab dem Melder bei der Einfahrt.");
            start = ein;
        } else {
            start = bremse > 0 ? bremse : laenge + bremse;
            hinweis = Tr.tr("Bremsposition {0} (nicht empfohlen)", cm(start));
        }
        if (stopp == null || stopp == 0) {
            hinweis += "  " + Tr.tr("Stopp-Position nicht gesetzt (Zug hält am Blockende).");
        } else if (laenge - stEingetragen < 0.05) {
            hinweis += "  " + Tr.tr("Stopp-Position genau am Blockende.");
        }
        if (nurAusfahrt) {
            hinweis = Tr.tr("Nur Ausfahrt (Stumpfgleis): Bremsweg ohne Bedeutung; Stopp-Position und Grenzzeichen gelten "
                    + "(z. B. Halt vor rotem Signal).");
        }
        // Anwender 17.12.2026: Blockoptionen „nicht halten“ und „Versteckt“
        if (b.keinHalt[s]) {
            hinweis = Tr.t("Halten in dieser Richtung nicht erlaubt (Blockoption): kein Halt, Bremsweg und "
                    + "Stopp-Position ohne Bedeutung.", "Stopping not allowed in this direction (block option): no stop, "
                    + "braking distance and stop position do not apply.");
        } else if (b.optionen.contains("hidden")) {
            // Anwender 17.12.2026: an Andres Anlage (iTrain 6.0.5) ohne messbare Wirkung auf Anfahren und Bremsen
            hinweis += "  " + Tr.t("Versteckt: laut Handbuch senkt iTrain hier die Massesimulation; ob das wirkt, "
                    + "auf der Anlage nachmessen.", "Hidden: according to the manual iTrain lowers the inertia simulation "
                    + "here; measure on the layout whether it has an effect.");
        }
        g.setFill(schrift);
        g.setTextAlign(TextAlignment.LEFT);
        g.setFont(Font.font(null, FontWeight.BOLD, 12));
        g.fillText(titel, x0, y - 44);
        g.setFont(Font.font(11));
        g.fillText(hinweis, x0 + 190, y - 44);
        // Anwender 15.12.2026: geltende Geschwindigkeiten mit Herkunft
        if (fall != null && !nurAusfahrt) {
            Bremsweg.Eingabe fe = fall.e();
            Bremsweg.Lok lk = fe.zug().lok();
            String z = Tr.tr("Zug {0}: Einfahrt {1} km/h ({2})  ·  Bremse {3} km/h  ·  Lok höchstens {4} km/h",
                    fe.zug().name(), zahl0(fe.v()), fe.vQuelle(), zahl0(Math.min(fe.vb(), fe.v())),
                    String.valueOf((int) Math.floor(lk.hoechste())));
            if (fe.zug().limit() != null) {
                z += "  ·  " + Tr.tr("Zug höchstens {0} km/h", zahl0(fe.zug().limit()));
            }
            g.setFont(Font.font(null, FontWeight.BOLD, 10));
            g.setFill(Color.web(Einstellungen.dunkel() ? "#9ecbff" : "#2d5d9f"));
            g.fillText(z, x0, y - 28, BREITE - x0 - 20);
            g.setFill(schrift);
        }

        double xe = xAuf.applyAsDouble(ein);
        double xb = xAuf.applyAsDouble(start);
        double xs = xAuf.applyAsDouble(st);
        double oben = y - 16;
        double unten = y + 4;
        if (gestrichelt) {
            g.setStroke(Color.web("#c47a2c"));
            g.setLineDashes(6, 4);
            g.strokeLine(xe, oben, xb, oben);
            g.setLineDashes((double[]) null);
        }
        if (Math.abs(xs - xb) > 0.5 && nurAusfahrt) {
            // Stumpfgleis, Richtung nur Ausfahrt: Bremsweg nur als Umriss
            g.setStroke(Color.web("#9aa5b1"));
            g.setLineDashes(5, 4);
            g.strokePolygon(new double[]{xb, xb, xs}, new double[]{oben, unten, unten}, 3);
            g.setLineDashes((double[]) null);
        } else if (Math.abs(xs - xb) > 0.5) {
            g.setFill(Color.web("#f6c48f", 0.85));
            g.fillPolygon(new double[]{xb, xb, xs}, new double[]{oben, unten, unten}, 3);
            g.setStroke(Color.web("#c47a2c"));
            g.strokePolygon(new double[]{xb, xb, xs}, new double[]{oben, unten, unten}, 3);
        }
        // Gemessene Treppe über dem Dreieck (Anwender 17.12.2026): erst nach einer Messung auf der Anlage, dunkel orange
        Bremsmessung mess = nurAusfahrt ? null : Bremsmessung.zu(b.name, s);
        if (mess != null && mess.abbruch == null && mess.punkte.size() > 1) {
            treppe(g, mess, fall, xAuf, oben, unten);
        }
        g.setFill(schrift);
        g.setTextAlign(TextAlignment.CENTER);
        g.setFont(Font.font(10));
        if (gestrichelt || bremse != null && bremse == 0) {
            g.fillText(Tr.tr("Melder"), xe, unten + 14);
        }
        // Anwender 15.12.2026: orange beschriftet wie das Dreieck, „eingestellter Bremsweg“
        g.setFill(Color.web(Einstellungen.dunkel() ? "#f6b26b" : "#b35f00"));
        g.setFont(Font.font(null, FontWeight.BOLD, 10));
        String dreieck = bremse == null ? (fall != null ? Tr.tr("Dreieck zeigt den berechneten Bremsweg (dynamisch) {0}",
                cm(Math.abs(st - start))) : Tr.tr("Dreieck: dynamisches Bremsen (Lage nur angedeutet)"))
                : Tr.tr("Dreieck zeigt den eingestellten Bremsweg {0}", cm(Math.abs(st - start)));
        double halb = breite(dreieck, Font.font(null, FontWeight.BOLD, 10)) / 2;
        // Bei fast leerem Dreieck (Halt gleich nach der Einfahrt) überdeckt die Beschriftung die anderen Texte
        if (Math.abs(xs - xb) > 30 || fall == null || !fall.stoppVomAnfang()) {
            g.fillText(dreieck, Math.max(12 + halb, Math.min(BREITE - 12 - halb, (xb + xs) / 2)),
                    unten + 14);
        }
        g.setFill(schrift);
        g.setFont(Font.font(10));

        // Durchrutschweg (Anwender 12.12.2026): mit 20 % Toleranz der Strecke seit dem letzten Rückmelder hält der Zug
        // irgendwo zwischen Stopp − d und Stopp + d (gelb); was über das Blockende hinausgeht, ist rot.
        String rutschText = null;
        String rutschZusatz = "";
        boolean ueber = false;
        if (fall != null && fall.durchrutsch() > 0.01) {
            double d = fall.durchrutsch();
            double za = xAuf.applyAsDouble(Math.max(0, st - d));
            double ze = xAuf.applyAsDouble(Math.min(laenge, st + d));
            g.setFill(Color.web("#ffe066", 0.55));
            g.fillRect(Math.min(za, ze), oben - 6, Math.abs(ze - za), unten - oben + 10);
            g.setStroke(Color.web("#c9a400"));
            g.setLineDashes(4, 3);
            g.strokeRect(Math.min(za, ze), oben - 6, Math.abs(ze - za), unten - oben + 10);
            g.setLineDashes((double[]) null);
            if (fall.ueberEnde() > 0.05) {
                double xEnde = xAuf.applyAsDouble(laenge);
                double xU = Math.max(24, Math.min(BREITE - 24, xAuf.applyAsDouble(st + d)));
                g.setFill(Color.web("#f2a7a7", 0.85));
                g.fillRect(Math.min(xEnde, xU), oben - 6, Math.abs(xU - xEnde), unten - oben + 10);
                g.setStroke(Color.web("#d64545"));
                g.strokeRect(Math.min(xEnde, xU), oben - 6, Math.abs(xU - xEnde), unten - oben + 10);
                ueber = true;
            }
            rutschText = Tr.tr("Gelb = berechneter Weg mit Varianz ±{0} ({2} % von {1} seit dem Rückmelder)", cm(d),
                    cm(st - fall.korrektur()), Einstellungen.varianzProzent());
            rutschZusatz = (ueber ? "  –  " + Tr.tr("könnte {0} über das Blockende hinausrutschen", cm(fall.ueberEnde()))
                    + (fall.durchrutschGefahr() ? "" : " " + Tr.tr("(Anmerkung)")) : "")
                    + (fall.durchrutschGefahr() ? "  –  " + Tr.tr("Stopp 0 ist immer zu knapp") : "");
        }

        // Bahnsteig dieser Fahrtrichtung (Handbuch S. 121): Anwender 16.12.2026 zwischen der Dreieck-Zeile und der
        // Halt-Zeile, dick und blau-weiß schraffiert; die Zeilen darunter rücken dafür nach unten
        double bsY = unten + 19;
        double versatz = fall != null && fall.e().bahnsteig() != null ? 14 : 0;
        if (fall != null && fall.e().bahnsteig() != null) {
            Bremsweg.Bahnsteig bs = fall.e().bahnsteig();
            double xbsA = xAuf.applyAsDouble(Math.min(laenge, bs.anfang()));
            double xbsB = xAuf.applyAsDouble(Math.min(laenge, bs.ende()));
            // Unter dem Gleisbalken, Beschriftung links bzw. rechts daneben (oben steht die Geschwindigkeitszeile)
            double xl = Math.min(xbsA, xbsB);
            double xr = Math.max(xbsA, xbsB);
            // Anwender 16.12.2026: deutlich dicker und kräftig blau, damit man ihn erkennt
            double bsH = 9;
            g.setFill(Color.WHITE);
            g.fillRect(xl, bsY, xr - xl, bsH);
            g.save();
            g.beginPath();
            g.rect(xl, bsY, xr - xl, bsH);
            g.clip();
            g.setStroke(Color.web("#1565c0"));
            g.setLineWidth(3);
            for (double sx = xl - bsH; sx < xr + bsH; sx += 7) {
                g.strokeLine(sx, bsY + bsH, sx + bsH, bsY);
            }
            g.restore();
            g.setStroke(Color.web("#0d47a1"));
            g.setLineWidth(1.5);
            g.strokeRect(xl, bsY, xr - xl, bsH);
            g.setLineWidth(1);
            g.setFill(Color.web(Einstellungen.dunkel() ? "#64a8f0" : "#1565c0"));
            g.setFont(Font.font(null, FontWeight.BOLD, 11));
            // Beschriftung auf der Seite mit mehr Platz (links steht oft „Melder“ oder das Grenzzeichen)
            boolean rechtsFrei = xr < BREITE - 140;
            g.setTextAlign(rechtsFrei ? TextAlignment.LEFT : TextAlignment.RIGHT);
            g.fillText(Tr.tr("Bahnsteig"), rechtsFrei ? xr + 4 : xl - 4, bsY + 9);
        }

        // Grenzzeichen dieser Fahrtrichtung am Einfahrende (Handbuch S. 117). Wichtig ist (Anwender 16.12.2026), dass
        // der Zug am Grenzzeichen vorbeifährt und dahinter ordentlich bremsen und halten kann: rot, wenn der Halt
        // auf oder vor dem Grenzzeichen liegt.
        double gzZ = fall != null ? fall.e().grenz() : gzWert;
        boolean davor = gzZ > 0 && (fall != null ? fall.stoppWirksam() : stEingetragen) <= gzZ + 0.05;
        if (gzZ > 0) {
            double xg = xAuf.applyAsDouble(gzZ);
            g.setStroke(Color.web(davor ? "#d32f2f" : "#6b4fa8"));
            g.setLineWidth(2);
            g.setLineDashes(4, 3);
            g.strokeLine(xg, oben - 8, xg, unten + 4);
            g.setLineDashes((double[]) null);
            g.setLineWidth(1);
            g.setFill(Color.web(davor ? "#d32f2f" : "#6b4fa8"));
            g.setFont(Font.font(null, FontWeight.BOLD, 9));
            // Beschriftung über dem Gleis zur Blockmitte hin (unten stehen „Melder“ und das Dreieck)
            boolean nachRechts = xg > BREITE / 2;
            g.setTextAlign(nachRechts ? TextAlignment.RIGHT : TextAlignment.LEFT);
            if (fall == null || !fall.stoppVomAnfang()) {
                g.fillText(davor ? Tr.tr("Grenzzeichen – Halt liegt davor") : Tr.tr("Grenzzeichen"),
                        nachRechts ? xg - 4 : xg + 4, oben - 3);
            }
        }

        // Eingetragener Stopp, wenn der Zug früher am Bahnsteig hält: grau gestrichelt
        boolean verkuerzt = stEingetragen > st + 0.05;
        if (verkuerzt) {
            double xe2 = xAuf.applyAsDouble(stEingetragen);
            g.setStroke(Color.web("#9aa5b1"));
            g.setLineWidth(2);
            g.setLineDashes(3, 3);
            g.strokeLine(xe2, oben - 4, xe2, unten + 2);
            g.setLineDashes((double[]) null);
            g.setLineWidth(1);
        }

        // Stopp-Marke unter dem Balken, Beschriftung darunter
        g.setStroke(Color.web("#d64545"));
        g.setLineWidth(3);
        g.strokeLine(xs, oben - 4, xs, unten + 2);
        g.setLineWidth(1);
        String melder = "";
        double abPrev = s == 1 ? st : laenge - st;
        for (Melder m : b.melderListe) {
            if (abPrev >= m.position() - 0.01 && abPrev <= m.bis() + 0.01) {
                melder = "  " + Tr.tr("im Melder {0}", m.name());
                break;
            }
        }
        boolean rechtsBuendig = xs > BREITE * 0.55;
        double xt = rechtsBuendig ? Math.min(xs + 40, BREITE - 12) : Math.max(xs - 40, 12);
        g.setTextAlign(rechtsBuendig ? TextAlignment.RIGHT : TextAlignment.LEFT);
        g.setFill(Color.web("#d64545"));
        g.setFont(Font.font(11));
        g.fillText(verkuerzt ? Tr.tr("Halt am Bahnsteig {0} vor dem Ende (Stopp-Position {1})",
                cm(laenge - st), cm(laenge - stEingetragen)) : (stopp == null || stopp == 0 || laenge - st < 0.05 ? Tr.tr("Stopp am Blockende")
                : fall != null && fall.stoppVomAnfang() ? Tr.tr("Stopp-Position {0} nach dem Anfang – kein Platz zum "
                + "Bremsen, vermutlich −{0} gemeint", cm(st))
                : Tr.tr("Stopp-Position {0} vor dem Ende", cm(laenge - st))) + melder, xt, unten + 30 + versatz, BREITE - 24);
        if (rutschText != null) {
            // Anwender 15.12.2026: „Gelb = …“ im Gelb des Kastens, der Zusatz orange bzw. rot
            zeile(g, new String[]{rutschText, rutschZusatz}, new Color[]{GELB_TEXT.apply(Einstellungen.dunkel()),
                    Color.web(fall.durchrutschGefahr() ? "#d32f2f" : "#c66a00")},
                    Font.font(null, FontWeight.BOLD, 10), xt, unten + 44 + versatz, rechtsBuendig);
        }
        g.setTextAlign(TextAlignment.CENTER);
            if (fall != null) {
            double yk = vergleich(g, fall, xAuf, mass, unten + 58 + versatz, schrift, s);
            if (mess != null && mess.abbruch == null && mess.punkte.size() > 1) {
                treppeLegende(g, mess, yk);
            }
        }
}

    /**
     * Knöpfe über der Grafik, die das Blockfenster nach jedem Zeichnen setzt (Anwender 16.12.2026): art 0 = „Details“
     * zu Balken {@code zeile} (0 Bremse, 1 Einfahrt), art 1 = „Was wäre wenn“, art 2 = „Auf der Anlage nachmessen“; x/y = Mitte bzw. linke Kante und
     * Mitte der Zeile; s wie positionen (1 = Fahrt nach „Nächste“).
     */
    public record Knopf(int s, int art, int zeile, double x, double y, Bremsweg.Fall fall) {
    }

    public static final List<Knopf> KNOEPFE = new java.util.ArrayList<>();

    /**
     * Erklärung und ganze Rechnung eines Balkens für den Dialog „Details“ (Anwender 17.12.2026: in einfachen Worten,
     * was der Balken zeigt). Ablauf wie an Andres Anlage mit XML TrainControl beobachtet: iTrain verringert das Tempo
     * zuerst auf „Bremse“ und hält den Zug dann aus diesem Tempo an der Stopp-Position an.
     */
    public static String details(Bremsweg.Fall f, int i) {
        double vb = Math.min(f.e().vb(), f.e().v());
        double bedarf = i == 0 ? f.bedarfStopp() : f.bedarf();
        StringBuilder sb = new StringBuilder();
        // Anwender 17.12.2026: ein Vorgang mit zwei Abschnitten, nicht zwei Fälle
        sb.append(Tr.t("Ein Halt in diesem Block läuft in zwei Abschnitten ab", "A stop in this block runs in two "
                + "sections")).append("\n");
        sb.append(Tr.t("1. Einfahrt: Muss der Zug hier halten, verlässt er den Block davor höchstens mit „Halt "
                + "erwarten“ (hier ", "1. Entry: if the train has to stop here, it leaves the block before at most at "
                + "“expect stop” (here ")).append(zahl0(f.e().v())).append(" km/h, ").append(f.e().vQuelle())
                .append(").\n");
        sb.append(Tr.t("2. Im Block senkt iTrain das Tempo auf „Bremse“ (hier ", "2. In the block iTrain lowers the "
                + "speed to “Brake” (here ")).append(zahl0(vb)).append(Tr.t(" km/h) und hält den Zug aus diesem Tempo "
                + "an der Stopp-Position an.", " km/h) and stops the train from this speed at the stop position."))
                .append("\n");
        sb.append(Tr.t("Beide Balken gehören zu diesem einen Vorgang; der grüne ist immer der letzte Teil des blauen. "
                + "Gleich lang sind sie, wenn „Halt erwarten“ und „Bremse“ gleich sind.", "Both bars belong to this one "
                + "process; the green one is always the last part of the blue one. They are equal when “expect stop” "
                + "and “Brake” are equal.")).append("\n\n");
        if (i == 0) {
            sb.append(Tr.t("Der grüne Balken", "The green bar")).append("\n");
            sb.append(Tr.t("ist nur Abschnitt 2, vom Bremstempo bis zum Stillstand. Diesen Weg braucht der Zug immer. "
                    + "Passt er nicht zwischen Bremsbeginn und Stopp-Position, hält der Zug zu spät (Fehler, rot).",
                    "is section 2 only, from the brake speed to standstill. The train always needs this distance. If "
                    + "it does not fit between the start of braking and the stop position, the train stops too late "
                    + "(error, red).")).append("\n\n");
        } else {
            sb.append(Tr.t("Der blaue Balken", "The blue bar")).append("\n");
            sb.append(Tr.t("ist der ganze Weg ab der Einfahrt bis zum Stillstand, wenn nur die Massesimulation der Lok "
                    + "bremst – so sanft, wie die Lok eingestellt ist. Passt er nicht, muss iTrain stärker bremsen; der "
                    + "Zug hält rechtzeitig, kann dabei aber ruckeln (Anmerkung, orange).", "is the whole distance from "
                    + "the entry to standstill if only the loco's inertia simulation brakes – as gently as the loco is "
                    + "set up. If it does not fit, iTrain has to brake harder; the train still stops in time but may "
                    + "jerk (note, orange).")).append("\n\n");
        }
        sb.append(Tr.t("Rechnung", "Calculation")).append("  (").append(Tr.tr("Zug {0}, Lok {1}", f.e().zug().name(),
                f.e().zug().lok().name())).append(")\n");
        double weg = i == 0 ? f.wegVb() : f.weg();
        double reaktion = i == 0 ? f.reaktionVb() : f.reaktion();
        sb.append(Tr.t("  Bremsweg aus ", "  Braking distance from ")).append(zahl0(i == 0 ? vb : f.e().v()))
                .append(Tr.t(" km/h (Massesimulation der Lok): ", " km/h (loco inertia simulation): ")).append(cm(weg))
                .append("\n");
        sb.append(Tr.t("  + Reaktion (Weg während der Reaktionszeit): ", "  + reaction (distance during the reaction "
                + "delay): ")).append(cm(reaktion)).append("\n");
        sb.append(Tr.t("  + Offset (Melder-Offset der Lok): ", "  + offset (feedback offset of the loco): "))
                .append(cm(f.e().offset())).append("\n");
        sb.append(Tr.t("  = Länge des Balkens: ", "  = length of the bar: ")).append(cm(bedarf)).append("\n");
        sb.append(Tr.t("  Platz vom Bremsbeginn bis zum Halt: ", "  Room from the start of braking to the stop: "))
                .append(cm(f.platz())).append("\n");
        if (bedarf > f.platz() + 0.05) {
            sb.append(Tr.t("  Es fehlen ", "  Missing ")).append(cm(bedarf - f.platz())).append("\n");
        } else {
            sb.append(Tr.t("  Reserve: ", "  Reserve: ")).append(cm(f.platz() - bedarf)).append("\n");
        }
        int vMax = i == 0 ? f.vMaxBremse() : f.vMaxEinfahrt();
        if (vMax > 0) {
            sb.append("\n").append(Tr.tr(i == 0 ? "Bremse wäre bis {0} km/h möglich" : "Einfahrt wäre bis {0} km/h möglich",
                    vMax)).append(Tr.t(" – bis zu diesem Tempo passt der Balken noch in den Block.",
                    " – up to this speed the bar still fits into the block."));
        }
        sb.append("\n\n").append(Tr.t("Nicht berücksichtigt: Erfährt iTrain erst nach der Einfahrt, dass der Zug "
                + "halten muss, fährt er schneller als mit „Halt erwarten“ ein; dann sind beide Balken zu günstig.",
                "Not covered: if iTrain only learns after the entry that the train has to stop, it enters faster than "
                + "“expect stop”; then both bars are too favourable."));
        return sb.toString();
    }

    /**
     * Vergleich je Fahrtrichtung als ein Element (Anwender 17.12.2026: grüner und blauer Balken zusammengefasst). Beide
     * Teile enden an der Stopp-Position: blau der ganze Halt aus „Halt erwarten“ nur mit der Trägheit der Lok, grün darin
     * der letzte Abschnitt aus der Bremsgeschwindigkeit bis zum Stillstand, der in den Block passen muss. Oben die
     * Bezeichnungen mit „Details“, unten die Erklärungen; was über den Bremsbeginn hinausragt, fehlt.
     */
    private static double vergleich(GraphicsContext g, Bremsweg.Fall f, java.util.function.DoubleUnaryOperator xAuf,
                                    double mass, double y, Color schrift, int sRichtung) {
        boolean dk = Einstellungen.dunkel();
        String[] texte = {Tr.tr("Halt aus der Bremsgeschwindigkeit"), Tr.tr("Einfahrt mit „Halt erwarten“")};
        double[] bedarf = {f.bedarfStopp(), f.bedarf()};
        Color[] fuellung = {Color.web("#b9dcb0"), Color.web("#cfe2f7")};
        Color[] kante = {Color.web("#2e7d32"), Color.web("#1f5fbf")};
        double xs = xAuf.applyAsDouble(f.stoppWirksam());
        double xb = xAuf.applyAsDouble(f.bremsbeginn());
        double richtung = Math.signum(xs - xb) == 0 ? 1 : Math.signum(xs - xb);
        double links = 24;
        double rechts = BREITE - 24;
        double platz = Math.abs(xs - xb);
        boolean[] zuKurz = new boolean[2];
        boolean[] toleranz = new boolean[2];
        boolean hinweis = f.bedarfStopp() * (1 - Bremsweg.TOLERANZ) > f.platz();
        for (int i = 0; i < 2; i++) {
            zuKurz[i] = bedarf[i] > f.platz() + 0.05;
            toleranz[i] = zuKurz[i] && bedarf[i] * (1 - Bremsweg.TOLERANZ) <= f.platz();
        }
        // Oben: Einfahrt (blau) zuerst, darunter der Halt aus der Bremsgeschwindigkeit (grün)
        Font fz = Font.font(null, FontWeight.SEMI_BOLD, 12);
        double[] zeileY = {y + 32, y + 14};
        for (int i = 1; i >= 0; i--) {
            int vMax = i == 0 ? f.vMaxBremse() : f.vMaxEinfahrt();
            boolean lokGrenze = vMax >= (int) Math.floor(f.e().zug().lok().hoechste());
            String bis = vMax <= 0 ? "" : "  –  " + (lokGrenze
                    ? Tr.tr(i == 0 ? "Bremse bis zur Höchstgeschwindigkeit der Lok ({0} km/h) möglich"
                    : "Einfahrt bis zur Höchstgeschwindigkeit der Lok ({0} km/h) möglich", vMax)
                    : Tr.tr(i == 0 ? "Bremse wäre bis {0} km/h möglich" : "Einfahrt wäre bis {0} km/h möglich", vMax));
            String zusatz = !zuKurz[i] ? bis
                    : toleranz[i] ? "  –  " + Tr.tr("knapp, fehlen {0} (innerhalb der Toleranz)", cm(bedarf[i] - f.platz()))
                    : "  –  " + Tr.tr("fehlen {0}", cm(bedarf[i] - f.platz()));
            Color zusatzFarbe = !zuKurz[i] ? Color.web(i == 0 ? (dk ? "#7bd17b" : "#2e7d32") : (dk ? "#7fb8ff" : "#1f5fbf"))
                    : toleranz[i] ? GELB_TEXT.apply(dk) : i == 1 ? Color.web(dk ? "#f6b26b" : "#b35f00")
                    : Color.web(dk ? "#ff6b6b" : "#c62828");
            double ty = zeileY[i];
            // Farbfeld als Legende: welcher Teil des Balkens gemeint ist
            g.setFill(i == 0 ? fuellung[0] : Color.web("#5b9bd5", 0.38));
            g.fillRect(links, ty - 10, 14, 10);
            g.setStroke(kante[i]);
            g.strokeRect(links, ty - 10, 14, 10);
            String vor = i == 0 ? Tr.t("darin ", "within it ") : "";
            Font fk = fz;
            String ganz = vor + texte[i] + zusatz;
            double frei = rechts - links - 22 - 70;
            if (breite(ganz, fz) > frei) {
                fk = Font.font(null, FontWeight.SEMI_BOLD, Math.max(9, 12 * frei / breite(ganz, fz)));
            }
            zeile(g, new String[]{vor + texte[i], zusatz}, new Color[]{schrift, zusatzFarbe}, fk, links + 20, ty, false);
            KNOEPFE.add(new Knopf(sRichtung, 0, i, links + 20 + breite(ganz, fk) + 10, ty - 4, f));
        }
        // Der Balken: Rahmen = ganzer Block
        double yy = y + 42;
        double h = 14;
        g.setStroke(Color.web("#b8bec6"));
        g.setLineWidth(1);
        g.setLineDashes(2, 2);
        g.strokeRect(RAND, yy - 2, BREITE - 2 * RAND, h + 10);
        g.setLineDashes((double[]) null);
        // Anwender 17.12.2026: beide Teile sauber sichtbar, auch wenn sie gleich lang sind – grün unten, darüber
        // blau halbdurchsichtig und um 6 px nach oben versetzt; wo sich beide decken, mischen sich die Farben
        double versatzGruen = 6;
        double xaMin = xs;
        boolean gekuerzt = false;
        for (int i : new int[]{0, 1}) {
            double yi = i == 0 ? yy + versatzGruen : yy;
            double alpha = i == 0 ? 1.0 : 0.55;
            double lang = bedarf[i] * mass;
            double xa = xs - richtung * lang;
            double xaK = Math.max(links, Math.min(rechts, xa));
            gekuerzt |= Math.abs(xaK - xa) > 0.5;
            double innen = Math.min(lang, platz);
            double xg = xs - richtung * innen;
            if (zuKurz[i]) {
                // fehlender Teil vor dem Bremsbeginn
                boolean rot = i == 0 && hinweis;
                g.setFill(Color.web(rot ? "#f2a7a7" : "#f8cf8f", alpha));
                g.fillRect(Math.min(xb, xaK), yi, Math.abs(xaK - xb), h);
                g.setStroke(Color.web(rot ? "#d64545" : "#c47a2c"));
                g.setLineDashes(3, 3);
                g.strokeRect(Math.min(xb, xaK), yi, Math.abs(xaK - xb), h);
                g.setLineDashes((double[]) null);
                schraffur(g, Math.min(xg, xs), yi, Math.abs(xs - xg), h, Color.web(rot ? "#d64545" : "#e08a1e", alpha),
                        i == 0);
            } else {
                // Blau kräftiger, damit es halbdurchsichtig noch als Blau erkennbar ist
                g.setFill(i == 0 ? fuellung[0] : Color.web("#5b9bd5", 0.38));
                g.fillRect(Math.min(xg, xs), yi, Math.abs(xs - xg), h);
            }
            g.setStroke(kante[i]);
            g.setLineWidth(i == 1 ? 1.5 : 1);
            g.strokeRect(Math.min(xaK, xs), yi, Math.abs(xs - xaK), h);
            g.setLineWidth(1);
            xaMin = richtung > 0 ? Math.min(xaMin, xaK) : Math.max(xaMin, xaK);
        }
        h += versatzGruen;
        if (gekuerzt) {
            // Bruchzeichen: der fehlende Teil ist länger als der Platz bis zum Fensterrand
            g.setStroke(Color.web("#c47a2c"));
            g.setLineWidth(1.5);
            for (double d : new double[]{0, 5}) {
                double xx = xaMin + richtung * (d + 2);
                g.strokeLine(xx - 3, yy + h + 3, xx + 3, yy - 3);
            }
            g.setLineWidth(1);
        }
        // Unten: Erklärungen zu fehlenden Teilen (zuerst der Halt, dann die Einfahrt)
        double ty = yy + h + 14;
        g.setFont(Font.font(null, FontWeight.BOLD, 10));
        g.setTextAlign(TextAlignment.LEFT);
        for (int i = 0; i < 2; i++) {
            if (!zuKurz[i]) {
                continue;
            }
            String fehlt = cm(bedarf[i] - f.platz());
            String erkl = i == 0 && hinweis
                    ? Tr.tr("Rot: Es fehlen {0}. Der letzte Abschnitt bis zum Stillstand passt nicht, der Zug hält zu spät (Hinweis).", fehlt)
                    : i == 0
                    ? Tr.tr("Orange: Es fehlen {0}, das liegt innerhalb der Toleranz von 20 % (nur Anmerkung).", fehlt)
                    : toleranz[1]
                    ? Tr.tr("Orange: Mit der Trägheit der Lok allein fehlen {0}, das liegt innerhalb der Toleranz "
                    + "von 20 % (kein Befund).", fehlt)
                    : Tr.tr("Orange: Mit der Trägheit der Lok allein fehlen {0}. iTrain muss stärker bremsen; der Zug "
                    + "hält rechtzeitig, kann dabei aber ruckeln (nur Anmerkung).", fehlt);
            g.setFill(Color.web(i == 0 && hinweis ? "#c62828" : "#a35a00"));
            g.fillText(erkl + (gekuerzt ? Tr.tr(" (gekürzt gezeichnet)") : ""), links, ty, rechts - links);
            ty += 13;
        }
        // In welche Richtung länger schlechter ist
        double yh = ty + 1;
        boolean nachLinks = richtung > 0;
        g.setFill(Color.web(dk ? "#b0b0b0" : "#5f6670"));
        g.setFont(Font.font(null, FontWeight.BOLD, 10));
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText(nachLinks ? Tr.tr("← Balken länger = schlechter") : Tr.tr("← Balken kürzer = besser"), RAND, yh);
        g.setTextAlign(TextAlignment.RIGHT);
        g.fillText(nachLinks ? Tr.tr("Balken kürzer = besser →") : Tr.tr("Balken länger = schlechter →"),
                BREITE - RAND, yh);
        g.setTextAlign(TextAlignment.LEFT);
        // „Was wäre wenn“ rechtsbündig, links daneben „Auf der Anlage nachmessen“ (Anwender 17.12.2026)
        KNOEPFE.add(new Knopf(sRichtung, 1, 0, BREITE - 16, yh + 24, null));
        KNOEPFE.add(new Knopf(sRichtung, 2, 0, BREITE - 16, yh + 24, f));
        return yh + 24;
    }

    /** Treppe aus einer Messung: waagerecht bis zur nächsten Stufe, dann senkrecht auf das neue Tempo. */
    private static void treppe(GraphicsContext g, Bremsmessung m, Bremsweg.Fall fall,
                               java.util.function.DoubleUnaryOperator xAuf, double oben, double unten) {
        List<Bremsmessung.Punkt> p = m.punkteKopie();
        double vRef = fall != null && fall.e().v() > 0 ? fall.e().v() : Math.max(1, m.einfahrt);
        java.util.function.DoubleUnaryOperator yv = v -> Math.max(oben - 8, unten - (unten - oben) * v / vRef);
        Color c = Color.web(Einstellungen.dunkel() ? "#ff8c42" : "#a33f00");
        g.setStroke(c);
        g.setLineWidth(2);
        double x = xAuf.applyAsDouble(p.get(0).pos());
        double yAlt = yv.applyAsDouble(p.get(0).v());
        for (int i = 1; i < p.size(); i++) {
            double xn = xAuf.applyAsDouble(p.get(i).pos());
            double yn = yv.applyAsDouble(p.get(i).v());
            g.strokeLine(x, yAlt, xn, yAlt);
            g.strokeLine(xn, yAlt, xn, yn);
            x = xn;
            yAlt = yn;
        }
        if (m.halt != null) {
            double xh = xAuf.applyAsDouble(m.halt);
            g.strokeLine(x, yAlt, xh, yAlt);
            g.strokeLine(xh, yAlt, xh, unten);
        }
        g.setLineWidth(1);
        // Von Hand nachgemessener Halt: kleine Marke
        if (m.gemessenVorEnde != null) {
            double xm = xAuf.applyAsDouble(m.blockLaenge - m.gemessenVorEnde);
            g.setFill(c);
            g.fillPolygon(new double[]{xm - 5, xm + 5, xm}, new double[]{unten + 9, unten + 9, unten + 2}, 3);
        }
    }

    /** Legende der Treppe links neben den Knöpfen unter dem Vergleich. */
    private static void treppeLegende(GraphicsContext g, Bremsmessung m, double y) {
        Color c = Color.web(Einstellungen.dunkel() ? "#ff8c42" : "#a33f00");
        g.setStroke(c);
        g.setLineWidth(2);
        g.strokeLine(24, y - 4, 32, y - 4);
        g.strokeLine(32, y - 4, 32, y + 2);
        g.strokeLine(32, y + 2, 40, y + 2);
        g.setLineWidth(1);
        g.setFill(c);
        g.setFont(Font.font(null, FontWeight.BOLD, 10));
        g.setTextAlign(TextAlignment.LEFT);
        String t = Tr.t("Dunkle Treppe = Messung auf der Anlage (", "Dark steps = measurement on the layout (") + m.zug
                + ", " + m.zeit.toLocalTime().withNano(0) + "): " + Tr.t("größter Sprung ", "largest step ")
                + Bremsmessung.z(m.groessterSprung()) + " km/h, " + Tr.t("Takt ", "interval ") + Math.round(m.takt())
                + " ms" + (m.groessterSprung() > Bremsmessung.SPRUNG_GROSS ? Tr.t(" – Sprünge zu groß", " – steps too large") : "");
        g.fillText(t, 46, y + 3, BREITE - 46 - 330);
    }

    /** Diagonal schraffierte Fläche (Farbe auf Weiß). */
    static void schraffur(GraphicsContext g, double x, double y, double w, double h, Color c) {
        schraffur(g, x, y, w, h, c, true);
    }

    /** Wie oben; {@code weiss} = false lässt den Untergrund durchscheinen. */
    static void schraffur(GraphicsContext g, double x, double y, double w, double h, Color c, boolean weiss) {
        if (w <= 0 || h <= 0) {
            return;
        }
        if (weiss) {
            g.setFill(Color.WHITE);
            g.fillRect(x, y, w, h);
        }
        g.save();
        g.beginPath();
        g.rect(x, y, w, h);
        g.clip();
        g.setStroke(c);
        g.setLineWidth(2.5);
        for (double sx = x - h; sx < x + w + h; sx += 6) {
            g.strokeLine(sx, y + h, sx + h, y);
        }
        g.restore();
        g.setLineWidth(1);
    }

    /** Feld mit 3D-Rahmen: oben/links hell, unten/rechts dunkel, leicht abgesetzter Hintergrund. */
    private static void feld3d(GraphicsContext g, double x, double y, double w, double h, boolean dunkel) {
        g.setFill(Color.web(dunkel ? "#2e2f31" : "#ffffff"));
        g.fillRoundRect(x, y, w, h, 8, 8);
        g.setLineWidth(1.5);
        g.setStroke(Color.web(dunkel ? "#5c5f63" : "#ffffff"));
        g.strokeLine(x + 1, y + h - 2, x + 1, y + 1);
        g.strokeLine(x + 1, y + 1, x + w - 2, y + 1);
        g.setStroke(Color.web(dunkel ? "#121212" : "#9aa0a6"));
        g.strokeLine(x + w - 1, y + 2, x + w - 1, y + h - 1);
        g.strokeLine(x + 2, y + h - 1, x + w - 1, y + h - 1);
        g.setStroke(Color.web(dunkel ? "#3a3c3f" : "#d5d9de"));
        g.setLineWidth(1);
        g.strokeRoundRect(x + 0.5, y + 0.5, w - 1, h - 1, 8, 8);
    }

    /** Gelb des Durchrutsch-Kastens als Schrift: im hellen Schema dunkler, damit lesbar. */
    private static final java.util.function.Function<Boolean, Color> GELB_TEXT =
            dunkel -> Color.web(dunkel ? "#f2cc2e" : "#a68400");

    /** Zeile aus mehreren farbigen Teilen; rechtsbündig endet sie bei x. */
    private static void zeile(GraphicsContext g, String[] teile, Color[] farben, Font f, double x, double y,
                              boolean rechtsBuendig) {
        double gesamt = 0;
        for (String t : teile) {
            gesamt += breite(t, f);
        }
        double xx = rechtsBuendig ? x - gesamt : x;
        TextAlignment alt = g.getTextAlign();
        g.setTextAlign(TextAlignment.LEFT);
        g.setFont(f);
        for (int i = 0; i < teile.length; i++) {
            if (teile[i] == null || teile[i].isEmpty()) {
                continue;
            }
            g.setFill(farben[i]);
            g.fillText(teile[i], xx, y);
            xx += breite(teile[i], f);
        }
        g.setTextAlign(alt);
    }

    private static double breite(String t, Font f) {
        javafx.scene.text.Text m = new javafx.scene.text.Text(t);
        m.setFont(f);
        return m.getLayoutBounds().getWidth();
    }

    private static String zahl0(double v) {
        return String.format(Locale.GERMANY, "%.0f", v);
    }

    private static void grenzzeichen(GraphicsContext g, double x, double y) {
        // rot-weiß gestreiftes Grenzzeichen als kleiner Pfahl
        for (int i = 0; i < 4; i++) {
            g.setFill(i % 2 == 0 ? Color.web("#d64545") : Color.WHITE);
            g.fillRect(x - 2.5, y - 10 + i * 5, 5, 5);
        }
        g.setStroke(Color.web("#555"));
        g.strokeRect(x - 2.5, y - 10, 5, 20);
    }
}
