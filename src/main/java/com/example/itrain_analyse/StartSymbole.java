package com.example.itrain_analyse;

import javafx.geometry.VPos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextBoundsType;

/** Kleine Symbole vor den Knöpfen der Startseite (Anwender 23.12.2026), gezeichnet statt Schriftzeichen. */
final class StartSymbole {

    private static final Color DUNKEL = Color.web("#1f2328");

    private StartSymbole() {
    }

    /** Einsteiger: 1 → 2 → 3 (Schritt für Schritt). */
    static Node schritte() {
        Group g = new Group();
        for (int i = 0; i < 3; i++) {
            double x = 9 + i * 29;
            Circle c = new Circle(x, 9, 8.2, Color.WHITE);
            c.setStroke(DUNKEL);
            c.setStrokeWidth(1.5);
            g.getChildren().addAll(c, zeichen(String.valueOf(i + 1), x, 9, 11.5, DUNKEL));
            if (i < 2) {
                g.getChildren().addAll(linie(x + 10.5, 9, x + 14.5, 9, 1.8),
                        dreieck(x + 14, 5.5, x + 14, 12.5, x + 18.5, 9));
            }
        }
        return g;
    }

    /** Fortgeschritten: Miniatur-Gleisplan, eine Gerade mit einer Weiche. */
    static Node gleisplan() {
        Circle weiche = new Circle(15, 14, 3, Color.web("#e08a00"));
        weiche.setStroke(DUNKEL);
        weiche.setStrokeWidth(1);
        return new Group(linie(1, 14, 47, 14, 2.6), linie(15, 14, 27, 4, 2.6), linie(27, 4, 47, 4, 2.6), weiche);
    }

    /** Blockprüfung: Feld aus Blöcken (wie das Zeichen ▦), so hoch wie die übrigen Symbole. */
    static Node bloecke() {
        Rectangle r = new Rectangle(1, 1, 22, 22);
        r.setFill(Color.WHITE);
        r.setStroke(DUNKEL);
        r.setStrokeWidth(2);
        Group g = new Group(r);
        for (int z = 0; z < 3; z++) {
            for (int s = 0; s < 3; s++) {
                g.getChildren().add(feld(3.4 + s * 6, 3.4 + z * 6));
            }
        }
        return g;
    }

    /** KI: dunkles Feld mit herablaufenden grünen Ziffern; unten hell, nach oben verblassend. */
    static Node ziffernregen() {
        Rectangle r = new Rectangle(30, 24, Color.web("#06140a"));
        r.setArcWidth(6);
        r.setArcHeight(6);
        Group g = new Group(r);
        String[] spalten = {"101", "01", "110", "0"};
        for (int s = 0; s < spalten.length; s++) {
            String t = spalten[s];
            for (int z = 0; z < t.length(); z++) {
                boolean kopf = z == t.length() - 1;
                Color f = kopf ? Color.web("#d5ffdc") : Color.web("#22d64a", 0.45 + 0.4 * z / t.length());
                g.getChildren().add(zeichen(t.substring(z, z + 1), 4.8 + s * 6.8, 5 + z * 7, 7.5, f));
            }
        }
        return g;
    }

    private static Text zeichen(String s, double mitteX, double mitteY, double groesse, Color farbe) {
        Text t = new Text(s);
        t.setFont(Font.font(null, FontWeight.BOLD, groesse));
        t.setStyle("-fx-font-size: " + groesse + "px; -fx-font-weight: bold;");
        t.setFill(farbe);
        t.setBoundsType(TextBoundsType.VISUAL);
        t.setTextOrigin(VPos.CENTER);
        t.setX(mitteX - t.getLayoutBounds().getCenterX());
        t.setY(mitteY - t.getLayoutBounds().getCenterY());
        return t;
    }

    private static Line linie(double x1, double y1, double x2, double y2, double breite) {
        Line l = new Line(x1, y1, x2, y2);
        l.setStroke(DUNKEL);
        l.setStrokeWidth(breite);
        l.setStrokeLineCap(StrokeLineCap.ROUND);
        return l;
    }

    private static Rectangle feld(double x, double y) {
        Rectangle f = new Rectangle(x, y, 5.2, 5.2);
        f.setFill(DUNKEL);
        return f;
    }

    private static Polygon dreieck(double... p) {
        Polygon d = new Polygon(p);
        d.setFill(DUNKEL);
        return d;
    }
}
