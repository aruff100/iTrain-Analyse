package com.example.itrain_analyse;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;

/** Einstellungen > Voreinstellungen: Pfade, Arbeitsverzeichnis, Farben, Sprache. */
public final class VoreinstellungenDialog {

    /**
     * Beim Programmstart "Ansichten" > "Aktualisieren" ausführen: Programm, Prompts, Zusatzdateien und Handbuch auf
     * neue Fassungen prüfen und die Dokumente bereitlegen (Anwender 04.12.2026); Vorgabe ja, braucht Internet.
     */
    static final String AUTO_AKTUALISIEREN = "autoAktualisieren";


    private VoreinstellungenDialog() {
    }

    /** @return {@code true}, wenn mit OK geschlossen (dann sind die Werte gespeichert). */
    public static boolean zeige(Stage owner) {
        ToggleGroup quelle = new ToggleGroup();
        RadioButton server = new RadioButton(I18n.t("vor.promptServer"));
        RadioButton ordner = new RadioButton(I18n.t("vor.promptOrdner"));
        server.setToggleGroup(quelle);
        ordner.setToggleGroup(quelle);
        (Einstellungen.promptVomServer() ? server : ordner).setSelected(true);
        TextField promptAdresse = feld(Einstellungen.promptAdresse());
        TextField promptOrdner = feld(Einstellungen.get(Einstellungen.PROMPT_ORDNER, ""));
        TextField layouts = feld(Einstellungen.get(Einstellungen.LAYOUT_ORDNER, Einstellungen.standardLayoutOrdner()));
        Path docsGefunden = Einstellungen.docsOrdner();
        TextField docs = feld(docsGefunden == null ? "" : docsGefunden.toString());
        TextField adresse = feld(Einstellungen.handbuchAdresse());
        ComboBox<HandbuchSprache> hbSprache = new ComboBox<>();
        hbSprache.getItems().setAll(HandbuchSprache.values());
        hbSprache.setValue(HandbuchSprache.aus(Einstellungen.get(Einstellungen.HANDBUCH_SPRACHE, "")));
        TextField arbeit = feld(Einstellungen.arbeitsordner().toString());
        javafx.scene.control.CheckBox auto = new javafx.scene.control.CheckBox(I18n.t("vor.autoAktualisieren"));
        auto.setSelected(Einstellungen.getBool(AUTO_AKTUALISIEREN, true));
        javafx.scene.control.CheckBox auszug = new javafx.scene.control.CheckBox(I18n.t("vor.handbuchAuszug"));
        auszug.setSelected(Einstellungen.getBool(Einstellungen.HANDBUCH_AUSZUG, true));
        promptAdresse.disableProperty().bind(ordner.selectedProperty());
        promptOrdner.disableProperty().bind(server.selectedProperty());

        GridPane pfade = raster();
        int z = 0;
        pfade.add(new Label(I18n.t("vor.promptQuelle")), 0, z);
        pfade.add(new HBox(16, server, ordner), 1, z++, 2, 1);
        pfade.addRow(z++, new Label(I18n.t("vor.promptAdresse")), promptAdresse);
        pfade.addRow(z++, new Label(I18n.t("vor.promptOrdnerFeld")), promptOrdner, waehlen(owner, promptOrdner));
        pfade.add(auto, 1, z++, 2, 1);
        pfade.add(hinweis(I18n.t("vor.autoAktualisierenHinweis"), 520), 1, z++, 2, 1);
        pfade.add(Oberflaeche.linie3d(), 0, z++, 3, 1);
        pfade.addRow(z++, new Label(I18n.t("vor.layouts")), layouts, waehlen(owner, layouts));
        pfade.addRow(z++, new Label(I18n.t("vor.docs")), docs, waehlen(owner, docs));
        pfade.add(Oberflaeche.linie3d(), 0, z++, 3, 1);
        pfade.addRow(z++, new Label(I18n.t("vor.handbuchAdresse")), adresse);
        pfade.addRow(z++, new Label(I18n.t("vor.handbuchSprache")), hbSprache);
        pfade.add(hinweis(I18n.t("vor.handbuchHinweis"), 720), 0, z++, 3, 1);
        pfade.add(auszug, 1, z++, 2, 1);
        pfade.add(hinweis(I18n.t("vor.handbuchAuszugHinweis"), 520), 1, z, 2, 1);

        GridPane arbeitsTab = raster();
        arbeitsTab.addRow(0, new Label(I18n.t("vor.arbeitsordner")), arbeit, waehlen(owner, arbeit));
        arbeitsTab.add(hinweis(I18n.t("vor.arbeitsordnerHinweis"), 720), 0, 1, 3, 1);
        javafx.scene.control.CheckBox vlHinweis = new javafx.scene.control.CheckBox(Tr.t("Hinweistext in der "
                + "Verkehrsleitung anzeigen („Zum Anzeigen der Parameter auf einen Block drücken“)", "Show hint in "
                + "traffic control (“Click a block to show its parameters”)"));
        vlHinweis.setSelected(Einstellungen.getBool(Einstellungen.VL_HINWEIS, true));
        // Anwender 19.12.2026: eigene Karteikarte „Parameter“ mit Hinweistext und Varianz
        GridPane parameterTab = raster();
        parameterTab.add(vlHinweis, 0, 0, 3, 1);
        // Anwender 19.12.2026: Einmessen nur nach Freigabe, Hinweis vor dem ersten Einmessen wieder einschaltbar
        javafx.scene.control.CheckBox einmessen = new javafx.scene.control.CheckBox(Tr.t("Einmessen ermöglichen "
                + "(Knopf „Auf der Anlage nachmessen“ in der Blockprüfung)", "Enable measuring (button "
                + "“Measure on the layout” in the block check)"));
        einmessen.setSelected(Einstellungen.getBool(Einstellungen.EINMESSEN, false));
        javafx.scene.control.CheckBox einmessHinweis = new javafx.scene.control.CheckBox(Tr.t("Hinweis vor dem "
                + "Einmessen anzeigen („iTrain-Datei vorher speichern und neu laden“)", "Show hint before measuring "
                + "(“save the iTrain file first and reload it”)"));
        einmessHinweis.setSelected(Einstellungen.getBool(Einstellungen.EINMESS_HINWEIS, true));
        javafx.scene.control.CheckBox blockHinweis = new javafx.scene.control.CheckBox(Tr.t("Anmerkung beim Öffnen der "
                + "Blockberechnung noch einmal anzeigen", "Show the note when opening the block calculation once more"));
        blockHinweis.setSelected(Einstellungen.getBool(Einstellungen.BLOCK_HINWEIS, true));
        parameterTab.add(blockHinweis, 0, 6, 3, 1);
        parameterTab.add(einmessen, 0, 4, 3, 1);
        parameterTab.add(einmessHinweis, 0, 5, 3, 1);
        // Varianz der Halteposition (Anwender 15.12. und 19.12.2026): 2, 3, 4, 5, 8, 10 oder 20 %, Vorgabe 10 %
        ComboBox<String> varianz = new ComboBox<>();
        for (int p : Einstellungen.VARIANZ_STUFEN) {
            varianz.getItems().add(p + " %");
        }
        varianz.setValue(Einstellungen.varianzProzent() + " %");
        parameterTab.addRow(2, new Label(Tr.t("Varianz (Halteposition und Bremsweg)",
                "Variance (stop position and braking distance)")), varianz);
        parameterTab.add(hinweis(Tr.t("Anteil der Strecke seit dem letzten Rückmelder, um den der Zug vor oder hinter der "
                + "Stopp-Position halten kann (gelber Bereich in der Blockprüfung, Befund „Durchrutschweg“). Derselbe Wert gilt für den "
                + "gerechneten Bremsweg: Fehlt beim Halt aus der Bremsgeschwindigkeit höchstens "
                + "dieser Anteil, ist der Block orange, sonst rot.",
                "Share of the distance since the last feedback by which the train may stop before or behind the stop "
                + "position (yellow area in the block check, finding “overrun distance”). The same value applies to the "
                + "calculated braking distance: if at most this share is missing for the stop from the brake speed, "
                + "the block is orange, otherwise red."), 720), 0, 3, 3, 1);
        TextField messOrdner = feld(Einstellungen.messOrdner().toString());
        arbeitsTab.addRow(2, new Label(Tr.t("Ordner für Bremsmessungen", "Folder for braking measurements")), messOrdner,
                waehlen(owner, messOrdner));
        arbeitsTab.add(hinweis(Tr.t("Hier speichert „Auf der Anlage nachmessen“ jede Messung je Anlage und Block. "
                + "Vorgabe: im iTrain-Benutzerordner der Ordner „Blocks Analyze“.", "“Measure on the layout” saves every "
                + "measurement here per layout and block. Default: the folder “Blocks Analyze” in the iTrain user "
                + "folder."), 720), 0, 3, 3, 1);
        parameterTab.add(hinweis(Tr.t("Der Hinweis verschwindet nach dem ersten Klick auf einen Block und bleibt weg. "
                + "Hier lässt er sich wieder einschalten.", "The hint disappears after the first click on a block and "
                + "stays hidden. It can be switched on again here."), 720), 0, 1, 3, 1);

        ToggleGroup tg = new ToggleGroup();
        RadioButton hell = new RadioButton(I18n.t("vor.hell"));
        RadioButton dunkel = new RadioButton(I18n.t("vor.dunkel"));
        hell.setToggleGroup(tg);
        dunkel.setToggleGroup(tg);
        (Einstellungen.dunkel() ? dunkel : hell).setSelected(true);
        VBox farben = new VBox(8, hell, dunkel);
        farben.setPadding(new Insets(12));

        ComboBox<String> ui = new ComboBox<>();
        ui.getItems().add("");
        ui.getItems().addAll(I18n.SPRACHEN);
        ui.setCellFactory(lv -> new SprachZelle());
        ui.setButtonCell(new SprachZelle());
        ui.setValue(Einstellungen.get(Einstellungen.UI_SPRACHE, ""));
        GridPane sprachTab = raster();
        sprachTab.addRow(0, new Label(I18n.t("vor.oberflaeche")), ui);

        TabPane tabs = new TabPane(new Tab(I18n.t("vor.tab.pfade"), pfade),
                new Tab(I18n.t("vor.tab.arbeit"), arbeitsTab), new Tab(Tr.t("Parameter", "Parameters"), parameterTab),
                new Tab(I18n.t("vor.tab.farben"), farben),
                new Tab(I18n.t("vor.tab.sprache"), sprachTab));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setPrefWidth(760);

        Dialog<ButtonType> d = new Dialog<>();
        d.initOwner(owner);
        d.setTitle(I18n.t("menu.voreinstellungen"));
        d.getDialogPane().setContent(tabs);
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Farben.anwenden(d);
        if (d.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return false;
        }
        Einstellungen.set(Einstellungen.PROMPT_QUELLE,
                server.isSelected() ? Einstellungen.QUELLE_SERVER : Einstellungen.QUELLE_ORDNER);
        Einstellungen.set(Einstellungen.PROMPT_ADRESSE, promptAdresse.getText().trim());
        Einstellungen.set(Einstellungen.PROMPT_ORDNER, promptOrdner.getText().trim());
        Einstellungen.set(Einstellungen.LAYOUT_ORDNER, layouts.getText().trim());
        Einstellungen.set(Einstellungen.DOCS_ORDNER, docs.getText().trim());
        Einstellungen.set(Einstellungen.HANDBUCH_ADRESSE, adresse.getText().trim());
        Einstellungen.set(Einstellungen.HANDBUCH_SPRACHE, hbSprache.getValue().name());
        Einstellungen.setBool(Einstellungen.HANDBUCH_AUSZUG, auszug.isSelected());
        Einstellungen.setBool(AUTO_AKTUALISIEREN, auto.isSelected());
        Einstellungen.setBool(Einstellungen.VL_HINWEIS, vlHinweis.isSelected());
        Einstellungen.setBool(Einstellungen.BLOCK_HINWEIS, blockHinweis.isSelected());
        Einstellungen.setBool(Einstellungen.EINMESSEN, einmessen.isSelected());
        Einstellungen.setBool(Einstellungen.EINMESS_HINWEIS, einmessHinweis.isSelected());
        Einstellungen.set(Einstellungen.VARIANZ_HALT, varianz.getValue().replace(" %", "").trim());
        Einstellungen.set(Einstellungen.MESS_ORDNER, messOrdner.getText().trim());
        Einstellungen.set(Einstellungen.ARBEITSORDNER, arbeit.getText().trim());
        Einstellungen.set(Einstellungen.FARBEN, dunkel.isSelected() ? "dunkel" : "hell");
        Einstellungen.set(Einstellungen.UI_SPRACHE, ui.getValue() == null ? "" : ui.getValue());
        I18n.setSprache(ui.getValue());
        return true;
    }

    private static final class SprachZelle extends javafx.scene.control.ListCell<String> {
        @Override
        protected void updateItem(String code, boolean leer) {
            super.updateItem(code, leer);
            if (leer || code == null) {
                setText(null);
                return;
            }
            Map<String, String> namen = I18n.namen();
            setText(code.isEmpty() ? I18n.t("vor.systemSprache") : namen.get(code));
        }
    }

    /**
     * Hinweistext mit Zeilenumbruch. Über mehrere Spalten gespannte Labels bekommen im GridPane sonst nur eine
     * Zeile Höhe und werden mit "…" abgeschnitten; feste Breite und Mindesthöhe = Wunschhöhe lassen den Dialog
     * entsprechend länger werden (Anwender 19.11.2026).
     */
    private static Label hinweis(String t, double breite) {
        Label l = new Label(t);
        l.setWrapText(true);
        l.setPrefWidth(breite);
        l.setMaxWidth(breite);
        l.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        return l;
    }

    private static TextField feld(String text) {
        TextField t = new TextField(text);
        t.setPrefColumnCount(40);
        return t;
    }

    private static GridPane raster() {
        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        g.setPadding(new Insets(12));
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        // Beschriftungen ungekürzt, z. B. "iTrain-docs-Ordner (Release Notes)" (Anwender 19.11.2026)
        ColumnConstraints c0 = new ColumnConstraints();
        c0.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        g.getColumnConstraints().addAll(c0, c1, new ColumnConstraints());
        return g;
    }

    private static Button waehlen(Stage owner, TextField feld) {
        Button b = new Button(I18n.t("knopf.waehlen"));
        b.disableProperty().bind(feld.disableProperty());
        b.setOnAction(e -> {
            DirectoryChooser dc = new DirectoryChooser();
            File start = new File(feld.getText().trim());
            if (start.isDirectory()) {
                dc.setInitialDirectory(start);
            }
            File f = dc.showDialog(owner);
            if (f != null) {
                feld.setText(f.getAbsolutePath());
            }
        });
        return b;
    }
}
