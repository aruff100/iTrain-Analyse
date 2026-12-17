package com.example.itrain_analyse;

import java.util.List;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * Dialog „Auf der Anlage nachmessen“ (Anwender 17.12.2026): verbindet sich über XML TrainControl mit iTrain, zeichnet
 * die Einfahrt des gewählten Zugs in diesen Block bis zum Halt auf und fragt danach den von Hand gemessenen Abstand
 * der Zugspitze vom Blockende ab. Ein QR-Code öffnet dieselben Schritte auf dem Handy. Das Ergebnis erscheint als
 * Treppe über dem Bremsdreieck.
 *
 * <p>Ein Kreisverkehr ist nicht nötig: Der Zug kann über eine Route, ein Ziel oder von Hand von Block zu Block
 * hineinfahren; es zählt nur die Einfahrt mit Halt in diesem Block.
 */
final class MessDialog {

    /**
     * Was das Blockfenster mitgibt: Zeichnung der Fahrtrichtung, aktuelle Rechnung, Bahnsteig dieser Richtung und
     * das Übernehmen einer neuen Stopp-Position (Wert wie in iTrain).
     */
    record Zusatz(java.util.function.Consumer<javafx.scene.canvas.GraphicsContext> zeichner,
                  java.util.function.Supplier<Bremsweg.Fall> fall, Bremsweg.Bahnsteig bahnsteig,
                  java.util.function.Consumer<Double> stoppUebernehmen) {
    }

    static final String HOST = "xtcRechner";
    static final String PORT = "xtcPort";
    static final String ZUG = "messZug";

    private final Stage stage = new Stage();
    private final String block;
    private final double laenge;
    private final boolean nachNext;
    private final Runnable nachMessung;
    private final TextField host = new TextField(Einstellungen.get(HOST, "localhost"));
    private final TextField port = new TextField(Einstellungen.get(PORT, String.valueOf(XtcMessung.PORT_VORGABE)));
    private final Label verbindung = new Label();
    private final ComboBox<String> zugBox = new ComboBox<>();
    private final Label meldung = new Label();
    private final Label phaseText = new Label();
    private final Label stufenText = new Label();
    private final javafx.scene.canvas.Canvas zoomBild = new javafx.scene.canvas.Canvas(640, 330);
    private final Label tempo = new Label();
    private final Label sollText = new Label();
    private final TextField gemessenFeld = new TextField();
    private final VBox messBereich = new VBox(6);
    private final TextArea bewertung = new TextArea();
    private final Button start = Oberflaeche.farbe(new Button("▶  " + Tr.t("Messung über iTrain gestartet", "Measurement started via iTrain")),
            Oberflaeche.GRUEN);
    private final Button abbrechen = Oberflaeche.farbe(new Button("■  " + Tr.t("Abbrechen", "Cancel")),
            Oberflaeche.ROSA);
    private XtcMessung lauf;
    private Bremsmessung letzte;
    private final Zusatz zusatz;
    private final Button stoppKnopf = Oberflaeche.farbe(new Button(), Oberflaeche.GELB);
    /** Vorige gültige Messung, falls eine laufende abbricht (die laufende liegt live in der Ablage). */
    private Bremsmessung vorher;
    private volatile byte[] bildCache;
    private volatile long bildZeit;
    private volatile byte[] zoomCache;
    private volatile long zoomZeit;
    private long letzteAnzeige;

    private MessDialog(Window owner, String block, double laenge, boolean nachNext, String zugVorschlag,
                       Runnable nachMessung, Zusatz zusatz) {
        this.zusatz = zusatz == null ? new Zusatz(null, () -> null, null, null) : zusatz;
        this.block = block;
        this.laenge = laenge;
        this.nachNext = nachNext;
        this.nachMessung = nachMessung == null ? () -> { } : nachMessung;
        stage.initOwner(owner);
        String richtung = nachNext ? Tr.t("Fahrt nach „Nächste“", "Travel to “Next”")
                : Tr.t("Fahrt nach „Vorherige“", "Travel to “Previous”");
        stage.setTitle(Tr.t("Auf der Anlage nachmessen – Block ", "Measure on the layout – block ") + block);

        Label titel = new Label(Tr.t("Bremsweg auf der Anlage nachmessen: ", "Measure braking on the layout: ") + block
                + "  –  " + richtung);
        titel.setFont(Font.font(null, FontWeight.BOLD, 14));
        Label anleitung = new Label(Tr.t("""
                1. In iTrain XML TrainControl einschalten (Optionen → Voreinstellungen → Fernbedienung → XML TrainControl).
                2. Zug wählen und „Messung über iTrain gestartet“ drücken – ab jetzt zeichnet das Programm auf.
                3. Den Zug mit iTrain in diesen Block fahren und dort halten lassen – über eine Route, ein Ziel oder von Hand von Block zu Block.
                4. Danach nachmessen, wie weit die Zugspitze vor dem Blockende steht, und den Wert eintragen.""", """
                1. Enable XML TrainControl in iTrain (Options → Preferences → Remote control → XML TrainControl).
                2. Choose the train and press “Measurement started via iTrain” – from now on the program records.
                3. Let iTrain drive the train into this block and stop there – by a route, a destination or by hand from block to block.
                4. Then measure how far the front of the train stands before the block end and enter the value."""));
        anleitung.setWrapText(true);

        port.setPrefColumnCount(5);
        Button verbinden = Oberflaeche.farbe(new Button(Tr.t("Verbinden", "Connect")), Oberflaeche.BLAU);
        verbinden.setOnAction(e -> verbinden(zugVorschlag));
        host.setPrefColumnCount(14);
        Label lHost = new Label(Tr.t("iTrain-Rechner:", "iTrain computer:"));
        Label lPort = new Label(Tr.t("Port:", "Port:"));
        for (Label x : new Label[]{lHost, lPort}) {
            x.setMinWidth(Region.USE_PREF_SIZE);
        }
        verbinden.setMinWidth(Region.USE_PREF_SIZE);
        HBox zeileVerbFelder = new HBox(8, lHost, host, lPort, port, verbinden);
        zeileVerbFelder.setAlignment(Pos.CENTER_LEFT);
        verbindung.setWrapText(true);
        VBox zeileVerb = new VBox(4, zeileVerbFelder, verbindung);

        zugBox.setPrefWidth(220);
        HBox zeileZug = new HBox(8, new Label(Tr.t("Zug:", "Train:")), zugBox, start, abbrechen);
        zeileZug.setAlignment(Pos.CENTER_LEFT);
        start.setDisable(true);
        abbrechen.setDisable(true);
        start.setOnAction(e -> starten());
        abbrechen.setOnAction(e -> {
            if (lauf != null) {
                lauf.stoppe();
            }
            abbrechen.setDisable(true);
            start.setDisable(false);
            meldung.setText(Tr.t("Abgebrochen.", "Cancelled."));
        });

        meldung.setWrapText(true);
        meldung.setFont(Font.font(null, FontWeight.SEMI_BOLD, 13));
        tempo.setFont(Font.font(null, FontWeight.BOLD, 22));
        tempo.setStyle("-fx-text-fill: #a33f00;");

        sollText.setWrapText(true);
        sollText.setFont(Font.font(null, FontWeight.SEMI_BOLD, 13));
        gemessenFeld.setPromptText(Tr.t("z. B. 6,5", "e.g. 6.5"));
        gemessenFeld.setPrefColumnCount(6);
        Button uebernehmen = Oberflaeche.farbe(new Button(Tr.t("Übernehmen", "Apply")), Oberflaeche.GRUEN);
        uebernehmen.setOnAction(e -> {
            Double v = MessWeb.zahl(gemessenFeld.getText());
            if (v != null) {
                gemessen(v);
            }
        });
        HBox zeileMess = new HBox(8, new Label(Tr.t("Gemessen: Zugspitze", "Measured: train front")), gemessenFeld,
                new Label(Tr.t("cm vor dem Blockende", "cm before the block end")), uebernehmen);
        zeileMess.setAlignment(Pos.CENTER_LEFT);
        stoppKnopf.setOnAction(e -> stoppUebernehmen());
        stoppKnopf.setVisible(false);
        stoppKnopf.setManaged(false);
        messBereich.getChildren().addAll(sollText, zeileMess, stoppKnopf);
        messBereich.setVisible(false);
        messBereich.setManaged(false);

        bewertung.setEditable(false);
        bewertung.setWrapText(true);
        bewertung.setPrefRowCount(7);

        // QR-Code für das Handy
        ImageView qr = new ImageView();
        Label adresse = new Label();
        adresse.setWrapText(true);
        adresse.setMaxWidth(190);
        try {
            String url = MessWeb.starte();
            MessWeb.verbinden(this::zustand, this::gemessen, this::bild, this::zoom, this::stoppUebernehmen);
            qr.setImage(qrBild(url, 180));
            adresse.setText(Tr.t("Auf dem Handy mitlesen und eintragen: ", "Follow and enter on the phone: ") + url);
        } catch (java.io.IOException ex) {
            adresse.setText(Tr.t("Handy-Seite nicht verfügbar: ", "Phone page not available: ") + ex.getMessage());
        }
        VBox qrBox = new VBox(6, qr, adresse);

        // Anwender 17.12.2026: im Dialog dieselben Angaben wie auf dem Handy
        phaseText.setFont(Font.font(null, FontWeight.BOLD, 14));
        phaseText.setWrapText(true);
        stufenText.setFont(Font.font("Monospaced", 12));
        stufenText.setMinHeight(Region.USE_PREF_SIZE);
        HBox kopf = new HBox(16, new VBox(4, phaseText, stufenText), tempo);
        VBox links = new VBox(10, titel, anleitung, zeileVerb, zeileZug, meldung, kopf, zoomBild, messBereich,
                bewertung);
        VBox.setVgrow(bewertung, Priority.ALWAYS);
        HBox.setHgrow(links, Priority.ALWAYS);
        Button zu = Oberflaeche.farbe(new Button(Tr.t("Schließen", "Close")), Oberflaeche.ROSA);
        zu.setOnAction(e -> stage.close());
        Region l = new Region();
        HBox.setHgrow(l, Priority.ALWAYS);
        VBox root = new VBox(10, new HBox(16, links, qrBox), new HBox(l, zu));
        root.setPadding(new Insets(12));
        Scene sc = new Scene(new javafx.scene.control.ScrollPane(root), 900, 900);
        Farben.anwenden(sc);
        Oberflaeche.pastellAlle(root);
        stage.setScene(sc);
        stage.setOnHidden(e -> {
            if (lauf != null) {
                lauf.stoppe();
            }
            MessWeb.verbinden(() -> null, v -> { }, null, null, () -> { });
        });
        letzte = Bremsmessung.zu(block, nachNext ? 1 : 0);
        kopfZeigen();
        if (letzte != null) {
            bewertungZeigen();
        }
        verbinden(zugVorschlag);
    }

    static void zeige(Window owner, String block, double laenge, boolean nachNext, String zugVorschlag,
                      Runnable nachMessung) {
        zeige(owner, block, laenge, nachNext, zugVorschlag, nachMessung, null);
    }

    static void zeige(Window owner, String block, double laenge, boolean nachNext, String zugVorschlag,
                      Runnable nachMessung, Zusatz zusatz) {
        new MessDialog(owner, block, laenge, nachNext, zugVorschlag, nachMessung, zusatz).stage.show();
    }

    /**
     * Bild der Fahrtrichtung für das Handy (Anwender 17.12.2026: dieselben Informationen wie im Blockfenster –
     * Dreieck, Balken, Treppe). Wird auf dem JavaFX-Thread gezeichnet; höchstens alle 400 ms neu.
     */
    private byte[] bild() {
        if (zusatz.zeichner() == null) {
            return null;
        }
        if (bildCache != null && System.currentTimeMillis() - bildZeit < 400) {
            return bildCache;
        }
        java.util.concurrent.CompletableFuture<byte[]> f = new java.util.concurrent.CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                javafx.scene.canvas.Canvas c = new javafx.scene.canvas.Canvas(BlockAnzeiger.BREITE,
                        BlockAnzeiger.HOEHE_EINE);
                zusatz.zeichner().accept(c.getGraphicsContext2D());
                // Nur die Fahrtrichtung, ohne Blockangaben oben (Handy, Anwender 17.12.2026)
                javafx.scene.SnapshotParameters sp = new javafx.scene.SnapshotParameters();
                sp.setViewport(new javafx.geometry.Rectangle2D(0, 196, BlockAnzeiger.BREITE,
                        BlockAnzeiger.HOEHE_EINE - 196));
                javafx.scene.image.WritableImage img = c.snapshot(sp, null);
                f.complete(png(img));
            } catch (RuntimeException ex) {
                f.complete(null);
            }
        });
        try {
            byte[] b = f.get(3, java.util.concurrent.TimeUnit.SECONDS);
            if (b != null) {
                bildCache = b;
                bildZeit = System.currentTimeMillis();
            }
            return b;
        } catch (Exception ex) {
            return bildCache;
        }
    }

    /** Vergrößertes Bremsen für das Handy (Geschwindigkeit über Position); höchstens alle 400 ms neu. */
    private byte[] zoom() {
        if (zoomCache != null && System.currentTimeMillis() - zoomZeit < 400) {
            return zoomCache;
        }
        java.util.concurrent.CompletableFuture<byte[]> f = new java.util.concurrent.CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                XtcMessung l = lauf;
                Bremsmessung m = l != null && l.messung() != null ? l.messung() : letzte;
                javafx.scene.canvas.Canvas c = new javafx.scene.canvas.Canvas(900, 520);
                MessZoom.zeichnen(c.getGraphicsContext2D(), 900, 520, m, zusatz.fall().get(), laenge);
                f.complete(png(c.snapshot(null, null)));
            } catch (RuntimeException ex) {
                f.complete(null);
            }
        });
        try {
            byte[] b = f.get(3, java.util.concurrent.TimeUnit.SECONDS);
            if (b != null) {
                zoomCache = b;
                zoomZeit = System.currentTimeMillis();
            }
            return b;
        } catch (Exception ex) {
            return zoomCache;
        }
    }

    /** Neue Stopp-Position aus der Messung übernehmen (in die Änderungen des Blockfensters). */
    private void stoppUebernehmen() {
        Bremsmessung b = letzte;
        Double neu = b == null ? null : b.neueStoppPosition();
        if (neu == null || zusatz.stoppUebernehmen() == null) {
            return;
        }
        zusatz.stoppUebernehmen().accept(neu);
        stoppKnopf.setText("✔ " + Tr.t("Stopp-Position ", "Stop position ") + Bremsmessung.z(neu)
                + Tr.t(" cm vorgemerkt – im Blockfenster „Änderungen übernehmen“, dann erneut fahren und messen",
                " cm noted – press “Apply changes” in the block window, then drive and measure again"));
        stoppKnopf.setDisable(true);
    }

    private static byte[] png(javafx.scene.image.WritableImage img) {
        int w = (int) img.getWidth();
        int h = (int) img.getHeight();
        java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        int[] zeile = new int[w];
        javafx.scene.image.PixelReader r = img.getPixelReader();
        for (int y = 0; y < h; y++) {
            r.getPixels(0, y, w, 1, javafx.scene.image.PixelFormat.getIntArgbInstance(), zeile, 0, w);
            bi.setRGB(0, y, w, 1, zeile, 0, w);
        }
        try (java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream()) {
            javax.imageio.ImageIO.write(bi, "png", o);
            return o.toByteArray();
        } catch (java.io.IOException ex) {
            return null;
        }
    }

    private int portZahl() {
        try {
            return Integer.parseInt(port.getText().trim());
        } catch (NumberFormatException ex) {
            return XtcMessung.PORT_VORGABE;
        }
    }

    private void verbinden(String vorschlag) {
        Einstellungen.set(HOST, host.getText().trim());
        Einstellungen.set(PORT, String.valueOf(portZahl()));
        verbindung.setText(Tr.t("prüfe …", "checking …"));
        String h = host.getText();
        int p = portZahl();
        Thread.ofVirtual().start(() -> {
            String version = XtcMessung.begruessung(h, p, 1500);
            List<String> zuege = List.of();
            if (version != null) {
                try {
                    zuege = XtcMessung.zuege(h, p);
                } catch (java.io.IOException ex) {
                    // bleibt leer
                }
            }
            List<String> z = zuege;
            Platform.runLater(() -> {
                if (version == null) {
                    verbindung.setText(Tr.t("XML TrainControl antwortet nicht. Läuft iTrain, ist XML TrainControl "
                            + "eingeschaltet und die Adresse richtig?", "XML TrainControl does not answer. Is iTrain "
                            + "running, XML TrainControl enabled and the address correct?"));
                    verbindung.setStyle("-fx-text-fill: #c62828;");
                    start.setDisable(true);
                    return;
                }
                verbindung.setText("✔ " + version);
                verbindung.setStyle("-fx-text-fill: #2e7d32;");
                String alt = zugBox.getValue();
                String gemerkt = Einstellungen.get(ZUG, "");
                zugBox.getItems().setAll(z);
                // Anwender 17.12.2026: zuletzt gemessener Zug, sonst der Zug des Blockfensters, sonst der erste
                if (alt != null && z.contains(alt)) {
                    zugBox.setValue(alt);
                } else if (z.contains(gemerkt)) {
                    zugBox.setValue(gemerkt);
                } else if (vorschlag != null && z.contains(vorschlag)) {
                    zugBox.setValue(vorschlag);
                } else if (!z.isEmpty()) {
                    zugBox.setValue(z.get(0));
                }
                start.setDisable(z.isEmpty());
            });
        });
    }

    private void starten() {
        String zug = zugBox.getValue();
        if (zug == null) {
            return;
        }
        Einstellungen.set(ZUG, zug);
        if (lauf != null) {
            lauf.stoppe();
        }
        messBereich.setVisible(false);
        messBereich.setManaged(false);
        bewertung.clear();
        vorher = Bremsmessung.zu(block, nachNext ? 1 : 0);
        lauf = new XtcMessung(zug, block, nachNext, laenge, m -> Platform.runLater(() -> anzeigen(m)));
        lauf.bahnsteig = zusatz.bahnsteig();
        lauf.starte(host.getText(), portZahl());
        start.setDisable(true);
        abbrechen.setDisable(false);
    }

    private void anzeigen(XtcMessung m) {
        if (m != lauf) {
            return;
        }
        kopfZeigen();
        meldung.setText(m.meldung());
        tempo.setText(m.stand() == XtcMessung.Stand.AUFZEICHNEN ? Bremsmessung.z(m.ist()) + " km/h" : "");
        if (m.stand() == XtcMessung.Stand.AUFZEICHNEN && m.messung() != null) {
            // Treppe wächst live im Blockfenster und auf dem Handy (Blockfenster höchstens alle 300 ms neu)
            Bremsmessung.ablegen(m.messung());
            long jetzt = System.currentTimeMillis();
            if (jetzt - letzteAnzeige > 300) {
                letzteAnzeige = jetzt;
                nachMessung.run();
            }
        }
        if (m.stand() == XtcMessung.Stand.FERTIG) {
            start.setDisable(false);
            abbrechen.setDisable(true);
            Bremsmessung b = m.messung();
            if (b != null) {
                letzte = b;
                if (b.abbruch == null) {
                    Bremsmessung.ablegen(b);
                    b.speichern();
                } else if (vorher != null) {
                    Bremsmessung.ablegen(vorher);
                } else {
                    Bremsmessung.loeschen(block, nachNext ? 1 : 0);
                }
                nachMessung.run();
                bewertungZeigen();
            }
        }
    }

    /** Phase, Stufen und vergrößertes Bremsen im Dialog (wie auf dem Handy). */
    private void kopfZeigen() {
        MessWeb.Zustand z = zustand();
        phaseText.setText(z.phase());
        stufenText.setText(String.join("\n", z.stufen()));
        XtcMessung l = lauf;
        Bremsmessung m = l != null && l.messung() != null ? l.messung() : letzte;
        MessZoom.zeichnen(zoomBild.getGraphicsContext2D(), zoomBild.getWidth(), zoomBild.getHeight(), m,
                zusatz.fall().get(), laenge);
    }

    private void bewertungZeigen() {
        kopfZeigen();
        Bremsmessung b = letzte;
        bewertung.setText(String.join("\n\n", b.bewertung()));
        if (b.abbruch == null && b.halt != null) {
            sollText.setText(b.haltText() + "\n" + Tr.t("iTrain rechnet: Die Zugspitze steht ", "iTrain calculates: "
                    + "the front of the train stands ") + Bremsmessung.z(b.haltVorEnde()) + Tr.t(" cm vor dem "
                    + "Blockende. Miss jetzt auf der Anlage nach.", " cm before the block end. Now measure on the layout."));
            Double neu = b.neueStoppPosition();
            boolean zeigen = neu != null && zusatz.stoppUebernehmen() != null;
            if (zeigen && !stoppKnopf.isDisabled()) {
                stoppKnopf.setText(Tr.t("Stopp-Position übernehmen: ", "Apply stop position: ") + Bremsmessung.z(neu)
                        + " cm");
            }
            stoppKnopf.setVisible(zeigen);
            stoppKnopf.setManaged(zeigen);
            messBereich.setVisible(true);
            messBereich.setManaged(true);
            if (b.gemessenVorEnde != null) {
                gemessenFeld.setText(Bremsmessung.z(b.gemessenVorEnde));
            }
        }
    }

    private void gemessen(double v) {
        Bremsmessung b = letzte;
        if (b == null || b.halt == null) {
            return;
        }
        b.gemessenVorEnde = v;
        b.speichern();
        stoppKnopf.setDisable(false);
        gemessenFeld.setText(Bremsmessung.z(v));
        bewertungZeigen();
        nachMessung.run();
    }

    /** Für die Handy-Seite (aus dem Server-Thread; liest nur). */
    private MessWeb.Zustand zustand() {
        XtcMessung m = lauf;
        Bremsmessung b = letzte;
        boolean fertig = b != null && b.abbruch == null && b.halt != null;
        String text = m != null ? m.meldung() : Tr.t("Messung im Programm starten.", "Start the measurement in the program.");
        String t = m != null && m.stand() == XtcMessung.Stand.AUFZEICHNEN ? Bremsmessung.z(m.ist()) + " km/h" : "";
        String soll = fertig ? Tr.t("iTrain rechnet: Zugspitze ", "iTrain calculates: train front ")
                + Bremsmessung.z(b.haltVorEnde()) + Tr.t(" cm vor dem Blockende", " cm before the block end") : "";
        // Anwender 17.12.2026: auf dem Handy Phase, aktuelle Stufe und die Stufen der Reihe nach
        String phase;
        String stufe = "";
        List<String> stufen = new java.util.ArrayList<>();
        Bremsmessung lm = m != null && m.messung() != null ? m.messung() : b;
        if (lm != null) {
            List<Bremsmessung.Punkt> p = lm.punkteKopie();
            int nr = 0;
            for (int i = 1; i < p.size(); i++) {
                if (Math.abs(p.get(i).v() - p.get(i - 1).v()) > 0.05) {
                    nr++;
                    stufen.add(String.format(java.util.Locale.GERMANY, "%2d: %5.1f → %5.1f km/h  (%+.1f)  %4.1f cm  %4d ms",
                            nr, p.get(i - 1).v(), p.get(i).v(), p.get(i).v() - p.get(i - 1).v(), p.get(i).pos(),
                            p.get(i).t() - p.get(i - 1).t()));
                }
            }
            if (stufen.size() > 8) {
                stufen = new java.util.ArrayList<>(stufen.subList(stufen.size() - 8, stufen.size()));
            }
            if (m != null && m.stand() == XtcMessung.Stand.AUFZEICHNEN) {
                stufe = Tr.t("Stufe ", "Step ") + nr + ": " + Bremsmessung.z(m.ist()) + " km/h";
            }
        }
        if (m == null) {
            phase = b != null ? Tr.t("Gespeicherte Messung: ", "Saved measurement: ") + b.kurz()
                    : Tr.t("Im Programm Zug wählen und „Messung über iTrain gestartet“ drücken.",
                    "Choose the train in the program and press “Measurement started via iTrain”.");
        } else if (m.stand() == XtcMessung.Stand.WARTEN) {
            phase = Tr.t("Warten auf die Einfahrt …", "Waiting for the entry …");
        } else if (m.stand() == XtcMessung.Stand.AUFZEICHNEN) {
            phase = m.soll() <= 0.05 ? Tr.t("Halt eingeleitet – iTrain bremst auf 0", "Stop initiated – iTrain brakes to 0")
                    : m.soll() < m.ist() - 0.05 ? Tr.t("Bremsen auf ", "Braking to ") + Bremsmessung.z(m.soll()) + " km/h"
                    : Tr.t("Einfahrt, Soll ", "Entry, target ") + Bremsmessung.z(m.soll()) + " km/h";
        } else if (fertig) {
            phase = Tr.t("Gehalten – jetzt nachmessen", "Stopped – now measure");
        } else {
            phase = m.meldung();
        }
        Double neu = b == null ? null : b.neueStoppPosition();
        String stoppNeu = neu == null || zusatz.stoppUebernehmen() == null ? "" : stoppKnopf.isDisabled()
                ? stoppKnopf.getText() : Tr.t("Stopp-Position übernehmen: ", "Apply stop position: ") + Bremsmessung.z(neu)
                + " cm";
        if (fertig) {
            soll = b.haltText() + " " + soll;
        }
        return new MessWeb.Zustand(Tr.t("Block ", "Block ") + block, text, t, soll, fertig,
                m != null && b != null && b.gemessenVorEnde != null, b == null ? List.of() : b.bewertung(), phase,
                stufe, stufen,
                stoppNeu);
    }

    /** QR-Code als Bild (schwarz auf weiß, mit Rand), wie in iTrain-Logistik. */
    static javafx.scene.image.Image qrBild(String text, int groesse) {
        com.example.itrain_analyse.qr.QrCode q = com.example.itrain_analyse.qr.QrCode.encodeText(text,
                com.example.itrain_analyse.qr.QrCode.Ecc.MEDIUM);
        int rand = 4;
        int module = q.size + 2 * rand;
        int skala = Math.max(1, groesse / module);
        int px = module * skala;
        WritableImage bild = new WritableImage(px, px);
        PixelWriter w = bild.getPixelWriter();
        for (int y = 0; y < px; y++) {
            for (int x = 0; x < px; x++) {
                int mx = x / skala - rand;
                int my = y / skala - rand;
                boolean schwarz = mx >= 0 && my >= 0 && mx < q.size && my < q.size && q.getModule(mx, my);
                w.setArgb(x, y, schwarz ? 0xFF000000 : 0xFFFFFFFF);
            }
        }
        return bild;
    }
}
