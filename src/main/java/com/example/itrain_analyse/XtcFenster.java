package com.example.itrain_analyse;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Fenster „Bremsen messen (XTC)“ der Visuellen Blockprüfung (Anwender 15.12.2026): verbindet sich mit iTrain, zeigt
 * jeden Halt mit Bremsbeginn, Halteposition und Verzögerung und übernimmt die Verzögerung beim Halt je Lok in die
 * Rechnung.
 */
final class XtcFenster {

    /** Eine Tabellenzeile: Halt mit der Lok des Zugs. */
    private record Zeile(XtcMessung.Halt h, String lok) {
    }

    private static final DateTimeFormatter UHR = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final BlockpruefungFenster vl;
    private final Map<String, String> lokJeZug = new java.util.HashMap<>();
    private final Stage stage = new Stage();
    private final ObservableList<Zeile> halte = FXCollections.observableArrayList();
    private final ObservableList<String[]> jeLok = FXCollections.observableArrayList();
    private final Label status = new Label();
    private XtcMessung.Messung messung;

    private XtcFenster(BlockpruefungFenster vl) {
        this.vl = vl;
    }

    static void zeige(Window owner, BlockpruefungFenster vl) {
        new XtcFenster(vl).aufbauen(owner);
    }

    private void aufbauen(Window owner) {
        stage.initOwner(owner);
        stage.setTitle(Tr.t("Bremsen messen (XTC)", "Measure braking (XTC)"));
        Label kopf = new Label(Tr.t("Bremsen messen über die XTC-Schnittstelle von iTrain",
                "Measure braking via the XTC interface of iTrain"));
        kopf.setFont(Font.font(null, FontWeight.BOLD, 15));
        Label text = new Label(Tr.t("In iTrain die XTC-Schnittstelle einschalten (Port 7128) und dieselbe Anlage "
                + "öffnen. „Start“ drücken und Züge fahren lassen, auf der echten Anlage oder in der Simulation. Jeder "
                + "Halt in einem Block erscheint in der Tabelle. Gemessen wird, wie stark iTrain die Lok vom Befehl "
                + "„Halt“ bis zum Stillstand bremst. Mit „Messwerte übernehmen“ rechnet die Visuelle Blockprüfung den "
                + "letzten Abschnitt mit diesem Wert statt nur mit der Trägheit der Lok. In der Simulation fehlt die "
                + "Reaktionsverzögerung; die Rechnung rechnet sie weiter dazu.",
                "In iTrain switch on the XTC interface (port 7128) and open the same layout. Press “Start” and let "
                + "trains run, on the real layout or in the simulation. Every stop in a block appears in the table. It "
                + "measures how hard iTrain brakes the loco from the command “stop” to standstill. With “Use measured "
                + "values” the visual block check calculates the last section with this value instead of the inertia "
                + "of the loco only. The simulation has no reaction delay; the calculation still adds it."));
        text.setWrapText(true);
        text.setMinHeight(Region.USE_PREF_SIZE);

        TextField host = new TextField(XtcMessung.HOST);
        host.setPrefColumnCount(12);
        TextField port = new TextField(String.valueOf(XtcMessung.PORT));
        port.setPrefColumnCount(5);
        Button start = Oberflaeche.farbe(new Button("▶  " + Tr.t("Start", "Start")), Oberflaeche.GRUEN);
        Button stopp = Oberflaeche.farbe(new Button("■  " + Tr.t("Stopp", "Stop")), Oberflaeche.ORANGE);
        stopp.setDisable(true);
        start.setOnAction(e -> {
            int p;
            try {
                p = Integer.parseInt(port.getText().strip());
            } catch (NumberFormatException ex) {
                status.setText(Tr.t("Port ist keine Zahl.", "Port is not a number."));
                return;
            }
            String h = host.getText().strip();
            start.setDisable(true);
            status.setText(Tr.t("Verbinde mit iTrain …", "Connecting to iTrain …"));
            Thread t = new Thread(() -> {
                List<String> zuege;
                try {
                    zuege = XtcMessung.zuege(h, p);
                } catch (IOException ex) {
                    Platform.runLater(() -> {
                        status.setText(Tr.t("Keine Verbindung zu iTrain (", "No connection to iTrain (") + h + ":" + p
                                + "): " + ex.getMessage() + Tr.t(". Läuft iTrain mit eingeschalteter XTC-Schnittstelle?",
                                ". Is iTrain running with the XTC interface switched on?"));
                        start.setDisable(false);
                    });
                    return;
                }
                Platform.runLater(() -> {
                    if (zuege.isEmpty()) {
                        status.setText(Tr.t("iTrain meldet keine Züge.", "iTrain reports no trains."));
                        start.setDisable(false);
                        return;
                    }
                    messung = XtcMessung.starte(h, p, zuege, halt -> Platform.runLater(() -> neu(halt)),
                            f -> Platform.runLater(() -> status.setText(f)));
                    stopp.setDisable(false);
                    status.setText(String.format(Locale.GERMANY, Tr.t("Messung läuft: %d Züge. Züge fahren lassen.",
                            "Measuring: %d trains. Let the trains run."), zuege.size()));
                });
            }, "xtc-start");
            t.setDaemon(true);
            t.start();
        });
        stopp.setOnAction(e -> {
            beenden();
            start.setDisable(false);
            stopp.setDisable(true);
            status.setText(Tr.t("Messung beendet.", "Measuring stopped.") + " " + halte.size()
                    + Tr.t(" Halte gemessen.", " stops measured."));
        });
        HBox verbindung = new HBox(8, new Label("iTrain:"), host, new Label("Port:"), port, start, stopp);
        verbindung.setAlignment(Pos.CENTER_LEFT);

        TableView<Zeile> tabelle = new TableView<>(halte);
        tabelle.getColumns().add(spalte(Tr.t("Zeit", "Time"), z -> UHR.format(Instant.ofEpochMilli(z.h().zeit())
                .atZone(ZoneId.systemDefault())), 70));
        tabelle.getColumns().add(spalte(Tr.t("Zug", "Train"), z -> z.h().zug(), 130));
        tabelle.getColumns().add(spalte(Tr.t("Lok", "Loco"), Zeile::lok, 100));
        tabelle.getColumns().add(spalte(Tr.t("Block", "Block"), z -> z.h().block(), 120));
        tabelle.getColumns().add(spalte(Tr.t("Bremsposition", "Brake position"), z -> z.h().bremse() == null
                ? Tr.t("dynamisch", "dynamic") : cm(z.h().bremse()), 105));
        tabelle.getColumns().add(spalte(Tr.t("Einfahrt", "Entry"), z -> kmh(z.h().vEin()), 70));
        tabelle.getColumns().add(spalte(Tr.t("Bremsbeginn", "Brake start"), z -> cm(z.h().posBremsbeginn()), 85));
        tabelle.getColumns().add(spalte(Tr.t("Halt ab", "Stop from"), z -> kmh(z.h().vHalt()) + " / "
                + cm(z.h().posHaltBeginn()), 135));
        tabelle.getColumns().add(spalte(Tr.t("Steht bei", "Stands at"), z -> cm(z.h().posStand()), 75));
        tabelle.getColumns().add(spalte(Tr.t("Stopp-Position", "Stop position"), z -> cm(z.h().stopp()), 105));
        tabelle.getColumns().add(spalte(Tr.t("Abweichung", "Deviation"), z -> String.format(Locale.GERMANY,
                "%+.1f cm", z.h().abweichung()), 90));
        tabelle.getColumns().add(spalte(Tr.t("Verzögerung", "Deceleration"), z -> String.format(Locale.GERMANY,
                "%.1f km/h je s", z.h().verzoegerung()), 110));
        tabelle.setPlaceholder(new Label(Tr.t("Noch kein Halt gemessen.", "No stop measured yet.")));
        VBox.setVgrow(tabelle, Priority.ALWAYS);

        Label zusammenKopf = new Label(Tr.t("Je Lok (Median aller Halte dieser Messung)",
                "Per loco (median of all stops of this measurement)"));
        zusammenKopf.setStyle("-fx-font-weight: bold;");
        TableView<String[]> lokTabelle = new TableView<>(jeLok);
        lokTabelle.getColumns().add(zelle(Tr.t("Lok", "Loco"), 0, 140));
        lokTabelle.getColumns().add(zelle(Tr.t("Halte", "Stops"), 1, 60));
        lokTabelle.getColumns().add(zelle(Tr.t("Gemessen", "Measured"), 2, 120));
        lokTabelle.getColumns().add(zelle(Tr.t("Bisher gespeichert", "Saved so far"), 3, 140));
        lokTabelle.setPrefHeight(150);
        lokTabelle.setPlaceholder(new Label(""));

        Button uebernehmen = Oberflaeche.farbe(new Button("✔  " + Tr.t("Messwerte übernehmen", "Use measured values")),
                Oberflaeche.GRUEN);
        uebernehmen.setOnAction(e -> uebernehmen());
        Button loeschen = Oberflaeche.farbe(new Button(Tr.t("Gespeicherte Messwerte löschen",
                "Delete saved values")), Oberflaeche.ORANGE);
        loeschen.setOnAction(e -> loeschen());
        Button fertig = Oberflaeche.farbe(new Button(I18n.t("knopf.fertig")), Oberflaeche.ROSA);
        fertig.setOnAction(e -> stage.close());
        Region luecke = new Region();
        HBox.setHgrow(luecke, Priority.ALWAYS);
        HBox knoepfe = new HBox(8, uebernehmen, loeschen, luecke, fertig);
        knoepfe.setAlignment(Pos.CENTER_LEFT);
        status.setWrapText(true);
        status.setStyle("-fx-font-size: 11px;");

        VBox inhalt = new VBox(10, kopf, text, verbindung, tabelle, zusammenKopf, lokTabelle, status, knoepfe);
        inhalt.setPadding(new Insets(12));
        stage.setOnHidden(e -> beenden());
        stage.setScene(new Scene(inhalt, 1260, 720));
        lokListe();
        stage.show();
    }

    private void neu(XtcMessung.Halt h) {
        String lok = lokJeZug.computeIfAbsent(h.zug(), z -> {
            String l = vl.lokVon(z);
            return l == null ? "?" : l;
        });
        halte.add(0, new Zeile(h, lok));
        lokListe();
    }

    private Map<String, List<Double>> messwerte() {
        Map<String, List<Double>> m = new LinkedHashMap<>();
        for (Zeile z : halte) {
            if (!"?".equals(z.lok())) {
                m.computeIfAbsent(z.lok(), k -> new ArrayList<>()).add(z.h().verzoegerung());
            }
        }
        return m;
    }

    private void lokListe() {
        Map<String, Double> bisher = XtcMessung.laden(vl.messDatei());
        Map<String, List<Double>> m = messwerte();
        java.util.TreeSet<String> alle = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        alle.addAll(m.keySet());
        alle.addAll(bisher.keySet());
        jeLok.clear();
        for (String lok : alle) {
            List<Double> w = m.getOrDefault(lok, List.of());
            jeLok.add(new String[]{lok, String.valueOf(w.size()), w.isEmpty() ? "–"
                    : String.format(Locale.GERMANY, "%.1f km/h je s", XtcMessung.median(w)),
                    bisher.containsKey(lok) ? String.format(Locale.GERMANY, "%.1f km/h je s", bisher.get(lok)) : "–"});
        }
    }

    private void uebernehmen() {
        Map<String, List<Double>> m = messwerte();
        if (m.isEmpty()) {
            status.setText(Tr.t("Noch keine Messwerte zum Übernehmen.", "No measured values yet."));
            return;
        }
        try {
            XtcMessung.speichern(vl.messDatei(), m);
            vl.messwerteNeu();
            lokListe();
            status.setText(Tr.t("Übernommen für ", "Used for ") + String.join(", ", m.keySet())
                    + Tr.t(". Verkehrsleitung und offene Blockfenster sind neu gerechnet. Gespeichert in ",
                    ". Traffic control and open block windows are recalculated. Saved in ") + vl.messDatei());
        } catch (IOException ex) {
            status.setText(Tr.t("Nicht gespeichert: ", "Not saved: ") + ex.getMessage());
        }
    }

    private void loeschen() {
        Map<String, Double> bisher = XtcMessung.laden(vl.messDatei());
        if (bisher.isEmpty()) {
            status.setText(Tr.t("Für diese Anlage sind keine Messwerte gespeichert.",
                    "No values are saved for this layout."));
            return;
        }
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, Tr.t("Alle gespeicherten Messwerte dieser Anlage löschen? "
                + "Die Rechnung nutzt danach wieder nur die Trägheit der Loks.\n\n", "Delete all saved values of this "
                + "layout? The calculation then uses only the inertia of the locos again.\n\n")
                + String.join(", ", bisher.keySet()), ButtonType.OK, ButtonType.CANCEL);
        a.initOwner(stage);
        a.setHeaderText(null);
        if (a.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        try {
            XtcMessung.entfernen(vl.messDatei(), new ArrayList<>(bisher.keySet()));
            vl.messwerteNeu();
            lokListe();
            status.setText(Tr.t("Gespeicherte Messwerte gelöscht.", "Saved values deleted."));
        } catch (IOException ex) {
            status.setText(Tr.t("Nicht gelöscht: ", "Not deleted: ") + ex.getMessage());
        }
    }

    private void beenden() {
        if (messung != null) {
            messung.stopp();
            messung = null;
        }
    }

    private static TableColumn<Zeile, String> spalte(String titel, Function<Zeile, String> wert, double breite) {
        TableColumn<Zeile, String> c = new TableColumn<>(titel);
        c.setCellValueFactory(d -> new ReadOnlyStringWrapper(wert.apply(d.getValue())));
        c.setPrefWidth(breite);
        c.setSortable(false);
        return c;
    }

    private static TableColumn<String[], String> zelle(String titel, int i, double breite) {
        TableColumn<String[], String> c = new TableColumn<>(titel);
        c.setCellValueFactory(d -> new ReadOnlyStringWrapper(d.getValue()[i]));
        c.setPrefWidth(breite);
        return c;
    }

    private static String cm(Double v) {
        return v == null ? "–" : String.format(Locale.GERMANY, "%.1f cm", v);
    }

    private static String kmh(double v) {
        return String.format(Locale.GERMANY, "%.0f km/h", v);
    }
}
