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
        st.addEventHandler(javafx.stage.WindowEvent.WINDOW_SHOWN, e -> einpassen(st));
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

    /**
     * Kein Fenster größer als sein Bildschirm (Anwender 23.12.2026: bei niedriger Auflösung kaum zu handhaben):
     * verkleinert und verschiebt es so weit, dass es ganz zu sehen ist. Was schon passt, bleibt, wie es ist.
     */
    static void einpassen(Stage st) {
        if (st.isMaximized() || st.isIconified() || Double.isNaN(st.getX()) || Double.isNaN(st.getWidth())) {
            return;
        }
        Rectangle2D v = bildschirm(st);
        if (st.getWidth() > v.getWidth()) {
            st.setWidth(v.getWidth());
        }
        if (st.getHeight() > v.getHeight()) {
            st.setHeight(v.getHeight());
        }
        if (!schirmeUeberspannt(st)) {
            if (st.getX() + st.getWidth() > v.getMaxX() + 10) {
                st.setX(Math.max(v.getMinX(), v.getMaxX() - st.getWidth()));
            }
            if (st.getY() + st.getHeight() > v.getMaxY() + 10) {
                st.setY(Math.max(v.getMinY(), v.getMaxY() - st.getHeight()));
            }
        }
    }

    /** Absichtlich über zwei Bildschirme gezogene Fenster nicht verschieben. */
    private static boolean schirmeUeberspannt(Stage st) {
        return Screen.getScreensForRectangle(st.getX(), st.getY(), st.getWidth(), st.getHeight()).size() > 1;
    }

    /** Nutzbare Fläche des Bildschirms, auf dem die Titelleiste liegt. */
    static Rectangle2D bildschirm(Stage st) {
        java.util.List<Screen> l = Screen.getScreensForRectangle(st.getX() + Math.min(40, st.getWidth() / 4),
                st.getY() + 4, 20, 20);
        return (l.isEmpty() ? Screen.getPrimary() : l.get(0)).getVisualBounds();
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

    /**
     * Speichert erst nach dem laufenden Ereignis: beim Maximieren und Minimieren meldet Windows die neue Größe, bevor
     * das Fenster als maximiert oder minimiert gilt; sonst würde diese Lage statt der eingerichteten gemerkt.
     */
    private static void speichern(Stage st, String schluessel) {
        if (st.getProperties().containsKey(AUS) || !st.isShowing()) {
            return;
        }
        javafx.application.Platform.runLater(() -> jetztSpeichern(st, schluessel));
    }

    private static void jetztSpeichern(Stage st, String schluessel) {
        if (st.getProperties().containsKey(AUS) || !st.isShowing() || st.isMaximized() || st.isIconified() || Double.isNaN(st.getX())
                || Double.isNaN(st.getWidth()) || st.getX() < -30000) {
            return;
        }
        Einstellungen.set(PREFIX + schluessel, String.format(Locale.ROOT, "%.0f;%.0f;%.0f;%.0f", st.getX(), st.getY(),
                st.getWidth(), st.getHeight()));
    }
}
