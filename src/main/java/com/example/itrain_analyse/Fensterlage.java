package com.example.itrain_analyse;

import java.util.Locale;
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;

/**
 * Merkt sich Lage und Größe eines Fensters über das Programmende hinaus (Anwender 12.12.2026: "Die Fensterposition
 * aller Fenster speichern"). Jedes Fenster bekommt einen festen Schlüssel; Fenster derselben Art (z. B. mehrere
 * Blockfenster) teilen sich einen Schlüssel und werden vom Aufrufer versetzt.
 * <p>
 * Eine gespeicherte Lage wird nur übernommen, wenn das Fenster damit auf einem vorhandenen Bildschirm sichtbar ist
 * (z. B. nicht, wenn inzwischen ein zweiter Bildschirm fehlt).
 */
final class Fensterlage {

    private static final String PREFIX = "fenster.";
    /** Solange dieser Schlüssel in {@code Stage.getProperties()} steht, wird nicht gespeichert (vorübergehende Größe). */
    static final String AUS = "fensterlage.aus";

    private Fensterlage() {
    }

    /**
     * Vor {@code show()} aufrufen, nachdem die Szene gesetzt ist: stellt die gespeicherte Lage her und speichert jede
     * Änderung. Gibt {@code true} zurück, wenn eine gespeicherte Lage übernommen wurde.
     */
    static boolean merken(Stage st, String schluessel) {
        return merken(st, schluessel, 0);
    }

    /**
     * Wie {@link #merken(Stage, String)}, aber um {@code versatz} × 30 Pixel nach rechts unten verschoben (für
     * mehrere offene Fenster derselben Art); gespeichert wird die Lage des zuletzt bewegten Fensters.
     */
    static boolean merken(Stage st, String schluessel, int versatz) {
        boolean gesetzt = herstellen(st, schluessel, versatz);
        st.xProperty().addListener((o, a, n) -> speichern(st, schluessel));
        st.yProperty().addListener((o, a, n) -> speichern(st, schluessel));
        st.widthProperty().addListener((o, a, n) -> speichern(st, schluessel));
        st.heightProperty().addListener((o, a, n) -> speichern(st, schluessel));
        st.maximizedProperty().addListener((o, a, n) -> Einstellungen.setBool(PREFIX + schluessel + ".max", n));
        return gesetzt;
    }

    private static boolean herstellen(Stage st, String schluessel, int versatz) {
        String w = Einstellungen.get(PREFIX + schluessel, "");
        String[] t = w.split(";");
        if (t.length != 4) {
            return false;
        }
        try {
            double x = Double.parseDouble(t[0]) + 30 * versatz;
            double y = Double.parseDouble(t[1]) + 30 * versatz;
            double b = Double.parseDouble(t[2]);
            double h = Double.parseDouble(t[3]);
            if (b < 150 || h < 100 || !sichtbar(x, y, b)) {
                return false;
            }
            st.setX(x);
            st.setY(y);
            st.setWidth(b);
            st.setHeight(h);
            if (Einstellungen.getBool(PREFIX + schluessel + ".max", false)) {
                st.setMaximized(true);
            }
            return true;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    /** Die Titelleiste (oberer Rand, 100 Pixel breit) muss auf einem Bildschirm liegen, damit man das Fenster greifen kann. */
    private static boolean sichtbar(double x, double y, double b) {
        Rectangle2D titel = new Rectangle2D(x + Math.min(40, b / 4), y + 4, Math.min(100, b / 2), 20);
        for (Screen s : Screen.getScreens()) {
            if (s.getVisualBounds().intersects(titel)) {
                return true;
            }
        }
        return false;
    }

    private static void speichern(Stage st, String schluessel) {
        if (st.getProperties().containsKey(AUS) || !st.isShowing() || st.isMaximized() || st.isIconified() || Double.isNaN(st.getX())
                || Double.isNaN(st.getWidth())) {
            return;
        }
        Einstellungen.set(PREFIX + schluessel, String.format(Locale.ROOT, "%.0f;%.0f;%.0f;%.0f", st.getX(), st.getY(),
                st.getWidth(), st.getHeight()));
    }
}
