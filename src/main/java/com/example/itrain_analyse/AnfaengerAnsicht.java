package com.example.itrain_analyse;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

/**
 * Hauptfenster im Anfänger-Modus (Anwender 28.11.2026): Erklärung, Ordner (Vorgabe, einstellbar), Layout-Datei,
 * Feld für den kopierten Diagnosetext, Prüfen in Runden ohne KI und eine Schrittanzeige mit Fortschritt.
 * Der Zustand (Runde, Diagnosetext, letztes Ergebnis) bleibt erhalten, wenn das Fenster neu aufgebaut wird
 * (z. B. nach dem Wechsel der Sprache).
 */
final class AnfaengerAnsicht {

    /** Ruft der Knopf "Zum Fortgeschrittenen-Modus" auf. */
    interface Umschalter {
        void fortgeschritten();

        /** Bereich "Weitere Prüfungen mit KI". */
        void ki();
    }

    /** Anzahl der Felder in der Rundenleiste; danach empfiehlt das Programm den Wechsel (Anwender 30.11.2026). */
    static final int RUNDEN_LEISTE = 30;

    private static final String[] SCHRITTE = {"anf2.schritt1", "anf2.schritt2", "anf2.schritt3", "anf2.schritt4"};
    private static final String ROT = "#d9534f";
    private static final String GELB = "#e0a800";
    private static final String BLAU = "#4a90d9";

    private final Stage stage;
    private final Umschalter umschalter;
    private final AnfaengerRunde runde = new AnfaengerRunde();
    private String diagnoseText = "";
    private Path gewaehlt;
    private AnfaengerRunde.Ergebnis letztes;
    private final StringBuilder verlauf = new StringBuilder();

    private ComboBox<Path> layout;
    private OrdnerHinweis ordnerHinweis;
    private TextField ordner;
    private TextArea diagnose;
    private Label diagnoseStatus;
    private Button pruefen;
    private HBox schrittLeiste;
    private HBox knopfZeile;
    private Button bisherKnopf;
    private Button loeschenKnopf;
    private VBox ergebnis;
    private TextArea fortschritt;

    private final AnfaengerArchiv archiv = new AnfaengerArchiv(
            Einstellungen.arbeitsordner().resolve("anfaenger").resolve("archiv"));
    private javafx.scene.control.Spinner<Integer> rundeWahl;
    private VBox rundenLeiste;
    private Label rundeHinweis;

    AnfaengerAnsicht(Stage stage, Umschalter umschalter) {
        this.stage = stage;
        this.umschalter = umschalter;
        // Runden über Neustart und Dateiwechsel hinweg fortführen (Anwender 30.11.2026)
        runde.laden(rundenDatei());
    }

    private static Path rundenDatei() {
        return Einstellungen.arbeitsordner().resolve("anfaenger").resolve("runden.properties");
    }

    private void rundenSpeichern() {
        try {
            runde.speichern(rundenDatei());
        } catch (IOException ex) {
            melde("⚠ " + I18n.t("status.fehler", String.valueOf(ex.getMessage())));
        }
    }

    /** True, wenn schon Runden durchgeführt oder gespeichert sind (Frage "Neu" oder "Fortsetzen"). */
    boolean hatVerlauf() {
        return runde.runde() > 0 || !archiv.liste().isEmpty();
    }

    /** Zuletzt durchgeführte Runde. */
    int letzteRunde() {
        return runde.runde();
    }

    /**
     * "Neu beginnen" von der Startseite: gespeicherte Runden nach {@code anfaenger/archiv-alt/<Zeit>} verschieben
     * (nicht löschen, Anwender 04.12.2026) und die Runden auf 0 setzen.
     */
    void neuStart() {
        try {
            int n = archiv.verschieben(Einstellungen.arbeitsordner().resolve("anfaenger").resolve("archiv-alt")
                    .resolve(new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new java.util.Date())));
            if (n > 0) {
                melde("✔ " + I18n.t("anf2.archiv.verschoben", n));
            }
        } catch (IOException ex) {
            melde("✖ " + I18n.t("status.fehler", String.valueOf(ex.getMessage())));
        }
        neuBeginnen();
    }

    /** Baut die Ansicht (neu). */
    Node knoten() {
        Label einf = absatz(I18n.t("anf2.einfuehrung"));
        Button anleitung = Oberflaeche.farbe(new Button(I18n.t("anf2.knopf.anleitung")), Oberflaeche.ORANGE);
        anleitung.setOnAction(e -> HilfeDialoge.anfaenger(stage));
        Label titel = ueberschrift(I18n.t("anf2.titel"), 17);
        Region luft = new Region();
        HBox.setHgrow(luft, Priority.ALWAYS);
        HBox kopf = new HBox(10, titel, luft, anleitung);
        kopf.setAlignment(Pos.CENTER_LEFT);

        schrittLeiste = new HBox(6);
        schrittLeiste.setAlignment(Pos.CENTER_LEFT);

        // Ordner (Vorgabe aus den Voreinstellungen, hier änderbar)
        ordner = new TextField(String.valueOf(Einstellungen.layoutOrdner()));
        ordner.setEditable(false);
        Button ordnerAendern = Oberflaeche.farbe(new Button(I18n.t("anf2.knopf.ordner")), Oberflaeche.LILA);
        ordnerAendern.setOnAction(e -> ordnerWaehlen());

        layout = new ComboBox<>();
        layout.setMaxWidth(Double.MAX_VALUE);
        layout.setCellFactory(lv -> new Zelle());
        layout.setButtonCell(new Zelle());
        Button andere = Oberflaeche.farbe(new Button(I18n.t("knopf.andere")), Oberflaeche.LILA);
        andere.setOnAction(e -> dateiWaehlen());

        ordnerHinweis = new OrdnerHinweis(this::layoutsLaden);

        diagnose = new TextArea(diagnoseText);
        diagnose.setPrefRowCount(6);
        diagnose.setWrapText(false);
        diagnose.setPromptText(I18n.t("anf2.diagnose.leer"));
        diagnose.setStyle("-fx-font-family: 'monospaced'; -fx-font-size: 11px;");
        Button einfuegen = Oberflaeche.farbe(new Button(I18n.t("anf2.knopf.einfuegen")), Oberflaeche.BLAU);
        einfuegen.setOnAction(e -> {
            String s = Clipboard.getSystemClipboard().getString();
            if (s != null) {
                diagnose.setText(s);
            }
        });
        Button leeren = Oberflaeche.farbe(new Button(I18n.t("anf2.knopf.leeren")), Oberflaeche.ROSA);
        leeren.setOnAction(e -> diagnose.clear());
        // Lehrvideo "So kopieren Sie die Diagnose", jederzeit abrufbar (Anwender 30.11.2026)
        Button video = Oberflaeche.farbe(new Button("🎬 " + I18n.t("anf2.knopf.video")), Oberflaeche.ORANGE);
        video.setOnAction(e -> VideoFenster.diagnose(stage));
        VBox diagnoseKnoepfe = new VBox(6, einfuegen, leeren, video);
        einfuegen.setMaxWidth(Double.MAX_VALUE);
        leeren.setMaxWidth(Double.MAX_VALUE);
        video.setMaxWidth(Double.MAX_VALUE);
        diagnoseStatus = new Label();
        diagnoseStatus.setWrapText(true);
        diagnoseStatus.setStyle("-fx-font-size: 11px;");

        pruefen = Oberflaeche.farbe(new Button(), Oberflaeche.GRUEN);
        pruefen.setStyle(pruefen.getStyle() + " -fx-font-size: 15px; -fx-font-weight: bold; -fx-padding: 8 18;");
        pruefen.setDefaultButton(true);
        pruefen.setOnAction(e -> pruefen());
        Button neu = Oberflaeche.farbe(new Button(I18n.t("anf2.knopf.neu")), Oberflaeche.TUERKIS);
        neu.setOnAction(e -> neuBeginnen());
        // Welche Runde durchgeführt wird, wählt der Anwender selbst (Anwender 30.11.2026: Datei umbenannt,
        // Programm zeigt Runde 3, gemeint ist aber Runde 2). Vorgabe ist die nächste Runde.
        rundeWahl = new javafx.scene.control.Spinner<>(1, runde.runde() + 1, runde.runde() + 1);
        rundeWahl.setPrefWidth(80);
        rundeWahl.valueProperty().addListener((o, alt, n) -> knopfText());
        rundeHinweis = new Label();
        rundeHinweis.setWrapText(true);
        rundeHinweis.setStyle("-fx-font-size: 11px;");
        Label ohneKi = absatz(I18n.t("anf2.ohneKi"));
        ohneKi.setStyle("-fx-font-size: 11px; -fx-font-style: italic;");

        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        ColumnConstraints c0 = new ColumnConstraints();
        c0.setMinWidth(Region.USE_PREF_SIZE);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        g.getColumnConstraints().addAll(c0, c1, new ColumnConstraints());
        g.addRow(0, new Label(I18n.t("anf2.feld.ordner")), ordner, ordnerAendern);
        g.addRow(1, new Label(I18n.t("anf2.feld.layout")), layout, andere);
        g.add(ordnerHinweis, 1, 2, 2, 1);
        Label dl = new Label(I18n.t("anf2.feld.diagnose"));
        GridPane.setValignment(dl, javafx.geometry.VPos.TOP);
        g.addRow(3, dl, diagnose, diagnoseKnoepfe);
        g.add(diagnoseStatus, 1, 4, 2, 1);
        // Bisherige Runden im eigenen Fenster, rechts daneben das Löschen der gespeicherten Inhalte (Anwender 30.11.2026);
        // beide stehen hinter "Analyse anzeigen", getrennt durch senkrechte 3D-Striche
        bisherKnopf = Oberflaeche.farbe(new Button(I18n.t("anf2.knopf.bisher")), Oberflaeche.BLAU);
        bisherKnopf.setOnAction(e -> bisherigeRunden());
        loeschenKnopf = Oberflaeche.farbe(new Button(I18n.t("anf2.knopf.loeschen")), Oberflaeche.ROSA);
        loeschenKnopf.setOnAction(e -> inhalteLoeschen());
        knopfZeile = new HBox(10);
        knopfZeile.setAlignment(Pos.CENTER_LEFT);
        knopfZeileSetzen(null);
        HBox start = new HBox(10, new Label(I18n.t("anf2.feld.runde")), rundeWahl, pruefen, neu);
        start.setAlignment(Pos.CENTER_LEFT);
        g.add(start, 1, 5, 2, 1);
        g.add(rundeHinweis, 1, 6, 2, 1);
        g.add(ohneKi, 1, 7, 2, 1);

        ergebnis = new VBox(8);
        rundenLeiste = new VBox(6);
        VBox formular = new VBox(10, kopf, schrittLeiste, einf, Oberflaeche.linie3d(), g,
                Oberflaeche.linie3d(), ergebnis, knopfZeile, rundenLeiste);
        formular.setPadding(new Insets(12, 12, 12, 12));
        ScrollPane rollen = new ScrollPane(formular);
        rollen.setFitToWidth(true);
        rollen.setStyle("-fx-background-color: transparent; -fx-background-insets: 0;");

        // Ohne Fortschrittsfeld (Anwender 04.12.2026); Meldungen sammelt nur noch der Verlauf.
        fortschritt = null;
        Node mitte = rollen;

        // Werte und Beobachter
        layoutsLaden();
        layout.valueProperty().addListener((o, alt, neuWert) -> {
            if (neuWert != null && !neuWert.equals(gewaehlt)) {
                gewaehlt = neuWert;
                Einstellungen.set(Einstellungen.LETZTES_LAYOUT, neuWert.toString());
                melde("✔ " + I18n.t("anf2.log.layout", neuWert.getFileName()));
                if (runde.runde() > 0) {
                    melde("ℹ " + I18n.t("anf2.log.weiter", runde.runde() + 1));
                }
            }
            schritteZeigen();
        });
        diagnose.textProperty().addListener((o, alt, neuWert) -> {
            diagnoseText = neuWert;
            diagnoseAuswerten();
        });
        diagnoseAuswerten();
        if (verlauf.length() == 0 && layout.getValue() != null) {
            melde("✔ " + I18n.t("anf2.log.layout", layout.getValue().getFileName()));
        }
        if (letztes != null) {
            ergebnisZeigen(letztes);
        }
        knopfText();
        schritteZeigen();
        return mitte;
    }

    // ---------------------------------------------------------------- Dateien

    private void layoutsLaden() {
        Path vorher = gewaehlt != null ? gewaehlt : Einstellungen.pfad(Einstellungen.LETZTES_LAYOUT, "");
        List<Path> liste = Layouts.liste(Einstellungen.layoutOrdner());
        layout.getItems().setAll(liste);
        ordnerHinweis.aktualisieren();
        if (vorher != null && Files.isRegularFile(vorher)) {
            if (!layout.getItems().contains(vorher)) {
                layout.getItems().add(0, vorher);
            }
            gewaehlt = vorher;
            layout.setValue(vorher);
        } else if (!liste.isEmpty()) {
            gewaehlt = liste.get(0);
            layout.setValue(liste.get(0));
        }
    }

    private void ordnerWaehlen() {
        DirectoryChooser dc = new DirectoryChooser();
        Path o = Einstellungen.layoutOrdner();
        if (o != null && Files.isDirectory(o)) {
            dc.setInitialDirectory(o.toFile());
        }
        File f = dc.showDialog(stage);
        if (f != null) {
            Einstellungen.set(Einstellungen.LAYOUT_ORDNER, f.getPath());
            ordner.setText(f.getPath());
            melde("✔ " + I18n.t("anf2.log.ordner", f.getPath()));
            layoutsLaden();
        }
    }

    private void dateiWaehlen() {
        FileChooser fc = new FileChooser();
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("iTrain-Layout", "*.tcdz", "*.tcd"));
        Path o = layout.getValue() != null ? layout.getValue().getParent() : Einstellungen.layoutOrdner();
        if (o != null && Files.isDirectory(o)) {
            fc.setInitialDirectory(o.toFile());
        }
        File f = fc.showOpenDialog(stage);
        if (f != null) {
            Path p = f.toPath();
            if (!layout.getItems().contains(p)) {
                layout.getItems().add(0, p);
            }
            layout.setValue(p);
        }
    }

    /** Dateiname und Änderungsdatum. */
    private static final class Zelle extends ListCell<Path> {
        private final SimpleDateFormat f = new SimpleDateFormat("dd.MM.yyyy HH:mm");

        @Override
        protected void updateItem(Path p, boolean leer) {
            super.updateItem(p, leer);
            if (leer || p == null) {
                setText(null);
                return;
            }
            String datum;
            try {
                datum = f.format(new Date(Files.getLastModifiedTime(p).toMillis()));
            } catch (IOException ex) {
                datum = "";
            }
            setText(p.getFileName() + "   (" + datum + ")");
        }
    }

    // ---------------------------------------------------------------- Diagnose und Prüfung

    private void diagnoseAuswerten() {
        List<DiagnoseText.Meldung> m = DiagnoseText.lies(diagnoseText);
        if (diagnoseText.isBlank()) {
            diagnoseStatus.setText(I18n.t("anf2.diagnose.status.leer"));
        } else if (m.isEmpty()) {
            diagnoseStatus.setText("⚠ " + I18n.t("anf2.diagnose.status.unbekannt"));
        } else {
            long unbekannt = m.stream().filter(x -> x.art() == DiagnoseText.Art.SONSTIGE).count();
            diagnoseStatus.setText("✔ " + I18n.t("anf2.diagnose.status.ok", m.size(),
                    DiagnoseText.anzahl(m, DiagnoseText.Stufe.FEHLER),
                    DiagnoseText.anzahl(m, DiagnoseText.Stufe.WARNUNG),
                    DiagnoseText.anzahl(m, DiagnoseText.Stufe.INFO))
                    + (unbekannt > 0 ? " " + I18n.t("anf2.diagnose.status.sonstige", unbekannt) : ""));
        }
        schritteZeigen();
    }

    /**
     * Rundenleiste unter "Analyse anzeigen": 30 Felder mit den Nummern 1–30, durchgeführte Runden grün, die übrigen
     * grau. Mehr als 30 Runden werden als "+n" daneben gezählt.
     */
    private void rundenLeisteZeigen() {
        if (rundenLeiste == null) {
            return;
        }
        int fertig = runde.runde();
        javafx.scene.layout.TilePane felder = new javafx.scene.layout.TilePane(3, 3);
        felder.setPrefColumns(RUNDEN_LEISTE);
        felder.setPrefTileWidth(24);
        felder.setPrefTileHeight(24);
        for (int i = 1; i <= RUNDEN_LEISTE; i++) {
            Label f = new Label(String.valueOf(i));
            f.setAlignment(Pos.CENTER);
            f.setMinSize(24, 24);
            f.setPrefSize(24, 24);
            boolean erledigt = i <= fertig;
            f.setStyle("-fx-font-size: 10px; -fx-background-radius: 3; -fx-border-radius: 3;"
                    + (erledigt
                            ? " -fx-background-color: #8fd19e; -fx-text-fill: #1f2328; -fx-font-weight: bold;"
                              + " -fx-border-color: #5cb85c;"
                            : " -fx-background-color: derive(-fx-background, -10%); -fx-text-fill: derive(-fx-text-base-color, 40%);"
                              + " -fx-border-color: derive(-fx-background, -20%);"));
            javafx.scene.control.Tooltip.install(f, new javafx.scene.control.Tooltip(
                    I18n.t(erledigt ? "anf2.leiste.erledigt" : "anf2.leiste.offen", i)));
            felder.getChildren().add(f);
        }
        Label titel = ueberschrift(I18n.t("anf2.leiste.titel", Math.min(fertig, RUNDEN_LEISTE), RUNDEN_LEISTE)
                + (fertig > RUNDEN_LEISTE ? "  (+" + (fertig - RUNDEN_LEISTE) + ")" : ""), 12);
        rundenLeiste.getChildren().setAll(titel, felder);
    }

    /**
     * Nach der 30. Runde (Anwender 30.11.2026): Hinweis, dass das Projekt über den Anfang hinaus ist, mit der Wahl
     * zwischen Fortgeschrittenem Modus, Prüfung mit KI und Weitermachen.
     */
    private void nachDreissigRunden() {
        javafx.scene.control.ButtonType fort = new javafx.scene.control.ButtonType(
                I18n.t("bereich.fortgeschritten"), javafx.scene.control.ButtonBar.ButtonData.YES);
        javafx.scene.control.ButtonType ki = new javafx.scene.control.ButtonType(
                I18n.t("bereich.ki"), javafx.scene.control.ButtonBar.ButtonData.NO);
        javafx.scene.control.ButtonType bleiben = new javafx.scene.control.ButtonType(
                I18n.t("anf2.dreissig.bleiben"), javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
        javafx.scene.control.Alert a = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION,
                I18n.t("anf2.dreissig.text", RUNDEN_LEISTE), fort, ki, bleiben);
        a.initOwner(stage);
        a.setTitle(I18n.t("anf2.dreissig.titel", RUNDEN_LEISTE));
        a.setHeaderText(I18n.t("anf2.dreissig.titel", RUNDEN_LEISTE));
        a.getDialogPane().setMinWidth(560);
        Farben.anwenden(a);
        javafx.scene.control.ButtonType w = a.showAndWait().orElse(bleiben);
        if (w == fort) {
            umschalter.fortgeschritten();
        } else if (w == ki) {
            umschalter.ki();
        }
    }

    private void knopfText() {
        rundenLeisteZeigen();
        int naechste = runde.runde() + 1;
        if (rundeWahl != null) {
            javafx.scene.control.SpinnerValueFactory.IntegerSpinnerValueFactory f =
                    (javafx.scene.control.SpinnerValueFactory.IntegerSpinnerValueFactory) rundeWahl.getValueFactory();
            if (f.getMax() != naechste) {
                f.setMax(naechste);
                f.setValue(naechste);
            }
        }
        int gewaehlt = rundeWahl == null ? naechste : rundeWahl.getValue();
        // "Durchführen" führt die bei "Runde" gewählte Runde durch, auch dieselbe noch einmal (Anwender 30.11.2026)
        pruefen.setText("▶  " + I18n.t("anf2.knopf.durchfuehren"));
        if (rundeHinweis != null) {
            rundeHinweis.setText(gewaehlt >= naechste ? "" : "⚠ " + (gewaehlt == 1 ? I18n.t("anf2.runde.neu1")
                    : I18n.t("anf2.runde.zurueck", gewaehlt, gewaehlt - 1)));
        }
    }

    private void neuBeginnen() {
        runde.zuruecksetzen();
        rundenSpeichern();
        melde("✔ " + I18n.t("anf2.log.neu"));
        letztes = null;
        if (ergebnis == null) {
            // Noch keine Ansicht gebaut (Aufruf von der Startseite): sie entsteht gleich neu.
            return;
        }
        ergebnis.getChildren().clear();
        knopfZeileSetzen(null);
        knopfText();
        schritteZeigen();
    }

    private void pruefen() {
        Path p = layout.getValue();
        if (p == null || !Files.isRegularFile(p)) {
            melde("✖ " + I18n.t("anf2.log.keineDatei"));
            return;
        }
        String d = diagnoseText;
        int gewaehlt = rundeWahl.getValue();
        if (gewaehlt <= runde.runde()) {
            runde.zurueckAuf(gewaehlt);
            melde("ℹ " + I18n.t("anf2.log.zurueck", gewaehlt));
        }
        pruefen.setDisable(true);
        melde("… " + I18n.t("anf2.log.pruefe", p.getFileName()));
        Task<AnfaengerRunde.Ergebnis> t = new Task<>() {
            @Override
            protected AnfaengerRunde.Ergebnis call() throws IOException {
                return runde.naechste(p, d, Einstellungen.arbeitsordner());
            }
        };
        t.setOnSucceeded(e -> {
            pruefen.setDisable(false);
            letztes = t.getValue();
            rundenSpeichern();
            try {
                archiv.speichern(letztes);
            } catch (IOException ex) {
                melde("⚠ " + I18n.t("status.fehler", String.valueOf(ex.getMessage())));
            }
            melde("✔ " + I18n.t("anf2.log.runde", letztes.runde(), letztes.punkte().size(), letztes.offen()));
            ergebnisZeigen(letztes);
            knopfText();
            schritteZeigen();
            analyseFenster(letztes);
            if (letztes.runde() == RUNDEN_LEISTE) {
                javafx.application.Platform.runLater(this::nachDreissigRunden);
            }
        });
        t.setOnFailed(e -> {
            pruefen.setDisable(false);
            Throwable ex = t.getException();
            melde("✖ " + I18n.t("status.fehler", ex == null ? "?" : String.valueOf(ex.getMessage())));
        });
        Thread th = new Thread(t, "anfaenger");
        th.setDaemon(true);
        th.start();
    }

    // ---------------------------------------------------------------- Ergebnis

    /** "1 Punkt" oder "n Punkte". */
    private static String punkte(int n) {
        return n == 1 ? I18n.t("anf2.einPunkt") : I18n.t("anf2.nPunkte", n);
    }

    /**
     * Nach "Durchführen" (Anwender 30.11.2026): die Analyse der Runde im eigenen Fenster, unten links "Drucken",
     * rechts "Schließen". Im Hauptfenster bleibt eine kurze Zusammenfassung mit "Analyse anzeigen".
     */
    private void ergebnisZeigen(AnfaengerRunde.Ergebnis r) {
        ergebnis.getChildren().clear();
        ergebnis.getChildren().add(ueberschrift(I18n.t("anf2.runde.titel", r.runde()), 16));
        String kurz = r.punkte().isEmpty() ? "✔ " + I18n.t("anf2.allesErledigt")
                : I18n.t("anf2.runde.kurz", punkte(r.punkte().size()), r.offen());
        Button zeigen = Oberflaeche.farbe(new Button(I18n.t("anf2.knopf.analyse")), Oberflaeche.BLAU);
        zeigen.setOnAction(e -> analyseFenster(r));
        ergebnis.getChildren().add(absatz(kurz));
        knopfZeileSetzen(zeigen);
    }

    /** Knopfzeile unter dem Rundenergebnis: [Analyse anzeigen] | Bisherige Runden | Bisherige Inhalte löschen. */
    private void knopfZeileSetzen(Button zeigen) {
        if (zeigen == null) {
            knopfZeile.getChildren().setAll(bisherKnopf, Oberflaeche.strich3d(), loeschenKnopf);
        } else {
            knopfZeile.getChildren().setAll(zeigen, Oberflaeche.strich3d(), bisherKnopf, Oberflaeche.strich3d(),
                    loeschenKnopf);
            Oberflaeche.pastell(zeigen, Oberflaeche.vorgabe(zeigen));
        }
    }

    private void analyseFenster(AnfaengerRunde.Ergebnis r) {
        VBox inhalt = new VBox(8);
        inhalt.setPadding(new Insets(12));
        inhaltZeigen(r, inhalt, true);
        ScrollPane rollen = new ScrollPane(inhalt);
        rollen.setFitToWidth(true);
        Stage f = new Stage();
        f.initOwner(stage);
        f.setTitle(I18n.t("anf2.runde.titel", r.runde()) + " – " + r.datei());
        Button drucken = Oberflaeche.farbe(new Button(I18n.t("anf2.knopf.drucken")), Oberflaeche.BLAU);
        drucken.setOnAction(e -> drucken(r, f));
        Button zu = Oberflaeche.farbe(new Button(I18n.t("knopf.schliessen")), Oberflaeche.ROSA);
        zu.setOnAction(e -> f.close());
        Region luft = new Region();
        HBox.setHgrow(luft, Priority.ALWAYS);
        HBox unten = new HBox(8, drucken, luft, zu);
        unten.setPadding(new Insets(8, 12, 10, 12));
        javafx.scene.layout.BorderPane bp = new javafx.scene.layout.BorderPane(rollen);
        bp.setBottom(unten);
        javafx.scene.Scene sc = new javafx.scene.Scene(bp, 820, 720);
        Farben.anwenden(sc);
        f.setScene(sc);
        Fensterlage.merken(f, "anfaenger.runde");
        f.show();
    }

    /**
     * Druckt den Inhalt einer Runde. Die Bausteine werden hell (ohne dunkles Farbschema) in Druckbreite gesetzt und
     * auf Seiten verteilt; ein Baustein wird nicht über zwei Seiten getrennt.
     */
    private void drucken(AnfaengerRunde.Ergebnis r, javafx.stage.Window owner) {
        javafx.print.PrinterJob job = javafx.print.PrinterJob.createPrinterJob();
        if (job == null) {
            Oberflaeche.hinweis(owner, I18n.t("anf2.druck.keinDrucker"));
            return;
        }
        if (!job.showPrintDialog(owner)) {
            job.cancelJob();
            return;
        }
        javafx.print.PageLayout pl = job.getJobSettings().getPageLayout();
        double breite = pl.getPrintableWidth();
        double hoehe = pl.getPrintableHeight();
        VBox alles = new VBox(8);
        alles.getChildren().add(absatz("iTrain-Analyse · " + I18n.t("bereich.anfaenger") + " · " + r.datei()));
        VBox teil = new VBox(8);
        inhaltZeigen(r, teil, false);
        alles.getChildren().addAll(teil.getChildren());
        alles.setPrefWidth(breite);
        alles.setMaxWidth(breite);
        alles.setStyle("-fx-background-color: white; -fx-font-size: 10px;");
        javafx.scene.Scene messen = new javafx.scene.Scene(new javafx.scene.Group(alles));
        alles.applyCss();
        alles.layout();
        List<List<Node>> seiten = new java.util.ArrayList<>();
        List<Node> seite = new java.util.ArrayList<>();
        double h = 0;
        for (Node n : List.copyOf(alles.getChildren())) {
            double nh = n.getLayoutBounds().getHeight() + 8;
            if (!seite.isEmpty() && h + nh > hoehe) {
                seiten.add(seite);
                seite = new java.util.ArrayList<>();
                h = 0;
            }
            seite.add(n);
            h += nh;
        }
        if (!seite.isEmpty()) {
            seiten.add(seite);
        }
        alles.getChildren().clear();
        boolean ok = true;
        for (List<Node> sn : seiten) {
            VBox blatt = new VBox(8);
            blatt.getChildren().addAll(sn);
            blatt.setPrefWidth(breite);
            blatt.setMaxWidth(breite);
            blatt.setStyle("-fx-background-color: white; -fx-font-size: 10px;");
            new javafx.scene.Scene(new javafx.scene.Group(blatt));
            blatt.applyCss();
            blatt.layout();
            ok &= job.printPage(pl, blatt);
        }
        if (ok) {
            job.endJob();
            melde("✔ " + I18n.t("anf2.druck.ok", r.runde()));
        } else {
            job.cancelJob();
            melde("✖ " + I18n.t("anf2.druck.fehler"));
        }
    }

    /** Inhalt einer Runde in {@code ergebnis}; {@code aktuell=false} für das Fenster "Bisherige Runden". */
    private void inhaltZeigen(AnfaengerRunde.Ergebnis r, VBox ergebnis, boolean aktuell) {
        ergebnis.getChildren().clear();
        ergebnis.getChildren().add(ueberschrift(I18n.t("anf2.runde.titel", r.runde()), 16));
        ergebnis.getChildren().add(absatz(I18n.t("anf2.runde.anlage", r.datei(), r.bloecke(), r.loks(),
                r.aktionen())));
        if (r.zuGross()) {
            Label gross = absatz("⚠ " + I18n.t("anf2.zuGross", r.bloecke(), AnfaengerRunde.GRENZE_BLOECKE));
            if (aktuell) {
                Button wechsel = Oberflaeche.farbe(new Button(I18n.t("anf2.knopf.fortgeschritten")),
                        Oberflaeche.ORANGE);
                wechsel.setOnAction(e -> umschalter.fortgeschritten());
                ergebnis.getChildren().add(karte(GELB, gross, wechsel));
            } else {
                ergebnis.getChildren().add(karte(GELB, gross));
            }
        }
        if (r.diagnoseZeilen() == 0) {
            ergebnis.getChildren().add(absatz("ℹ " + I18n.t("anf2.ohneDiagnose")));
        } else if (r.diagnoseUnveraendert()) {
            ergebnis.getChildren().add(karte(GELB, absatz("⚠ " + I18n.t("anf2.diagnoseAlt"))));
        }
        if (!r.kontrolle().isEmpty()) {
            ergebnis.getChildren().add(ueberschrift(I18n.t("anf2.kontrolle"), 14));
            for (AnfaengerRunde.Kontrolle k : r.kontrolle()) {
                String s = k.erledigt() ? "✔ " + I18n.t("anf2.erledigt", k.titel())
                        : k.jetzt() < k.vorher() ? "◐ " + I18n.t("anf2.teilweise", k.titel(), k.vorher() - k.jetzt(), k.vorher())
                        : "✖ " + I18n.t("anf2.offen", k.titel());
                ergebnis.getChildren().add(absatz(s));
            }
        }
        if (r.punkte().isEmpty()) {
            ergebnis.getChildren().add(karte("#5cb85c", absatz("✔ " + I18n.t("anf2.allesErledigt"))));
            return;
        }
        // Nur noch Informationen übrig: Erfolg melden, die Informationen folgen darunter (Testkreis 11)
        if (r.punkte().stream().allMatch(p -> p.stufe() == AnfaengerRunde.Stufe.INFO)) {
            ergebnis.getChildren().add(karte("#5cb85c", absatz("✔ " + I18n.t("anf2.nurInfos"))));
        }
        ergebnis.getChildren().add(ueberschrift(I18n.t("anf2.punkte", r.punkte().size(), r.offen()), 14));
        int nr = 1;
        for (AnfaengerRunde.Punkt p : r.punkte()) {
            String farbe = switch (p.stufe()) {
                case FEHLER -> ROT;
                case WARNUNG -> GELB;
                case INFO -> BLAU;
            };
            Label t = ueberschrift(nr++ + ". " + p.titel(), 14);
            Label art = new Label(I18n.t("anf2.stufe." + p.stufe().name().toLowerCase(java.util.Locale.ROOT))
                    + " · " + I18n.t(p.ausDiagnose() ? "anf2.quelle.diagnose" : "anf2.quelle.programm"));
            art.setStyle("-fx-font-size: 11px; -fx-text-fill: " + farbe + "; -fx-font-weight: bold;");
            VBox inhalt = new VBox(4, t, art);
            if (!p.befund().isBlank()) {
                inhalt.getChildren().addAll(ueberschrift(I18n.t("anf2.h.befund"), 12), absatz(p.befund()));
            }
            // "So ändern Sie es:" nach einer Leerzeile als eigene Überschrift, die Schritte darunter (Anwender 30.11.2026)
            String[] teile = p.erklaerung().split("\\n\\n(?=" + java.util.regex.Pattern.quote(I18n.t("anf2.h.aendern")) + ")", 2);
            inhalt.getChildren().addAll(ueberschrift(I18n.t("anf2.h.warum"), 12), absatz(teile[0].strip()));
            if (teile.length > 1) {
                String schritte = teile[1].substring(I18n.t("anf2.h.aendern").length()).strip();
                Region abstand = new Region();
                abstand.setMinHeight(8);
                inhalt.getChildren().addAll(abstand, ueberschrift(I18n.t("anf2.h.aendern"), 12), absatz(schritte));
            }
            ergebnis.getChildren().add(karte(farbe, inhalt));
        }
        ergebnis.getChildren().add(ueberschrift(I18n.t("anf2.aufgabe"), 14));
        ergebnis.getChildren().add(absatz(I18n.t("anf2.aufgabe.text")));
    }

    /** Fenster "Bisherige Runden": links die fortlaufende Liste, rechts der vollständige Inhalt der gewählten Runde. */
    private void bisherigeRunden() {
        List<AnfaengerArchiv.Kopf> liste = archiv.liste();
        javafx.scene.control.ListView<AnfaengerArchiv.Kopf> lv = new javafx.scene.control.ListView<>();
        lv.getItems().setAll(liste);
        lv.setCellFactory(x -> new ListCell<>() {
            @Override
            protected void updateItem(AnfaengerArchiv.Kopf k, boolean leer) {
                super.updateItem(k, leer);
                setText(leer || k == null ? null : I18n.t("anf2.archiv.zeile", k.nr(), k.runde(), k.zeit(),
                        k.datei(), punkte(k.gezeigt()), k.offen()));
            }
        });
        lv.setPrefWidth(300);
        VBox inhalt = new VBox(8);
        inhalt.setPadding(new Insets(12));
        ScrollPane rechts = new ScrollPane(inhalt);
        rechts.setFitToWidth(true);
        if (liste.isEmpty()) {
            inhalt.getChildren().add(absatz(I18n.t("anf2.archiv.leer")));
        }
        lv.getSelectionModel().selectedItemProperty().addListener((o, alt, k) -> {
            if (k == null) {
                inhalt.getChildren().clear();
                return;
            }
            AnfaengerRunde.Ergebnis r = archiv.laden(k);
            if (r == null) {
                inhalt.getChildren().setAll(absatz("⚠ " + I18n.t("anf2.archiv.fehlt")));
            } else {
                inhaltZeigen(r, inhalt, false);
                inhalt.getChildren().add(0, absatz(I18n.t("anf2.archiv.kopf", k.nr(), k.zeit())));
            }
            rechts.setVvalue(0);
        });
        SplitPane sp = new SplitPane(lv, rechts);
        sp.setDividerPositions(0.3);
        Stage f = new Stage();
        f.initOwner(stage);
        f.setTitle(I18n.t("anf2.knopf.bisher"));
        javafx.scene.Scene sc = new javafx.scene.Scene(sp, 1050, 700);
        Farben.anwenden(sc);
        f.setScene(sc);
        if (!liste.isEmpty()) {
            lv.getSelectionModel().selectLast();
            lv.scrollTo(liste.size() - 1);
        }
        Fensterlage.merken(f, "anfaenger.bisher");
        f.show();
    }

    /** "Bisherige Inhalte löschen": gespeicherte Runden entfernen, nach Rückfrage. Der Rundenstand bleibt. */
    private void inhalteLoeschen() {
        int n = archiv.liste().size();
        if (n == 0) {
            melde("ℹ " + I18n.t("anf2.archiv.leer"));
            return;
        }
        javafx.scene.control.Alert a = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION,
                I18n.t("anf2.archiv.frage", n), javafx.scene.control.ButtonType.OK,
                javafx.scene.control.ButtonType.CANCEL);
        a.initOwner(stage);
        a.setHeaderText(null);
        a.setTitle(I18n.t("anf2.knopf.loeschen"));
        Farben.anwenden(a);
        if (a.showAndWait().orElse(javafx.scene.control.ButtonType.CANCEL) != javafx.scene.control.ButtonType.OK) {
            return;
        }
        try {
            melde("✔ " + I18n.t("anf2.archiv.geloescht", archiv.loeschen()));
        } catch (IOException ex) {
            melde("✖ " + I18n.t("status.fehler", String.valueOf(ex.getMessage())));
        }
    }

    private static VBox karte(String farbe, Node... kinder) {
        VBox v = new VBox(6, kinder);
        v.setStyle("-fx-border-color: transparent transparent transparent " + farbe + ";"
                + " -fx-border-width: 0 0 0 5; -fx-padding: 6 10 6 10;"
                + " -fx-background-color: derive(-fx-background, 4%); -fx-background-radius: 4;");
        return v;
    }

    // ---------------------------------------------------------------- Schritte und Fortschritt

    /** Erledigte Schritte mit Haken, der aktuelle hervorgehoben, die übrigen blass. */
    /** Aktueller Schritt in der Schrittleiste: deutlich orange. */
    private static final String SCHRITT_AKTUELL = "#ffc46b";
    private static final String SCHRITT_AKTUELL_RAND = "#e89a2c";

    private void schritteZeigen() {
        if (schrittLeiste == null || layout == null) {
            return;
        }
        boolean[] fertig = {
            layout.getValue() != null,
            !DiagnoseText.lies(diagnoseText).isEmpty(),
            runde.runde() > 0,
            letztes != null && letztes.punkte().isEmpty()};
        int aktuell = 0;
        while (aktuell < fertig.length && fertig[aktuell]) {
            aktuell++;
        }
        // Die Diagnose ist empfohlen, aber nicht Pflicht: nach einer Prüfung ohne Diagnose geht es mit Schritt 4 weiter.
        if (runde.runde() > 0 && aktuell < 3) {
            aktuell = 3;
        }
        schrittLeiste.getChildren().clear();
        for (int i = 0; i < SCHRITTE.length; i++) {
            // Schritt 2 ohne Diagnose, aber schon geprüft: übersprungen, mit "–" statt Nummer (Anwender 30.11.2026)
            boolean uebersprungen = !fertig[i] && i < aktuell;
            String zeichen = fertig[i] ? "✔" : uebersprungen ? "–" : String.valueOf(i + 1);
            Label l = new Label(zeichen + "  " + I18n.t(SCHRITTE[i]));
            String stil = "-fx-padding: 4 11; -fx-background-radius: 14; -fx-border-radius: 14; -fx-border-width: 1;"
                    + " -fx-border-color: transparent; -fx-font-size: 12px;";
            if (i == aktuell) {
                // kräftigeres Orange als der Pastellton der Knöpfe: der helle Ton wirkte auf manchen Bildschirmen rosa
                stil += " -fx-background-color: " + SCHRITT_AKTUELL + "; -fx-border-color: " + SCHRITT_AKTUELL_RAND + ";"
                        + " -fx-text-fill: #1f2328; -fx-font-weight: bold;";
            } else if (uebersprungen) {
                stil += " -fx-background-color: derive(-fx-background, -6%); -fx-opacity: 0.75; -fx-font-style: italic;";
                javafx.scene.control.Tooltip.install(l, new javafx.scene.control.Tooltip(I18n.t("anf2.schritt.uebersprungen")));
            } else if (fertig[i]) {
                stil += " -fx-background-color: " + Oberflaeche.GRUEN + "; -fx-text-fill: #1f2328;";
            } else {
                stil += " -fx-background-color: derive(-fx-background, -6%); -fx-opacity: 0.75;";
            }
            l.setStyle(stil);
            schrittLeiste.getChildren().add(l);
            if (i < SCHRITTE.length - 1) {
                schrittLeiste.getChildren().add(new Label("→"));
            }
        }
    }

    private void melde(String text) {
        verlauf.append(text).append('\n');
        if (fortschritt != null) {
            Platform.runLater(() -> fortschritt.appendText(text + "\n"));
        }
    }

    // ---------------------------------------------------------------- Bausteine

    private static Label ueberschrift(String text, int groesse) {
        Label l = new Label(text);
        l.setWrapText(true);
        l.setStyle("-fx-font-weight: bold; -fx-font-size: " + groesse + "px;");
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }

    private static Label absatz(String text) {
        Label l = new Label(text);
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }
}
