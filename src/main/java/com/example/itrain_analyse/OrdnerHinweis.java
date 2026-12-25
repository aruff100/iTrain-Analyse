package com.example.itrain_analyse;

import java.nio.file.Files;
import java.nio.file.Path;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;

/**
 * Hinweis unter der Layout-Liste, wenn der eingestellte Ordner nicht erreichbar ist, mit „Erneut versuchen“
 * (Wolfgang, 25.12.2026: Layouts auf einem NAS, die Liste blieb ohne Meldung leer).
 */
final class OrdnerHinweis extends HBox {

    private final Label text = new Label();

    OrdnerHinweis(Runnable erneut) {
        super(8);
        setAlignment(Pos.CENTER_LEFT);
        text.setWrapText(true);
        text.setMinHeight(USE_PREF_SIZE);
        text.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(text, Priority.ALWAYS);
        Button knopf = Oberflaeche.farbe(new Button(I18n.t("knopf.erneut")), Oberflaeche.ORANGE);
        knopf.setMinWidth(USE_PREF_SIZE);
        knopf.setOnAction(e -> erneut.run());
        getChildren().addAll(text, knopf);
        aktualisieren();
    }

    static boolean fehlt(Path ordner) {
        return ordner != null && !Files.isDirectory(ordner);
    }

    static String meldung(Path ordner) {
        return I18n.t("status.ordnerFehlt", ordner);
    }

    void aktualisieren() {
        Path o = Einstellungen.layoutOrdner();
        boolean fehlt = fehlt(o);
        text.setText(fehlt ? "⚠ " + meldung(o) : "");
        setVisible(fehlt);
        setManaged(fehlt);
    }
}
