package com.example.itrain_analyse;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

/**
 * Hauptfenster: Kenntnisstand, Layout-Datei, Prompt-Sprache, Direktmodus mit Sprache/Format/Zusätzen (Zusatz 3
 * "Signale prüfen" legt die Datei Zusatz_Signale bei), Zusatzauftrag an die KI, Forumsbeitrag, Fortschritt. Im Kenntnisstand "Anfänger" (Prompt für Anfänger, Runden) entfallen Direktmodus,
 * Zusätze, Forumsbeitrag und Release Notes; beim Wählen erklärt {@link AnfaengerDialog} den Ablauf. Beim Start prüft es Prompt (Webserver) und Handbuch auf neue Fassungen und fragt vor
 * jedem Download. Nach dem Zusammenstellen öffnet sich das {@link ErgebnisFenster}.
 */
public class AnalyseApplication extends Application {

    private Stage stage;
    private Scene scene;

    /** Prompt für die KI: "Standard (ganze Anlage)" oder "Einsteiger (in Runden)" (Knöpfe seit 2.0.5). */
    private javafx.scene.control.ToggleButton fortgeschritten;
    private javafx.scene.control.ToggleButton anfaenger;
    /** Gewählter Prompt nur für diese Sitzung; bei jedem Start ist "Standard" vorgewählt (Anwender 04.12.2026). */
    private boolean einsteigerPrompt;
    /** Zeigt im Bereich "mit KI", welche Prompt-Datei verwendet wird (Anwender 04.12.2026). */
    private Label promptAnzeige;
    private ComboBox<Path> layout;
    private OrdnerHinweis ordnerHinweis;
    private ComboBox<Sprachgruppe> gruppe;
    private CheckBox alsXml;
    private CheckBox direkt;
    private ComboBox<String> sprache;
    private ComboBox<String> format;
    private CheckBox zugtabelle;
    private CheckBox bahnsteige;
    private CheckBox signale;
    // Kurzprüfung ohne KI und Schritte zur KI-Analyse in eigenen Fenstern (Anwender 18.11.2026)
    private Label ablauf;
    private Button kurzStart;
    /** Bereich „Visuelle Blockprüfung“: Kurzprüfung rechnen und gleich die Verkehrsleitung öffnen. */
    private Button blockStart;
    private Zusammenstellung.Kurz letzteKurz;
    /** Das gerade offene Schrittfenster und sein Fortschrittsfeld (Meldungen gehen auch dorthin). */
    private Stage schritt;
    private TextArea schrittProtokoll;
    private Label auftragLabel;
    private TextArea auftragFeld;
    private Label auftragHinweis;
    private CheckBox forum;
    private TextField forumUrl;
    private Label forumUrlLabel;
    private Label forumHinweis;
    private Label forumTextLabel;
    private TextArea forumText;
    private GridPane gitter;
    private Label anfHinweis;
    private Button anleitung;
    private Button andereKnopf;
    private Button neuLadenKnopf;
    private final java.util.Map<Path, Integer> einlesenZaehler = new java.util.HashMap<>();

    /** „Neu einlesen (n)“ für die gewählte Layout-Datei. */
    private void zaehlerZeigen() {
        Integer n = layout == null || layout.getValue() == null ? null : einlesenZaehler.get(layout.getValue());
        neuLadenKnopf.setText(I18n.t("knopf.neuEinlesen") + (n == null ? "" : "  (" + n + ")"));
    }
    private MenuItem ansichtAktualisieren;
    private MenuItem ansichtPrompt;
    private MenuItem ansichtSignale;
    private MenuItem ansichtRelease;
    private MenuItem ansichtHandbuch;
    private TextArea protokoll;
    private Button start;
    private Button ergebnisZeigen;
    private Button oeffnen;

    private Zusammenstellung.Ergebnis letztes;
    /** Quelle des Menüs "Ansichten": die letzte Zusammenstellung oder die Dokumente nach "Aktualisieren". */
    private Zusammenstellung.Ergebnis ansichtQuelle;
    /** Zusätze Zugtabelle, Bahnsteige, Signale: nur für diese Sitzung, bei jedem Start aus (Anwender 19.11.2026). */
    private static final boolean[] zusaetzeGewaehlt = new boolean[3];
    /** Direktmodus ist bei jedem Start aus und wird nicht gespeichert (Anwender 03.11.2026). */
    private boolean direktGewaehlt;
    /** Forum-Beitrag und Adresse sind bei jedem Start leer und werden nicht gespeichert (Anwender 03.11.2026). */
    private boolean forumGewaehlt;
    private String forumAdresse = "";
    private String forumInhalt = "";
    /** Der Zusatzauftrag gilt für eine Analyse und wird nicht gespeichert (Anwender 16.11.2026). */
    private String auftragInhalt = "";
    private String letztesLayout = "";
    /**
     * Das Programm startet immer im Anfänger-Modus ohne KI (Anwender 28.11.2026); der Haken "Fortgeschrittenen-Modus"
     * unter dem Menü zeigt die bisherige Oberfläche.
     */
    /**
     * Zwei Bereiche (Anwender 30.11.2026): "Prüfung ohne KI" mit Anfänger-Modus (Runden) und Fortgeschrittenem Modus
     * (Kurzprüfung), daneben der eigene Bereich "Weitere Prüfungen mit KI". Start immer im Anfänger-Modus.
     */
    private enum Bereich { START, BLOCK, ANFAENGER, FORTGESCHRITTEN, KI }

    /**
     * Das Programm startet mit der Startseite (Anwender 04.12.2026): drei Knöpfe Anfänger, Fortgeschritten und KI.
     * Zurück geht es über "Datei" > "Startseite".
     */
    private Bereich bereich = Bereich.START;
    private AnfaengerAnsicht anfAnsicht;
    private HBox modusZeile;
    private Button kiStart;

    /**
     * Anwender 19.12.2026: Programm endet wirklich, auch wenn noch der Handy-Server der Bremsmessung läuft (dessen
     * Thread hält die Java-Maschine sonst am Leben, „Beenden“ im Menü schloss nur die Fenster).
     */
    @Override
    public void stop() {
        try {
            MessWeb.stoppe();
        } catch (RuntimeException ex) {
            // beim Beenden egal
        }
        System.exit(0);
    }

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        ErsterStartDialog.beiBedarf();
        // Größer als bisher, aber nie größer als der Bildschirm (Anwender 18.11.2026); 920 statt 760 hoch, damit im
        // Anfänger-Modus die Rundenleiste ohne Rollen sichtbar ist (Anwender 30.11.2026).
        javafx.geometry.Rectangle2D bild = javafx.stage.Screen.getPrimary().getVisualBounds();
        scene = new Scene(new StackPane(), Math.min(960, bild.getWidth() * 0.95), Math.min(920, bild.getHeight() * 0.95));
        stage.setScene(scene);
        Fensterlage.merken(stage, "haupt");
        // Beim Schließen des Hauptfensters endet das Programm, auch wenn noch Fenster der Blockprüfung offen sind.
        stage.setOnCloseRequest(e -> {
            speichern();
            Platform.exit();
        });
        aufbauen();
        stage.show();
        // "Prompts, Release Notes automatisch aktualisieren" (Voreinstellungen, Vorgabe ja): beim Start wie
        // "Ansichten" > "Aktualisieren", dazu die Prüfung auf eine neue Programmversion (Anwender 04.12.2026).
        // Ausgeschaltet greift das Programm beim Start nicht auf das Internet zu.
        if (Einstellungen.getBool(VoreinstellungenDialog.AUTO_AKTUALISIEREN, true)) {
            aktualisieren(false);
        }
    }

    /** Baut den Fensterinhalt (neu), z. B. nach einem Wechsel der Sprache oder der Farben. */
    private void aufbauen() {
        stage.setTitle("iTrain-Analyse " + AppVersion.text());

        // Im Bereich "mit KI": welcher Prompt (Standard oder in Runden für Einsteiger). Zwei Pastellknöpfe
        // untereinander statt Auswahlpunkten; "Standard" ist bei jedem Start vorgewählt (Anwender 04.12.2026).
        fortgeschritten = Oberflaeche.farbe(new javafx.scene.control.ToggleButton(), Oberflaeche.GRUEN);
        anfaenger = Oberflaeche.farbe(new javafx.scene.control.ToggleButton(), Oberflaeche.ORANGE);
        ToggleGroup tg = new ToggleGroup();
        fortgeschritten.setToggleGroup(tg);
        anfaenger.setToggleGroup(tg);
        (einsteigerPrompt ? anfaenger : fortgeschritten).setSelected(true);
        // Ein Klick auf den gewählten Knopf darf die Wahl nicht aufheben.
        tg.selectedToggleProperty().addListener((o, alt, neu) -> {
            if (neu == null && alt != null) {
                alt.setSelected(true);
            }
        });
        for (javafx.scene.control.ToggleButton t : List.of(fortgeschritten, anfaenger)) {
            t.setMaxWidth(Double.MAX_VALUE);
            t.setAlignment(Pos.CENTER_LEFT);
            t.selectedProperty().addListener((o, alt, neu) -> promptKnopfTexte());
        }
        promptKnopfTexte();
        promptAnzeige = new Label();
        promptAnzeige.setWrapText(true);
        promptAnzeige.setMaxWidth(Double.MAX_VALUE);
        promptAnzeige.setMinHeight(Region.USE_PREF_SIZE);
        promptAnzeige.setStyle("-fx-border-color: #9a9a9a; -fx-border-width: 1; -fx-border-radius: 4; "
                + "-fx-background-color: rgba(127,127,127,0.10); -fx-background-radius: 4; -fx-padding: 8 10; "
                + "-fx-font-family: 'monospaced';");
        VBox promptKnoepfe = new VBox(6, fortgeschritten, anfaenger, promptAnzeige);
        promptKnoepfe.setFillWidth(true);
        modusZeile = new HBox(promptKnoepfe);
        modusZeile.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(promptKnoepfe, Priority.ALWAYS);
        kiStart = Oberflaeche.farbe(new Button("▶  " + I18n.t("ki2.knopf.start")), Oberflaeche.GRUEN);
        kiStart.setStyle(kiStart.getStyle() + " -fx-font-size: 15px; -fx-font-weight: bold; -fx-padding: 8 18;");
        kiStart.setOnAction(e -> {
            if (layout.getValue() == null) {
                melde(Zusammenstellung.FEHLT + " " + I18n.t("anf2.log.keineDatei"));
                return;
            }
            speichern();
            letztesLayout = layout.getValue().getFileName().toString();
            kiFenster();
        });

        layout = new ComboBox<>();
        layout.setMaxWidth(Double.MAX_VALUE);
        layout.setCellFactory(lv -> new LayoutZelle());
        layout.setButtonCell(new LayoutZelle());
        layout.valueProperty().addListener((o, alt, neu) -> {
            if (neuLadenKnopf != null) {
                zaehlerZeigen();
            }
        });
        ordnerHinweis = new OrdnerHinweis(this::layoutsLaden);
        andereKnopf = Oberflaeche.farbe(new Button(I18n.t("knopf.andere")), Oberflaeche.LILA);
        andereKnopf.setOnAction(e -> layoutWaehlen());
        neuLadenKnopf = Oberflaeche.farbe(new Button(I18n.t("knopf.neuEinlesen")), Oberflaeche.LILA);
        neuLadenKnopf.setOnAction(e -> {
            // Zähler je Layout-Datei (Anwender 16.12.2026): zeigt, wie oft dieselbe Datei schon neu eingelesen und
            // geprüft wurde; gilt für diese Sitzung
            if (layout.getValue() != null) {
                einlesenZaehler.merge(layout.getValue(), 1, Integer::sum);
            }
            layoutsLaden();
            // Sonst zeigt die geschlossene Liste weiter das alte Änderungsdatum derselben Datei
            layout.setButtonCell(new LayoutZelle());
            zaehlerZeigen();
            nachNeuEinlesen();
        });
        gruppe = new ComboBox<>();
        alsXml = new CheckBox(I18n.t("feld.alsXml"));
        direkt = new CheckBox(I18n.t("feld.direkt"));
        sprache = new ComboBox<>();
        format = new ComboBox<>();
        zugtabelle = new CheckBox(I18n.t("feld.zugtabelle"));
        bahnsteige = new CheckBox(I18n.t("feld.bahnsteige"));
        signale = new CheckBox(I18n.t("feld.signale"));
        // Hauptfenster: nur Kenntnisstand, Layout-Datei und der Start; alles Weitere in Schrittfenstern.
        ablauf = new Label(I18n.t("haupt.ablauf"));
        ablauf.setWrapText(true);
        ablauf.setMinHeight(Region.USE_PREF_SIZE);
        kurzStart = Oberflaeche.farbe(new Button("▶  " + I18n.t("knopf.kurzpruefung")), Oberflaeche.GRUEN);
        kurzStart.setStyle(kurzStart.getStyle() + " -fx-font-size: 15px; -fx-font-weight: bold; -fx-padding: 8 18;");
        kurzStart.setDefaultButton(true);
        kurzStart.setOnAction(e -> kurzpruefung(false));
        blockStart = Oberflaeche.farbe(new Button("▶  " + I18n.t("block.knopf.start")), Oberflaeche.GRUEN);
        blockStart.setStyle(blockStart.getStyle() + " -fx-font-size: 15px; -fx-font-weight: bold; -fx-padding: 8 18;");
        blockStart.setDefaultButton(true);
        blockStart.setOnAction(e -> kurzpruefung(true));
        // Eigener Auftrag an die KI, z. B. ein Relais oder den Ablauf einer Aktion untersuchen (Anwender 16.11.2026).
        auftragLabel = new Label(I18n.t("feld.auftrag"));
        auftragLabel.setWrapText(true);
        auftragLabel.setMaxWidth(150);
        auftragFeld = new TextArea();
        auftragFeld.setPrefRowCount(3);
        auftragFeld.setWrapText(true);
        auftragFeld.setPromptText(I18n.t("feld.auftragLeer"));
        auftragHinweis = new Label(I18n.t("feld.auftragHinweis"));
        auftragHinweis.setWrapText(true);
        auftragHinweis.setStyle("-fx-font-size: 11px; -fx-opacity: 0.85;");
        auftragHinweis.setMinHeight(Region.USE_PREF_SIZE);
        forum = new CheckBox(I18n.t("feld.forum"));
        forumUrl = new TextField();
        forumUrl.setPromptText("https://berros.eu/itrain/forum/viewtopic.php?p=…");

        forumUrlLabel = new Label(I18n.t("feld.forumUrl"));
        // Das Forum verlangt eine Anmeldung, auch zum Lesen (Anwender 03.11.2026).
        forumHinweis = new Label(I18n.t("feld.forumHinweis"));
        forumHinweis.setWrapText(true);
        forumHinweis.setStyle("-fx-font-size: 11px; -fx-opacity: 0.85;");
        forumHinweis.setMinHeight(Region.USE_PREF_SIZE);
        forumTextLabel = new Label(I18n.t("feld.forumText"));
        forumText = new TextArea();
        forumText.setPrefRowCount(3);
        forumText.setWrapText(true);
        forumText.setPromptText(I18n.t("feld.forumTextLeer"));
        anfHinweis = new Label(I18n.t("feld.anfHinweis"));
        anfHinweis.setWrapText(true);
        anfHinweis.setStyle("-fx-font-size: 11px; -fx-opacity: 0.85;");
        anfHinweis.setMinHeight(Region.USE_PREF_SIZE);

        gitter = new GridPane();
        gitter.setHgap(8);
        gitter.setVgap(8);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        ColumnConstraints c0 = new ColumnConstraints();
        c0.setMinWidth(Region.USE_PREF_SIZE);
        gitter.getColumnConstraints().addAll(c0, c1, new ColumnConstraints());

        start = Oberflaeche.farbe(new Button(I18n.t("knopf.zusammenstellen")), Oberflaeche.GRUEN);
        ergebnisZeigen = Oberflaeche.farbe(new Button(I18n.t("knopf.ergebnis")), Oberflaeche.BLAU);
        oeffnen = Oberflaeche.farbe(new Button(I18n.t("knopf.ordnerOeffnen")), Oberflaeche.TUERKIS);
        anleitung = Oberflaeche.farbe(new Button(I18n.t("knopf.anleitung")), Oberflaeche.ORANGE);
        anleitung.setOnAction(e -> AnfaengerDialog.zeige(stage));
        // Anleitung zum Einsteiger-Prompt nur im Bereich "mit KI"
        javafx.beans.binding.BooleanBinding mitAnleitung = anfaenger.selectedProperty()
                .and(new javafx.beans.property.SimpleBooleanProperty(bereich == Bereich.KI));
        anleitung.visibleProperty().bind(mitAnleitung);
        anleitung.managedProperty().bind(mitAnleitung);
        HBox knoepfe = new HBox(8, ergebnisZeigen, oeffnen, anleitung);
        protokoll = new TextArea();
        protokoll.setEditable(false);
        protokoll.setWrapText(true);
        protokoll.setStyle("-fx-font-family: 'monospaced';");
        VBox.setVgrow(protokoll, Priority.ALWAYS);
        Label fortschritt = new Label(I18n.t("feld.fortschritt"));
        // Solange im Fortschritt nichts steht, zeigt das Feld das Programmsymbol.
        ImageView symbol = new ImageView(Oberflaeche.symbolGross());
        symbol.setFitWidth(128);
        symbol.setFitHeight(128);
        symbol.setOpacity(0.85);
        symbol.setMouseTransparent(true);
        symbol.visibleProperty().bind(protokoll.textProperty().isEmpty());
        StackPane protokollFeld = new StackPane(protokoll, symbol);
        VBox.setVgrow(protokollFeld, Priority.ALWAYS);
        // Das Formular rollt, wenn der Platz nicht reicht; der Fortschritt bleibt immer sichtbar (Anwender 18.11.2026).
        // Was die Kurzprüfung prüft, unter "Ergebnis anzeigen" (Anwender 19.11.2026; vorher im Fenster der Kurzprüfung).
        Label wasTitel = ueberschrift(I18n.t("kurz.h.was"), 13);
        Label wasText = absatz(I18n.t("kurz.wasGeprueft"));
        Label wasSignale = absatz(I18n.t("kurz.signaleHinweis"));
        wasSignale.setStyle("-fx-font-style: italic;");
        Label blockHinweis = absatz(I18n.t("block.hinweisText"));
        blockHinweis.setStyle("-fx-font-style: italic;");
        VBox formular = bereich == Bereich.KI
                ? new VBox(10, gitter, knoepfe, Oberflaeche.linie3d(), ueberschrift(I18n.t("kurz.h.ki"), 13),
                        absatz(I18n.t("kurz.wasKi")))
                : bereich == Bereich.BLOCK
                ? new VBox(10, gitter, Oberflaeche.linie3d(), ueberschrift(I18n.t("block.h.was"), 13),
                        absatz(I18n.t("block.wasText")), blockHinweis)
                : new VBox(10, gitter, knoepfe, Oberflaeche.linie3d(), wasTitel, wasText, wasSignale);
        formular.setPadding(new Insets(12, 12, 0, 12));
        javafx.scene.control.ScrollPane rollen = new javafx.scene.control.ScrollPane(formular);
        rollen.setFitToWidth(true);
        rollen.setStyle("-fx-background-color: transparent; -fx-background-insets: 0;");
        VBox unten = new VBox(6, fortschritt, protokollFeld);
        unten.setPadding(new Insets(0, 12, 12, 12));
        javafx.scene.Node mitte;
        if (bereich == Bereich.FORTGESCHRITTEN || bereich == Bereich.BLOCK) {
            // Fortgeschrittener Modus: Fortschritt nur 4 Zeilen hoch (Anwender 04.12.2026)
            protokoll.setPrefRowCount(4);
            symbol.setFitWidth(56);
            symbol.setFitHeight(56);
            protokollFeld.setMinHeight(92);
            protokollFeld.setPrefHeight(92);
            protokollFeld.setMaxHeight(92);
            BorderPane bp = new BorderPane(rollen);
            bp.setBottom(unten);
            mitte = bp;
        } else {
            protokollFeld.setMinHeight(170);
            VBox.setVgrow(protokollFeld, Priority.ALWAYS);
            javafx.scene.control.SplitPane sp = new javafx.scene.control.SplitPane(rollen, unten);
            sp.setOrientation(javafx.geometry.Orientation.VERTICAL);
            sp.setDividerPositions(0.62);
            mitte = sp;
        }

        if (anfAnsicht == null) {
            anfAnsicht = new AnfaengerAnsicht(stage, new AnfaengerAnsicht.Umschalter() {
                @Override
                public void fortgeschritten() {
                    bereichWechseln(Bereich.FORTGESCHRITTEN);
                }

                @Override
                public void ki() {
                    bereichWechseln(Bereich.KI);
                }
            });
        }
        BorderPane wurzel = new BorderPane();
        wurzel.setTop(bereich == Bereich.START ? menue() : new VBox(menue(), bereichsLeiste()));
        wurzel.setCenter(switch (bereich) {
            case START -> startSeite();
            case ANFAENGER -> anfAnsicht.knoten();
            default -> mitte;
        });

        // Werte
        boolean anf = anfaenger.isSelected();
        gruppe.getItems().setAll(Sprachgruppe.von(anf));
        gruppe.setOnAction(e -> {
            sprachenSetzen();
            promptAnzeigen();
        });
        format.getItems().setAll(Sprachgruppe.FORMATE);
        direkt.setOnAction(e -> {
            // Beim Ein- und Ausschalten sind alle Zusätze aus; der Anwender wählt sie selbst (Anwender 16.11.2026,
            // 19.11.2026). Ohne Direktmodus steht damit nie ein ausgegrauter Haken im Formular.
            {
                zugtabelle.setSelected(false);
                bahnsteige.setSelected(false);
                signale.setSelected(false);
            }
            schalten();
        });
        forum.setOnAction(e -> schalten());
        Sprachgruppe gespeicherteGruppe;
        try {
            gespeicherteGruppe = Sprachgruppe.valueOf(Einstellungen.get("gruppe", Sprachgruppe.DE_NL.name()));
        } catch (IllegalArgumentException ex) {
            gespeicherteGruppe = Sprachgruppe.DE_NL;
        }
        gruppe.setValue(gespeicherteGruppe.fuer(anf));
        sprachenSetzen();
        String gespeichert = Einstellungen.get("sprache", "");
        if (sprache.getItems().contains(gespeichert)) {
            sprache.setValue(gespeichert);
        }
        format.setValue(Einstellungen.get("format", "Text"));
        alsXml.setSelected(Einstellungen.getBool("alsXml", false));
        direkt.setSelected(direktGewaehlt);
        // Zusätze sind bei jedem Start aus und werden nicht gespeichert; sie müssen ausdrücklich gewählt werden
        // (Anwender 19.11.2026, Forum: sonst standen ausgegraute Haken vom letzten Lauf im Formular).
        zugtabelle.setSelected(zusaetzeGewaehlt[0]);
        bahnsteige.setSelected(zusaetzeGewaehlt[1]);
        signale.setSelected(zusaetzeGewaehlt[2]);
        auftragFeld.setText(auftragInhalt);
        forum.setSelected(forumGewaehlt);
        forumUrl.setText(forumAdresse);
        forumText.setText(forumInhalt);
        schalten();
        gitterFuellen();
        layoutsLaden();
        // Wechsel des Kenntnisstands: Felder anpassen; beim Wählen von "Anfänger" den Ablauf erklären.
        anfaenger.selectedProperty().addListener((o, alt, neu) -> {
            Sprachgruppe vorher = gruppe.getValue();
            gruppe.getItems().setAll(Sprachgruppe.von(neu));
            gruppe.setValue((vorher == null ? Sprachgruppe.DE_NL : vorher).fuer(neu));
            sprachenSetzen();
            gitterFuellen();
            promptAnzeigen();
            if (neu) {
                Platform.runLater(() -> AnfaengerDialog.beiWahl(stage));
            }
        });
        promptAnzeigen();

        ergebnisZeigen.setOnAction(e -> {
            if (letztes != null) {
                ErgebnisFenster.zeige(stage, letztes, letztesLayout);
            }
        });
        oeffnen.setOnAction(e -> {
            if (letztes != null) {
                Oberflaeche.oeffne(letztes.ordner().toFile(), null, false);
            }
        });
        ergebnisZeigen.setDisable(letztes == null);
        oeffnen.setDisable(letztes == null);
        ansichtenSchalten();

        scene.setRoot(wurzel);
        Farben.anwenden(scene);
    }

    /** Bereich wechseln: Oberfläche umbauen, Eingaben der anderen Bereiche bleiben erhalten. */
    private void bereichWechseln(Bereich neu) {
        speichern();
        bereich = neu;
        aufbauen();
    }

    /**
     * Kopf unter dem Menü (seit 2.0.5): Name des Bereichs und ein Satz dazu. Gewechselt wird über die Startseite
     * ("Datei" > "Startseite"), nicht mehr über eine Knopfleiste (Anwender 04.12.2026).
     */
    private VBox bereichsLeiste() {
        Label name = new Label(I18n.t(switch (bereich) {
            case ANFAENGER -> "bereich.anfaenger";
            case FORTGESCHRITTEN -> "bereich.fortgeschritten";
            case BLOCK -> "bereich.block";
            default -> "bereich.ki";
        }));
        name.setStyle("-fx-font-weight: bold; -fx-font-size: 15px;");
        HBox zeile = new HBox(10, name);
        zeile.setAlignment(Pos.CENTER_LEFT);
        Label hinweis = new Label(I18n.t(switch (bereich) {
            case ANFAENGER -> "bereich.hinweis.anfaenger";
            case FORTGESCHRITTEN -> "bereich.hinweis.fortgeschritten";
            case BLOCK -> "bereich.hinweis.block";
            default -> "bereich.hinweis.ki";
        }));
        hinweis.setWrapText(true);
        hinweis.setStyle("-fx-font-size: 11px; -fx-opacity: 0.85;");
        VBox v = new VBox(6, zeile, hinweis);
        v.setPadding(new Insets(8, 12, 4, 12));
        return v;
    }

    /** Startseite (Anwender 04.12.2026): drei große Pastellknöpfe mit je einem erklärenden Satz. */
    private javafx.scene.Node startSeite() {
        Label titel = ueberschrift(I18n.t("start.titel"), 20);
        Label einl = absatz(I18n.t("start.einleitung"));
        // Reihenfolge (Anwender 16.12.2026): Anfänger, Fortgeschritten, Visuelle Blockprüfung, dann KI
        VBox v = new VBox(14, titel, einl, Oberflaeche.linie3d(),
                startKnopf(StartSymbole.schritte(), I18n.t("bereich.anfaenger"), I18n.t("start.anfaenger"), Oberflaeche.GRUEN,
                        this::anfaengerWaehlen),
                Oberflaeche.linie3d(),
                startKnopf(StartSymbole.gleisplan(), I18n.t("bereich.fortgeschritten"),
                        I18n.t("start.fortgeschritten"), Oberflaeche.BLAU,
                        () -> bereichWechseln(Bereich.FORTGESCHRITTEN)),
                Oberflaeche.linie3d(),
                startKnopf(StartSymbole.bloecke(), I18n.t("bereich.block"), I18n.t("start.block"), Oberflaeche.TUERKIS,
                        () -> bereichWechseln(Bereich.BLOCK)),
                Oberflaeche.linie3d(),
                startKnopf(StartSymbole.ziffernregen(), I18n.t("bereich.ki"), I18n.t("start.ki"), Oberflaeche.LILA,
                        () -> bereichWechseln(Bereich.KI)));
        // Unten das Programmsymbol (Anwender 04.12.2026)
        ImageView symbol = new ImageView(Oberflaeche.symbolGross());
        symbol.setFitWidth(112);
        symbol.setFitHeight(112);
        symbol.setPreserveRatio(true);
        HBox symbolZeile = new HBox(symbol);
        symbolZeile.setAlignment(Pos.CENTER);
        symbolZeile.setPadding(new Insets(18, 0, 0, 0));
        v.getChildren().add(symbolZeile);
        v.setMaxWidth(640);
        v.setPadding(new Insets(28, 24, 24, 24));
        VBox aussen = new VBox(v);
        aussen.setAlignment(Pos.TOP_CENTER);
        javafx.scene.control.ScrollPane sp = new javafx.scene.control.ScrollPane(aussen);
        sp.setFitToWidth(true);
        sp.setStyle("-fx-background-color: transparent; -fx-background-insets: 0;");
        return sp;
    }

    private VBox startKnopf(javafx.scene.Node symbol, String text, String erklaerung, String farbe, Runnable aktion) {
        Button b = Oberflaeche.farbe(new Button(text, symbol), farbe);
        b.setGraphicTextGap(10);
        b.setMinHeight(58);
        b.setPrefHeight(58);
        b.setStyle("-fx-font-size: 17px; -fx-font-weight: bold; -fx-padding: 14 20;");
        b.setMaxWidth(Double.MAX_VALUE);
        b.setOnAction(e -> aktion.run());
        Label l = absatz(erklaerung);
        l.setPadding(new Insets(0, 4, 0, 4));
        return new VBox(6, b, l);
    }

    /**
     * Anfänger-Modus von der Startseite: Gibt es schon Runden, fragt das Programm, ob sie fortgesetzt oder neu
     * begonnen werden. "Neu" verschiebt die gespeicherten Runden ins Archiv "archiv-alt" und setzt die Runden auf 0
     * (Anwender 04.12.2026: verschieben statt löschen).
     */
    private void anfaengerWaehlen() {
        if (anfAnsicht != null && anfAnsicht.hatVerlauf()) {
            javafx.scene.control.ButtonType weiter = new javafx.scene.control.ButtonType(I18n.t("anf2.start.weiter"),
                    javafx.scene.control.ButtonBar.ButtonData.YES);
            javafx.scene.control.ButtonType neu = new javafx.scene.control.ButtonType(I18n.t("anf2.start.neu"),
                    javafx.scene.control.ButtonBar.ButtonData.OTHER);
            javafx.scene.control.ButtonType abbruch = new javafx.scene.control.ButtonType(I18n.t("knopf.abbrechen"),
                    javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
            javafx.scene.control.Alert a = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.CONFIRMATION,
                    I18n.t("anf2.start.text", anfAnsicht.letzteRunde()), weiter, neu, abbruch);
            a.initOwner(stage);
            a.setTitle(I18n.t("bereich.anfaenger"));
            a.setHeaderText(I18n.t("anf2.start.titel"));
            Oberflaeche.farbe((Button) a.getDialogPane().lookupButton(neu), Oberflaeche.ORANGE);
            Farben.anwenden(a);
            javafx.scene.control.ButtonType w = a.showAndWait().orElse(abbruch);
            if (w == abbruch) {
                return;
            }
            if (w == neu) {
                anfAnsicht.neuStart();
            }
        }
        bereichWechseln(Bereich.ANFAENGER);
    }

    private MenuBar menue() {
        MenuItem beenden = new MenuItem(I18n.t("menu.beenden"));
        beenden.setOnAction(e -> {
            speichern();
            Platform.exit();
        });
        // "Startseite" führt zurück zur Auswahl Anfänger, Fortgeschritten oder KI (Anwender 04.12.2026).
        MenuItem startseite = new MenuItem(I18n.t("menu.startseite"));
        startseite.setOnAction(e -> bereichWechseln(Bereich.START));
        Menu datei = new Menu(I18n.t("menu.datei"), null, startseite, new SeparatorMenuItem(), beenden);

        MenuItem vor = new MenuItem(I18n.t("menu.voreinstellungen"));
        vor.setOnAction(e -> {
            speichern();
            if (VoreinstellungenDialog.zeige(stage)) {
                aufbauen();
            }
        });
        Menu einst = new Menu(I18n.t("menu.einstellungen"), null, vor);

        // "Aktualisieren" prüft die Fassungen und stellt die Dokumente bereit (Anwender 16.11.2026).
        ansichtAktualisieren = new MenuItem(I18n.t("menu.ansicht.aktualisieren"));
        ansichtAktualisieren.setOnAction(e -> aktualisieren(true));
        ansichtPrompt = new MenuItem(I18n.t("menu.ansicht.prompt"));
        ansichtPrompt.setOnAction(e -> ansicht(Bearbeitet.Art.PROMPT));
        ansichtSignale = new MenuItem(I18n.t("menu.ansicht.signale"));
        ansichtSignale.setOnAction(e -> ansicht(Bearbeitet.Art.SIGNALE));
        ansichtRelease = new MenuItem(I18n.t("menu.ansicht.release"));
        ansichtRelease.setOnAction(e -> ansicht(Bearbeitet.Art.RELEASE));
        ansichtHandbuch = new MenuItem(I18n.t("menu.ansicht.handbuch"));
        ansichtHandbuch.setOnAction(e -> ansicht(Bearbeitet.Art.HANDBUCH));
        // Prüfkatalog: immer verfügbar, er liegt im Programm (Anwender 04.12.2026).
        MenuItem ansichtKatalog = new MenuItem(I18n.t("menu.ansicht.pruefkatalog"));
        ansichtKatalog.setOnAction(e -> HilfeDialoge.pruefkatalog(stage));
        Menu ansichten = new Menu(I18n.t("menu.ansichten"), null, ansichtAktualisieren, new SeparatorMenuItem(),
                ansichtPrompt, ansichtSignale, ansichtRelease, ansichtHandbuch, new SeparatorMenuItem(),
                ansichtKatalog);

        MenuItem hilfe = new MenuItem(I18n.t("menu.hilfe"));
        hilfe.setOnAction(e -> HilfeDialoge.hilfe(stage));
        MenuItem anfHilfe = new MenuItem(I18n.t("anf2.anleitung.titel"));
        anfHilfe.setOnAction(e -> HilfeDialoge.anfaenger(stage));
        MenuItem pruefen = new MenuItem(I18n.t("menu.pruefen"));
        pruefen.setOnAction(e -> pruefeAktualisierungen(true));
        MenuItem ueber = new MenuItem(I18n.t("menu.ueber"));
        ueber.setOnAction(e -> HilfeDialoge.ueber(stage));
        Menu hilfeMenue = new Menu(I18n.t("menu.hilfe"), null, hilfe, anfHilfe, pruefen, new SeparatorMenuItem(), ueber);

        return new MenuBar(datei, einst, ansichten, hilfeMenue);
    }

    /** Zeigt Dateiname und Änderungsdatum. */
    private static final class LayoutZelle extends ListCell<Path> {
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

    private void layoutsLaden() {
        Path gewaehlt = layout.getValue() != null ? layout.getValue()
                : Einstellungen.pfad(Einstellungen.LETZTES_LAYOUT, "");
        List<Path> liste = Layouts.liste(Einstellungen.layoutOrdner());
        layout.getItems().setAll(liste);
        if (gewaehlt != null && Files.isRegularFile(gewaehlt)) {
            if (!layout.getItems().contains(gewaehlt)) {
                layout.getItems().add(0, gewaehlt);
            }
            layout.setValue(gewaehlt);
        } else if (!liste.isEmpty()) {
            layout.setValue(liste.get(0));
        }
        ordnerHinweis.aktualisieren();
        if (liste.isEmpty()) {
            Path o = Einstellungen.layoutOrdner();
            melde(Zusammenstellung.WARNUNG + " " + (OrdnerHinweis.fehlt(o) ? OrdnerHinweis.meldung(o)
                    : I18n.t("status.keineLayouts", o)));
        }
    }

    /** Dateien, für die in dieser Sitzung schon eine Kurzprüfung lief. */
    private final java.util.Set<Path> kurzGeprueft = new java.util.HashSet<>();

    /**
     * Stefan, 29.12.2026: „Neu einlesen“ erneuerte nur die Dateiliste, die alten Befunde blieben stehen. Lief für die
     * Datei schon eine Kurzprüfung, startet sie jetzt gleich neu; sonst nennt das Protokoll den Stand der Datei.
     */
    private void nachNeuEinlesen() {
        Path p = layout.getValue();
        if (p == null || !Files.isRegularFile(p)) {
            return;
        }
        if (bereich == Bereich.FORTGESCHRITTEN && kurzGeprueft.contains(p) && !kurzStart.isDisabled()) {
            kurzpruefung(false);
            return;
        }
        String stand;
        try {
            stand = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss").format(
                    new Date(Files.getLastModifiedTime(p).toMillis()));
        } catch (IOException ex) {
            return;
        }
        melde(Zusammenstellung.OK + " " + p.getFileName() + ": " + Tr.t("Stand vom ", "saved on ") + stand + ". "
                + Tr.t("Die nächste Prüfung liest diese Fassung.", "The next check reads this version."));
    }

    private void layoutWaehlen() {
        FileChooser fc = new FileChooser();
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("iTrain-Layout", "*.tcdz", "*.tcd"));
        Path ordner = layout.getValue() != null ? layout.getValue().getParent() : Einstellungen.layoutOrdner();
        if (ordner != null && Files.isDirectory(ordner)) {
            fc.setInitialDirectory(ordner.toFile());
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

    private void speichern() {
        if (layout == null) {
            return;
        }
        Einstellungen.set(Einstellungen.MODUS, anfaenger.isSelected() ? "anfaenger" : "fortgeschritten");
        einsteigerPrompt = anfaenger.isSelected();
        Einstellungen.set(Einstellungen.LETZTES_LAYOUT, layout.getValue() == null ? "" : layout.getValue().toString());
        Einstellungen.set("gruppe", gruppe.getValue().fuer(false).name());
        Einstellungen.set("sprache", sprache.getValue());
        Einstellungen.set("format", format.getValue());
        Einstellungen.setBool("alsXml", alsXml.isSelected());
        direktGewaehlt = direkt.isSelected();
        zusaetzeGewaehlt[0] = zugtabelle.isSelected();
        zusaetzeGewaehlt[1] = bahnsteige.isSelected();
        zusaetzeGewaehlt[2] = signale.isSelected();
        auftragInhalt = auftragFeld.getText();
        forumGewaehlt = forum.isSelected();
        forumAdresse = forumUrl.getText().trim();
        forumInhalt = forumText.getText();
    }

    /**
     * Hauptfenster (Anwender 18.11.2026): Layout-Datei und der Knopf "Kurzprüfung starten". Prompt-Sprache,
     * Direktmodus, Zusätze, eigener Auftrag und Forumsbeitrag fragen die Schrittfenster nacheinander ab.
     */
    private void gitterFuellen() {
        gitter.getChildren().clear();
        int z = 0;
        gitter.addRow(z++, new Label(I18n.t("feld.layout")), layout, andereKnopf);
        // "Neu einlesen" linksbündig unter der Liste (Anwender 16.11.2026)
        gitter.add(ordnerHinweis, 1, z++, 2, 1);
        gitter.add(neuLadenKnopf, 1, z++);
        gitter.add(Oberflaeche.linie3d(), 0, z++, 3, 1);
        if (bereich == Bereich.KI) {
            // Prompt-Wahl unter "Neu einlesen", so breit wie die Liste der Layout-Dateien (Anwender 04.12.2026)
            Label promptLabel = new Label(I18n.t("ki2.prompt"));
            gitter.add(promptLabel, 0, z);
            GridPane.setValignment(promptLabel, javafx.geometry.VPos.TOP);
            gitter.add(modusZeile, 1, z++);
            if (anfaenger.isSelected()) {
                gitter.add(anfHinweis, 1, z++);
            }
            gitter.add(Oberflaeche.linie3d(), 0, z++, 3, 1);
            gitter.add(absatz(I18n.t("ki2.ablauf")), 0, z++, 3, 1);
            gitter.add(kiStart, 1, z++, 2, 1);
        } else if (bereich == Bereich.BLOCK) {
            gitter.add(absatz(I18n.t("block.ablauf")), 0, z++, 3, 1);
            gitter.add(blockStart, 1, z++, 2, 1);
        } else {
            gitter.add(ablauf, 0, z++, 3, 1);
            gitter.add(kurzStart, 1, z++, 2, 1);
        }
    }

    /** Beschriftung der Prompt-Knöpfe; der gewählte bekommt einen Haken. */
    private void promptKnopfTexte() {
        fortgeschritten.setText((fortgeschritten.isSelected() ? "✔  " : "     ") + I18n.t("ki2.prompt.standard"));
        anfaenger.setText((anfaenger.isSelected() ? "✔  " : "     ") + I18n.t("ki2.prompt.einsteiger"));
    }

    /**
     * Zeigt, welche Prompt-Datei die Zusammenstellung verwenden wird (Anwender 04.12.2026: transparent darstellen,
     * ändert sich sofort beim Umschalten zwischen Standard und Einsteiger).
     */
    private void promptAnzeigen() {
        if (promptAnzeige == null || gruppe == null || gruppe.getValue() == null) {
            return;
        }
        String name;
        try {
            name = PromptQuelle.aktuell(gruppe.getValue().fuer(anfaenger.isSelected())).getFileName().toString();
        } catch (IOException | RuntimeException ex) {
            name = "–  (" + (ex.getMessage() == null ? ex.toString() : ex.getMessage()) + ")";
        }
        promptAnzeige.setText(I18n.t("ki2.promptDatei", name));
    }

    // ---------------------------------------------------------------- Schrittfenster

    private static Label absatz(String text) {
        Label l = new Label(text);
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }

    private static Label ueberschrift(String text, int groesse) {
        Label l = new Label(text);
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        l.setStyle("-fx-font-weight: bold; -fx-font-size: " + groesse + "px;");
        return l;
    }

    private static Region luecke() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }

    /** Öffnet ein Schrittfenster (ersetzt das vorige) mit Inhalt und Knopfleiste. */
    private Stage zeigeSchritt(String titel, javafx.scene.Node inhalt, HBox knoepfe, double breite, double hoehe) {
        return zeigeSchritt("allgemein", titel, inhalt, knoepfe, breite, hoehe);
    }

    /** Wie oben; {@code schluessel} benennt die gespeicherte Fensterlage. */
    private Stage zeigeSchritt(String schluessel, String titel, javafx.scene.Node inhalt, HBox knoepfe, double breite,
                               double hoehe) {
        if (schritt != null) {
            schritt.close();
        }
        Stage st = new Stage();
        st.initOwner(stage);
        st.initModality(javafx.stage.Modality.WINDOW_MODAL);
        st.setTitle(titel);
        javafx.scene.control.ScrollPane sp = new javafx.scene.control.ScrollPane(inhalt);
        sp.setFitToWidth(true);
        sp.setFitToHeight(true);
        knoepfe.setPadding(new Insets(10, 16, 12, 16));
        knoepfe.setAlignment(Pos.CENTER_LEFT);
        BorderPane w = new BorderPane(sp);
        w.setBottom(knoepfe);
        javafx.geometry.Rectangle2D bild = javafx.stage.Screen.getPrimary().getVisualBounds();
        Scene sc = new Scene(w, Math.min(breite, bild.getWidth() * 0.95), Math.min(hoehe, bild.getHeight() * 0.95));
        Farben.anwenden(sc);
        st.setScene(sc);
        Fensterlage.merken(st, "schritt." + schluessel);
        st.setOnHidden(e -> {
            if (schritt == st) {
                schritt = null;
                schrittProtokoll = null;
            }
        });
        schritt = st;
        st.show();
        return st;
    }

    private static VBox inhalt(javafx.scene.Node... teile) {
        VBox v = new VBox(10, teile);
        v.setPadding(new Insets(16));
        return v;
    }

    /**
     * Fenster der Kurzprüfung (Anwender 12.12.2026): nur noch das Ergebnis mit „Zuerst beheben“ und der Eingangscheck
     * wie im Prüfbericht. Alles Weitere steht im PDF; gedruckt wird nur noch über das PDF. „Was die KI zusätzlich
     * prüft“ und der Token-Verbrauch stehen in einem eigenen Dialog.
     */
    private void kurzFenster(Zusammenstellung.Kurz k) {
        Vorpruefung.Ergebnis e = k.ergebnis();
        Label titel = ueberschrift(I18n.t("kurz.titel") + ": " + letztesLayout, 18);
        Label zuerst = new Label(e.befunde().isEmpty()
                ? (e.deutsch() ? "Keine Befunde." : "No findings.")
                : String.join("\n", Vorpruefung.zuerst(e)));
        zuerst.setWrapText(true);
        zuerst.setMinHeight(Region.USE_PREF_SIZE);
        zuerst.setMaxWidth(Double.MAX_VALUE);
        zuerst.setStyle("-fx-border-color: #9a9a9a; -fx-border-width: 1; -fx-border-radius: 4; "
                + "-fx-background-color: rgba(127,127,127,0.10); -fx-background-radius: 4; -fx-padding: 8 10; "
                + "-fx-font-size: 13px;");
        GridPane ec = raster();
        int z = 0;
        for (String[] zeile : e.eingangscheck()) {
            Label w = absatz(zeile[1]);
            ec.addRow(z++, absatz(zeile[0]), w);
        }
        VBox v = inhalt(titel,
                ueberschrift(I18n.t("kurz.h.ergebnis"), 14), zuerst,
                ueberschrift(I18n.t("kurz.h.eingang"), 14), ec,
                Oberflaeche.linie3d(), absatz(I18n.t("kurz.imBericht")), absatz(I18n.t("kurz.wieWeiter")));
        Button pdf = Oberflaeche.farbe(new Button("📄  " + I18n.t("knopf.berichtPdf")), Oberflaeche.TUERKIS);
        pdf.setOnAction(x -> Oberflaeche.oeffne(k.pruefbericht().toFile(), null, false));
        Button ki = Oberflaeche.farbe(new Button(I18n.t("kurz.h.ki")), Oberflaeche.LILA);
        ki.setOnAction(x -> kiDialog(k));
        Button fertig = Oberflaeche.farbe(new Button(I18n.t("knopf.fertig")), Oberflaeche.ROSA);
        fertig.setDefaultButton(true);
        fertig.setOnAction(x -> schritt.close());
        zeigeSchritt("kurz", I18n.t("kurz.titel") + " – " + letztesLayout, v,
                new HBox(8, pdf, ki, luecke(), fertig), 820, 640);
    }

    /** Dialog „Was die KI zusätzlich prüft“ mit dem Token-Verbrauch (Anwender 12.12.2026). */
    private void kiDialog(Zusammenstellung.Kurz k) {
        Label ersparnis = ueberschrift(k.ersparnis() > 0
                ? I18n.t("kurz.ersparnis", k.ersparnis(), k.mitKb(), k.ohneKb())
                : I18n.t("kurz.ersparnisUnbekannt"), 12);
        VBox v = inhalt(ueberschrift(I18n.t("kurz.h.ki"), 16), absatz(I18n.t("kurz.wasKi")),
                ueberschrift(I18n.t("kurz.h.token"), 14), absatz(I18n.t("kurz.token")), ersparnis,
                Oberflaeche.linie3d(), absatz(I18n.t("kurz.wieWeiter")));
        v.setPrefWidth(620);
        Stage d = new Stage();
        d.initOwner(schritt != null ? schritt : stage);
        d.initModality(javafx.stage.Modality.WINDOW_MODAL);
        d.setTitle(I18n.t("kurz.h.ki"));
        Button ok = Oberflaeche.farbe(new Button(I18n.t("knopf.fertig")), Oberflaeche.ROSA);
        ok.setDefaultButton(true);
        ok.setCancelButton(true);
        ok.setOnAction(x -> d.close());
        HBox unten = new HBox(8, luecke(), ok);
        unten.setPadding(new Insets(10, 16, 12, 16));
        javafx.scene.control.ScrollPane sp = new javafx.scene.control.ScrollPane(v);
        sp.setFitToWidth(true);
        BorderPane w = new BorderPane(sp);
        w.setBottom(unten);
        Scene sc = new Scene(w, 660, 600);
        Farben.anwenden(sc);
        d.setScene(sc);
        Fensterlage.merken(d, "kidialog");
        d.show();
    }

    private int schritte() {
        return anfaenger.isSelected() ? 1 : 2;
    }

    /** Fenster 2: Prompt-Sprache, Direktmodus, Sprache, Format, Zusätze. */
    private void kiFenster() {
        GridPane g = raster();
        int z = 0;
        g.addRow(z++, new Label(I18n.t("feld.promptSprache")), gruppe);
        g.add(alsXml, 1, z++, 2, 1);
        if (anfaenger.isSelected()) {
            g.add(anfHinweis, 1, z++, 2, 1);
            Button a = Oberflaeche.farbe(new Button(I18n.t("knopf.anleitung")), Oberflaeche.ORANGE);
            a.setOnAction(x -> AnfaengerDialog.zeige(schritt));
            g.add(a, 1, z, 2, 1);
        } else {
            g.add(Oberflaeche.linie3d(), 0, z++, 3, 1);
            g.add(direkt, 1, z++, 2, 1);
            g.addRow(z++, new Label(I18n.t("feld.sprache")), sprache);
            g.addRow(z++, new Label(I18n.t("feld.format")), format);
            g.add(zugtabelle, 1, z++, 2, 1);
            g.add(bahnsteige, 1, z++, 2, 1);
            g.add(signale, 1, z, 2, 1);
        }
        VBox v = inhalt(ueberschrift(I18n.t("ki.titel"), 18),
                absatz(I18n.t("ki.schritt", 1, schritte(), I18n.t("ki.s1"))), absatz(I18n.t("ki.einleitung1")),
                Oberflaeche.linie3d(), g);
        Button abbruch = Oberflaeche.farbe(new Button(I18n.t("knopf.abbrechen")), Oberflaeche.ROSA);
        abbruch.setOnAction(x -> schritt.close());
        Button weiter = Oberflaeche.farbe(new Button(I18n.t(anfaenger.isSelected() ? "knopf.zusammenstellen"
                : "knopf.weiter") + "  ▶"), Oberflaeche.GRUEN);
        weiter.setDefaultButton(true);
        weiter.setOnAction(x -> {
            speichern();
            if (anfaenger.isSelected()) {
                zusammenstellenImHauptfenster();
            } else {
                auftragFenster();
            }
        });
        zeigeSchritt(I18n.t("ki.titel") + " – " + letztesLayout, v, new HBox(8, abbruch, luecke(), weiter), 860, 720);
    }

    /** Fenster 3: eigener Auftrag an die KI und Forumsbeitrag. */
    private void auftragFenster() {
        GridPane g = raster();
        int z = 0;
        g.add(auftragLabel, 0, z);
        g.add(auftragFeld, 1, z++, 2, 1);
        GridPane.setValignment(auftragLabel, javafx.geometry.VPos.TOP);
        g.add(auftragHinweis, 1, z++, 2, 1);
        g.add(Oberflaeche.linie3d(), 0, z++, 3, 1);
        g.add(forum, 1, z++, 2, 1);
        g.addRow(z++, forumUrlLabel, forumUrl);
        GridPane.setColumnSpan(forumUrl, 2);
        g.add(forumHinweis, 1, z++, 2, 1);
        g.add(forumTextLabel, 0, z);
        g.add(forumText, 1, z, 2, 1);
        GridPane.setValignment(forumTextLabel, javafx.geometry.VPos.TOP);
        VBox v = inhalt(ueberschrift(I18n.t("ki.titel"), 18),
                absatz(I18n.t("ki.schritt", 2, schritte(), I18n.t("ki.s2"))), absatz(I18n.t("ki.einleitung2")),
                Oberflaeche.linie3d(), g);
        Button abbruch = Oberflaeche.farbe(new Button(I18n.t("knopf.abbrechen")), Oberflaeche.ROSA);
        abbruch.setOnAction(x -> schritt.close());
        Button weiter = Oberflaeche.farbe(new Button(I18n.t("knopf.zusammenstellen") + "  ▶"), Oberflaeche.GRUEN);
        weiter.setDefaultButton(true);
        weiter.setOnAction(x -> {
            speichern();
            zusammenstellenImHauptfenster();
        });
        zeigeSchritt(I18n.t("ki.titel") + " – " + letztesLayout, v, new HBox(8, abbruch, luecke(), weiter), 900, 760);
    }

    /**
     * Zusammenstellen ohne eigenes Fenster (seit 2.0.5, Anwender 04.12.2026): Das Schrittfenster schließt, der
     * Fortschritt läuft im Hauptfenster (mit der verwendeten Prompt-Datei), danach liegt das Paket in der
     * Zwischenablage und das Fenster "Analysepaket" öffnet sich.
     */
    private void zusammenstellenImHauptfenster() {
        if (schritt != null) {
            schritt.close();
        }
        protokoll.clear();
        zusammenstellen(() -> {
            if (letztes != null) {
                zwischenablage(letztes);
                ErgebnisFenster.zeige(stage, letztes, letztesLayout);
            }
        });
    }

    private static GridPane raster() {
        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        ColumnConstraints c0 = new ColumnConstraints();
        c0.setMinWidth(Region.USE_PREF_SIZE);
        g.getColumnConstraints().addAll(c0, c1, new ColumnConstraints());
        return g;
    }

    private void sprachenSetzen() {
        String alt = sprache.getValue();
        sprache.getItems().setAll(gruppe.getValue().sprachen());
        sprache.setValue(sprache.getItems().contains(alt) ? alt : sprache.getItems().get(0));
    }

    private void schalten() {
        boolean an = direkt.isSelected();
        sprache.setDisable(!an);
        format.setDisable(!an);
        zugtabelle.setDisable(!an);
        bahnsteige.setDisable(!an);
        signale.setDisable(!an);
        forumUrl.setDisable(!forum.isSelected());
        forumUrlLabel.setDisable(!forum.isSelected());
        forumHinweis.setDisable(!forum.isSelected());
        forumTextLabel.setDisable(!forum.isSelected());
        forumText.setDisable(!forum.isSelected());
    }

    private boolean frage(String titel, String text, String ja, String nein) {
        // Rückfragen gehören zum offenen Schrittfenster, damit es nicht hinter das Hauptfenster rutscht.
        Stage owner = schritt != null ? schritt : stage;
        return Oberflaeche.frage(owner, titel, text, ja, nein);
    }

    // ---------------------------------------------------------------- Prüfung beim Start

    /** Prüft Programm, Prompt (Webserver) und Handbuch auf neue Fassungen; jeder Download nur nach Rückfrage. */
    private void pruefeAktualisierungen(boolean vonHand) {
        Thread t = new Thread(() -> pruefung(vonHand, true), "pruefung");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Prüft Programm (optional), Prompt und Zusatzdateien auf dem Server, die Signalregeln bei Berros und das
     * Handbuch; neue Fassungen nach Rückfrage laden. Läuft im aufrufenden Hintergrund-Thread.
     */
    private void pruefung(boolean vonHand, boolean programm) {
        meldeStart(vonHand, Zusammenstellung.LAEUFT + " " + I18n.t("start.pruefe"));
        if (programm) {
            try {
                ProgrammUpdate.Stand ps = ProgrammUpdate.pruefe();
                if (ps.neu() == null) {
                    meldeStart(vonHand, Zusammenstellung.OK + " " + I18n.t("start.programmAktuell", AppVersion.text()));
                } else {
                    String inst = ps.installiert() == null ? "?" : ps.installiert().toString();
                    meldeFx(Zusammenstellung.WARNUNG + " " + I18n.t("start.programmNeu", ps.neu(), inst));
                    if (frage(I18n.t("dialog.programm.titel"), I18n.t("dialog.programm.text", ps.neu(), inst),
                            I18n.t("knopf.webseite"), I18n.t("knopf.spaeter"))) {
                        Oberflaeche.oeffne(null, ProgrammUpdate.WEBSEITE, false);
                    }
                }
            } catch (IOException | RuntimeException ex) {
                meldeStart(vonHand, Zusammenstellung.WARNUNG + " " + I18n.t("start.programmOffline", ex.getMessage()));
            }
        }
        if (Einstellungen.promptVomServer()) {
            try {
                PromptQuelle.mitgelieferteInstallieren();
                List<PromptQuelle.Neu> neu = PromptQuelle.pruefeServer();
                if (neu.isEmpty()) {
                    meldeStart(vonHand, Zusammenstellung.OK + " " + I18n.t("start.promptAktuell"));
                }
                for (PromptQuelle.Neu n : neu) {
                    if (frage(I18n.t("dialog.prompt.titel"), I18n.t("dialog.prompt.text", n.datei()),
                            I18n.t("knopf.herunterladen"), I18n.t("knopf.spaeter"))) {
                        PromptQuelle.lade(n);
                        meldeFx(Zusammenstellung.OK + " " + I18n.t("start.promptGeladen", n.datei()));
                    } else {
                        meldeFx(Zusammenstellung.WARNUNG + " " + I18n.t("start.promptNichtGeladen", n.datei()));
                    }
                }
            } catch (IOException ex) {
                meldeFx(Zusammenstellung.WARNUNG + " " + I18n.t("start.serverOffline", ex.getMessage()));
            }
        } else {
            meldeStart(vonHand, Zusammenstellung.OK + " " + I18n.t("start.promptOrdner",
                    Einstellungen.get(Einstellungen.PROMPT_ORDNER, "")));
        }
        // Signalregeln bei Berros: Hat sich die Quelle der Zusatzdatei geändert? (nur Hinweis, kein Download)
        try {
            Sprachgruppe g = gruppeWert();
            Path zusatz = PromptQuelle.aktuell(Zusatzdatei.signale(g == null ? Sprachgruppe.DE_NL : g));
            String m = SignalQuelle.meldung(SignalQuelle.pruefe(zusatz));
            if (m == null) {
                meldeStart(vonHand, Zusammenstellung.OK + " " + I18n.t("start.signaleAktuell"));
            } else {
                meldeFx(Zusammenstellung.WARNUNG + " " + m);
            }
        } catch (IOException ex) {
            meldeStart(vonHand, Zusammenstellung.WARNUNG + " " + I18n.t("start.signaleOffline", ex.getMessage()));
        }
        HandbuchSprache hs = HandbuchSprache.aus(Einstellungen.get(Einstellungen.HANDBUCH_SPRACHE, ""))
                .aufloesen(gruppeWert(), direktWert(), spracheWert());
        String adresse = Einstellungen.handbuchAdresse();
        HandbuchDownload.Stand st = HandbuchDownload.pruefe(adresse, hs);
        String name = st.datei().getFileName().toString();
        String mb = st.groesse() > 0 ? String.valueOf(Math.round(st.groesse() / 1048576.0)) : "?";
        switch (st.zustand()) {
            case AKTUELL -> meldeStart(vonHand,
                    Zusammenstellung.OK + " " + I18n.t("start.handbuchAktuell", name));
            case OFFLINE -> meldeFx(Zusammenstellung.WARNUNG + " " + I18n.t("start.handbuchOffline", name));
            case NICHT_VERFUEGBAR -> meldeFx(Zusammenstellung.FEHLT + " " + I18n.t("start.handbuchNicht", name));
            case FEHLT, NEUER -> {
                String text = st.zustand() == HandbuchDownload.Zustand.FEHLT
                        ? I18n.t("dialog.handbuch.fehlt", name, mb) : I18n.t("dialog.handbuch.neu", name, mb);
                if (frage(I18n.t("dialog.handbuch.titel"), text, I18n.t("knopf.herunterladen"),
                        I18n.t("knopf.spaeter"))) {
                    meldeFx(Zusammenstellung.LAEUFT + " " + I18n.t("status.handbuchLaedt", name));
                    try {
                        HandbuchDownload.lade(adresse, hs);
                        meldeFx(Zusammenstellung.OK + " " + I18n.t("start.handbuchGeladen", name));
                    } catch (IOException ex) {
                        meldeFx(Zusammenstellung.FEHLT + " " + I18n.t("start.handbuchFehler", ex.getMessage()));
                    }
                } else {
                    meldeFx(Zusammenstellung.WARNUNG + " " + I18n.t("start.handbuchNichtGeladen", name));
                }
            }
            default -> {
            }
        }
        if (vonHand) {
            meldeStart(vonHand, Zusammenstellung.OK + " " + I18n.t("start.fertig"));
        }
    }

    /**
     * Menü "Ansichten" > "Aktualisieren": prüft, ob Prompt, Signale und Handbuch die aktuelle Fassung haben (neue
     * nach Rückfrage laden), und legt die Dokumente in {@code <Arbeitsordner>/Dokumente} bereit. Danach lassen sie
     * sich wie nach dem Zusammenstellen ansehen und bearbeiten.
     */
    private void aktualisieren(boolean vonHand) {
        speichern();
        protokoll.clear();
        boolean anf = anfaenger.isSelected();
        Zusammenstellung.Auftrag a = new Zusammenstellung.Auftrag(layout.getValue(), gruppe.getValue(),
                Einstellungen.docsOrdner(), Einstellungen.arbeitsordner(), false, direkt.isSelected() && !anf,
                sprache.getValue(), false, false, !anf, format.getValue(), "", "", "",
                Einstellungen.handbuchAdresse(),
                HandbuchSprache.aus(Einstellungen.get(Einstellungen.HANDBUCH_SPRACHE, "")), false, false);
        ansichtAktualisieren.setDisable(true);
        Thread t = new Thread(() -> {
            // Von Hand: nur Prompt, Zusatzdateien und Handbuch; beim Start auch die Programmversion, still.
            pruefung(vonHand, !vonHand);
            try {
                Zusammenstellung.Ergebnis e = Zusammenstellung.dokumente(a, this::frage, this::meldeFx);
                Platform.runLater(() -> {
                    ansichtQuelle = e;
                    ansichtAktualisieren.setDisable(false);
                    ansichtenSchalten();
                });
            } catch (IOException | RuntimeException ex) {
                meldeFx(Zusammenstellung.FEHLT + " " + I18n.t("status.fehler",
                        ex.getMessage() == null ? ex.toString() : ex.getMessage()));
                Platform.runLater(() -> ansichtAktualisieren.setDisable(false));
            }
        }, "aktualisieren");
        t.setDaemon(true);
        t.start();
    }

    // Werte aus dem JavaFX-Thread für Hintergrund-Threads lesen
    private Sprachgruppe gruppeWert() {
        return fx(() -> gruppe.getValue());
    }

    private boolean direktWert() {
        return fx(() -> direkt.isSelected() && !anfaenger.isSelected());
    }

    private String spracheWert() {
        return fx(() -> sprache.getValue());
    }

    private static <T> T fx(java.util.concurrent.Callable<T> c) {
        if (Platform.isFxApplicationThread()) {
            try {
                return c.call();
            } catch (Exception ex) {
                return null;
            }
        }
        java.util.concurrent.FutureTask<T> f = new java.util.concurrent.FutureTask<>(c);
        Platform.runLater(f);
        try {
            return f.get();
        } catch (Exception ex) {
            return null;
        }
    }

    // ---------------------------------------------------------------- Zusammenstellen

    private void zusammenstellen(Runnable fertig) {
        speichern();
        if (schrittProtokoll != null) {
            schrittProtokoll.clear();
        }
        boolean anf = anfaenger.isSelected();
        String url = forumUrl.getText().trim();
        boolean mitText = !forumText.getText().isBlank();
        boolean mitForum = forum.isSelected() && !anf;
        if (mitForum && !(url.isEmpty() && mitText) && !url.matches("(?i)https?://\\S+")) {
            melde(Zusammenstellung.FEHLT + " " + I18n.t("status.forumUngueltig"));
            return;
        }
        letztesLayout = layout.getValue() == null ? "" : layout.getValue().getFileName().toString();
        Zusammenstellung.Auftrag auftrag = new Zusammenstellung.Auftrag(layout.getValue(), gruppe.getValue(),
                Einstellungen.docsOrdner(), Einstellungen.arbeitsordner(), alsXml.isSelected(),
                direkt.isSelected() && !anf, sprache.getValue(), direkt.isSelected() && zugtabelle.isSelected() && !anf,
                direkt.isSelected() && bahnsteige.isSelected() && !anf, direkt.isSelected() && signale.isSelected() && !anf,
                format.getValue(), mitForum ? url : "", mitForum ? forumText.getText() : "",
                anf ? "" : auftragFeld.getText(),
                Einstellungen.handbuchAdresse(),
                HandbuchSprache.aus(Einstellungen.get(Einstellungen.HANDBUCH_SPRACHE, "")),
                !anf, Einstellungen.getBool(Einstellungen.HANDBUCH_AUSZUG, true));
        Task<Zusammenstellung.Ergebnis> task = new Task<>() {
            @Override
            protected Zusammenstellung.Ergebnis call() throws IOException {
                return Zusammenstellung.ausfuehren(auftrag, AnalyseApplication.this::frage,
                        m -> Platform.runLater(() -> melde(m)));
            }
        };
        task.setOnSucceeded(e -> {
            fertig(task.getValue());
            fertig.run();
        });
        task.setOnFailed(e -> {
            Throwable t = task.getException();
            if (!(t instanceof Zusammenstellung.Abbruch)) {
                melde(Zusammenstellung.FEHLT + " " + I18n.t("status.fehler",
                        t.getMessage() == null ? t.toString() : t.getMessage()));
            }
            start.setDisable(false);
        });
        start.setDisable(true);
        letztes = null;
        ansichtQuelle = null;
        ansichtenSchalten();
        Thread th = new Thread(task, "zusammenstellung");
        th.setDaemon(true);
        th.start();
    }

    /** Kurzprüfung ohne KI: Prüfbericht für die gewählte Layout-Datei (Anwender 18.11.2026). */
    private void kurzpruefung(boolean visuell) {
        speichern();
        protokoll.clear();
        boolean anf = anfaenger.isSelected();
        letztesLayout = layout.getValue() == null ? "" : layout.getValue().getFileName().toString();
        // Sprache des Prüfberichts nach der Oberfläche: Deutsch für de und nl, sonst Englisch.
        boolean deutsch = List.of("de", "nl").contains(I18n.sprache());
        Zusammenstellung.Auftrag a = new Zusammenstellung.Auftrag(layout.getValue(),
                deutsch ? Sprachgruppe.DE_NL : Sprachgruppe.EN_FR_ES_IT,
                Einstellungen.docsOrdner(), Einstellungen.arbeitsordner(), false, direkt.isSelected() && !anf,
                sprache.getValue(), true, true, false, format.getValue(), "", "", "",
                Einstellungen.handbuchAdresse(),
                HandbuchSprache.aus(Einstellungen.get(Einstellungen.HANDBUCH_SPRACHE, "")), true,
                Einstellungen.getBool(Einstellungen.HANDBUCH_AUSZUG, true));
        if (layout.getValue() == null) {
            melde(Zusammenstellung.FEHLT + " " + I18n.t("anf2.log.keineDatei"));
            return;
        }
        kurzStart.setDisable(true);
        blockStart.setDisable(true);
        Task<Zusammenstellung.Kurz> task = new Task<>() {
            @Override
            protected Zusammenstellung.Kurz call() throws IOException {
                return Zusammenstellung.kurzpruefung(a, m -> Platform.runLater(() -> melde(m)));
            }
        };
        task.setOnSucceeded(e -> {
            letzteKurz = task.getValue();
            kurzStart.setDisable(false);
            blockStart.setDisable(false);
            if (!visuell) {
                if (a.projektdatei() != null) {
                    kurzGeprueft.add(a.projektdatei());
                }
                kurzFenster(letzteKurz);
            } else if (letzteKurz.tcd() == null) {
                melde(Zusammenstellung.FEHLT + " " + I18n.t("block.keineDatei"));
            } else {
                try {
                    melde(I18n.t("block.oeffne"));
                    // „Gleisplan neu einlesen“ in der Verkehrsleitung und nach dem Schreiben: Datei neu prüfen, der
                    // Zähler bei „Neu einlesen“ zählt mit (Anwender 16.12.2026)
                    BlockpruefungFenster.zeige(stage, letzteKurz.tcd(), letzteKurz.ergebnis(), letztesLayout,
                            layout.getValue(), () -> {
                                if (layout.getValue() != null) {
                                    einlesenZaehler.merge(layout.getValue(), 1, Integer::sum);
                                }
                                zaehlerZeigen();
                                kurzpruefung(true);
                            });
                } catch (IOException | RuntimeException ex) {
                    melde(Zusammenstellung.FEHLT + " " + I18n.t("status.fehler", String.valueOf(ex.getMessage())));
                }
            }
        });
        task.setOnFailed(e -> {
            kurzStart.setDisable(false);
            blockStart.setDisable(false);
            Throwable ex = task.getException();
            melde(Zusammenstellung.FEHLT + " " + I18n.t("status.fehler",
                    ex == null || ex.getMessage() == null ? String.valueOf(ex) : ex.getMessage()));
        });
        Thread th = new Thread(task, "kurzpruefung");
        th.setDaemon(true);
        th.start();
    }

    /** Zusammengestellt: Ordner und Fortschritt sind gefüllt; Zwischenablage und Chat-Fenster erst bei "Ausführen". */
    private void fertig(Zusammenstellung.Ergebnis e) {
        letztes = e;
        ansichtQuelle = e;
        start.setDisable(false);
        ergebnisZeigen.setDisable(false);
        oeffnen.setDisable(false);
        ansichtenSchalten();
    }

    /** Dateien und Nachrichtentext in die Zwischenablage; bearbeitete Texte werden im Protokoll genannt. */
    private void zwischenablage(Zusammenstellung.Ergebnis e) {
        ClipboardContent inhalt = new ClipboardContent();
        inhalt.putFiles(e.dateien().stream().map(Path::toFile).toList());
        inhalt.putString(e.nachricht());
        Clipboard.getSystemClipboard().setContent(inhalt);
        melde(Zusammenstellung.OK + " " + I18n.t("status.zwischenablage"));
        if (!e.bearbeitet().isEmpty()) {
            melde(Zusammenstellung.WARNUNG + " " + I18n.t("status.enthaeltBearbeitet",
                    String.join(", ", e.bearbeitet())));
        }
    }

    /**
     * Menü "Ansichten": die Dokumente sind ausgegraut, bis zusammengestellt oder über "Aktualisieren" bereitgestellt
     * wurde; ein Eintrag nur, wenn das Dokument vorhanden ist (Signale z. B. nur mit Zusatz 3 oder nach
     * "Aktualisieren").
     */
    private void ansichtenSchalten() {
        if (ansichtPrompt == null) {
            return;
        }
        ansichtPrompt.setDisable(ansichtQuelle == null || ansichtQuelle.text(Bearbeitet.Art.PROMPT).isEmpty());
        ansichtSignale.setDisable(ansichtQuelle == null || ansichtQuelle.text(Bearbeitet.Art.SIGNALE).isEmpty());
        ansichtRelease.setDisable(ansichtQuelle == null || ansichtQuelle.text(Bearbeitet.Art.RELEASE).isEmpty());
        ansichtHandbuch.setDisable(ansichtQuelle == null || ansichtQuelle.text(Bearbeitet.Art.HANDBUCH).isEmpty());
    }

    private void ansicht(Bearbeitet.Art art) {
        if (ansichtQuelle == null) {
            return;
        }
        ansichtQuelle.text(art).ifPresent(t -> TextFenster.zeige(stage, t, () -> ansichtQuelle, neu -> {
            ansichtQuelle = neu;
            for (Zusammenstellung.Status s : neu.status().subList(Math.max(0, neu.status().size() - 1),
                    neu.status().size())) {
                melde(s.symbol() + " " + s.text());
            }
            if (!Zusammenstellung.nurDokumente(neu)) {
                letztes = neu;
                zwischenablage(neu);
                ErgebnisFenster.aktualisieren(stage, neu, letztesLayout);
            }
        }));
    }

    /** Beim automatischen Start bleiben reine Erfolgsmeldungen weg, damit das Symbol im Fortschritt stehen bleibt. */
    private void meldeStart(boolean vonHand, String text) {
        if (vonHand) {
            meldeFx(text);
        }
    }

    private void meldeFx(String text) {
        Platform.runLater(() -> melde(text));
    }

    private void melde(String text) {
        if (protokoll != null) {
            protokoll.appendText(text + "\n");
        }
        if (schrittProtokoll != null) {
            schrittProtokoll.appendText(text + "\n");
        }
    }
}
