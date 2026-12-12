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
    public static final double HOEHE = 640;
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
        boolean dunkel = Einstellungen.dunkel();
        Color schrift = dunkel ? Color.web("#e0e0e0") : Color.web("#1a1a1a");
        Color linie = dunkel ? Color.web("#9aa5b1") : Color.web("#6b7280");
        g.setFill(dunkel ? Color.web("#262626") : Color.web("#fbfbfb"));
        g.fillRect(0, 0, BREITE, HOEHE);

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
        double yg = 92;
        g.setFill(dunkel ? Color.web("#7b8794") : Color.web("#9aa5b1"));
        g.fillRect(x0, yg - 4, x1 - x0, 8);
        g.setFont(Font.font(11));
        g.setFill(schrift);
        g.setTextAlign(TextAlignment.RIGHT);
        g.fillText("prev", x0 - 6, yg + 4);
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText("next", x1 + 6, yg + 4);

        // Grenzzeichen je Ende (Wert = Abstand vom eigenen Blockende)
        for (int s = 0; s < 2; s++) {
            Double[] p = b.positionen[s];
            if (p == null || p[0] == null || p[0] <= 0) {
                continue;
            }
            double x = s == 0 ? x0 + p[0] * mass : x1 - p[0] * mass;
            grenzzeichen(g, x, yg);
            g.setFill(schrift);
            g.setTextAlign(TextAlignment.CENTER);
            g.setFont(Font.font(10));
            g.fillText(Tr.tr("Grenzzeichen") + " " + cm(p[0]), x, yg - 12);
        }

        // Rückmelder mit Längen darunter
        double yr = 116;
        int nr = 0;
        for (Melder m : b.melderListe) {
            double a = x0 + m.position() * mass;
            double e = Math.max(a + 2, x0 + m.bis() * mass);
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
            g.fillText(cm(m.position()), a + 2, yr + 50);
            nr++;
        }
        if (b.melderListe.isEmpty()) {
            g.setFill(schrift);
            g.setTextAlign(TextAlignment.LEFT);
            g.setFont(Font.font(11));
            g.fillText(Tr.tr("Keine Rückmelder im Block."), x0, yr + 14);
        }

        // Bremsweg und Stopp je Fahrtrichtung
        richtung(g, b, 1, Tr.tr("Fahrt nach „next“ →"), 250, x0, x1, mass, laenge, schrift, nachNext);
        richtung(g, b, 0, Tr.tr("← Fahrt nach „prev“"), 450, x0, x1, mass, laenge, schrift, nachPrev);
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
    private static void richtung(GraphicsContext g, Block b, int s, String titel, double y, double x0, double x1,
                                 double mass, double laenge, Color schrift, Bremsweg.Fall fall) {
        Double[] p = b.positionen[s];
        Double stopp = fall != null ? fall.e().stopp() : p == null ? null : p[2];
        Double bremse = fall != null ? fall.e().bremse() : p == null ? null : p[1];
        // Strecke in Fahrtrichtung: 0 = Einfahrende; Umrechnung in die x-Lage
        java.util.function.DoubleUnaryOperator xAuf = d -> s == 1 ? x0 + d * mass : x1 - d * mass;
        double st = stopp == null || stopp == 0 ? laenge : stopp > 0 ? stopp : laenge + stopp;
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
        if (bremse == null) {
            hinweis = Tr.tr("Bremsposition nicht aktiviert: iTrain bremst später, aber stärker.");
            gestrichelt = true;
            start = ein + (st - ein) / 2;
        } else if (bremse == 0) {
            hinweis = Tr.tr("Bremsposition 0: Bremsen ab dem Melder bei der Einfahrt.");
            start = ein;
        } else {
            start = bremse > 0 ? bremse : laenge + bremse;
            hinweis = Tr.tr("Bremsposition {0}", cm(start));
        }
        if (stopp == null || stopp == 0) {
            hinweis += "  " + Tr.tr("Stopp-Position nicht gesetzt (Zug hält am Blockende).");
        }
        g.setFill(schrift);
        g.setTextAlign(TextAlignment.LEFT);
        g.setFont(Font.font(null, FontWeight.BOLD, 12));
        g.fillText(titel, x0, y - 34);
        g.setFont(Font.font(11));
        g.fillText(hinweis, x0 + 170, y - 34);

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
        if (Math.abs(xs - xb) > 0.5) {
            g.setFill(Color.web("#f6c48f", 0.85));
            g.fillPolygon(new double[]{xb, xb, xs}, new double[]{oben, unten, unten}, 3);
            g.setStroke(Color.web("#c47a2c"));
            g.strokePolygon(new double[]{xb, xb, xs}, new double[]{oben, unten, unten}, 3);
        }
        g.setFill(schrift);
        g.setTextAlign(TextAlignment.CENTER);
        g.setFont(Font.font(10));
        if (gestrichelt || bremse != null && bremse == 0) {
            g.fillText(Tr.tr("Melder"), xe, unten + 14);
        }
        g.fillText(Tr.tr("Bremsweg {0}", cm(Math.abs(st - start))), (xb + xs) / 2, unten + 14);

        // Stopp-Marke unter dem Balken, Beschriftung darunter
        g.setStroke(Color.web("#d64545"));
        g.setLineWidth(3);
        g.strokeLine(xs, oben - 4, xs, unten + 2);
        g.setLineWidth(1);
        g.setFill(Color.web("#d64545"));
        g.setFont(Font.font(11));
        g.fillText(stopp == null || stopp == 0 ? Tr.tr("Stopp am Blockende")
                : Tr.tr("Stopp {0} vor dem Ende", cm(laenge - st)), xs, unten + 30);
        double abPrev = s == 1 ? st : laenge - st;
        for (Melder m : b.melderListe) {
            if (abPrev >= m.position() - 0.01 && abPrev <= m.bis() + 0.01) {
                g.setFill(schrift);
                g.fillText(Tr.tr("im Melder {0}", m.name()), xs, unten + 44);
                break;
            }
        }
            if (fall != null) {
            vergleich(g, fall, xAuf, mass, unten + 58, schrift);
        }
}

    /**
     * Vergleich je Fahrtrichtung: zwei Balken, die an der Stopp-Position enden. Oben der Bedarf bis zum Halt aus der
     * Bremsgeschwindigkeit (muss passen), darunter der Bedarf aus „Halt erwarten“ mit der Trägheit der Lok.
     * Ragt ein Balken über den Bremsbeginn hinaus, wird der Überhang rot.
     */
    private static void vergleich(GraphicsContext g, Bremsweg.Fall f, java.util.function.DoubleUnaryOperator xAuf,
                                  double mass, double y, Color schrift) {
        String[] texte = {
                Tr.tr("Halt aus {0} km/h: {1}", zahl0(Math.min(f.e().vb(), f.e().v())), cm(f.bedarfStopp())),
                Tr.tr("Einfahrt mit {0} km/h, Trägheit der Lok: {1}", zahl0(f.e().v()), cm(f.bedarf()))};
        double[] bedarf = {f.bedarfStopp(), f.bedarf()};
        double xs = xAuf.applyAsDouble(f.stopp());
        double xb = xAuf.applyAsDouble(f.bremsbeginn());
        double richtung = Math.signum(xs - xb) == 0 ? 1 : Math.signum(xs - xb);
        for (int i = 0; i < 2; i++) {
            double yy = y + 12 + i * 30;
            double lang = bedarf[i] * mass;
            double xa = xs - richtung * lang;
            double platz = Math.abs(xs - xb);
            boolean zuKurz = bedarf[i] > f.platz() + 0.05;
            double gruenLang = Math.min(lang, platz);
            double xg = xs - richtung * gruenLang;
            g.setFill(Color.web(i == 0 ? "#b9dcb0" : "#cfe2f7"));
            g.fillRect(Math.min(xg, xs), yy, Math.abs(xs - xg), 10);
            if (zuKurz) {
                g.setFill(Color.web("#f2a7a7"));
                double xr0 = xb;
                double xr1 = xa;
                g.fillRect(Math.min(xr0, xr1), yy, Math.abs(xr1 - xr0), 10);
                // Toleranz 20 %: gestrichelter Rahmen um den unsicheren Teil
                g.setStroke(Color.web("#d64545"));
                g.setLineDashes(3, 3);
                g.strokeRect(Math.min(xr0, xr1), yy, Math.abs(xr1 - xr0), 10);
                g.setLineDashes((double[]) null);
            }
            g.setStroke(Color.web("#6b7280"));
            g.strokeRect(Math.min(xa, xs), yy, Math.abs(xs - xa), 10);
            g.setFill(schrift);
            g.setFont(Font.font(10));
            g.setTextAlign(TextAlignment.LEFT);
            boolean toleranz = zuKurz && bedarf[i] * (1 - Bremsweg.TOLERANZ) <= f.platz();
            String zusatz = !zuKurz ? "  –  " + Tr.tr("Reserve {0}", cm(f.platz() - bedarf[i]))
                    : toleranz ? "  –  " + Tr.tr("knapp, fehlen {0} (innerhalb der Toleranz)", cm(bedarf[i] - f.platz()))
                    : "  –  " + Tr.tr("fehlen {0}", cm(bedarf[i] - f.platz()));
            g.fillText(texte[i] + zusatz, 70, yy - 3);
        }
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
