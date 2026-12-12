package com.example.itrain_analyse;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.stage.Modality;
import javafx.stage.Stage;

/**
 * Kurzes Lehrvideo im eigenen Fenster (Anwender 30.11.2026: "Wie kopiere ich die Diagnose?", jederzeit per Knopf
 * im Anfänger-Modus). Das Video liegt im Programm; es wird in den Cache kopiert, weil JavaFX Media keine Adressen
 * innerhalb des Laufzeitabbilds abspielen kann. Kann JavaFX es nicht abspielen (z. B. Linux ohne passende
 * GStreamer-Pakete), öffnet das Programm es im Videoprogramm des Systems.
 */
final class VideoFenster {

    private VideoFenster() {
    }

    /** Video zur Diagnose: deutsch für de und nl, englisch für en, fr, es und it (Anwender 30.11.2026). */
    static void diagnose(Stage owner) {
        String sprache = List.of("de", "nl").contains(I18n.sprache()) ? "de" : "en";
        zeige(owner, "video/diagnose_kopieren_" + sprache + ".mp4", I18n.t("video.diagnose.titel"));
    }

    static void zeige(Stage owner, String ressource, String titel) {
        Path datei;
        try {
            datei = auspacken(ressource);
        } catch (IOException ex) {
            Oberflaeche.hinweis(owner, I18n.t("video.fehlt"));
            return;
        }
        MediaPlayer spieler;
        try {
            spieler = new MediaPlayer(new Media(datei.toUri().toString()));
        } catch (MediaException | UnsupportedOperationException ex) {
            Oberflaeche.oeffne(datei.toFile(), null, false);
            return;
        }
        Stage s = new Stage();
        s.initOwner(owner);
        s.initModality(Modality.NONE);
        s.setTitle(titel);
        MediaView bild = new MediaView(spieler);
        bild.setPreserveRatio(true);
        bild.setFitWidth(960);
        Button pause = Oberflaeche.farbe(new Button(I18n.t("video.pause")), Oberflaeche.BLAU);
        pause.setOnAction(e -> {
            if (spieler.getStatus() == MediaPlayer.Status.PLAYING) {
                spieler.pause();
                pause.setText(I18n.t("video.weiter"));
            } else {
                spieler.play();
                pause.setText(I18n.t("video.pause"));
            }
        });
        Button nochmal = Oberflaeche.farbe(new Button(I18n.t("video.nochmal")), Oberflaeche.TUERKIS);
        nochmal.setOnAction(e -> {
            spieler.seek(javafx.util.Duration.ZERO);
            spieler.play();
            pause.setText(I18n.t("video.pause"));
        });
        Button zu = Oberflaeche.farbe(new Button(I18n.t("knopf.schliessen")), Oberflaeche.ROSA);
        zu.setOnAction(e -> s.close());
        spieler.setOnEndOfMedia(() -> pause.setText(I18n.t("video.weiter")));
        Label hinweis = new Label(I18n.t("video.hinweis"));
        hinweis.setStyle("-fx-font-size: 11px; -fx-text-fill: #d7e1f0;");
        Region luft = new Region();
        HBox.setHgrow(luft, Priority.ALWAYS);
        HBox knoepfe = new HBox(8, pause, nochmal, hinweis, luft, zu);
        knoepfe.setAlignment(Pos.CENTER_LEFT);
        knoepfe.setPadding(new Insets(8, 10, 10, 10));
        BorderPane wurzel = new BorderPane(bild);
        wurzel.setBottom(knoepfe);
        wurzel.setStyle("-fx-background-color: #1f3a5f;");
        spieler.setOnError(() -> {
            s.close();
            Oberflaeche.oeffne(datei.toFile(), null, false);
        });
        s.setOnHidden(e -> spieler.dispose());
        Scene sc = new Scene(wurzel, 960, 590);
        Farben.anwenden(sc);
        s.setScene(sc);
        Fensterlage.merken(s, "video");
        s.show();
        spieler.play();
    }

    private static Path auspacken(String ressource) throws IOException {
        Path ziel = Einstellungen.cache().resolve("video").resolve(Path.of(ressource).getFileName().toString());
        Files.createDirectories(ziel.getParent());
        try (InputStream in = VideoFenster.class.getResourceAsStream(ressource)) {
            if (in == null) {
                throw new IOException(ressource);
            }
            Files.copy(in, ziel, StandardCopyOption.REPLACE_EXISTING);
        }
        return ziel;
    }
}
