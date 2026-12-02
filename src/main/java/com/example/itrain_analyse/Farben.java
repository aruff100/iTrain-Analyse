package com.example.itrain_analyse;

import java.net.URL;
import javafx.scene.Scene;
import javafx.scene.control.Dialog;

/** Hell/Dunkel: das dunkle Schema ist ein zusätzliches Stylesheet über dem JavaFX-Standard. */
public final class Farben {

    private static final URL DUNKEL = Farben.class.getResource("dark-theme.css");

    private Farben() {
    }

    public static void anwenden(Scene scene) {
        if (scene == null || DUNKEL == null) {
            return;
        }
        String css = DUNKEL.toExternalForm();
        scene.getStylesheets().remove(css);
        if (Einstellungen.dunkel()) {
            scene.getStylesheets().add(css);
        }
        // Jedes Fenster bekommt das Programmsymbol, alle Knöpfe die Pastellfarben.
        if (scene.getProperties().putIfAbsent("itrainAnalyse", Boolean.TRUE) == null) {
            scene.windowProperty().addListener((o, a, w) -> symbol(w));
            scene.rootProperty().addListener((o, a, r) -> javafx.application.Platform.runLater(
                    () -> Oberflaeche.pastellAlle(r)));
        }
        symbol(scene.getWindow());
        javafx.application.Platform.runLater(() -> Oberflaeche.pastellAlle(scene.getRoot()));
    }

    private static void symbol(javafx.stage.Window w) {
        if (w instanceof javafx.stage.Stage st && st.getIcons().isEmpty()) {
            st.getIcons().setAll(Oberflaeche.symbole());
        }
    }

    /** Die Scene eines Dialogs gibt es erst beim Anzeigen. */
    public static void anwenden(Dialog<?> dialog) {
        // Unter Linux (GTK, z. B. Mint/Cinnamon) übernimmt ein nicht veränderbares Fenster die Größe aus dem ersten
        // Layout und ignoriert das spätere sizeToScene(); die Voreinstellungen blieben so 93 Pixel hoch (Meldung
        // 02.12.2026). Veränderbare Dialoge werden richtig vergrößert und lassen sich auch von Hand aufziehen.
        dialog.setResizable(true);
        dialog.getDialogPane().sceneProperty().addListener((obs, alt, neu) -> anwenden(neu));
        anwenden(dialog.getDialogPane().getScene());
        // Knöpfe vor dem ersten Layout färben, damit die Knopfleiste ihre Breite mit dem breiteren Rahmen berechnet.
        for (javafx.scene.control.ButtonType bt : dialog.getDialogPane().getButtonTypes()) {
            javafx.scene.Node n = dialog.getDialogPane().lookupButton(bt);
            if (n instanceof javafx.scene.control.ButtonBase b) {
                Oberflaeche.pastell(b, Oberflaeche.vorgabe(b));
            }
        }
        // Die Knöpfe der Knopfleiste entstehen erst beim Anzeigen.
        dialog.setOnShown(e -> {
            Oberflaeche.pastellAlle(dialog.getDialogPane());
            // Der Rahmen der Pastellknöpfe ist breiter: Größe neu berechnen, sonst wird die Beschriftung gekürzt.
            javafx.application.Platform.runLater(() -> {
                dialog.getDialogPane().applyCss();
                dialog.getDialogPane().requestLayout();
                if (dialog.getDialogPane().getScene() != null
                        && dialog.getDialogPane().getScene().getWindow() != null) {
                    mindestGroesse(dialog);
                }
            });
        });
    }

    /**
     * Setzt die Mindestgröße des Dialogfensters auf die Wunschgröße seines Inhalts und vergrößert es darauf. Unter
     * Linux übernehmen manche Fenstermanager (Cinnamon/Muffin, GNOME/Mutter) ein späteres sizeToScene() nicht oder
     * nur beim ersten Öffnen (Meldung 02.12.2026); die Mindestgröße halten sie dagegen ein. Rahmen und Titelleiste
     * meldet der Fenstermanager oft erst nach dem Anzeigen; deshalb wird bei jeder Größenänderung nachgerechnet.
     */
    static void mindestGroesse(Dialog<?> dialog) {
        javafx.scene.control.DialogPane dp = dialog.getDialogPane();
        javafx.scene.Scene scene = dp.getScene();
        // Nie größer als der Bildschirm, sonst wären Knöpfe unerreichbar.
        javafx.geometry.Rectangle2D bild = javafx.stage.Screen.getPrimary().getVisualBounds();
        double breite = Math.min(Math.ceil(dp.prefWidth(-1)), bild.getWidth() * 0.9);
        double hoehe = Math.min(Math.ceil(dp.prefHeight(breite)), bild.getHeight() * 0.9);
        Runnable anpassen = () -> {
            javafx.stage.Window w = scene.getWindow();
            if (w == null) {
                return;
            }
            // Rahmen und Titelleiste, soweit JavaFX sie gerade kennt.
            double rahmenB = Math.max(0, w.getWidth() - scene.getWidth());
            double rahmenH = Math.max(0, w.getHeight() - scene.getHeight());
            if (w instanceof javafx.stage.Stage st) {
                st.setMinWidth(breite + rahmenB);
                st.setMinHeight(hoehe + rahmenH);
            }
            if (scene.getWidth() < breite - 0.5) {
                w.setWidth(breite + rahmenB);
            }
            if (scene.getHeight() < hoehe - 0.5) {
                w.setHeight(hoehe + rahmenH);
            }
        };
        scene.widthProperty().addListener((o, a, n) -> anpassen.run());
        scene.heightProperty().addListener((o, a, n) -> anpassen.run());
        scene.getWindow().sizeToScene();
        anpassen.run();
    }
}
