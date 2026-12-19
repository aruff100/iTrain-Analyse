package com.example.itrain_analyse;

import java.util.List;
import java.util.Locale;
import javafx.geometry.VPos;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

/**
 * Vergrößerte Ansicht des Bremsens für das Handy (Anwender 17.12.2026): Geschwindigkeit über der Position im Block,
 * nur der Bereich vom Bremsbeginn bis zum Halt. Orange das berechnete Dreieck wie im Blockfenster, dunkelorange die
 * gemessene Treppe, dazu Stopp-Position, erwarteter Halt am Bahnsteig und der von Hand gemessene Halt.
 */
final class MessZoom {

    private MessZoom() {
    }

    static void zeichnen(GraphicsContext g, double w, double h, Bremsmessung m, Bremsweg.Fall f, double laenge) {
        zeichnen(g, w, h, m, f, laenge, List.of());
    }

    /**
     * {@code melder} = Melder in Fahrtrichtung als [Anfang, Ende] in cm ab dem Einfahrende (Anwender 19.12.2026: je
     * Melder ein Rahmen, dazu „O“ = Offset und „R“ = Reaktionsverzögerung ab dem Melder bei der Einfahrt).
     */
    static void zeichnen(GraphicsContext g, double w, double h, Bremsmessung m, Bremsweg.Fall f, double laenge,
                         List<double[]> melder) {
        g.setFill(Color.web("#fbfbfb"));
        g.fillRect(0, 0, w, h);
        double links = 92;
        double rechts = w - 18;
        double oben = 34;
        double unten = h - 40;
        List<Bremsmessung.Punkt> p = m == null ? List.of() : m.punkteKopie();
        // Bereich in x: vom Bremsbeginn bzw. der ersten Messung bis kurz hinter den Halt
        double xa = f != null ? f.bremsbeginn() : laenge;
        double xe = f != null ? f.stoppWirksam() : 0;
        if (!p.isEmpty()) {
            xa = Math.min(xa, p.get(0).pos());
            xe = Math.max(xe, p.get(p.size() - 1).pos());
        }
        if (m != null && m.halt != null) {
            xe = Math.max(xe, m.halt);
        }
        if (m != null && m.stoppAbEinfahrt != null) {
            xe = Math.max(xe, m.stoppAbEinfahrt);
        }
        if (m != null && m.gemessenVorEnde != null) {
            xe = Math.max(xe, m.blockLaenge - m.gemessenVorEnde);
        }
        // Ab dem Melder bei der Einfahrt, damit Offset und Reaktionsverzögerung zu sehen sind
        double ein = melder == null || melder.isEmpty() ? 0 : melder.stream().mapToDouble(d -> d[0]).min().orElse(0);
        if (f != null) {
            xa = Math.min(xa, ein);
        }
        xa = Math.max(0, xa - 2);
        xe = Math.min(laenge, xe + 3);
        if (xe - xa < 5) {
            xe = Math.min(laenge, xa + 5);
        }
        double vMax = 10;
        if (f != null) {
            vMax = Math.max(vMax, f.e().v());
        }
        for (Bremsmessung.Punkt q : p) {
            vMax = Math.max(vMax, q.v());
        }
        vMax = Math.ceil(vMax * 1.1 / 10) * 10;
        double fxa = xa;
        double fxe = xe;
        double fv = vMax;
        java.util.function.DoubleUnaryOperator x = d -> links + (d - fxa) / (fxe - fxa) * (rechts - links);
        java.util.function.DoubleUnaryOperator y = v -> unten - v / fv * (unten - oben);

        // Gitter und Achsen
        g.setFont(Font.font(null, FontWeight.NORMAL, 13));
        g.setTextBaseline(VPos.CENTER);
        g.setStroke(Color.web("#e1e4e8"));
        g.setLineWidth(1);
        g.setFill(Color.web("#5f6670"));
        double schrittV = vMax <= 40 ? 5 : vMax <= 100 ? 10 : 20;
        g.setTextAlign(TextAlignment.RIGHT);
        for (double v = 0; v <= vMax + 0.01; v += schrittV) {
            g.strokeLine(links, y.applyAsDouble(v), rechts, y.applyAsDouble(v));
            g.fillText(String.format(Locale.GERMANY, "%.0f", v), links - 6, y.applyAsDouble(v));
        }
        double spanne = xe - xa;
        double schrittX = spanne <= 12 ? 1 : spanne <= 30 ? 2 : spanne <= 60 ? 5 : 10;
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.TOP);
        for (double d = Math.ceil(xa / schrittX) * schrittX; d <= xe + 0.01; d += schrittX) {
            g.strokeLine(x.applyAsDouble(d), oben, x.applyAsDouble(d), unten);
            g.fillText(String.format(Locale.GERMANY, "%.0f", d), x.applyAsDouble(d), unten + 4);
        }
        g.setTextAlign(TextAlignment.LEFT);
        g.setTextBaseline(VPos.BASELINE);
        g.setFont(Font.font(null, FontWeight.BOLD, 13));
        g.setFill(Color.web("#3c4148"));
        g.fillText("km/h", 6, oben - 10);
        g.setTextAlign(TextAlignment.RIGHT);
        g.fillText(Tr.t("cm ab Blockanfang", "cm from block start"), rechts, h - 6);
        g.setTextAlign(TextAlignment.LEFT);

        // Berechnetes Dreieck
        if (f != null) {
            // Anwender 19.12.2026: angepasstes Dreieck (Abbau auf Bremsgeschwindigkeit, Fahrt damit, Halt mit Trägheit)
            double[][] k = BlockAnzeiger.bremsKurve(f, Math.max(xa, f.bremsbeginn()), f.stoppWirksam());
            double[] px = new double[k[0].length + 1];
            double[] py = new double[k[0].length + 1];
            for (int i = 0; i < k[0].length; i++) {
                px[i] = x.applyAsDouble(k[0][i]);
                py[i] = y.applyAsDouble(k[1][i]);
            }
            px[k[0].length] = px[0];
            py[k[0].length] = unten;
            g.setFill(Color.web("#f5a35c", 0.45));
            g.fillPolygon(px, py, px.length);
            g.setStroke(Color.web("#c47a2c"));
            g.setLineWidth(1.5);
            g.strokePolygon(px, py, px.length);
        }
        // Stopp-Position und Halt am Bahnsteig
        if (m != null && m.stoppAbEinfahrt != null) {
            marke(g, x.applyAsDouble(m.stoppAbEinfahrt), oben, unten, Color.web("#d32f2f"), false,
                    Tr.t("Stopp", "Stop"));
        } else if (f != null) {
            marke(g, x.applyAsDouble(f.stoppEingetragen()), oben, unten, Color.web("#d32f2f"), false,
                    Tr.t("Stopp", "Stop"));
        }
        Double bs = m == null ? null : m.bahnsteigHalt();
        if (bs != null) {
            marke(g, x.applyAsDouble(bs), oben, unten, Color.web("#1f5fbf"), true, Tr.t("Bahnsteig", "Platform"));
        }
        // Gemessene Treppe
        if (p.size() > 1) {
            g.setStroke(Color.web("#a33f00"));
            g.setLineWidth(3);
            double px = x.applyAsDouble(p.get(0).pos());
            double py = y.applyAsDouble(p.get(0).v());
            for (int i = 1; i < p.size(); i++) {
                double nx = x.applyAsDouble(p.get(i).pos());
                double ny = y.applyAsDouble(p.get(i).v());
                g.strokeLine(px, py, nx, py);
                g.strokeLine(nx, py, nx, ny);
                px = nx;
                py = ny;
            }
            if (m.halt != null) {
                double hx = x.applyAsDouble(m.halt);
                g.strokeLine(px, py, hx, py);
                g.strokeLine(hx, py, hx, unten);
                g.setFill(Color.web("#a33f00"));
                g.fillOval(hx - 5, unten - 5, 10, 10);
            }
            g.setLineWidth(1);
        }
        if (m != null && m.gemessenVorEnde != null) {
            double mx = x.applyAsDouble(m.blockLaenge - m.gemessenVorEnde);
            g.setFill(Color.web("#2e7d32"));
            g.fillPolygon(new double[]{mx - 8, mx + 8, mx}, new double[]{unten + 22, unten + 22, unten + 8}, 3);
        }
        // Melder als Rahmen (über dem Dreieck), Pfeil der Fahrtrichtung links vor dem Diagramm
        if (melder != null) {
            for (double[] d : melder) {
                if (d[1] < xa || d[0] > xe) {
                    continue;
                }
                // etwas eingerückt, damit der Rahmen nicht auf den Achsen liegt
                double l = x.applyAsDouble(Math.max(xa, d[0])) + 3;
                double r = x.applyAsDouble(Math.min(xe, d[1])) - 3;
                double y0 = oben + 6;
                double y1 = unten - 4;
                g.setLineWidth(2);
                g.setStroke(Color.web("#b8c0ca"));
                g.strokeLine(l, y1, l, y0);
                g.strokeLine(l, y0, r, y0);
                g.setStroke(Color.web("#3f4652"));
                g.strokeLine(r, y0, r, y1);
                g.strokeLine(l, y1, r, y1);
                g.setLineWidth(1);
                g.setFill(Color.web("#3f4652"));
                g.setFont(Font.font(10));
                g.fillText(Tr.t("Melder", "Sensor"), l + 4, y0 + 12);
            }
        }
        BlockAnzeiger.fahrtPfeil(g, 50, true, (oben + unten) / 2);
        if (f != null) {
            // Offset grünlich, Reaktionsverzögerung bläulich (Anwender 19.12.2026)
            double off = Math.max(0, f.e().offset());
            double rk = Math.max(0, BlockAnzeiger.reaktionCm(f.e()));
            BlockAnzeiger.offsetReaktionFlaechen(g, x.applyAsDouble(ein), x.applyAsDouble(ein + off),
                    x.applyAsDouble(ein + off + rk), off > 0.05, rk > 0.05, oben + 7, unten - 5);
        }

        // Legende
        g.setFont(Font.font(null, FontWeight.BOLD, 12));
        double lx = links;
        lx = legende(g, lx, 16, Color.web("#f5a35c"), Tr.t("berechnet", "calculated"));
        lx = legende(g, lx, 16, Color.web("#a33f00"), Tr.t("gemessen", "measured"));
        lx = legende(g, lx, 16, Color.web("#d32f2f"), Tr.t("Stopp-Position", "stop position"));
        if (bs != null) {
            lx = legende(g, lx, 16, Color.web("#1f5fbf"), Tr.t("Halt am Bahnsteig", "platform stop"));
        }
        if (m != null && m.gemessenVorEnde != null) {
            legende(g, lx, 16, Color.web("#2e7d32"), Tr.t("von Hand gemessen", "measured by hand"));
        }
        if (p.size() < 2) {
            g.setFill(Color.web("#5f6670"));
            g.setFont(Font.font(null, FontWeight.SEMI_BOLD, 15));
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(Tr.t("Noch keine Messung – die Treppe erscheint während der Einfahrt.",
                    "No measurement yet – the steps appear during the entry."), (links + rechts) / 2, (oben + unten) / 2);
            g.setTextAlign(TextAlignment.LEFT);
        }
    }

    private static void marke(GraphicsContext g, double x, double oben, double unten, Color c, boolean gestrichelt,
                              String text) {
        g.setStroke(c);
        g.setLineWidth(2);
        if (gestrichelt) {
            g.setLineDashes(6, 4);
        }
        g.strokeLine(x, oben, x, unten);
        g.setLineDashes((double[]) null);
        g.setLineWidth(1);
        g.setFill(c);
        g.setFont(Font.font(null, FontWeight.BOLD, 12));
        g.setTextAlign(TextAlignment.CENTER);
        g.fillText(text, x, oben - 4);
        g.setTextAlign(TextAlignment.LEFT);
    }

    private static double legende(GraphicsContext g, double x, double y, Color c, String text) {
        g.setFill(c);
        g.fillRect(x, y - 9, 14, 10);
        g.setFill(Color.web("#3c4148"));
        g.fillText(text, x + 18, y);
        javafx.scene.text.Text t = new javafx.scene.text.Text(text);
        t.setFont(g.getFont());
        return x + 18 + t.getLayoutBounds().getWidth() + 16;
    }
}
