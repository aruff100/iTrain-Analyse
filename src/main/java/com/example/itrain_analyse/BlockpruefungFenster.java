package com.example.itrain_analyse;

import com.example.itrain_analyse.Blockplan.Block;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * Visuelle Blockprüfung (Anwender 11./12.12.2026), drei getrennte Fenster, damit der Anwender sie auf dem
 * Bildschirm anordnen kann:
 * <ul>
 *   <li>Verkehrsleitung (Blockplan aus iTrain-Automatik): jeder Block nach dem Ergebnis eingefärbt; Blöcke, die so
 *       nicht funktionieren, zusätzlich rot umrandet.</li>
 *   <li>Blockfenster: ein Klick auf einen Block öffnet es (mehrere nebeneinander möglich) mit Blockanzeiger,
 *       Rechnung und den Befunden der Kurzprüfung zu diesem Block.</li>
 *   <li>„Was wäre wenn“: Knopf im Blockfenster; Regler ändern die Rechnung, nicht die Datei.</li>
 * </ul>
 * Block- und Was-wäre-wenn-Fenster lassen sich unabhängig von der Verkehrsleitung schließen.
 */
final class BlockpruefungFenster {

    static final Color OK = Color.web("#d6efc7");
    // Farben wie im Blockanzeiger (Anwender 12.12.2026): orange = Anmerkung, rot = Hinweis
    static final Color HINWEIS = Color.web("#f5cccc");
    static final Color ANMERKUNG = Color.web("#fbe3bd");
    static final Color FEHLER = Color.web("#f5cccc");

    /** Rechnung der gewählten Zugauswahl (Anwender 15.12.2026); {@link #ergAlle} = ungünstigster Zug je Block. */
    private Bremsweg.Ergebnis erg;
    private Bremsweg.Ergebnis ergAlle;
    private XmlNode wurzel;
    /** Gewählter Zug in der Verkehrsleitung, null = ungünstigster Zug je Block (längster Bremsweg). */
    private String zugWahl;
    private final Map<String, Bremsweg.Ergebnis> ergJeZug = new java.util.HashMap<>();
    private final Vorpruefung.Ergebnis kurz;
    private final String layout;
    /**
     * Züge, die laut ihren Routen in einem Block halten (Eintrag mit Wartezeit oder letzter Eintrag), je Block:
     * {Zug, Länge in cm oder null, Route, "≥" wenn Längen fehlen}. Anwender 15.12.2026: längster Zug der Routen
     * gegen die maximale Zuglänge.
     */
    private final Map<String, List<String[]>> haltendeZuege = new java.util.HashMap<>();
    private final Stage stage = new Stage();
    private final List<BlockplanAnsicht> ansichten = new ArrayList<>();
    private final Map<String, BlockFenster> offen = new LinkedHashMap<>();
    /**
     * Für Schreiben übernommene Änderungen über alle Blöcke (Anwender 15.12.2026): Schlüssel „Block|Richtung“, je
     * Block und Fahrtrichtung der zuletzt übernommene Stand. Geschrieben wird alles zusammen aus der Verkehrsleitung.
     */
    private final Map<String, Uebernahme> uebernahmen = new LinkedHashMap<>();
    private Button schreibKnopf;
    /** Hinweis über dem Gleisplan (Anwender 15.12.2026), verschwindet nach dem ersten Klick auf einen Block. */
    private Label klickHinweis;

    /** Übernommene Änderungen eines Blocks in einer Fahrtrichtung. */
    private record Uebernahme(String block, String richtung, List<TcdSchreiber.Aenderung> l, List<String> vonHand) {
    }
    private final Set<String> defekt = new HashSet<>();
    private String gewaehlt;
    /** Statuszeile unten in der Verkehrsleitung (Anwender 12.12.2026). */
    private final Label status = new Label();
    private String statusGrund = "";

    private BlockpruefungFenster(Bremsweg.Ergebnis erg, Vorpruefung.Ergebnis kurz, String layout) {
        this.erg = erg;
        this.ergAlle = erg;
        this.kurz = kurz;
        this.layout = layout;
        defekteBloecke();
    }

    /** Geöffnete Projektdatei (.tcdz), in die „Parameter in die iTrain-Datei schreiben“ zurückschreibt. */
    private java.nio.file.Path datei;

    static void zeige(Window owner, java.nio.file.Path tcd, Vorpruefung.Ergebnis kurz, String layout)
            throws java.io.IOException {
        zeige(owner, tcd, kurz, layout, null);
    }

    static void zeige(Window owner, java.nio.file.Path tcd, Vorpruefung.Ergebnis kurz, String layout,
                      java.nio.file.Path original) throws java.io.IOException {
        zeige(owner, tcd, kurz, layout, original, null);
    }

    static void zeige(Window owner, java.nio.file.Path tcd, Vorpruefung.Ergebnis kurz, String layout,
                      java.nio.file.Path original, Runnable neuLaden) throws java.io.IOException {
        Anlage a = Anlage.lies(tcd);
        XmlNode w = XmlNode.aus(a.wurzel);
        BlockpruefungFenster f = new BlockpruefungFenster(Bremsweg.analysiere(w), kurz, layout);
        f.wurzel = w;
        f.datei = original;
        // Gespeicherte Bremsmessungen dieser Anlage (Anwender 17.12.2026)
        java.nio.file.Path quelle = original != null ? original : tcd;
        String an = quelle.getFileName().toString().replaceFirst("\\.[^.]*$", "");
        Bremsmessung.anlage = an.isBlank() ? (layout == null ? "Anlage" : layout) : an;
        Bremsmessung.ladeAlle();
        f.neuLaden = neuLaden;
        try {
            f.xmlText = TcdSchreiber.lesen(tcd);
        } catch (java.io.IOException ex) {
            f.xmlText = null;
        }
        f.haltendeZuegeLesen(a);
        f.aufbauen(owner);
    }

    /**
     * Blöcke, die so nicht funktionieren: in einem Fehler der Kurzprüfung genannt (erste Tabellenspalte oder Text)
     * oder der Halt aus der Bremsgeschwindigkeit passt nicht (Hinweis „Bremsweg bis zum Halt zu kurz“).
     */
    /** Schalter „Routen mit einbeziehen“ (Anwender 12.12.2026), gespeichert in den Einstellungen. */
    static final String MIT_ROUTEN = "blockpruefung.mitRouten";
    private boolean mitRouten = Einstellungen.getBool(MIT_ROUTEN, false);

    /** Befund über Routen (z. B. „Route durch Erlaubnis gesperrt“): nennt Blöcke nur als Teil einer Route. */
    private static boolean routenBefund(Vorpruefung.Befund bf) {
        String t = bf.titel() == null ? "" : bf.titel().toLowerCase(Locale.ROOT);
        return t.startsWith("route") || t.contains(" route");
    }

    /** Blöcke mit einem Fehler der Kurzprüfung (gilt für beide Richtungen). */
    private final Map<String, List<String>> blockFehler = new java.util.HashMap<>();
    /** „Block|s“ mit fehlender Gegenverbindung: rot, aber nicht durch Bremswerte zu beheben (Uwe, 23.12.2026). */
    private final Set<String> verbindungsFehler = new HashSet<>();

    private static String titelVerbindung() {
        return Tr.t("Blockverbindung nur in einer Richtung", "Block connection in one direction only");
    }
    /** Fehler der Kurzprüfung, die nur eine Fahrtrichtung betreffen: "Block|s" (Tabelle mit Spalte Richtung). */
    private final Set<String> richtungsFehler = new HashSet<>();

    static final Color DREIECK_OK = Color.web("#2e9d3a");
    /** Hintergründe der Abschnitte im „Was wäre wenn“ (Anwender 15.12.2026). */
    static final String FELD_GELB = "#fff7cc";
    static final String FELD_GELB_SATT = "#f7e38a";
    static final String FELD_ORANGE = "#ffe6cc";
    static final String FELD_ROSA = "#fbe0ea";
    static final String FELD_BLAU = "#dfeefb";
    static final Color DREIECK_AENDERN = Color.web("#f08c00");
    static final Color DREIECK_FEHLER = Color.web("#d32f2f");

    /**
     * Farbe des Dreiecks je Block und Fahrtrichtung (s wie positionen: 0 = nach „Vorherige“, 1 = nach „Nächste“;
     * Anwender 12.12.2026): grün passt, orange Änderung empfohlen, rot funktioniert so nicht; null = in dieser
     * Richtung fährt kein Zug (Einrichtungsverkehr) oder nicht gerechnet.
     */
    Color richtungsFarbe(String block, int s) {
        boolean nachNext = s == 1;
        Block b = erg.plan().block(block);
        if (b == null || "turnout".equals(b.typ) || BlockplanAnsicht.unveraenderlich(b)) {
            return null;
        }
        // Einrichtungsverkehr: nach „Vorherige“ fährt kein Zug, also nie ein Dreieck, auch nicht bei einem Fehler der
        // Kurzprüfung zum ganzen Block (Uwe, 23.12.2026)
        if (!nachNext && "single".equals(b.richtung)) {
            return null;
        }
        if (blockFehler.containsKey(block) || verbindungsFehler.contains(block + "|" + s)) {
            return DREIECK_FEHLER;
        }
        return rechnungsFarbe(b, s);
    }

    /** Grund für rote Dreiecke, die nicht vom Bremsweg kommen (Uwe, 23.12.2026: „Block 35 bleibt immer rot“); sonst null. */
    String kurzGrund(String block) {
        List<String> titel = new ArrayList<>(blockFehler.getOrDefault(block, List.of()));
        Block b = erg.plan().block(block);
        boolean einrichtung = b != null && "single".equals(b.richtung);
        if (verbindungsFehler.contains(block + "|1") || !einrichtung && verbindungsFehler.contains(block + "|0")) {
            titel.add(titelVerbindung());
        }
        return titel.isEmpty() ? null : Tr.t("Rot wegen Fehler der Kurzprüfung: ", "Red because of errors of the quick "
                + "check: ") + String.join(", ", titel) + Tr.t(". Das lässt sich nur in iTrain beheben.",
                ". This can only be corrected in iTrain.");
    }

    /** Farbe wie {@link #richtungsFarbe}, aber ohne die Fehler der Kurzprüfung zum ganzen Block. */
    private Color rechnungsFarbe(Block b, int s) {
        boolean nachNext = s == 1;
        String block = b.name;
        // Ein Fehler der Kurzprüfung zu dieser Fahrtrichtung gilt für den Stand der Datei; mit übernommenen
        // Änderungen zählt die neue Rechnung
        if (richtungsFehler.contains(block + "|" + s) && !uebernommen(block, s)) {
            return DREIECK_FEHLER;
        }
        Bremsweg.Richtung r = erg.richtungen(block).stream().filter(x -> x.nachNext() == nachNext).findFirst()
                .orElse(null);
        if (r != null && r.schlechtester() != null) {
            int sw = schwere(r.schlechtester());
            return sw >= 3 ? DREIECK_FEHLER : sw >= 1 ? DREIECK_AENDERN : DREIECK_OK;
        }
        if (b.keinHalt[s]) {
            return null;
        }
        // Stumpfgleis, nur Ausfahrt: Stopp-Position und Grenzzeichen gelten trotzdem
        Blockplan.Seite einfahrt = nachNext ? Blockplan.Seite.PREV : Blockplan.Seite.NEXT;
        boolean nurAusfahrt = erg.plan().nachbarn(new Blockplan.Endpunkt(block, einfahrt)).isEmpty()
                && !erg.plan().nachbarn(new Blockplan.Endpunkt(block, einfahrt.andere())).isEmpty();
        if (!nurAusfahrt || b.laenge <= 0) {
            return null;
        }
        Double[] p = b.positionen[s];
        if (p != null && p[0] != null && p[0] > 0) {
            double st = p[2] == null || p[2] == 0 ? b.laenge : p[2] > 0 ? p[2] : b.laenge + p[2];
            if (st > b.laenge - p[0] + 0.05) {
                return DREIECK_FEHLER;
            }
        }
        return DREIECK_OK;
    }

    private void defekteBloecke() {
        defekt.clear();
        blockFehler.clear();
        richtungsFehler.clear();
        verbindungsFehler.clear();
        Set<String> namen = erg.plan().bloecke().keySet();
        if (kurz != null) {
            for (Vorpruefung.Befund bf : kurz.befunde()) {
                if (bf.art() != Vorpruefung.Art.FEHLER || !mitRouten && routenBefund(bf)) {
                    continue;
                }
                // Befund mit Spalte „Richtung“: nur das Dreieck dieser Richtung rot (Anwender 12.12.2026, BL22)
                int rSpalte = bf.tabelle() == null ? -1 : bf.tabelle().kopf().indexOf(Tr.t("Richtung", "Direction"));
                if (rSpalte < 0 && bf.tabelle() != null) {
                    rSpalte = bf.tabelle().kopf().indexOf("Richtung");
                }
                if (rSpalte >= 0) {
                    for (List<String> z : bf.tabelle().zeilen()) {
                        if (z.size() > rSpalte && namen.contains(z.get(0))) {
                            String rt = z.get(rSpalte);
                            int si = rt.startsWith("N") ? 1 : rt.startsWith("V") || rt.startsWith("P") ? 0 : -1;
                            if (si >= 0) {
                                (bf.titel().equals(titelVerbindung()) ? verbindungsFehler : richtungsFehler)
                                        .add(z.get(0) + "|" + si);
                                defekt.add(z.get(0));
                            }
                        }
                    }
                    continue;
                }
                for (String n : namen) {
                    boolean drin = enthaelt(bf.text(), n);
                    if (!drin && bf.tabelle() != null) {
                        drin = bf.tabelle().zeilen().stream().anyMatch(z -> !z.isEmpty()
                                && (z.get(0).equals(n) || z.size() > 2 && enthaelt(z.get(2), n)));
                    }
                    if (drin) {
                        defekt.add(n);
                        List<String> titel = blockFehler.computeIfAbsent(n, k -> new ArrayList<>());
                        if (!titel.contains(bf.titel())) {
                            titel.add(bf.titel());
                        }
                    }
                }
            }
        }
        for (List<Bremsweg.Richtung> rl : erg.bloecke().values()) {
            for (Bremsweg.Richtung r : rl) {
                Bremsweg.Fall f = r.schlechtester();
                if (f != null && (f.art() == Vorpruefung.Art.HINWEIS && f.grund() == Bremsweg.Grund.STOPP
                        || f.durchrutschGefahr() || f.stoppVomAnfang())) {
                    defekt.add(r.block());
                }
            }
        }
        for (String n : namen) {
            if (DREIECK_FEHLER.equals(richtungsFarbe(n, 0)) || DREIECK_FEHLER.equals(richtungsFarbe(n, 1))) {
                defekt.add(n);
            }
        }
    }

    /** Liste der übernommenen Änderungen links neben dem Gleisbild (Anwender 16.12.2026). */
    private final javafx.scene.control.TextArea aenderungsListe = new javafx.scene.control.TextArea();
    static final String LISTE_BREITE = "verkehrsleitungListeBreite";

    private static double zahl(String s, double sonst) {
        try {
            return Double.parseDouble(s);
        } catch (RuntimeException e) {
            return sonst;
        }
    }

    /** Arten der globalen Geschwindigkeiten (Handbuch S. 29) mit Namen. */
    private static final String[][] GLOBAL_ARTEN = {
            {"max", "Maximum", "Maximum"},
            {"expected-stop", "Halt erwarten", "Expect stop"},
            {"restricted", "Ermäßigt", "Restricted"},
            {"brake", "Bremse", "Brake"},
            {"station", "Bahnhofsbereich", "Station area"},
            {"shunt", "Rangieren", "Shunting"}};

    /** Werte aus der Datei (null = nicht eingetragen) und die Regler dazu. */
    private final Map<String, Double> globalDatei = new LinkedHashMap<>();
    private final Map<String, javafx.scene.control.Spinner<Integer>> globalRegler = new LinkedHashMap<>();

    /**
     * Kasten „Bremspositionen und Betrieb“ (Anwender 19.12.2026): die globalen Geschwindigkeiten aus „Bearbeiten“ >
     * „Einstellungen“ > „Zug“. Eine Änderung wird wie eine Übernahme aus einem Blockfenster vorgemerkt, die
     * Verkehrsleitung rechnet sofort neu; Blöcke mit eigenem Wert bleiben unverändert.
     */
    private VBox globaleGeschwindigkeiten() {
        XmlNode sp = null;
        XmlNode st = wurzel == null ? null : wurzel.findChild("settings");
        XmlNode zg = st == null ? null : st.findChild("train");
        sp = zg == null ? null : zg.findChild("speeds");
        Label titel = new Label(Tr.t("Bremspositionen und Betrieb", "Braking positions and operation"));
        titel.setFont(Font.font(null, FontWeight.BOLD, 12));
        Label erkl = new Label(Tr.t("Kleinere Werte: vorbildgerechter und sicherer, die Züge halten genauer.\n"
                + "Größere Werte: Modellbahnbetrieb, der Durchsatz ist höher.", "Smaller values: closer to the "
                + "prototype and safer, trains stop more precisely.\nLarger values: model railway operation, higher "
                + "throughput."));
        erkl.setWrapText(true);
        erkl.setStyle("-fx-font-size: 11px;");
        Label quelle = new Label(Tr.t("Gilt für alle Blöcke ohne eigenen Wert (iTrain: „Bearbeiten“ > "
                + "„Einstellungen“ > „Zug“, Handbuch S. 29). Die Verkehrsleitung rechnet sofort neu.", "Applies to all "
                + "blocks without their own value (iTrain: “Edit” > “Settings” > “Train”, manual p. 29). Traffic "
                + "control recalculates at once."));
        quelle.setWrapText(true);
        quelle.setStyle("-fx-font-size: 10px;");
        GridPane g = new GridPane();
        g.setHgap(6);
        g.setVgap(4);
        int zeile = 0;
        for (String[] a : GLOBAL_ARTEN) {
            String w = sp == null ? null : sp.getAttribute(a[0]);
            Double dw = null;
            try {
                dw = w == null || w.isBlank() ? null : Double.parseDouble(w.trim());
            } catch (NumberFormatException ex) {
                dw = null;
            }
            globalDatei.put(a[0], dw);
            int start = (int) Math.round(dw != null ? dw : "brake".equals(a[0]) ? 15 : 60);
            javafx.scene.control.Spinner<Integer> r = new javafx.scene.control.Spinner<>(0, 400, start, 5);
            r.setEditable(true);
            r.setPrefWidth(80);
            r.valueProperty().addListener((o, alt, neu) -> globalUebernehmen());
            globalRegler.put(a[0], r);
            Label n = new Label(Tr.t(a[1], a[2]));
            Label e = new Label("km/h" + (dw == null ? Tr.t("  (nicht eingetragen)", "  (not entered)") : ""));
            e.setStyle("-fx-font-size: 10px;");
            g.addRow(zeile++, n, r, e);
        }
        Button zurueck = Oberflaeche.farbe(new Button(Tr.t("Zurücksetzen", "Reset")), Oberflaeche.ORANGE);
        zurueck.setOnAction(e -> globalRegler.forEach((k, r) -> {
            Double dw = globalDatei.get(k);
            r.getValueFactory().setValue((int) Math.round(dw != null ? dw : "brake".equals(k) ? 15 : 60));
        }));
        VBox box = new VBox(6, titel, erkl, g, quelle, zurueck);
        box.setPadding(new Insets(4, 6, 4, 6));
        box.setMinWidth(150);
        return box;
    }

    /** Geänderte globale Geschwindigkeiten als Übernahme vormerken und neu rechnen. */
    private void globalUebernehmen() {
        List<TcdSchreiber.Aenderung> l = new ArrayList<>();
        for (String[] a : GLOBAL_ARTEN) {
            javafx.scene.control.Spinner<Integer> r = globalRegler.get(a[0]);
            if (r == null || r.getValue() == null) {
                continue;
            }
            Double alt = globalDatei.get(a[0]);
            double vorgabe = alt != null ? alt : "brake".equals(a[0]) ? 15 : 60;
            if (Math.abs(r.getValue() - vorgabe) > 0.01) {
                l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.GLOBAL_TEMPO, GLOBAL_BLOCK, null, a[0],
                        (double) r.getValue(), Tr.t("Einstellungen, Geschwindigkeit „", "Settings, speed “")
                        + Tr.t(a[1], a[2]) + Tr.t("“: ", "”: ") + r.getValue() + " km/h" + Tr.t(" (bisher ",
                        " (before ") + (alt == null ? Tr.t("nicht eingetragen", "not entered")
                        : Math.round(alt) + " km/h") + ")"));
            }
        }
        String k = GLOBAL_BLOCK + "|settings";
        if (l.isEmpty()) {
            uebernahmen.remove(k);
        } else {
            uebernahmen.put(k, new Uebernahme(GLOBAL_BLOCK, "settings", l, new ArrayList<>()));
        }
        uebernahmenGeaendert();
        schreibKnopfText();
        aenderungsListeFuellen();
        ansichten.forEach(BlockplanAnsicht::neuZeichnen);
        status(null);
    }

    /** Füllt die Liste: je Block eine Zeile mit dem Namen, darunter die Änderungen wie beim Schreiben. */
    private void aenderungsListeFuellen() {
        Map<String, List<String>> jeBlock = new LinkedHashMap<>();
        for (Uebernahme u : uebernahmen.values()) {
            List<String> z = jeBlock.computeIfAbsent(u.block(), k -> new ArrayList<>());
            String eigen = "Block " + u.block() + ", ";
            u.l().forEach(a -> z.add("  • " + (a.text().startsWith(eigen) ? a.text().substring(eigen.length())
                    : a.text())));
            u.vonHand().forEach(x -> z.add("  • " + Tr.t("von Hand: ", "by hand: ") + x));
        }
        if (jeBlock.isEmpty()) {
            aenderungsListe.setText(Tr.t("Noch keine Änderungen.\n\nBlock anklicken, „Was wäre wenn“ öffnen und "
                    + "„Änderungen für Fahrtrichtung … übernehmen“ drücken.", "No changes yet.\n\nClick a block, "
                    + "open “What if” and press “Use changes for direction …”."));
            return;
        }
        StringBuilder sb = new StringBuilder();
        jeBlock.forEach((b, z) -> {
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(GLOBAL_BLOCK.equals(b) ? Tr.t("Einstellungen (alle Blöcke)", "Settings (all blocks)") : b)
                    .append("\n").append(String.join("\n", z)).append("\n");
        });
        aenderungsListe.setText(sb.toString());
    }

    /** Liest die Datei neu ein und öffnet die Verkehrsleitung neu; gesetzt von der Visuellen Blockprüfung. */
    private Runnable neuLaden;
    private boolean nachSchreibenNeuLaden;

    /** Schließt die Verkehrsleitung und lässt die Datei neu einlesen; {@code fragen}: offene Übernahmen klären. */
    private void neuEinlesen(boolean fragen) {
        if (neuLaden == null || fragen && !schliessenErlaubt()) {
            return;
        }
        uebernahmen.clear();
        stage.close();
        neuLaden.run();
    }

    /** Beim Schließen: übernommene, noch nicht geschriebene Änderungen schreiben, verwerfen oder abbrechen. */
    private boolean schliessenErlaubt() {
        if (anzahlUebernommen() == 0) {
            return true;
        }
        javafx.scene.control.ButtonType schreiben = new javafx.scene.control.ButtonType(Tr.t("Schreiben", "Write"),
                javafx.scene.control.ButtonBar.ButtonData.YES);
        javafx.scene.control.ButtonType verwerfen = new javafx.scene.control.ButtonType(Tr.t("Verwerfen", "Discard"),
                javafx.scene.control.ButtonBar.ButtonData.NO);
        javafx.scene.control.Alert a = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION,
                Tr.t(anzahlUebernommen() + " übernommene Änderungen sind noch nicht in die iTrain-Datei geschrieben.",
                        anzahlUebernommen() + " changes taken over have not been written to the iTrain file yet."),
                schreiben, verwerfen, javafx.scene.control.ButtonType.CANCEL);
        a.initOwner(stage);
        a.setHeaderText(Tr.t("Änderungen nicht geschrieben", "Changes not written"));
        Farben.anwenden(a);
        javafx.scene.control.ButtonType w = a.showAndWait().orElse(javafx.scene.control.ButtonType.CANCEL);
        if (w == verwerfen) {
            return true;
        }
        if (w == schreiben) {
            return inDateiSchreiben();
        }
        return false;
    }

    /**
     * Helles Feld: dunkle Schrift auch im dunklen Farbschema (Anwender 15.12.2026). Die Regel steht in
     * dark-theme.css (.hell-feld); im Programm gesetzte Farben (rot, grau) werden als Inline-Stil übernommen, weil
     * das Stylesheet sonst gewinnt.
     */
    static <T extends javafx.scene.Parent> T hellesFeld(T p) {
        p.getStyleClass().add("hell-feld");
        dunkleSchrift(p);
        return p;
    }

    private static void dunkleSchrift(javafx.scene.Node n) {
        if (n instanceof javafx.scene.control.Labeled l) {
            eigeneFarbe(l);
            l.textFillProperty().addListener((o, a, b) -> eigeneFarbe(l));
        }
        if (n instanceof javafx.scene.Parent p && !(n instanceof javafx.scene.control.Control)) {
            p.getChildrenUnmodifiable().forEach(BlockpruefungFenster::dunkleSchrift);
        }
    }

    private static void eigeneFarbe(javafx.scene.control.Labeled l) {
        if (!(l.getTextFill() instanceof Color c) || c.equals(Color.BLACK) || c.equals(Color.web("#1f1f1f"))
                || c.equals(Color.web("#e0e0e0"))) {
            return;
        }
        String basis = (String) l.getProperties().computeIfAbsent("basisStil",
                k -> l.getStyle() == null ? "" : l.getStyle());
        String hex = String.format("#%02x%02x%02x", (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255), (int) Math.round(c.getBlue() * 255));
        String neu = basis + (basis.isEmpty() || basis.endsWith(";") ? "" : ";") + "-fx-text-fill: " + hex + ";";
        if (!neu.equals(l.getStyle())) {
            l.setStyle(neu);
        }
    }

    /** Erklärung in einem Feld mit 3D-Rahmen (Anwender 15.12.2026). */
    private static javafx.scene.layout.StackPane kasten3d(Label l) {
        l.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.layout.StackPane p = new javafx.scene.layout.StackPane(l);
        p.setPadding(new Insets(5, 8, 6, 8));
        p.setStyle("-fx-background-color: #fbfaf4; -fx-background-radius: 4; -fx-border-radius: 4; "
                + "-fx-border-width: 2; -fx-border-color: #ffffff #9a9a9a #9a9a9a #ffffff; "
                + "-fx-text-background-color: #1f1f1f;");
        p.setEffect(new javafx.scene.effect.DropShadow(4, 1, 1, Color.rgb(0, 0, 0, 0.22)));
        return hellesFeld(p);
    }

    private Color farbe(String block) {
        Vorpruefung.Art art = erg.art(block);
        if (art == null) {
            return erg.richtungen(block).isEmpty() ? null : OK;
        }
        return switch (art) {
            case FEHLER -> FEHLER;
            case HINWEIS -> HINWEIS;
            default -> ANMERKUNG;
        };
    }

    private void aufbauen(Window owner) {
        Blockplan plan = erg.plan();
        tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        BlockplanAnsicht.Ereignisse ev = new BlockplanAnsicht.Ereignisse() {
            @Override
            public void klick(String block) {
                oeffneBlock(block);
            }

            @Override
            public void kontext(String block, javafx.scene.Node quelle, double x, double y) {
                oeffneBlock(block);
            }
        };
        List<String> bilder = plan.gleisbilder();
        for (int i = 0; i < bilder.size(); i++) {
            BlockplanAnsicht an = new BlockplanAnsicht(plan, bilder.get(i), i == 0, this::farbe, () -> gewaehlt, ev);
            an.setDefekt(defekt::contains);
            an.setBearbeitet(n -> uebernahmen.values().stream().anyMatch(u -> u.block().equals(n)));
            an.setRichtungsGrund(this::kurzGrund);
            an.setRichtungsFarbe(this::richtungsFarbe);
            an.setGewaehlteZuglaenge(this::gewaehlteZuglaenge);
            an.setMasslinie(this::maxZuglaenge);
            ansichten.add(an);
            tabs.getTabs().add(new Tab(bilder.get(i), an.getView()));
        }
        if (bilder.isEmpty()) {
            BlockplanAnsicht an = new BlockplanAnsicht(plan, "", true, this::farbe, () -> gewaehlt, ev);
            an.setDefekt(defekt::contains);
            an.setBearbeitet(n -> uebernahmen.values().stream().anyMatch(u -> u.block().equals(n)));
            an.setRichtungsGrund(this::kurzGrund);
            an.setRichtungsFarbe(this::richtungsFarbe);
            an.setGewaehlteZuglaenge(this::gewaehlteZuglaenge);
            an.setMasslinie(this::maxZuglaenge);
            ansichten.add(an);
            tabs.getTabs().add(new Tab(Tr.t("Blöcke", "Blocks"), an.getView()));
        }
        Button plus = Oberflaeche.farbe(new Button("+"), Oberflaeche.BLAU);
        plus.setOnAction(e -> ansichten.forEach(a -> a.zoom(1.2)));
        Button minus = Oberflaeche.farbe(new Button("−"), Oberflaeche.BLAU);
        minus.setOnAction(e -> ansichten.forEach(a -> a.zoom(1 / 1.2)));
        // Anwender 20.12.2026: ganzen Gleisplan einpassen (geschieht auch beim Öffnen)
        Button einpassen = Oberflaeche.farbe(new Button("⤢"), Oberflaeche.BLAU);
        einpassen.setOnAction(e -> ansichten.forEach(BlockplanAnsicht::einpassen));
        javafx.scene.control.Tooltip.install(einpassen, new javafx.scene.control.Tooltip(Tr.t("Gleisplan einpassen",
                "Fit track plan")));
        // Uwe 22.12.2026: Maßlinien ein- und ausblenden; die Einstellung bleibt erhalten
        javafx.scene.control.ToggleButton masseKnopf = Oberflaeche.farbe(new javafx.scene.control.ToggleButton(
                Tr.t("Maße", "Lengths")), Oberflaeche.BLAU);
        masseKnopf.setSelected(Einstellungen.getBool("masslinienZeigen", true));
        ansichten.forEach(a -> a.setMasseZeigen(masseKnopf.isSelected()));
        masseKnopf.selectedProperty().addListener((o, alt, an) -> {
            Einstellungen.setBool("masslinienZeigen", an);
            ansichten.forEach(a -> a.setMasseZeigen(an));
        });
        javafx.scene.control.Tooltip.install(masseKnopf, new javafx.scene.control.Tooltip(Tr.t("Maximale Zuglänge "
                + "über den Blöcken zeigen oder ausblenden. Ist dort kein Platz, steht sie darunter oder neben dem Blocknamen. "
                + "Ist oben bei „Zug:“ ein Zug gewählt, steht sie rot, wenn dieser Zug länger ist.",
                "Show or hide the maximum train length above the blocks. Without space there, it is shown below "
                + "or next to the block name. If a train is selected at “Train:”, it is red when this train is "
                + "longer.")));
        Label anleitung = new Label();
        Runnable anleitungText = () -> anleitung.setText(Tr.t("Block anklicken: Der Block öffnet sich in einem eigenen "
                + "Fenster. Mehrere Blöcke lassen sich nebeneinander öffnen. Das Dreieck an jedem Blockende zeigt die "
                + "Fahrt in diese Richtung; rot = funktioniert so nicht (" + defekt.size() + " Blöcke).",
                "Click a block: the block opens in its own window. Several blocks can be opened side by side. The "
                + "triangle at each block end shows travel in that direction; red = does not work like this ("
                + defekt.size() + " blocks)."));
        anleitung.setStyle("-fx-font-weight: bold;");
        anleitungText.run();
        anleitung.setWrapText(true);
        anleitung.setMinHeight(Region.USE_PREF_SIZE);
        // Fehler über Routen (z. B. „Route durch Erlaubnis gesperrt“) nennen viele Blöcke, deren Bremsweg passt; sie
        // umranden die Blöcke nur, wenn der Schalter an ist.
        javafx.scene.control.CheckBox routen = new javafx.scene.control.CheckBox(Tr.t("Routen mit einbeziehen",
                "Include routes"));
        routen.setSelected(mitRouten);
        routen.setOnAction(e -> {
            mitRouten = routen.isSelected();
            Einstellungen.setBool(MIT_ROUTEN, mitRouten);
            defekteBloecke();
            anleitungText.run();
            ansichten.forEach(BlockplanAnsicht::neuZeichnen);
            status(Tr.t("Routen mit einbeziehen: ", "Include routes: ") + (mitRouten ? Tr.t("an", "on")
                    : Tr.t("aus", "off")));
        });
        // Dreiecke je Fahrtrichtung statt roter Umrandung (Anwender 12.12.2026)
        HBox rotLegende = new HBox(10, dreieck(DREIECK_OK, Tr.t("Richtung passt", "direction fits")),
                dreieck(DREIECK_AENDERN, Tr.t("Änderung empfohlen", "change recommended")),
                dreieck(DREIECK_FEHLER, Tr.t("funktioniert so nicht", "does not work like this")));
        rotLegende.setAlignment(Pos.CENTER_LEFT);
        Region luecke = new Region();
        HBox.setHgrow(luecke, Priority.ALWAYS);
        // Legende in zwei Zeilen, damit nichts abgeschnitten wird: Dreiecke je Richtung, Farben der Blöcke
        // Anwender 20.12.2026: die Erklärungen erscheinen einzeln, wenn die Maus auf dem Symbol steht
        HBox legOrange = legende(ANMERKUNG, Tr.t("Anmerkung: knapp oder stärker bremsen", "note: tight or harder braking"));
        HBox legRot = legende(HINWEIS, Tr.t("Hinweis: Halt zu kurz", "warning: stop too short"));
        javafx.scene.shape.Polygon pfeil = new javafx.scene.shape.Polygon(0, 0, 0, 12, 10, 6);
        pfeil.setFill(Color.web("#4b5563"));
        HBox legPfeil = new HBox(5, pfeil, new Label(Tr.t("Pfeile im Block", "arrows in the block")));
        legPfeil.setAlignment(Pos.CENTER_LEFT);
        // Uwe 22.12.2026 (Nytt anlegg1): „Wofür ist die blaue Kennzeichnung?“
        HBox legMelder = new HBox(1);
        for (String f : BlockplanAnsicht.melderFarben()) {
            Rectangle m = new Rectangle(9, 6, Color.web(f));
            m.setStroke(Color.web("#6b7280"));
            m.setStrokeWidth(0.5);
            legMelder.getChildren().add(m);
        }
        Label legMelderText = new Label(Tr.t("Rückmelder im Block", "feedbacks in the block"));
        HBox.setMargin(legMelderText, new Insets(0, 0, 0, 4));
        legMelder.getChildren().add(legMelderText);
        legMelder.setAlignment(Pos.CENTER_LEFT);
        HBox legGrau = legende(Color.web("#dcdcdc"), Tr.t("Drehscheibe, Schiebebühne, Zugmagazin", "turntable, transfer table, train magazine"));
        javafx.scene.layout.FlowPane flaechen = new javafx.scene.layout.FlowPane(14, 4,
                legende(OK, Tr.t("Bremsweg passt", "braking distance fits")), legOrange, legRot,
                legende(null, Tr.t("nicht gerechnet", "not calculated")), legPfeil, legMelder, legGrau);
        HBox.setHgrow(flaechen, Priority.ALWAYS);
        javafx.scene.control.ComboBox<String> zugBox = zugAuswahl(zugWahl);
        zugBox.setOnAction(e -> {
            String v = zugBox.getValue();
            zugWahl = v == null || UNGUENSTIGSTER.equals(v) ? null : v;
            erg = ergebnis(zugWahl);
            defekteBloecke();
            anleitungText.run();
            ansichten.forEach(BlockplanAnsicht::neuZeichnen);
            status(Tr.t("Gerechnet für: ", "Calculated for: ") + (zugWahl == null ? Tr.t("ungünstigsten Zug je Block",
                    "least favourable train per block") : zugWahl) + "  –  " + defekt.size() + Tr.t(" Blöcke rot",
                    " blocks red") + zuLangText());
            // Anwender 20.12.2026: offene Empfehlungsliste für den neu gewählten Zug neu rechnen
            if (empfModus != null) {
                empfehlungenRechnen(empfModus);
            }
        });
        javafx.scene.control.Tooltip.install(zugBox, new javafx.scene.control.Tooltip(Tr.t("Zug, für den Bremsweg und "
                + "Halt in allen Blöcken gerechnet werden. Ein langsamer Zug passt in mehr Blöcke als ein schneller.",
                "Train for which braking distance and stop are calculated in all blocks. A slow train fits into more "
                + "blocks than a fast one.")));
        Label zugLabel = new Label(Tr.t("Zug:", "Train:"));
        HBox zeile1 = new HBox(14, rotLegende, luecke, zugLabel, zugBox, routen, minus, plus, einpassen, masseKnopf);
        zeile1.setAlignment(Pos.CENTER_LEFT);
        Label routenText = new Label(Tr.t("„Routen mit einbeziehen“: Die Kurzprüfung findet auch Fehler in Routen, "
                + "z. B. „Route durch Erlaubnis gesperrt“ oder „Route nicht durchführbar“. Ein solcher Fehler betrifft "
                + "alle Blöcke der Route, obwohl dort Bremsweg und Halt passen. Ausgeschaltet zeigt die Verkehrsleitung "
                + "nur, was am Block selbst nicht stimmt; das ist die richtige Ansicht zum Einstellen der Blöcke. "
                + "Eingeschaltet färbt sie auch die Blöcke dieser Routen rot; das braucht, wer im Automatikbetrieb mit "
                + "Routen fährt und sehen will, wo eine Route hängen bleibt.",
                "“Include routes”: the quick check also finds errors in routes, e.g. “Route blocked by permission” or "
                + "“Route not feasible”. Such an error affects all blocks of the route, although braking distance and "
                + "stop fit there. Switched off, traffic control only shows what is wrong with the block itself; this "
                + "is the right view for setting up blocks. Switched on, it also colours the blocks of these routes "
                + "red; you need this if you run routes in automatic mode and want to see where a route gets stuck."));
        routenText.setWrapText(true);
        routenText.setMinHeight(Region.USE_PREF_SIZE);
        routenText.setStyle("-fx-font-size: 11px;");
        VBox legende = new VBox(4, zeile1, flaechen);
        Label kopf = new Label(Tr.t("Verkehrsleitung", "Traffic control") + ": " + layout + "  (1:"
                + String.format(Locale.GERMANY, "%.0f", erg.massstab()) + ")");
        kopf.setFont(Font.font(null, FontWeight.BOLD, 16));
        // Anwender 15.12.2026: jede Erklärung in einer eigenen Zeile, in einem Feld mit 3D-Rahmen
        Label farbenText = new Label(String.join("\n",
                Tr.t("Orange (Anmerkung): Es fehlt etwas Bremsweg, aber nicht mehr als die Varianz von "
                        + Einstellungen.varianzProzent() + " %, oder iTrain muss stärker bremsen, als die Trägheit der "
                        + "Lok eingestellt ist; das kann ruckeln.",
                        "Orange (note): some braking distance is missing, but not more than the variance of "
                        + Einstellungen.varianzProzent() + " %, or iTrain has to brake harder than the inertia of the "
                        + "loco is set; this may jerk."),
                Tr.t("Rot (Hinweis): Der letzte Abschnitt von der Bremsgeschwindigkeit bis zum Stillstand passt nicht in "
                        + "den Block, der Zug hält zu spät.", "Red (warning): the last section from the brake speed to "
                        + "standstill does not fit into the block, the train stops too late."),
                Tr.t("Im Blockkasten: gefüllter Pfeil = Einrichtungsverkehr, hohler Pfeil = bevorzugte Richtung, kleine "
                        + "hohle Pfeile an beiden Enden = beide Richtungen.", "In the block box: filled arrow = one "
                        + "direction only, hollow arrow = preferred direction, small hollow arrows at both ends = both "
                        + "directions."),
                Tr.t("Grau: Drehscheibenblöcke (und Blöcke auf Schiebebühnen) können nicht geändert werden; iTrain hält "
                        + "dort immer in der Mitte der Bühne.", "Grey: turntable blocks (and blocks on transfer tables) "
                        + "cannot be changed; iTrain always stops in the middle of the bridge there.")));
        farbenText.setWrapText(true);
        farbenText.setMinHeight(Region.USE_PREF_SIZE);
        farbenText.setStyle("-fx-font-size: 11px;");
        // Anwender 16.12.2026: „Zurück zur visuellen Blockprüfung“ statt „Fertig“
        Button schliessen = Oberflaeche.farbe(new Button("←  " + Tr.t("Zurück zur Blockprüfung",
                "Back to the block check")), Oberflaeche.ROSA);
        // Anwender 23.12.2026: „Zurück“ auch oben, führt zum Fenster davor (Blockprüfung)
        Button zurueckOben = Oberflaeche.farbe(new Button("←  " + Tr.t("Zurück", "Back")), Oberflaeche.ROSA);
        for (Button b : List.of(schliessen, zurueckOben)) {
            b.setOnAction(e -> {
                if (schliessenErlaubt()) {
                    stage.close();
                }
            });
        }
        stage.setOnCloseRequest(e -> {
            if (!schliessenErlaubt()) {
                e.consume();
            }
        });
        // Anwender 15.12.2026: alle übernommenen Änderungen aller Blöcke zusammen schreiben
        schreibKnopf = Oberflaeche.farbe(new Button(), Oberflaeche.GELB);
        schreibKnopfText();
        // Nach dem Schreiben wird die Datei automatisch neu eingelesen (Anwender 16.12.2026)
        schreibKnopf.setOnAction(e -> {
            nachSchreibenNeuLaden = true;
            boolean ok = inDateiSchreiben();
            nachSchreibenNeuLaden = false;
            if (ok) {
                neuEinlesen(false);
            }
        });
        // Oben: schriftliche Berechnung aller Blöcke als PDF (Anwender 12.12.2026)
        Button pdf = Oberflaeche.farbe(new Button("📄  " + Tr.t("Ergebnisse per PDF", "Results as PDF")),
                Oberflaeche.TUERKIS);
        pdf.setOnAction(e -> {
            try {
                java.nio.file.Path ziel = BlockBericht.ergebnisse(erg, defekt, layout);
                status(Tr.t("Ergebnisse gespeichert: ", "Results saved: ") + ziel);
                Oberflaeche.oeffne(ziel.toFile(), null, false);
            } catch (java.io.IOException | RuntimeException ex) {
                status(Tr.t("PDF nicht erstellt: ", "PDF not created: ") + ex.getMessage());
            }
        });
        // Anwender 16.12.2026: Gleisplan neu einlesen (lädt die Datei, rechnet Kurzprüfung und Verkehrsleitung neu)
        Button neuKnopf = Oberflaeche.farbe(new Button("⟳  " + Tr.t("Gleisplan neu einlesen", "Reload track plan")),
                Oberflaeche.LILA);
        neuKnopf.setOnAction(e -> neuEinlesen(true));
        neuKnopf.setDisable(neuLaden == null);
        VBox kopfZeile = new VBox(6, kopf, new HBox(8, zurueckOben, pdf, neuKnopf));
        Region l2 = new Region();
        HBox.setHgrow(l2, Priority.ALWAYS);
        status.setStyle("-fx-font-size: 11px;");
        status.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(status, Priority.ALWAYS);
        HBox knoepfe = new HBox(8, status, schreibKnopf, schliessen);
        knoepfe.setAlignment(Pos.CENTER_LEFT);
        javafx.scene.layout.StackPane statusRahmen = new javafx.scene.layout.StackPane(knoepfe);
        statusRahmen.setStyle("-fx-border-color: #b0b0b0 transparent transparent transparent; -fx-border-width: 1 0 0 0; "
                + "-fx-padding: 6 0 0 0;");
        status(null);
        klickHinweis = new Label("👆  " + Tr.t("Zum Anzeigen der Parameter auf einen Block drücken.",
                "Click a block to show its parameters."));
        klickHinweis.setFont(Font.font(null, FontWeight.BOLD, 15));
        klickHinweis.setMaxWidth(Double.MAX_VALUE);
        klickHinweis.setAlignment(Pos.CENTER);
        klickHinweis.setStyle("-fx-background-color: #fff7cc; -fx-text-fill: #1f1f1f; -fx-padding: 8; "
                + "-fx-background-radius: 4; -fx-border-radius: 4; -fx-border-width: 2; "
                + "-fx-border-color: #fffbe6 #a8922e #a8922e #fffbe6;");
        boolean hinweisZeigen = Einstellungen.getBool(Einstellungen.VL_HINWEIS, true);
        klickHinweis.setVisible(hinweisZeigen);
        klickHinweis.setManaged(hinweisZeigen);
        // Anwender 16.12.2026: links neben dem Gleisbild die Liste der Änderungen, die „Parameter in die
        // iTrain-Datei schreiben“ vornehmen würde; Breite von Hand änderbar und gespeichert
        aenderungsListe.setEditable(false);
        aenderungsListe.setWrapText(true);
        aenderungsListe.setStyle("-fx-font-size: 11px;");
        aenderungsListe.setMinWidth(120);
        aenderungsTitel.setText(Tr.t("Änderungen zum Schreiben", "Changes to write"));
        aenderungsTitel.setFont(Font.font(null, FontWeight.BOLD, 12));
        links = new VBox(4, aenderungsTitel, aenderungsListe);
        VBox.setVgrow(aenderungsListe, Priority.ALWAYS);
        links.setMinWidth(120);
        // Anwender 19.12.2026: rechts neben dem Gleisbild die globalen Geschwindigkeiten der Anlage zum Ändern;
        // Anwender 20.12.2026: darüber die Knöpfe Empfehlungen, Nur Rote ändern, Einzelprüfung
        VBox rechts = new VBox(6, empfehlungsKnoepfe(), Oberflaeche.linie3d(), globaleGeschwindigkeiten());
        javafx.scene.control.SplitPane teilung = new javafx.scene.control.SplitPane(links, tabs, rechts);
        javafx.scene.control.SplitPane.setResizableWithParent(links, false);
        javafx.scene.control.SplitPane.setResizableWithParent(rechts, false);
        aenderungsListeFuellen();
        double gespeichert = zahl(Einstellungen.get(LISTE_BREITE, "260"), 260);
        teilung.widthProperty().addListener(new javafx.beans.value.ChangeListener<>() {
            @Override
            public void changed(javafx.beans.value.ObservableValue<? extends Number> o, Number a, Number w) {
                if (w.doubleValue() > 0) {
                    teilung.widthProperty().removeListener(this);
                    teilung.setDividerPositions(Math.min(0.6, gespeichert / w.doubleValue()),
                            Math.max(0.65, 1 - 250 / w.doubleValue()));
                    links.widthProperty().addListener((o2, a2, b2) -> {
                        if (b2.doubleValue() > 0) {
                            Einstellungen.set(LISTE_BREITE, String.valueOf(Math.round(b2.doubleValue())));
                        }
                    });
                }
            }
        });
        // Anwender 20.12.2026: statt der Textfelder Erklärungen beim Zeigen mit der Maus
        erklaerung(routen, routenText.getText());
        String[] farbZeilen = farbenText.getText().split("\n");
        erklaerung(legOrange, farbZeilen[0]);
        erklaerung(legRot, farbZeilen[1]);
        erklaerung(legPfeil, farbZeilen[2]);
        erklaerung(legGrau, farbZeilen[3]);
        erklaerung(legMelder, Tr.t("Der Streifen im Blockkasten zeigt die Rückmelder des Blocks nach Lage und Länge. Orange = "
                + "kurzer Melder (bis 40 cm oder ein Viertel des Blocks), die übrigen abwechselnd blau und grün. Die Farben "
                + "sagen nichts über den Bremsweg. Maus auf einen Abschnitt: Name, Position und Länge des Melders.",
                "The strip in the block box shows the feedbacks of the block by position and length. Orange = short "
                + "feedback (up to 40 cm or a quarter of the block), the others alternate between blue and green. The "
                + "colours say nothing about the braking distance. Mouse on a section: name, position and length of "
                + "the feedback."));
        VBox root = new VBox(6, kopfZeile, anleitung, legende,
                klickHinweis, teilung, statusRahmen);
        VBox.setVgrow(teilung, Priority.ALWAYS);
        root.setPadding(new Insets(10));
        // Ohne Besitzer-Fenster, damit sich Verkehrsleitung, Block- und Was-wäre-wenn-Fenster frei anordnen lassen
        // (Anwender 12.12.2026); schließt die Verkehrsleitung, schließen auch ihre Blockfenster.
        stage.setTitle(Tr.t("Verkehrsleitung", "Traffic control") + " – " + layout);
        Scene sc = new Scene(root, 1200, 760);
        Farben.anwenden(sc);
        stage.setScene(sc);
        Fensterlage.merken(stage, "verkehrsleitung");
        stage.addEventHandler(javafx.stage.WindowEvent.WINDOW_SHOWN,
                e -> javafx.application.Platform.runLater(this::anmerkungBeimErstenOeffnen));
        stage.setOnHidden(e -> {
            new ArrayList<>(offen.values()).forEach(f -> f.stage.close());
            // Anwender 19.12.2026: nach dem Schließen wieder das Startfenster zeigen
            // Unter Windows verhindert der Fokusschutz oft toFront(); kurz „immer im Vordergrund“ hilft. Verzögert,
            // weil Windows nach dem Schließen sonst ein anderes Programm (z. B. iTrain) nach vorn holt.
            if (owner instanceof Stage start) {
                javafx.application.Platform.runLater(() -> {
                    start.setIconified(false);
                    if (!start.isShowing()) {
                        start.show();
                    }
                    start.setAlwaysOnTop(true);
                    start.toFront();
                    start.requestFocus();
                    start.setAlwaysOnTop(false);
                });
            }
        });
        stage.show();
        // Anwender 20.12.2026: beim Erscheinen immer „Gleisplan einpassen“ – nach dem Anzeigen und noch einmal,
        // wenn das Fenster seine gespeicherte Größe hat; beim Wechsel des Reiters ebenso
        javafx.application.Platform.runLater(() -> ansichten.forEach(BlockplanAnsicht::einpassen));
        javafx.animation.PauseTransition spaeter = new javafx.animation.PauseTransition(javafx.util.Duration.millis(400));
        spaeter.setOnFinished(e -> ansichten.forEach(BlockplanAnsicht::einpassen));
        spaeter.play();
        tabs.getSelectionModel().selectedIndexProperty().addListener((o, a, n) -> {
            int i = n.intValue();
            if (i >= 0 && i < ansichten.size()) {
                javafx.application.Platform.runLater(() -> ansichten.get(i).einpassen());
            }
        });
    }

    /** Beim ersten Öffnen der Blockberechnung (Anwender 23.12.2026); in den Voreinstellungen wieder einschaltbar. */
    private void anmerkungBeimErstenOeffnen() {
        if (!Einstellungen.getBool(Einstellungen.BLOCK_HINWEIS, true)) {
            return;
        }
        Einstellungen.setBool(Einstellungen.BLOCK_HINWEIS, false);
        javafx.scene.control.Alert a = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION);
        a.initOwner(stage);
        a.setTitle(Tr.t("Blockberechnung", "Block calculation"));
        a.setHeaderText(Tr.t("Anmerkung!", "Please note!"));
        Label t = new Label(Tr.t("Die Blockberechnung wird, wie die Prüfungen, ständig weiterentwickelt.\n\n"
                + "Bei Unstimmigkeiten schreiben Sie bitte eine E-Mail, am besten direkt mit der iTrain-Datei und einer "
                + "Beschreibung, was anders ist als erwartet.", "Like the checks, the block calculation is being "
                + "developed continuously.\n\nIf something does not add up, please write an e-mail, ideally with the "
                + "iTrain file attached and a description of what differs from what you expected."));
        t.setWrapText(true);
        t.setPrefWidth(430);
        t.setMinHeight(Region.USE_PREF_SIZE);
        a.getDialogPane().setContent(new VBox(8, t, HilfeDialoge.mailVerweis()));
        a.getButtonTypes().setAll(javafx.scene.control.ButtonType.OK);
        Farben.anwenden(a);
        a.show();
    }

    /**
     * Statuszeile: links die Zahlen der Prüfung, dahinter die letzte Meldung (z. B. gespeichertes PDF, geöffneter
     * Block). {@code meldung} null = nur die Zahlen.
     */
    void status(String meldung) {
        int bloecke = 0;
        int gerechnet = 0;
        int halt = 0;
        int knapp = 0;
        for (Block b : erg.plan().bloecke().values()) {
            if ("turnout".equals(b.typ) || BlockplanAnsicht.unveraenderlich(b)) {
                continue;
            }
            bloecke++;
            if (!erg.richtungen(b.name).isEmpty()) {
                gerechnet++;
            }
            Vorpruefung.Art a = erg.art(b.name);
            if (a == Vorpruefung.Art.HINWEIS || a == Vorpruefung.Art.FEHLER) {
                halt++;
            } else if (a != null) {
                knapp++;
            }
        }
        String zahlen = Tr.t(bloecke + " Blöcke · " + gerechnet + " gerechnet · Hinweis (Halt zu kurz): " + halt
                        + " · Anmerkung (knapp oder stärker bremsen): " + knapp + " · rot markiert: " + defekt.size() + " · Maßstab 1:"
                        + String.format(Locale.GERMANY, "%.0f", erg.massstab()),
                bloecke + " blocks · " + gerechnet + " calculated · warning (stop too short): " + halt
                        + " · note (tight or harder braking): "
                        + knapp + " · marked red: " + defekt.size() + " · scale 1:"
                        + String.format(Locale.GERMANY, "%.0f", erg.massstab()));
        if (meldung != null) {
            statusGrund = meldung;
        }
        status.setText(zahlen + (statusGrund.isEmpty() ? "" : "   |   " + statusGrund));
    }

    private static HBox dreieck(Color c, String text) {
        javafx.scene.shape.Polygon d = new javafx.scene.shape.Polygon(0, 0, 0, 12, 10, 6);
        d.setFill(c);
        d.setStroke(c.darker());
        HBox h = new HBox(4, d, new Label(text));
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    /** Erklärung als Tooltip: umbrochen, erscheint schnell und bleibt stehen, solange die Maus darauf ist. */
    private static void erklaerung(javafx.scene.Node n, String text) {
        javafx.scene.control.Tooltip t = new javafx.scene.control.Tooltip(text);
        t.setWrapText(true);
        t.setMaxWidth(460);
        t.setShowDelay(javafx.util.Duration.millis(200));
        t.setShowDuration(javafx.util.Duration.INDEFINITE);
        t.setStyle("-fx-font-size: 12px;");
        javafx.scene.control.Tooltip.install(n, t);
    }

    private static HBox legende(Color c, String text) {
        Rectangle r = new Rectangle(18, 12, c == null ? Color.WHITE : c);
        r.setStroke(Color.web("#4b5563"));
        HBox h = new HBox(5, r, new Label(text));
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    private void oeffneBlock(String name) {
        // Hinweis über dem Gleisplan nach dem ersten Klick auf einen Block dauerhaft ausblenden
        if (Einstellungen.getBool(Einstellungen.VL_HINWEIS, true)) {
            Einstellungen.setBool(Einstellungen.VL_HINWEIS, false);
        }
        if (klickHinweis != null) {
            klickHinweis.setVisible(false);
            klickHinweis.setManaged(false);
        }
        gewaehlt = name;
        status(Tr.t("Block ", "Block ") + name + Tr.t(" geöffnet", " opened"));
        ansichten.forEach(BlockplanAnsicht::neuZeichnen);
        BlockFenster f = offen.get(name);
        if (f != null) {
            f.stage.toFront();
            return;
        }
        Block b = erg.plan().block(name);
        if (b == null || BlockplanAnsicht.unveraenderlich(b)) {
            if (b == null || "turntable".equals(b.typ)) {
                status(Tr.t("Block ", "Block ") + name + Tr.t(" liegt auf einer Drehscheibe: iTrain hält immer in der "
                        + "Mitte der Bühne, Brems- und Stopp-Position lassen sich nicht ändern.", " is on a turntable: "
                        + "iTrain always stops in the middle of the bridge, brake and stop position cannot be changed."));
            } else {
                status(Tr.t("Block ", "Block ") + name + Tr.t(" liegt auf einer Schiebebühne: iTrain hält immer in der "
                        + "Mitte, Brems- und Stopp-Position lassen sich nicht ändern.", " is on a transfer table: iTrain "
                        + "always stops in the middle, brake and stop position cannot be changed."));
            }
            return;
        }
        f = new BlockFenster(b);
        offen.put(name, f);
        f.zeigen(offen.size() - 1);
    }

    // --- Blockfenster -------------------------------------------------------------------------------------------

    private final class BlockFenster {
        final String name;
        final Block b;
        final Stage stage = new Stage();
        final Canvas canvas = new Canvas(BlockAnzeiger.BREITE, BlockAnzeiger.HOEHE);
        final TextArea text = new TextArea();
        /** Trennlinie über der Beschreibung zum Ziehen der Höhe; die Höhe gilt für alle Blockfenster. */
        private final HBox ziehen = new HBox();
        private static final double TEXT_MIN = 90;
        private static final String TEXT_HOEHE = "blockTextHoehe";
        /** Für Schreiben übernommene Änderungen dieses Blocks (Anwender 15.12.2026). */
        final Label uebernommenText = new Label();
        /** Aktuelle Rechnung je Richtung (0 = nach next, 1 = nach prev) mit den Werten der Regler. */
        final Bremsweg.Fall[] aktuell = new Bremsweg.Fall[2];
        final Bremsweg.Fall[] original = new Bremsweg.Fall[2];
        /** Grenzzeichen aus dem Fenster „Was wäre wenn“ je Element (0 = prev, 1 = next); null = Wert der Datei. */
        final Double[] grenz = new Double[2];
        /** Stopp-Position (cm vor dem Ende) aus „Was wäre wenn“ für Richtungen ohne Rechnung, je Element. */
        final Double[] stoppVor = new Double[2];
        /** „Stopp verboten“ je Richtung laut Datei; b.keinHalt zeigt die Einstellung im „Was wäre wenn“. */
        boolean[] keinHaltDatei;
        WasWaereWenn waswaere;
        /** Eingeblendete Fahrtrichtung: -1 beide, 1 nur „Nächste“, 0 nur „Vorherige“ (Anwender 23.12.2026). */
        int nur = switch (Einstellungen.get(Einstellungen.BLOCK_ANSICHT, "alle")) {
            case "next" -> 1;
            case "prev" -> 0;
            default -> -1;
        };
        final javafx.scene.control.ToggleButton tPrev = new javafx.scene.control.ToggleButton();
        final javafx.scene.control.ToggleButton tNext = new javafx.scene.control.ToggleButton();
        final javafx.scene.control.ToggleButton tAlle = new javafx.scene.control.ToggleButton();
        final javafx.scene.control.ToggleButton tText = new javafx.scene.control.ToggleButton();
        /** Höhe wird gerade vom Programm geändert, nicht vom Anwender. */
        private boolean hoeheVomProgramm;

        /** Gewählter Zug in diesem Fenster (null = ungünstigster); Vorgabe aus der Verkehrsleitung. */
        String zug = zugWahl;
        /** Fahrtrichtung des Zugs: vorwärts = erstes Fahrzeug der Zusammenstellung vorn (Marc, 26.12.2026). */
        boolean vorwaerts = true;
        final javafx.scene.control.ComboBox<String> fahrtBox = fahrtAuswahl();

        BlockFenster(Block b) {
            this.b = b;
            this.keinHaltDatei = b.keinHalt.clone();
            this.name = b.name;
            rechnungLaden();
        }

        void uebernommenAnzeigen() {
            List<String> z = new ArrayList<>();
            for (Uebernahme u : uebernahmen.values()) {
                if (u.block().equals(name)) {
                    u.l().forEach(a -> z.add("•  " + a.text()));
                    u.vonHand().forEach(x -> z.add("•  " + Tr.t("von Hand: ", "by hand: ") + x));
                }
            }
            if (z.isEmpty()) {
                uebernommenText.setText(Tr.t("Für Schreiben übernommen: noch nichts (in „Was wäre wenn“ mit "
                        + "„Änderungen für Fahrtrichtung … übernehmen“).", "Taken over for writing: nothing yet (in “What if” "
                        + "with “Use changes for direction …”)."));
                uebernommenText.setStyle("-fx-font-size: 11px; -fx-text-fill: "
                        + (Einstellungen.dunkel() ? "#a8a8a8" : "#666666") + ";");
            } else {
                uebernommenText.setText(Tr.t("Für Schreiben übernommen (geschrieben wird in der Verkehrsleitung):",
                        "Taken over for writing (written in traffic control):") + "\n" + String.join("\n", z));
                uebernommenText.setStyle("-fx-font-size: 11px; -fx-background-color: #fff7cc; -fx-padding: 4 6 4 6; "
                        + "-fx-background-radius: 3; -fx-text-fill: #1f1f1f;");
            }
        }

        /** Fahrtrichtung aus dem „Was wäre wenn“; eine dort geänderte Gegenrichtung behält ihre Werte. */
        void fahrtWechseln(boolean vw) {
            vorwaerts = vw;
            Bremsweg.Fall[] vorher = aktuell.clone();
            boolean[] geaendert = {aktuell[0] != original[0], aktuell[1] != original[1]};
            rechnungLaden();
            for (int i = 0; i < 2; i++) {
                if (geaendert[i]) {
                    aktuell[i] = vorher[i];
                }
            }
            fahrtBox.getSelectionModel().select(vw ? 0 : 1);
        }

        void rechnungLaden() {
            aktuell[0] = aktuell[1] = original[0] = original[1] = null;
            for (Bremsweg.Richtung r : ergebnis(zug, vorwaerts).richtungen(name)) {
                int i = r.nachNext() ? 0 : 1;
                aktuell[i] = r.schlechtester();
                original[i] = aktuell[i];
            }
        }

        void zeigen(int nr) {
            warDefekt = defekt.contains(name);
            titel.setFont(Font.font(null, FontWeight.BOLD, 14));
            titelAktualisieren();
            text.setEditable(false);
            text.setWrapText(true);
            text.setPrefRowCount(8);
            text.setMinHeight(TEXT_MIN);
            try {
                double eigen = Double.parseDouble(Einstellungen.get(TEXT_HOEHE, "0"));
                if (eigen >= TEXT_MIN) {
                    text.setPrefHeight(eigen);
                }
            } catch (NumberFormatException ex) {
                // unlesbar: Standardhöhe
            }
            ziehen.setAlignment(Pos.CENTER);
            ziehen.setMinHeight(12);
            ziehen.setMaxHeight(12);
            ziehen.setCursor(javafx.scene.Cursor.V_RESIZE);
            Region griff = new Region();
            griff.setMinSize(60, 4);
            griff.setMaxSize(60, 4);
            griff.setStyle("-fx-background-color: #9aa5b1; -fx-background-radius: 2;");
            ziehen.getChildren().setAll(griff);
            javafx.scene.control.Tooltip.install(ziehen, new javafx.scene.control.Tooltip(Tr.t("Ziehen: Höhe der Beschreibung ändern", "Drag: change the height of "
                    + "the description")));
            canvas.setHeight(nur == -1 ? BlockAnzeiger.HOEHE : BlockAnzeiger.HOEHE_EINE);
            // Anwender 16.12.2026: je Fahrtrichtung ein Knopf „Was wäre wenn“ im Bereich dieser Richtung; der Knopf
            // für die ganze Seite entfällt, das Blockfenster zeigt weiter beide Richtungen
            ueber.setPickOnBounds(false);
            javafx.scene.layout.StackPane grafik = new javafx.scene.layout.StackPane(canvas, ueber);
            grafik.setAlignment(Pos.TOP_LEFT);
            // Anwender 16.12.2026: „Zurück zur Verkehrsleitung“ statt „Fertig“
            Button zu = Oberflaeche.farbe(new Button("←  " + Tr.t("Zurück zur Verkehrsleitung",
                    "Back to traffic control")), Oberflaeche.ROSA);
            zu.setOnAction(e -> {
                if (verwerfenErlaubt()) {
                    stage.close();
                }
            });
            stage.setOnCloseRequest(e -> {
                if (!verwerfenErlaubt()) {
                    e.consume();
                }
            });
            Region l = new Region();
            HBox.setHgrow(l, Priority.ALWAYS);
            // Geschrieben wird gesammelt aus der Verkehrsleitung (Anwender 15.12.2026); hier steht, was übernommen ist
            Button zuMit = Oberflaeche.farbe(new Button("✔  " + Tr.t("Änderungen übernehmen und zurück zur "
                    + "Verkehrsleitung", "Use changes and back to traffic control")), Oberflaeche.GELB);
            zuMit.setOnAction(e -> {
                allesUebernehmen();
                stage.close();
            });
            HBox knoepfe = new HBox(8, l, zuMit, zu);
            // Zug wählen, der in diesem Block halten soll (Anwender 15.12.2026)
            javafx.scene.control.ComboBox<String> zugBox = zugAuswahl(zug);
            zugBox.setOnAction(e -> {
                String v = zugBox.getValue();
                zug = v == null || UNGUENSTIGSTER.equals(v) ? null : v;
                rechnungLaden();
                if (waswaere != null) {
                    waswaere.stage.close();
                    waswaere = null;
                }
                aktualisieren();
                text.setText(befundeText(this, false));
            });
            fahrtBox.setOnAction(e -> {
                boolean neu = fahrtBox.getSelectionModel().getSelectedIndex() != 1;
                if (neu == vorwaerts) {
                    return;
                }
                vorwaerts = neu;
                rechnungLaden();
                if (waswaere != null) {
                    waswaere.stage.close();
                    waswaere = null;
                }
                aktualisieren();
                text.setText(befundeText(this, false));
            });
            Label zugLabel = new Label(Tr.t("Zug, der hier hält:", "Train stopping here:"));
            // Anwender 19.12.2026: Optionen des Blocks neben der Zugauswahl
            Label optionen = new Label(blockOptionenText());
            if (b.optionen.contains("hidden")) {
                // Ludwig, 20.12.2026: der Hinweis in der Zeile der Fahrtrichtung entfällt; Handbuch S. 112 als Tooltip
                erklaerung(optionen, Tr.t("„Verborgen“: Laut Handbuch (S. 112) senkt iTrain in verborgenen Blöcken "
                        + "die Massensimulation erheblich, damit Züge in Schattenbahnhöfen schneller anfahren und "
                        + "bremsen. Die Rechnung hier berücksichtigt das nicht.", "“Hidden”: according to the manual "
                        + "(p. 112) iTrain lowers the inertia simulation considerably in hidden blocks so that trains "
                        + "in fiddle yards accelerate and brake faster. The calculation here does not take this into "
                        + "account."));
            }
            optionen.setWrapText(true);
            optionen.setStyle("-fx-font-size: 11px;");
            zugBox.setPrefWidth(225);
            HBox zugTeil = new HBox(6, zugLabel, zugBox, fahrtBox);
            zugLabel.setMinWidth(Region.USE_PREF_SIZE);
            zugTeil.setAlignment(Pos.CENTER_LEFT);
            // Umbruch, wenn das Fenster für beides nebeneinander zu schmal ist
            javafx.scene.layout.FlowPane zugZeile = new javafx.scene.layout.FlowPane(12, 6, zugTeil, einblendenTasten());
            zugZeile.setRowValignment(javafx.geometry.VPos.CENTER);
            uebernommenText.setWrapText(true);
            uebernommenText.setMinHeight(Region.USE_PREF_SIZE);
            uebernommenText.setMaxWidth(Double.MAX_VALUE);
            uebernommenAnzeigen();
            untertitel.setWrapText(true);
            untertitel.setStyle("-fx-font-size: 12px;");
            ScrollPane rollen = new ScrollPane(grafik);
            // Bei wenig Platz wird die Grafik gerollt; Kopf und Knöpfe bleiben sichtbar
            rollen.setMinHeight(120);
            VBox root = new VBox(6, titel, untertitel, optionen, zugZeile, rollen, ziehen, text, uebernommenText,
                    knoepfe);
            // Uwe, 23.12.2026: Beschreibung größer ziehen; die Grafik darüber wird entsprechend kleiner und gerollt
            double[] start = new double[3];
            ziehen.setOnMousePressed(e -> {
                start[0] = e.getScreenY();
                start[1] = text.getHeight();
                start[2] = rollen.getHeight();
            });
            ziehen.setOnMouseDragged(e -> {
                double dy = Math.min(start[0] - e.getScreenY(), start[2] - rollen.getMinHeight());
                text.setPrefHeight(Math.max(TEXT_MIN, start[1] + dy));
            });
            ziehen.setOnMouseReleased(e -> Einstellungen.set(TEXT_HOEHE, String.valueOf(Math.round(text.getHeight()))));
            for (javafx.scene.Node n : List.of(titel, untertitel, optionen, zugZeile, knoepfe)) {
                if (n instanceof Region r) {
                    r.setMinHeight(Region.USE_PREF_SIZE);
                }
            }
            VBox.setVgrow(rollen, Priority.ALWAYS);
            root.setPadding(new Insets(10));
            Scene sc = new Scene(root, BlockAnzeiger.BREITE + 40, canvas.getHeight() + (text.isManaged() ? 340 : 190));
            Farben.anwenden(sc);
            stage.setScene(sc);
            stage.setTitle(Tr.t("Block", "Block") + " " + name + " – " + layout);
            stage.setOnHidden(e -> {
                offen.remove(name);
                if (waswaere != null) {
                    waswaere.stage.close();
                }
            });
            if (!Fensterlage.merken(stage, "block", nr % 8)) {
                stage.setX(60 + 40 * (nr % 8));
                stage.setY(60 + 30 * (nr % 8));
            }
            aktualisieren();
            text.setText(befundeText(this, false));
            stage.show();
            // Höhe zur Ansicht: gespeicherte Höhen aus der Zeit vor den Tasten passen sonst nicht
            hoeheAnpassen();
            stage.heightProperty().addListener((o, a, h) -> {
                // Vom Anwender eingestellte Höhe gilt für die gerade eingeblendete Ansicht
                if (!hoeheVomProgramm && stage.isShowing() && !stage.isMaximized() && !stage.isIconified()) {
                    Einstellungen.set(hoeheSchluessel(), String.valueOf(Math.round(h.doubleValue())));
                }
            });
        }

        private String hoeheSchluessel() {
            return "blockHoehe." + (nur == -1 ? "alle" : "eine") + (text.isManaged() ? ".text" : "");
        }

        /**
         * Tasten „Einblenden“ neben der Zugauswahl (Anwender 23.12.2026, für Bildschirme mit niedriger Auflösung): eine
         * Fahrtrichtung oder alles, dazu das Textfeld „Beschreibung“. Die Wahl gilt auch für die nächsten Blöcke.
         */
        private HBox einblendenTasten() {
            // Pfeile wie in der Grafik: gespiegelt liegt „Nächste“ links
            String prev = Tr.t("Richtung „Vorherige“", "Direction “Previous”");
            String next = Tr.t("Richtung „Nächste“", "Direction “Next”");
            tPrev.setText(gespiegelt() ? prev + "  →" : "←  " + prev);
            tNext.setText(gespiegelt() ? "←  " + next : next + "  →");
            tAlle.setText(Tr.t("Beide Richtungen", "Both directions"));
            tText.setText(Tr.t("Beschreibung", "Description"));
            Oberflaeche.farbe(tPrev, Oberflaeche.LILA);
            Oberflaeche.farbe(tNext, Oberflaeche.TUERKIS);
            Oberflaeche.farbe(tAlle, Oberflaeche.BLAU);
            Oberflaeche.farbe(tText, Oberflaeche.GELB);
            tPrev.setOnAction(e -> einblenden(0, true));
            tNext.setOnAction(e -> einblenden(1, true));
            tAlle.setOnAction(e -> einblenden(-1, true));
            tText.setOnAction(e -> beschreibung(tText.isSelected(), true));
            erklaerung(tText, Tr.t("Textfeld mit den Befunden der Kurzprüfung und der Rechnung zu diesem Block ein- oder "
                    + "ausblenden.", "Show or hide the text with the findings of the quick check and the calculation for "
                    + "this block."));
            for (javafx.scene.control.ToggleButton t : List.of(tPrev, tNext, tAlle, tText)) {
                t.setFocusTraversable(false);
                t.setMinWidth(Region.USE_PREF_SIZE);
                t.setStyle("-fx-font-size: 11px; -fx-padding: 3 7 3 7;");
            }
            tastenStand();
            boolean mitText = Einstellungen.getBool(Einstellungen.BLOCK_BESCHREIBUNG, false);
            text.setVisible(mitText);
            text.setManaged(mitText);
            ziehen.setVisible(mitText);
            ziehen.setManaged(mitText);
            tText.setSelected(mitText);
            HBox h = new HBox(5, new Label(Tr.t("Einblenden:", "Show:")), tPrev, tNext, tAlle, tText);
            h.setAlignment(Pos.CENTER_LEFT);
            return h;
        }

        private void tastenStand() {
            tPrev.setSelected(nur == 0);
            tNext.setSelected(nur == 1);
            tAlle.setSelected(nur == -1);
        }

        /** -1 = beide Fahrtrichtungen, 1 = nur „Nächste“, 0 = nur „Vorherige“. */
        void einblenden(int neu, boolean merken) {
            if (merken) {
                Einstellungen.set(Einstellungen.BLOCK_ANSICHT, neu == 1 ? "next" : neu == 0 ? "prev" : "alle");
            }
            boolean andereHoehe = (neu == -1) != (nur == -1);
            nur = neu;
            tastenStand();
            canvas.setHeight(nur == -1 ? BlockAnzeiger.HOEHE : BlockAnzeiger.HOEHE_EINE);
            aktualisieren();
            if (andereHoehe) {
                hoeheAnpassen();
            }
        }

        void beschreibung(boolean an, boolean merken) {
            if (merken) {
                Einstellungen.setBool(Einstellungen.BLOCK_BESCHREIBUNG, an);
            }
            if (an == text.isManaged()) {
                return;
            }
            text.setVisible(an);
            text.setManaged(an);
            ziehen.setVisible(an);
            ziehen.setManaged(an);
            tText.setSelected(an);
            hoeheAnpassen();
        }

        /**
         * Fensterhöhe zur eingeblendeten Ansicht: die zuletzt vom Anwender eingestellte, sonst so hoch wie der Inhalt,
         * nie höher als der Bildschirm.
         */
        private void hoeheAnpassen() {
            if (!stage.isShowing() || stage.isMaximized()) {
                return;
            }
            Scene sc = stage.getScene();
            sc.getRoot().applyCss();
            double rahmen = stage.getHeight() - sc.getHeight();
            double soll = ((Region) sc.getRoot()).prefHeight(sc.getWidth()) + rahmen;
            try {
                double eigen = Double.parseDouble(Einstellungen.get(hoeheSchluessel(), "0"));
                if (eigen > 300) {
                    soll = eigen;
                }
            } catch (NumberFormatException ex) {
                // unlesbar: Höhe des Inhalts
            }
            javafx.geometry.Rectangle2D v = Fensterlage.bildschirm(stage);
            hoeheVomProgramm = true;
            stage.setHeight(Math.min(soll, v.getHeight()));
            Fensterlage.einpassen(stage);
            // Unter Windows und Linux kommt die neue Höhe erst nach diesem Aufruf an
            javafx.animation.PauseTransition p = new javafx.animation.PauseTransition(javafx.util.Duration.millis(400));
            p.setOnFinished(e -> hoeheVomProgramm = false);
            p.playFromStart();
        }

        /**
         * Anwender 19.12.2026: beim ersten Einmessen Hinweis, dass geänderte Parameter erst nach Speichern und Neuladen
         * gelten; danach nicht mehr (in den Voreinstellungen wieder einschaltbar). false = abgebrochen.
         */
        boolean einmessHinweisBestaetigt() {
            if (!Einstellungen.getBool(Einstellungen.EINMESS_HINWEIS, true)) {
                return true;
            }
            javafx.scene.control.Alert a = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.WARNING);
            a.initOwner(stage);
            a.setTitle(Tr.t("Auf der Anlage nachmessen", "Measure on the layout"));
            a.setHeaderText(Tr.t("Achtung!", "Attention!"));
            a.setContentText(Tr.t("Wenn Parameter an den Blöcken oder an der Lokomotive geändert wurden, muss die "
                    + "iTrain-Datei vorher gespeichert und in iTrain sowie hier im Programm neu geladen werden.\n\n"
                    + "Dieser Hinweis erscheint nur einmal; in den Voreinstellungen unter „Parameter“ lässt er sich "
                    + "wieder einschalten.", "If parameters of the blocks or of the locomotive were changed, the iTrain "
                    + "file must be saved first and reloaded in iTrain and here in the program.\n\nThis hint appears "
                    + "only once; it can be switched on again in the preferences under “Parameters”."));
            javafx.scene.control.ButtonType weiter = new javafx.scene.control.ButtonType(Tr.t("Weiter", "Continue"),
                    javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
            javafx.scene.control.ButtonType abbr = new javafx.scene.control.ButtonType(Tr.t("Abbrechen", "Cancel"),
                    javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
            a.getButtonTypes().setAll(weiter, abbr);
            Farben.anwenden(a);
            boolean ok = a.showAndWait().orElse(abbr) == weiter;
            Einstellungen.setBool(Einstellungen.EINMESS_HINWEIS, false);
            return ok;
        }

        /** Rechnung dieses Blocks und dieser Fahrtrichtung für den Zug {@code zugName} (null, wenn er hier nicht hält). */
        Bremsweg.Fall fallFuerZug(String zugName, int s) {
            return ergebnis(zugName, vorwaerts).richtungen(name).stream().filter(r -> r.nachNext() == (s == 1))
                    .flatMap(r -> r.faelle().stream()).filter(f -> f.e().zug().name().equals(zugName)).findFirst()
                    .orElse(null);
        }

        /** Melder als [Anfang, Ende] in cm ab dem Einfahrende der Fahrtrichtung (s = 1: nach „Nächste“). */
        List<double[]> melderInFahrtrichtung(int s) {
            double laenge = b.laenge;
            for (Blockplan.Melder m : b.melderListe) {
                laenge = Math.max(laenge, m.bis());
            }
            List<double[]> l = new ArrayList<>();
            for (Blockplan.Melder m : b.melderListe) {
                l.add(s == 1 ? new double[]{m.position(), m.bis()} : new double[]{laenge - m.bis(), laenge - m.position()});
            }
            return l;
        }

        /** Blockoptionen wie im Blockeditor von iTrain (Registerkarte „Optionen“, Handbuch S. 111–112). */
        String blockOptionenText() {
            List<String> t = new ArrayList<>();
            String pol = b.polaritaet == null ? "" : b.polaritaet;
            t.add(Tr.t("Polarität ", "Polarity ") + switch (pol) {
                case "normal" -> Tr.t("normal", "normal");
                case "inverted" -> Tr.t("invertiert", "inverted");
                default -> Tr.t("unbekannt", "unknown");
            });
            XmlNode k = erg == null ? null : erg.blockKnoten().get(name);
            XmlNode sl = k == null ? null : k.findChild("slope");
            if (sl != null && sl.getTextContent() != null && !sl.getTextContent().isBlank()) {
                try {
                    double st = Double.parseDouble(sl.getTextContent().trim()) * 100;
                    t.add(Tr.t("Steigung ", "Gradient ") + String.format(Locale.GERMANY, "%.1f %%", st));
                } catch (NumberFormatException ex) {
                    // unlesbar: weglassen
                }
            }
            Map<String, String> namen = new LinkedHashMap<>();
            namen.put("electrified", Tr.t("elektrifiziert", "electrified"));
            namen.put("no_dir_change", Tr.t("Richtungswechsel verboten", "no direction change"));
            namen.put("short", Tr.t("kurzer Block", "short block"));
            namen.put("hidden", Tr.t("verborgen", "hidden"));
            namen.put("rack", Tr.t("Zahnrad", "rack"));
            namen.forEach((o, n) -> {
                if (b.optionen.contains(o)) {
                    t.add(n);
                }
            });
            if (b.keinHalt[1]) {
                t.add(Tr.t("Stopp verboten Richtung „Nächste“", "stop forbidden direction “Next”"));
            }
            if (b.keinHalt[0]) {
                t.add(Tr.t("Stopp verboten Richtung „Vorherige“", "stop forbidden direction “Previous”"));
            }
            return Tr.t("Optionen: ", "Options: ") + String.join(" · ", t);
        }

        final Label titel = new Label();
        /** Zweite Zeile: für welchen Zug gerechnet, Befunde der Kurzprüfung, Rangierblock (Lorenz, 20.12.2026). */
        final Label untertitel = new Label();
        /** Zuletzt in „Was wäre wenn“ eingestellte Änderungen je Fahrtrichtung, noch nicht übernommen. */
        final Map<String, Uebernahme> ausstehend = new LinkedHashMap<>();

        /** Eingestellt, aber noch nicht (so) übernommen? */
        boolean offeneAenderungen() {
            for (Uebernahme u : ausstehend.values()) {
                if (u.l().isEmpty() && u.vonHand().isEmpty()) {
                    continue;
                }
                Uebernahme da = uebernahmen.get(name + "|" + u.richtung());
                if (da == null || !da.l().equals(u.l()) || !da.vonHand().equals(u.vonHand())) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Vor dem Schließen ohne Übernehmen (Anwender 16.12.2026): „Änderungen wirklich verwerfen?“ mit Verwerfen,
         * Übernehmen oder Abbrechen; true = Fenster darf schließen.
         */
        boolean verwerfenErlaubt() {
            if (!offeneAenderungen()) {
                return true;
            }
            javafx.scene.control.ButtonType verwerfen = new javafx.scene.control.ButtonType(
                    Tr.t("Verwerfen", "Discard"), javafx.scene.control.ButtonBar.ButtonData.NO);
            javafx.scene.control.ButtonType nehmen = new javafx.scene.control.ButtonType(
                    Tr.t("Übernehmen", "Use"), javafx.scene.control.ButtonBar.ButtonData.YES);
            javafx.scene.control.Alert a = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.CONFIRMATION, Tr.t("In „Was wäre wenn“ sind Änderungen "
                    + "eingestellt, aber nicht übernommen. Beim Verwerfen gehen sie verloren.", "Changes are set in "
                    + "“What if” but not taken over. Discarding loses them."), nehmen, verwerfen,
                    javafx.scene.control.ButtonType.CANCEL);
            a.initOwner(stage);
            a.setTitle(Tr.t("Block ", "Block ") + name);
            a.setHeaderText(Tr.t("Änderungen wirklich verwerfen?", "Really discard changes?"));
            Farben.anwenden(a);
            javafx.scene.control.ButtonType w = a.showAndWait().orElse(javafx.scene.control.ButtonType.CANCEL);
            if (w == nehmen) {
                allesUebernehmen();
                return true;
            }
            if (w == verwerfen) {
                ausstehend.clear();
                return true;
            }
            return false;
        }

        /** Übernimmt alle in „Was wäre wenn“ eingestellten Änderungen dieses Blocks (Anwender 16.12.2026). */
        int allesUebernehmen() {
            int n = 0;
            for (Uebernahme u : ausstehend.values()) {
                if (u.l().isEmpty() && u.vonHand().isEmpty()) {
                    continue;   // nichts eingestellt: frühere Übernahmen bleiben, wie sie sind
                }
                uebernehmen(this, u.richtung(), u.l(), u.vonHand());
                n += u.l().size();
            }
            ausstehend.clear();
            return n;
        }
        /** Beim Öffnen „funktioniert so nicht“: wird es durch Änderungen gut, steht „so funktioniert es“. */
        boolean warDefekt;

        /** Überschrift nach dem aktuellen Stand (Regler, übernommene Änderungen). */
        void titelAktualisieren() {
            // Lorenz, 20.12.2026: Bremsweg und übrige Befunde getrennt zeigen; die Überschrift urteilt nur über den
            // Bremsweg, die zweite Zeile nennt Zug, Befunde der Kurzprüfung und Rangierblock
            boolean schlecht = false;
            int maxSchwere = 0;
            List<String> zuege = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                int sIdx = i == 0 ? 1 : 0;
                Bremsweg.Fall f = aktuell[i];
                if (f != null) {
                    schlecht |= schwere(f) >= 3 || f.stoppVomAnfang();
                    schlecht |= richtungsFehler.contains(name + "|" + sIdx) && !uebernommen(name, sIdx)
                            && f == original[i];
                    maxSchwere = Math.max(maxSchwere, schwere(f));
                    String zn = f.e().zug().name();
                    if (!zuege.contains(zn)) {
                        zuege.add(zn);
                    }
                } else if (!(sIdx == 0 && "single".equals(b.richtung))
                        && !BlockplanAnsicht.unveraenderlich(b) && !"turnout".equals(b.typ)
                        && DREIECK_FEHLER.equals(rechnungsFarbe(b, sIdx))) {
                    schlecht = true;
                }
            }
            String basis = name + (b.laenge <= 0 ? "" : String.format(Locale.GERMANY, "  –  %.1f cm", b.laenge));
            if (schlecht) {
                titel.setText(basis + "  –  " + Tr.t("Bremsweg: funktioniert so nicht", "braking distance: does not "
                        + "work like this"));
                titel.setTextFill(Color.web("#c62828"));
            } else if (warDefekt && !zuege.isEmpty() && (uebernommen(name, 0) || uebernommen(name, 1)
                    || aktuell[0] != original[0] || aktuell[1] != original[1])) {
                titel.setText(basis + "  –  " + Tr.t("Bremsweg: so funktioniert es", "braking distance: this works"));
                titel.setTextFill(Color.web("#2e7d32"));
            } else if (!zuege.isEmpty() && maxSchwere > 0) {
                titel.setText(basis + "  –  " + Tr.t("Bremsweg passt, mit Anmerkung", "braking distance fits, with "
                        + "a note"));
                titel.setTextFill(Color.web("#e65100"));
            } else if (!zuege.isEmpty()) {
                titel.setText(basis + "  –  " + Tr.t("Bremsweg passt", "braking distance fits"));
                titel.setTextFill(Color.web("#2e7d32"));
            } else {
                titel.setText(basis);
                titel.setTextFill(Einstellungen.dunkel() ? Color.web("#e0e0e0") : Color.web("#1a1a1a"));
            }
            StringBuilder u = new StringBuilder();
            String grund = kurzGrund(name);
            if (grund != null) {
                u.append(grund).append("\n");
            }
            if (zuege.isEmpty()) {
                u.append(Tr.t("Kein Bremsweg gerechnet.", "No braking distance calculated."));
            } else {
                u.append(Tr.t("Gerechnet für ", "Calculated for ")).append(String.join(", ", zuege))
                        .append(zug == null ? Tr.t(" (ungünstigster Zug, der laut Erlaubnis hierher darf)", " (least "
                        + "favourable train allowed here by permission)") : Tr.t(" (gewählter Zug)", " (selected train)")).append(".");
            }
            int[] z = kurzZaehlen(name);
            if (z[0] + z[1] + z[2] > 0) {
                u.append(Tr.t("  Kurzprüfung zu diesem Block: ", "  Quick check for this block: "));
                List<String> t = new ArrayList<>();
                if (z[0] > 0) {
                    t.add(z[0] + Tr.t(z[0] == 1 ? " Fehler" : " Fehler", z[0] == 1 ? " error" : " errors"));
                }
                if (z[1] > 0) {
                    t.add(z[1] + Tr.t(z[1] == 1 ? " Hinweis" : " Hinweise", z[1] == 1 ? " warning" : " warnings"));
                }
                if (z[2] > 0) {
                    t.add(z[2] + Tr.t(z[2] == 1 ? " Anmerkung" : " Anmerkungen", z[2] == 1 ? " note" : " notes"));
                }
                u.append(String.join(", ", t)).append(Tr.t(" (Taste „Beschreibung“).", " (button “Description”)."));
            }
            // Ludwig, 22.12.2026: ein ausgewählter Zug wird auch ohne Erlaubnis gerechnet – dann deutlich sagen
            for (int i = 0; i < 2; i++) {
                Bremsweg.Fall f = aktuell[i];
                if (zug != null && f != null && !f.e().zug().darf(name)) {
                    u.append(Tr.t("  Achtung: " + zug + " hat laut Erlaubnis keinen Zugang zu diesem Block; iTrain "
                            + "schickt ihn nicht hierher. Die Rechnung zeigt nur, ob er passen würde.", "  Note: "
                            + zug + " has no permission for this block; iTrain does not send it here. The calculation "
                            + "only shows whether it would fit."));
                    break;
                }
            }
            if ("shunt".equals(b.typ)) {
                u.append(Tr.t("  Rangierblock: gerechnet, weil Züge hier halten können (z. B. beim Pendeln).",
                        "  Shunting block: calculated because trains can stop here (e.g. when shuttling)."));
            }
            untertitel.setText(u.toString());
            untertitel.setTextFill(z[0] > 0 ? Color.web("#c62828")
                    : Einstellungen.dunkel() ? Color.web("#d0d0d0") : Color.web("#333333"));
        }

        /** Knöpfe über der Grafik („Was wäre wenn“ je Richtung, „Details“ je Balken), nach jedem Zeichnen neu. */
        final javafx.scene.layout.Pane ueber = new javafx.scene.layout.Pane();

        /** Zeichnet die Grafik neu; der Text darunter ändert sich erst mit „Aktualisieren“ im „Was wäre wenn“. */
        void aktualisieren() {
            BlockAnzeiger.zeichnen(canvas.getGraphicsContext2D(), b, aktuell[0], aktuell[1], grenz, nur, ausfahrt(),
                    gespiegelt(), stoppVor);
            titelAktualisieren();
            ueber.getChildren().clear();
            Map<Integer, Button> wwwKnopf = new java.util.HashMap<>();
            for (BlockAnzeiger.Knopf k : new ArrayList<>(BlockAnzeiger.KNOEPFE)) {
                int idx = k.s() == 1 ? 0 : 1;
                Button kb;
                if (k.art() == 2) {
                    // Anwender 17.12.2026: Bremsweg über XML TrainControl auf der Anlage nachmessen, links neben
                    // „Was wäre wenn“
                    kb = Oberflaeche.farbe(new Button("📏  " + Tr.t("Auf der Anlage nachmessen", "Measure on the layout")),
                            Oberflaeche.GRUEN);
                    int sK = k.s();
                    int iK = sK == 1 ? 0 : 1;
                    String seiteK = sK == 1 ? "next" : "prev";
                    // Anwender 19.12.2026: nur nach Freigabe in den Voreinstellungen („Parameter“)
                    kb.setDisable(!Einstellungen.getBool(Einstellungen.EINMESSEN, false));
                    kb.setOnAction(e -> {
                        if (!einmessHinweisBestaetigt()) {
                            return;
                        }
                        MessDialog.zeige(stage, name, b.laenge, sK == 1, zug, () -> {
                        aktualisieren();
                        text.setText(befundeText(this, false));
                    }, new MessDialog.Zusatz(
                            g -> BlockAnzeiger.zeichnen(g, b, aktuell[0], aktuell[1], grenz, sK, ausfahrt(), gespiegelt(),
                                    stoppVor),
                            () -> aktuell[iK],
                            aktuell[iK] == null ? null : aktuell[iK].e().bahnsteig(),
                            neu -> {
                                // Anwender 17.12.2026: Stopp-Position aus der Messung, wie eine Übernahme aus
                                // „Was wäre wenn“ vorgemerkt
                                String richt = sK == 1 ? Tr.t("„Nächste“", "“Next”") : Tr.t("„Vorherige“", "“Previous”");
                                ausstehend.put("mess" + sK, new Uebernahme(name, seiteK, new ArrayList<>(List.of(
                                        new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_POSITION, name, seiteK, "stop",
                                                neu, Tr.t("Block ", "Block ") + name + Tr.t(", Richtung ", ", direction ")
                                                + richt + ": " + Tr.t("Stopp-Position ", "stop position ") + cm(neu)
                                                + Tr.t(" (aus Messung)", " (from measurement)")))), new ArrayList<>()));
                                aktualisieren();
                                text.setText(befundeText(this, false));
                            }, melderInFahrtrichtung(sK), z -> fallFuerZug(z, sK), (lok, ms) -> {
                                // Anwender 19.12.2026: Reaktionsverzögerung aus der Messung, beide Fahrtrichtungen
                                ausstehend.put("messReak|" + lok, new Uebernahme(name, seiteK, new ArrayList<>(List.of(
                                        new TcdSchreiber.Aenderung(TcdSchreiber.Art.LOK_REAKTION, lok, null, null, ms,
                                                Tr.t("Lok ", "Loco ") + lok + ": " + Tr.t("Reaktionsverzögerung ",
                                                "reaction delay ") + Math.round(ms) + " ms" + Tr.t(" (aus Messung, "
                                                + "beide Richtungen; gilt in allen Blöcken)", " (from measurement, both "
                                                + "directions; applies in all blocks)")))), new ArrayList<>()));
                                aktualisieren();
                                text.setText(befundeText(this, false));
                            }));
                    });
                    kb.setFont(Font.font(11));
                    kb.setPadding(new Insets(2, 10, 2, 10));
                    Button www = wwwKnopf.get(idx);
                    Button kbF = kb;
                    Runnable lage = () -> kbF.setLayoutX(k.x() - (www == null ? 0 : www.getWidth() + 8) - kbF.getWidth());
                    kb.widthProperty().addListener((o, a, w) -> lage.run());
                    if (www != null) {
                        www.widthProperty().addListener((o, a, w) -> lage.run());
                    }
                    kb.heightProperty().addListener((o, a, h) -> kbF.setLayoutY(k.y() - h.doubleValue() / 2));
                    // Anwender 19.12.2026: „Messprotokoll löschen“ links daneben, wenn es eine Messung gibt
                    if (Bremsmessung.zu(name, sK) != null) {
                        Button del = Oberflaeche.farbe(new Button("\uD83D\uDDD1  " + Tr.t("Messprotokoll löschen",
                                "Delete measurement log")), Oberflaeche.ROSA);
                        del.setFont(Font.font(11));
                        del.setPadding(new Insets(2, 10, 2, 10));
                        del.setFocusTraversable(false);
                        del.setOnAction(e -> {
                            if (MessDialog.protokollLoeschenFragen(stage, name, sK == 1)) {
                                aktualisieren();
                                text.setText(befundeText(this, false));
                            }
                        });
                        // unter „Auf der Anlage nachmessen“, damit die Legende der Treppe frei bleibt
                        Runnable lageDel = () -> {
                            del.setLayoutX(kbF.getLayoutX() + kbF.getWidth() - del.getWidth());
                            del.setLayoutY(kbF.getLayoutY() + kbF.getHeight() + 6);
                        };
                        kb.layoutXProperty().addListener((o, a, x) -> lageDel.run());
                        kb.layoutYProperty().addListener((o, a, x) -> lageDel.run());
                        del.widthProperty().addListener((o, a, w) -> lageDel.run());
                        ueber.getChildren().add(del);
                    }
                } else if (k.art() == 1) {
                    kb = Oberflaeche.farbe(new Button("⚙  " + Tr.t("Was wäre wenn", "What if")), Oberflaeche.ORANGE);
                    kb.setOnAction(e -> richtungOeffnen(idx));
                    wwwKnopf.put(idx, kb);
                    kb.setFont(Font.font(11));
                    kb.setPadding(new Insets(2, 10, 2, 10));
                    kb.widthProperty().addListener((o, a, w) -> kb.setLayoutX(k.x() - w.doubleValue()));
                    kb.heightProperty().addListener((o, a, h) -> kb.setLayoutY(k.y() - h.doubleValue() / 2));
                } else {
                    kb = Oberflaeche.farbe(new Button(Tr.t("Details", "Details")), Oberflaeche.BLAU);
                    kb.setFont(Font.font(10));
                    kb.setPadding(new Insets(0, 6, 0, 6));
                    Bremsweg.Fall fall = k.fall();
                    int zeile = k.zeile();
                    kb.setOnAction(e -> {
                        javafx.scene.control.Alert a = new javafx.scene.control.Alert(
                                javafx.scene.control.Alert.AlertType.INFORMATION);
                        a.initOwner(stage);
                        a.setTitle(Tr.t("Details", "Details") + " – " + name);
                        a.setHeaderText(zeile == 0 ? Tr.t("Halt aus der Bremsgeschwindigkeit",
                                "Stop from the brake speed") : Tr.t("Einfahrt mit „Halt erwarten“",
                                "Entry with “expect stop”"));
                        a.setContentText(BlockAnzeiger.details(fall, zeile));
                        a.getButtonTypes().setAll(new javafx.scene.control.ButtonType(Tr.t("Schließen", "Close"),
                                javafx.scene.control.ButtonBar.ButtonData.OK_DONE));
                        Farben.anwenden(a);
                        a.showAndWait();
                    });
                    kb.setLayoutX(k.x());
                    kb.heightProperty().addListener((o, a, h) -> kb.setLayoutY(k.y() - h.doubleValue() / 2));
                }
                kb.setFocusTraversable(false);
                ueber.getChildren().add(kb);
            }
            Oberflaeche.pastellAlle(ueber);
            // Anwender 19.12.2026: Tooltips für „O“ (Offset) und „R“ (Reaktionsverzögerung)
            for (BlockAnzeiger.Hinweis h : new ArrayList<>(BlockAnzeiger.HINWEISE)) {
                Region r = new Region();
                r.setLayoutX(h.x());
                r.setLayoutY(h.y());
                r.setPrefSize(h.w(), h.h());
                r.setMinSize(h.w(), h.h());
                r.setStyle("-fx-background-color: transparent;");
                javafx.scene.control.Tooltip tt = new javafx.scene.control.Tooltip(h.text());
                tt.setWrapText(true);
                tt.setMaxWidth(420);
                tt.setShowDelay(javafx.util.Duration.millis(200));
                javafx.scene.control.Tooltip.install(r, tt);
                ueber.getChildren().add(r);
            }
        }

        /**
         * Liegt das Ende „Vorherige“ im Gleisbild rechts von „Nächste“ (senkrecht: unterhalb), wird der Blockanzeiger
         * gespiegelt gezeichnet (Anwender 12.12.2026, Walter BL21).
         */
        boolean gespiegelt() {
            for (Blockplan.Lage l : b.lagen.values()) {
                int[] p = l.ende(Blockplan.Seite.PREV);
                int[] n = l.ende(Blockplan.Seite.NEXT);
                if (p == null || n == null) {
                    continue;
                }
                int dx = p[0] - n[0];
                int dy = p[1] - n[1];
                return Math.abs(dx) >= Math.abs(dy) ? dx > 0 : dy > 0;
            }
            return false;
        }

        /**
         * Je Element (0 = prev, 1 = next): in dieser Fahrtrichtung ist nur eine Ausfahrt möglich (Stumpfgleis: an der
         * Einfahrseite kein Nachbar, an der anderen Seite schon; Anwender 12.12.2026).
         */
        boolean[] ausfahrt() {
            boolean[] a = new boolean[2];
            for (int s = 0; s < 2; s++) {
                Blockplan.Seite einfahrt = s == 1 ? Blockplan.Seite.PREV : Blockplan.Seite.NEXT;
                a[s] = erg.plan().nachbarn(new Blockplan.Endpunkt(name, einfahrt)).isEmpty()
                        && !erg.plan().nachbarn(new Blockplan.Endpunkt(name, einfahrt.andere())).isEmpty();
            }
            return a;
        }

        /** „Was wäre wenn“ für eine Fahrtrichtung (0 = nach „Nächste“, 1 = nach „Vorherige“). */
        void richtungOeffnen(int idx) {
            if (waswaere == null) {
                waswaere = new WasWaereWenn(this);
            }
            waswaere.richtungIndex = idx;
            try {
                waswaere.zeigen();
            } catch (RuntimeException ex) {
                // Uwe, 22.12.2026: ohne Meldung sah es aus, als reagiere der Knopf nicht
                ex.printStackTrace();
                waswaere = null;
                javafx.scene.control.Alert a = new javafx.scene.control.Alert(
                        javafx.scene.control.Alert.AlertType.ERROR, Tr.t("„Was wäre wenn“ lässt sich für Block ",
                        "“What if” cannot be opened for block ") + name + Tr.t(" nicht öffnen (Programmfehler). Bitte "
                        + "mit der Projektdatei melden.\n\n", " (program error). Please report it with the project "
                        + "file.\n\n") + ex);
                a.initOwner(stage);
                Farben.anwenden(a);
                a.show();
            }
        }

        /** „Was wäre wenn“ zeigt diese Richtung: ist nur die andere eingeblendet, wechselt die Grafik mit. */
        void richtungFuerRegler(int s) {
            if (nur != -1 && nur != s) {
                einblenden(s, false);
            }
        }
    }

    /** Befunde der Kurzprüfung, die diesen Block nennen, und die Rechnung je Richtung. */
    /** Rechnung für einen Zug (null = ungünstigster Zug je Block), zwischengespeichert. */
    Bremsweg.Ergebnis ergebnis(String zug) {
        return ergebnis(zug, true);
    }

    /** Wie {@link #ergebnis(String)}; {@code vorwaerts} = Fahrtrichtung des Zugs (Marc, 26.12.2026). */
    Bremsweg.Ergebnis ergebnis(String zug, boolean vorwaerts) {
        String schluessel = (vorwaerts ? "v" : "r") + (zug == null ? UNGUENSTIGSTER : zug);
        // Übernommene Änderungen gelten für jeden Zug (Anwender 16.12.2026): mit Übernahmen wird auf einer Kopie
        // der Datei mit diesen Änderungen gerechnet
        if (!uebernahmen.isEmpty() && xmlText != null) {
            XmlNode w = wurzelMitUebernahmen();
            if (w != null) {
                return ergGeaendert.computeIfAbsent(schluessel, z -> Bremsweg.analysiere(w, zug, vorwaerts));
            }
        }
        if (zug == null && vorwaerts || wurzel == null) {
            return ergAlle;
        }
        return ergJeZug.computeIfAbsent(schluessel, z -> Bremsweg.analysiere(wurzel, zug, vorwaerts));
    }

    /** XML-Text der Datei beim Öffnen; Grundlage für die Rechnung mit übernommenen Änderungen. */
    private String xmlText;
    private XmlNode wurzelGeaendert;
    private final Map<String, Bremsweg.Ergebnis> ergGeaendert = new java.util.HashMap<>();

    /** Wurzel der Datei mit allen übernommenen Änderungen; null, wenn sie sich nicht anwenden lassen. */
    private XmlNode wurzelMitUebernahmen() {
        if (wurzelGeaendert != null) {
            return wurzelGeaendert;
        }
        List<TcdSchreiber.Aenderung> l = new ArrayList<>();
        java.util.Set<String> schon = new java.util.HashSet<>();
        for (Uebernahme u : uebernahmen.values()) {
            for (TcdSchreiber.Aenderung a : u.l()) {
                if (schon.add(a.art() + "|" + a.objekt() + "|" + a.seite() + "|" + a.attribut())) {
                    l.add(a);
                }
            }
        }
        try {
            String neu = TcdSchreiber.anwenden(xmlText, l, new ArrayList<>());
            java.nio.file.Path tmp = java.nio.file.Files.createTempFile("itrain-analyse-was", ".tcd");
            try {
                java.nio.file.Files.writeString(tmp, neu, java.nio.charset.StandardCharsets.UTF_8);
                wurzelGeaendert = XmlNode.aus(Anlage.lies(tmp).wurzel);
            } finally {
                java.nio.file.Files.deleteIfExists(tmp);
            }
        } catch (java.io.IOException | RuntimeException ex) {
            status(Tr.t("Übernommene Änderungen lassen sich nicht nachrechnen: ", "Taken-over changes cannot be "
                    + "recalculated: ") + ex.getMessage());
            return null;
        }
        return wurzelGeaendert;
    }

    /** Nach jeder Änderung der Übernahmen: Rechnung mit Änderungen neu aufbauen. */
    private void uebernahmenGeaendert() {
        wurzelGeaendert = null;
        ergGeaendert.clear();
        // Verkehrsleitung und Überschriften der Blockfenster nach dem neuen Stand (Anwender 16.12.2026: nach dem
        // Einstellen muss „so funktioniert es“ kommen, nicht weiter „funktioniert so nicht“)
        erg = ergebnis(zugWahl);
        defekteBloecke();
        new ArrayList<>(offen.values()).forEach(BlockFenster::titelAktualisieren);
    }

    /** Für diese Fahrtrichtung (s wie positionen: 1 = nach „Nächste“) sind Änderungen übernommen. */
    private boolean uebernommen(String block, int s) {
        return uebernahmen.containsKey(block + "|" + (s == 1 ? "next" : "prev"))
                || uebernahmen.containsKey(block + "|aus" + s);
    }

    /** Namen aller gerechneten Züge (aus der Rechnung „alle Züge“), alphabetisch. */
    List<String> zugNamen() {
        java.util.TreeSet<String> n = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        ergAlle.bloecke().values().forEach(rl -> rl.forEach(r -> r.faelle().forEach(f -> n.add(f.e().zug().name()))));
        return new ArrayList<>(n);
    }

    static final String UNGUENSTIGSTER = "\u0000";

    /** Schlüssel der Übernahme für die globalen Geschwindigkeiten (Anwender 19.12.2026). */
    static final String GLOBAL_BLOCK = "\u2699 Einstellungen";

    /** Fahrtrichtung des Zugs: vorwärts oder rückwärts (Marc, 26.12.2026). */
    static ComboBox<String> fahrtAuswahl() {
        ComboBox<String> box = new ComboBox<>();
        box.getItems().addAll(Tr.t("fährt vorwärts", "runs forward"), Tr.t("fährt rückwärts", "runs backward"));
        box.getSelectionModel().select(0);
        javafx.scene.control.Tooltip.install(box, new javafx.scene.control.Tooltip(Tr.t("Vorwärts: das erste Fahrzeug der "
                + "Zusammenstellung in iTrain ist vorn, rückwärts: das letzte. Danach richten sich Offset, "
                + "Reaktionsverzögerung und Geschwindigkeitsprofil.", "Forward: the first vehicle of the composition in "
                + "iTrain is in front, backward: the last one. Offset, reaction delay and speed profile depend on "
                + "it.")));
        return box;
    }

    /** Auswahlliste der Züge; erster Eintrag = ungünstigster Zug je Block. */
    javafx.scene.control.ComboBox<String> zugAuswahl(String vorgabe) {
        javafx.scene.control.ComboBox<String> box = new javafx.scene.control.ComboBox<>();
        box.getItems().add(UNGUENSTIGSTER);
        box.getItems().addAll(zugNamen());
        box.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(String z) {
                return z == null || UNGUENSTIGSTER.equals(z) ? Tr.t("Ungünstigster Zug je Block (längster Bremsweg)",
                        "Least favourable train per block (longest braking distance)") : z;
            }

            @Override
            public String fromString(String t) {
                return t;
            }
        });
        box.setValue(vorgabe == null ? UNGUENSTIGSTER : vorgabe);
        box.setVisibleRowCount(20);
        return box;
    }

    /**
     * Erlaubnisse von Zug, Zuggattung, Loks und Wagen (Handbuch S. 47, S. 55): darf der Zug den Block in mindestens
     * einer Richtung befahren ({@code seite} null = beide)?
     */
    static boolean zugDarf(Anlage a, Anlage.Zug z, String block, String seite, boolean mitGattung) {
        List<Anlage.Erlaubnis> erl = new ArrayList<>();
        if (z.erlaubnis() != null) {
            erl.add(z.erlaubnis());
        }
        // Die Zuggattung zählt nur bei Routen mit „Gattungserlaubnis verwenden“ (Handbuch S. 162; Ludwig, 22.12.2026)
        if (mitGattung && z.gattung() != null && a.gattungen.get(z.gattung()) != null
                && a.gattungen.get(z.gattung()).erlaubnis() != null) {
            erl.add(a.gattungen.get(z.gattung()).erlaubnis());
        }
        for (Anlage.Teil t : z.teile()) {
            Anlage.Erlaubnis e = "LOK".equals(t.art()) ? (a.loks.get(t.name()) == null ? null : a.loks.get(t.name()).erlaubnis())
                    : "WAGEN".equals(t.art()) ? (a.wagen.get(t.name()) == null ? null : a.wagen.get(t.name()).erlaubnis())
                    : null;
            if (e != null) {
                erl.add(e);
            }
        }
        List<String> seiten = seite == null ? java.util.Arrays.asList("next", "prev") : List.of(seite);
        for (String si : seiten) {
            if (erl.stream().allMatch(e -> e.erlaubt(block, si))) {
                return true;
            }
        }
        return false;
    }

    /** Halte laut Routen sammeln: aktive Routen und Züge; ein Zug durchfährt kürzere Blöcke, hält dort aber nicht. */
    void haltendeZuegeLesen(Anlage a) {
        for (Anlage.Zug z : a.zuege) {
            if (!z.aktiv() || z.teile().isEmpty()) {
                continue;
            }
            double l = 0;
            boolean fehlt = false;
            for (Anlage.Teil t : z.teile()) {
                if (t.laenge() == null || t.laenge() <= 0) {
                    fehlt = true;
                } else {
                    l += t.laenge();
                }
            }
            for (String rn : z.routen()) {
                Anlage.Route r = a.routen.get(rn);
                if (r == null || !r.aktiv() || r.eintraege().isEmpty()) {
                    continue;
                }
                List<Anlage.Eintrag> es = r.eintraege();
                for (int i = 0; i < es.size(); i++) {
                    Anlage.Eintrag e = es.get(i);
                    if (!e.warten() && i != es.size() - 1) {
                        continue;
                    }
                    for (Anlage.BlockSeite bs : e.bloecke()) {
                        // Ohne Erlaubnis hält der Zug hier nie (Lorenz, 20.12.2026)
                        if (!zugDarf(a, z, bs.block(), bs.seite(),
                                r.optionen().contains("use_type_permissions"))) {
                            continue;
                        }
                        List<String[]> liste = haltendeZuege.computeIfAbsent(bs.block(), k -> new ArrayList<>());
                        String ln = zahlText(l);
                        if (liste.stream().noneMatch(x -> x[0].equals(z.name()))) {
                            liste.add(new String[]{z.name(), ln, r.name(), fehlt ? "≥" : ""});
                        }
                    }
                }
            }
        }
    }

    /**
     * Nutzbare Länge (Grenzzeichen am Einfahrende bis Halt, Handbuch S. 117) und Halt am Bahnsteig (S. 55, 121)
     * für den gewählten Zug.
     */
    static String nutzbarText(Bremsweg.Fall f) {
        StringBuilder sb = new StringBuilder();
        Double zl = f.e().zug() == null ? null : f.e().zug().laenge();
        // Anwender 16.12.2026: wichtig ist, dass der Zug am Grenzzeichen vorbeifährt und dahinter bremst und hält
        if (f.e().grenz() > 0 && f.nutzbar() <= 0.05) {
            sb.append(Tr.t("Der Halt liegt auf oder vor dem Grenzzeichen: der Zug kommt nicht am Grenzzeichen vorbei "
                    + "und kann dahinter nicht bremsen. ", "The stop lies at or before the clearance: the train does "
                    + "not get past the clearance and cannot brake behind it. "));
        }
        sb.append(Tr.t("Nutzbare Länge vom Grenzzeichen bis zum Halt: ", "Usable length from the clearance to the "
                + "stop: ")).append(cm(f.nutzbar()));
        if (zl != null) {
            sb.append(Tr.t(" · Zug ", " · train ")).append(cm(zl));
            if (Boolean.TRUE.equals(f.zuLangFuerGrenze())) {
                sb.append(Tr.t(" – länger (nur Hinweis): der Zug darf halten, gibt aber die Weiche vor dem Block erst bei der "
                        + "Ausfahrt frei.", " – longer: the train may stop but releases the turnout before the block "
                        + "only when it leaves."));
            } else {
                sb.append(Tr.t(" – passt.", " – fits."));
            }
        } else {
            sb.append(Tr.t(" · Zuglänge unbekannt.", " · train length unknown."));
        }
        if (f.bahnsteigHalt() != null) {
            sb.append("\n").append(Tr.t("Halt am Bahnsteig: Zugspitze " + cm(f.bahnsteigHalt()) + " ab Blockanfang "
                    + "(Zugmitte am Bahnsteigausgang). Der Bremsweg ist dadurch kürzer; ein Vorsignal im Block davor "
                    + "mit niedrigerem „Halt erwarten“ sorgt für eine passende Einfahrgeschwindigkeit.", "Stop at the "
                    + "platform: train front " + cm(f.bahnsteigHalt()) + " from the block start (train centre at the "
                    + "platform exit). The braking distance is shorter; a distant signal in the block before with a "
                    + "lower “expect stop” gives a suitable entry speed."));
            if (f.laengerAlsBahnsteig()) {
                sb.append(Tr.t(" Zug länger als der Bahnsteig: Spitze am Bahnsteigende (vermutlich).",
                        " Train longer than the platform: front at the platform end (presumably)."));
            }
        }
        return sb.toString();
    }

    private static String zahlText(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(Math.round(d * 10) / 10.0);
    }

    /** Abschnitt „Züge, die hier halten“ mit Vergleich gegen die maximale Zuglänge je Fahrtrichtung. */
    private String haltText(BlockFenster f) {
        List<String[]> liste = haltendeZuege.get(f.name);
        if (liste == null || liste.isEmpty()) {
            return "";
        }
        double[] max = {-1, -1};
        for (int i = 0; i < 2; i++) {
            if (f.aktuell[i] != null) {
                max[i] = f.aktuell[i].nutzbar();
            }
        }
        double groesster = Math.max(max[0], max[1]);
        double kleinster = max[0] < 0 ? max[1] : max[1] < 0 ? max[0] : Math.min(max[0], max[1]);
        List<String[]> sortiert = new ArrayList<>(liste);
        sortiert.sort((x, y) -> Double.compare(Double.parseDouble(y[1]), Double.parseDouble(x[1])));
        StringBuilder sb = new StringBuilder("\n");
        List<String> probleme = new ArrayList<>();
        for (String[] z : sortiert) {
            String u = urteil(Double.parseDouble(z[1]), max, groesster, kleinster);
            if (!u.isEmpty() && !u.equals(Tr.t("passt", "fits"))) {
                probleme.add("• " + zugZeile(z) + " – " + u);
            }
        }
        String[] l0 = sortiert.get(0);
        String u0 = urteil(Double.parseDouble(l0[1]), max, groesster, kleinster);
        sb.append(Tr.t("Längster Zug, der laut seinen Routen hier hält (Wartezeit oder Ziel): ", "Longest train that "
                + "stops here according to its routes (wait time or destination): ")).append(zugZeile(l0))
                .append(u0.isEmpty() ? "" : " – " + u0).append("\n");
        if (probleme.isEmpty()) {
            if (groesster >= 0 && sortiert.size() > 1) {
                sb.append(Tr.t("Alle " + sortiert.size() + " Züge, die hier halten, passen.", "All " + sortiert.size()
                        + " trains that stop here fit.")).append("\n");
            }
        } else {
            sb.append(Tr.t("Passen nicht in jeder Richtung:", "Do not fit in every direction:")).append("\n")
                    .append(String.join("\n", probleme.subList(0, Math.min(8, probleme.size())))).append("\n");
            if (probleme.size() > 8) {
                sb.append(Tr.t("… und ", "… and ")).append(probleme.size() - 8).append(Tr.t(" weitere", " more"))
                        .append("\n");
            }
        }
        sb.append(Tr.t("Durchfahren darf ein Zug auch einen kürzeren Block; entscheidend ist der Halt.",
                "A train may also pass through a shorter block; what matters is where it stops.")).append("\n");
        return sb.toString();
    }

    private static String zugZeile(String[] z) {
        return z[0] + " (" + z[3] + cm(Double.parseDouble(z[1])) + Tr.t(", Route „", ", route “") + z[2]
                + Tr.t("“)", "”)");
    }

    private static String urteil(double l, double[] max, double groesster, double kleinster) {
        if (groesster < 0) {
            return "";
        }
        if (l > groesster + 0.05) {
            return Tr.t("länger als die maximale Zuglänge (", "longer than the maximum train length (") + cm(groesster)
                    + ")";
        }
        if (l > kleinster + 0.05) {
            return Tr.t("passt nur bei Fahrt nach ", "fits only when travelling to ")
                    + (max[0] >= l ? Tr.t("„Nächste“", "“Next”") : Tr.t("„Vorherige“", "“Previous”"));
        }
        return Tr.t("passt", "fits");
    }

    /** Änderungen der Regler für eine reine Ausfahrt (Stopp-Position, Grenzzeichen) eines Elements s. */
    private List<TcdSchreiber.Aenderung> ausfahrtAuftraege(BlockFenster f, int s) {
        List<TcdSchreiber.Aenderung> l = new ArrayList<>();
        String seite = s == 1 ? "next" : "prev";
        String richtung = s == 1 ? Tr.t("„Nächste“", "“Next”") : Tr.t("„Vorherige“", "“Previous”");
        if (f.stoppVor[s] != null) {
            l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_POSITION, f.name, seite, "stop",
                    f.stoppVor[s] < 0.05 ? 0.0 : -f.stoppVor[s], Tr.t("Block ", "Block ") + f.name
                    + Tr.t(", Richtung ", ", direction ") + richtung + ": " + Tr.t("Stopp-Position ",
                    "stop position ") + (f.stoppVor[s] < 0.05 ? "0" : cm(-f.stoppVor[s]))));
        }
        if (f.grenz[s] != null) {
            l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_POSITION, f.name, seite, "clearance",
                    f.grenz[s], Tr.t("Block ", "Block ") + f.name + Tr.t(", Richtung ", ", direction ") + richtung
                    + ": " + Tr.t("Grenzzeichen ", "clearance ") + cm(f.grenz[s])));
        }
        return l;
    }

    /** Übernimmt die Änderungen eines Blocks und einer Fahrtrichtung für das gemeinsame Schreiben. */
    void uebernehmen(BlockFenster f, String richtung, List<TcdSchreiber.Aenderung> l, List<String> vonHand) {
        String k = f.name + "|" + richtung;
        if (l.isEmpty() && vonHand.isEmpty()) {
            uebernahmen.remove(k);
        } else {
            uebernahmen.put(k, new Uebernahme(f.name, richtung, new ArrayList<>(l), new ArrayList<>(vonHand)));
        }
        uebernahmenGeaendert();
        f.uebernommenAnzeigen();
        schreibKnopfText();
        aenderungsListeFuellen();
        ansichten.forEach(BlockplanAnsicht::neuZeichnen);
        status(Tr.t("Für Schreiben übernommen: Block ", "Taken over for writing: block ") + f.name + ", " + l.size()
                + Tr.t(" Änderungen", " changes") + (vonHand.isEmpty() ? "" : ", " + vonHand.size()
                + Tr.t(" von Hand in iTrain", " by hand in iTrain")) + Tr.t(". Insgesamt ", ". In total ")
                + anzahlUebernommen() + Tr.t(" – schreiben mit „Parameter in die iTrain-Datei schreiben“ unten in der "
                + "Verkehrsleitung.", " – write with “Write parameters to the iTrain file” at the bottom of traffic "
                + "control."));
    }

    /** Verwirft die Übernahmen eines Blocks (Zurücksetzen im „Was wäre wenn“). */
    void uebernahmeVerwerfen(BlockFenster f) {
        uebernahmen.values().removeIf(u -> u.block().equals(f.name));
        uebernahmenGeaendert();
        f.uebernommenAnzeigen();
        schreibKnopfText();
        aenderungsListeFuellen();
        ansichten.forEach(BlockplanAnsicht::neuZeichnen);
    }

    private int anzahlUebernommen() {
        return uebernahmen.values().stream().mapToInt(u -> u.l().size()).sum();
    }

    private void schreibKnopfText() {
        if (schreibKnopf != null) {
            int n = anzahlUebernommen();
            schreibKnopf.setText("💾  " + Tr.t("Parameter in die iTrain-Datei schreiben", "Write parameters to the "
                    + "iTrain file") + (n == 0 ? "" : " (" + n + ")"));
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Empfehlungen für alle Blöcke (Anwender 20.12.2026): drei Knöpfe rechts neben dem Gleisplan. „Empfehlungen“
    // rechnet jeden Block wie „Empfehlungen“ im „Was wäre wenn“, „Nur Rote ändern“ nur die roten Blöcke,
    // „Einzelprüfung“ ist der bisherige Ablauf über die Blockfenster. Links steht je Block ein Abschnitt, der Anwender
    // bestätigt ihn mit einem Klick (hellgrün); „Übernehmen“ schreibt nur die grünen Abschnitte.
    // ---------------------------------------------------------------------------------------------------------------

    /** Empfehlung einer Fahrtrichtung. */
    private record EmpfRichtung(boolean nachNext, Bremsweg.Fall alt, Bremsweg.Fall neu, String aenderungen,
                                List<TcdSchreiber.Aenderung> l, List<String> vonHand) {
    }

    /** Ein Abschnitt der Liste: ein Block mit seinen Fahrtrichtungen. */
    private static final class EmpfAbschnitt {
        final String block;
        final List<EmpfRichtung> richtungen;
        boolean bestaetigt;
        VBox knoten;
        int nr;

        EmpfAbschnitt(String block, List<EmpfRichtung> richtungen) {
            this.block = block;
            this.richtungen = richtungen;
        }
    }

    private static final String EMPF_WEISS = "#ffffff";
    private static final String EMPF_HELLBLAU = "#e3f0fb";
    private static final String EMPF_HELLGRUEN = "#cdeccf";

    private VBox links;
    private final Label aenderungsTitel = new Label();
    private final List<EmpfAbschnitt> empfAbschnitte = new ArrayList<>();
    private Button empfUebernehmen;
    /** Angezeigte Liste: null = Einzelprüfung, false = Empfehlungen, true = Nur Rote ändern. */
    private Boolean empfModus;

    private TabPane tabs;

    /** Hebt einen Block in allen Gleisbildern hervor und wechselt bei Bedarf auf den Reiter, der ihn zeigt. */
    private void blockHervorheben(String block) {
        ansichten.forEach(an -> an.hervorheben(block));
        if (block == null || tabs == null || ansichten.size() != tabs.getTabs().size()) {
            return;
        }
        int sel = tabs.getSelectionModel().getSelectedIndex();
        if (sel >= 0 && ansichten.get(sel).zeigt(block)) {
            return;
        }
        for (int i = 0; i < ansichten.size(); i++) {
            if (ansichten.get(i).zeigt(block)) {
                tabs.getSelectionModel().select(i);
                return;
            }
        }
    }

    /**
     * Maximale Zuglänge eines Blocks für die Maßlinie im Gleisplan (Anwender 20.12.2026): vom Grenzzeichen bis zum
     * Halt (Handbuch S. 117), bei zwei Fahrtrichtungen der kleinere Wert; nach dem Stand mit übernommenen Änderungen.
     */
    private Double maxZuglaenge(String name) {
        Block b = erg.plan().block(name);
        if (b == null || "turnout".equals(b.typ) || BlockplanAnsicht.unveraenderlich(b) || b.laenge <= 0) {
            return null;
        }
        Double min = null;
        boolean nurKeinHalt = true;
        for (int s = 0; s < 2; s++) {
            if (s == 0 && "single".equals(b.richtung)) {
                continue;
            }
            if (b.keinHalt[s]) {
                continue;
            }
            nurKeinHalt = false;
            Double[] p = b.positionen[s];
            double g = p == null || p[0] == null ? 0 : p[0];
            Double st = p == null ? null : p[2];
            double stopp = st == null || st == 0 ? b.laenge : st > 0 ? st : b.laenge + st;
            stopp = Math.max(0, Math.min(b.laenge, stopp));
            double n = Math.max(0, stopp - g);
            min = min == null ? n : Math.min(min, n);
        }
        // NaN = Halt in jeder befahrbaren Richtung verboten, die Ansicht schreibt dann „kein Halt“ (Uwe 22.12.2026)
        return nurKeinHalt ? Double.NaN : min;
    }

    /** Länge des oben gewählten Zuges in cm (Lok und Wagen); null ohne Auswahl oder wenn eine Länge fehlt. */
    private Double gewaehlteZuglaenge() {
        if (zugWahl == null) {
            return null;
        }
        return erg.bloecke().values().stream().flatMap(List::stream).flatMap(r -> r.faelle().stream())
                .map(f -> f.e().zug()).filter(z -> z != null && zugWahl.equals(z.name())).map(Bremsweg.Zug::laenge)
                .filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /** Statuszeile nach der Zugwahl: in wie vielen Blöcken der Zug länger als die nutzbare Länge ist. */
    private String zuLangText() {
        Double z = gewaehlteZuglaenge();
        if (zugWahl == null) {
            return "";
        }
        if (z == null) {
            return Tr.t(", Zuglänge unbekannt", ", train length unknown");
        }
        long n = erg.plan().bloecke().keySet().stream().map(this::maxZuglaenge)
                .filter(m -> m != null && !m.isNaN() && z > m + 0.05).count();
        return Tr.t(", in " + n + " Blöcken zu lang (Maß rot)", ", too long for " + n + " blocks (length in red)");
    }

    /** Rechnung der Datei ohne übernommene Änderungen für den gewählten Zug (null = ungünstigster Zug je Block). */
    private Bremsweg.Ergebnis ergebnisDatei() {
        if (zugWahl == null || wurzel == null) {
            return ergAlle;
        }
        return ergJeZug.computeIfAbsent("v" + zugWahl, z -> Bremsweg.analysiere(wurzel, zugWahl));
    }

    /** Knöpfe rechts oben neben dem Gleisplan. */
    private VBox empfehlungsKnoepfe() {
        Label titel = new Label(Tr.t("Blöcke einstellen", "Set up blocks"));
        titel.setFont(Font.font(null, FontWeight.BOLD, 12));
        Button alle = Oberflaeche.farbe(new Button("★  " + Tr.t("Empfehlungen", "Recommendations")),
                Oberflaeche.GRUEN);
        Button rote = Oberflaeche.farbe(new Button("●  " + Tr.t("Nur Rote ändern", "Change red only")),
                Oberflaeche.ROSA);
        Button einzeln = Oberflaeche.farbe(new Button("▦  " + Tr.t("Einzelprüfung", "Single check")),
                Oberflaeche.BLAU);
        for (Button b : List.of(alle, rote, einzeln)) {
            b.setMaxWidth(Double.MAX_VALUE);
            b.setFont(Font.font(null, FontWeight.BOLD, 12));
        }
        alle.setOnAction(e -> empfehlungenRechnen(false));
        rote.setOnAction(e -> empfehlungenRechnen(true));
        einzeln.setOnAction(e -> einzelpruefung());
        javafx.scene.control.Tooltip.install(alle, new javafx.scene.control.Tooltip(Tr.t("Rechnet alle Blöcke und "
                + "schlägt Bremsposition, Stopp-Position und Geschwindigkeiten (Block, Vorblock, Weiche) vor.",
                "Calculates all blocks and proposes brake position, stop position and speeds (block, previous "
                + "block, turnout).")));
        javafx.scene.control.Tooltip.install(rote, new javafx.scene.control.Tooltip(Tr.t("Wie „Empfehlungen“, aber "
                + "nur für rote Blöcke; grüne und orange Blöcke bleiben unverändert.", "Like “Recommendations”, but "
                + "only for red blocks; green and orange blocks stay unchanged.")));
        javafx.scene.control.Tooltip.install(einzeln, new javafx.scene.control.Tooltip(Tr.t("Jeden Block einzeln "
                + "über das Blockfenster und „Was wäre wenn“ einstellen.", "Set up each block individually via the "
                + "block window and “What if”.")));
        VBox v = new VBox(6, titel, alle, rote, einzeln);
        v.setPadding(new Insets(4, 6, 4, 6));
        return v;
    }

    /** „Einzelprüfung“: zurück zur Liste der übernommenen Änderungen und zum Klick auf einen Block. */
    private void einzelpruefung() {
        empfModus = null;
        empfAbschnitte.clear();
        listeNormal();
        if (klickHinweis != null) {
            klickHinweis.setVisible(true);
            klickHinweis.setManaged(true);
        }
        status(Tr.t("Einzelprüfung: Block anklicken, im Blockfenster „Was wäre wenn“ öffnen.", "Single check: "
                + "click a block, open “What if” in the block window."));
    }

    /** Linke Spalte mit der Liste der übernommenen Änderungen (bisherige Ansicht). */
    private void listeNormal() {
        if (links == null) {
            return;
        }
        aenderungsTitel.setText(Tr.t("Änderungen zum Schreiben", "Changes to write"));
        links.getChildren().setAll(aenderungsTitel, aenderungsListe);
        VBox.setVgrow(aenderungsListe, Priority.ALWAYS);
        aenderungsListeFuellen();
    }

    /** Blöcke, deren Empfehlung wegen eines Programmfehlers nicht gerechnet werden konnte. */
    private final List<String> empfNichtGerechnet = new ArrayList<>();

    /** Rechnet die Empfehlungen und zeigt sie links als Liste; {@code nurRote}: nur rote Blöcke. */
    private void empfehlungenRechnen(boolean nurRote) {
        empfModus = nurRote;
        Bremsweg.Ergebnis eo = ergebnisDatei();
        List<String> namen = new ArrayList<>(eo.bloecke().keySet());
        namen.sort(String.CASE_INSENSITIVE_ORDER);
        empfAbschnitte.clear();
        empfNichtGerechnet.clear();
        int rot = 0;
        for (String name : namen) {
            Block b = eo.plan().block(name);
            if (b == null || "turnout".equals(b.typ) || BlockplanAnsicht.unveraenderlich(b)) {
                continue;
            }
            Vorpruefung.Art art = eo.art(name);
            boolean istRot = art == Vorpruefung.Art.HINWEIS || art == Vorpruefung.Art.FEHLER;
            if (istRot) {
                rot++;
            }
            if (nurRote && !istRot) {
                continue;
            }
            List<EmpfRichtung> rl = new ArrayList<>();
            for (Bremsweg.Richtung rr : eo.richtungen(name)) {
                Bremsweg.Fall f0 = rr.schlechtester();
                int s = rr.nachNext() ? 1 : 0;
                // Richtungen, die schon passen, bleiben unverändert (auch bei „Empfehlungen“)
                if (f0 == null || b.keinHalt[s] || schwere(f0) == 0) {
                    continue;
                }
                try {
                    rl.add(empfehlungFuer(eo, b, rr.nachNext(), f0));
                } catch (RuntimeException ex) {
                    // Nicht still übergehen (Uwe, 22.12.2026): Block unter der Liste nennen
                    ex.printStackTrace();
                    if (!empfNichtGerechnet.contains(name)) {
                        empfNichtGerechnet.add(name);
                    }
                }
            }
            if (!rl.isEmpty()) {
                empfAbschnitte.add(new EmpfAbschnitt(name, rl));
            }
        }
        empfehlungsListeZeigen(nurRote);
        // Rote Blöcke ohne Empfehlung: der Fehler liegt nicht an den Bremswerten (Uwe, 23.12.2026, Block 35)
        long nurInITrain = erg.plan().bloecke().keySet().stream().filter(n -> kurzGrund(n) != null
                && empfAbschnitte.stream().noneMatch(x -> x.block.equals(n)) && (DREIECK_FEHLER.equals(
                richtungsFarbe(n, 0)) || DREIECK_FEHLER.equals(richtungsFarbe(n, 1)))).count();
        status((nurRote ? Tr.t("Nur Rote ändern: ", "Change red only: ") : Tr.t("Empfehlungen: ", "Recommendations: "))
                + empfAbschnitte.size() + Tr.t(" Blöcke zum Prüfen", " blocks to check") + (nurRote ? " (" + rot
                + Tr.t(" rot)", " red)") : "")
                + (nurInITrain == 0 ? "" : Tr.t(" · weitere rote Blöcke, nur in iTrain zu beheben: ",
                " · further red blocks, to be corrected in iTrain only: ") + nurInITrain));
    }

    /** Empfehlung für einen Block und eine Fahrtrichtung, wie „Empfehlungen“ im „Was wäre wenn“. */
    private EmpfRichtung empfehlungFuer(Bremsweg.Ergebnis eo, Block b, boolean nachNext, Bremsweg.Fall f0) {
        Bremsweg.Eingabe e0 = f0.e();
        int s = nachNext ? 1 : 0;
        Blockplan.Seite einfahrt = nachNext ? Blockplan.Seite.PREV : Blockplan.Seite.NEXT;
        String vorblock = e0.vorblock();
        Blockplan.Endpunkt vorEnde = vorblock == null ? null : eo.plan().nachbarn(new Blockplan.Endpunkt(b.name,
                einfahrt)).stream().filter(x -> x.block().equals(vorblock)).findFirst().orElse(null);
        double vorHe = vorEnde == null ? e0.v() : eo.tempo(vorblock, vorEnde.seite(), "expected-stop");
        List<Bremsweg.WeichenAngabe> weg = vorEnde == null ? List.of() : eo.weichenAufWeg(b.name, einfahrt, vorEnde);
        double ermaessigt = vorEnde == null ? 0 : eo.ermaessigt(vorEnde);
        String vorSignal = null;
        if (vorEnde != null) {
            XmlNode vk = eo.blockKnoten().get(vorblock);
            XmlNode vs = vk == null ? null : vk.findChild(vorEnde.seite().xml);
            XmlNode sg = vs == null ? null : vs.findChild("signal");
            vorSignal = sg == null || sg.getAttribute("name") == null ? "" : sg.getAttribute("name");
        }
        List<WeichenWahl> weichenWahl = new ArrayList<>();
        for (Bremsweg.WeichenAngabe w : weg) {
            if (w.zustand() != null) {
                weichenWahl.add(new WeichenWahl(w, ermaessigt, false));
            }
        }
        double l = e0.laenge();
        double stoppVor = e0.stopp() == null || e0.stopp() == 0 ? 0 : e0.stopp() < 0 ? -e0.stopp() : l - e0.stopp();
        stoppVor = Math.max(0, Math.min(Math.max(1, l), stoppVor));
        Double[] pos = b.positionen[s];
        double grenzDatei = pos == null || pos[0] == null ? 0 : pos[0];
        double vAlt = Math.max(5, vorHe);
        double vbAlt = Math.max(5, e0.vb());
        double off = e0.offset();
        EmpfProbe p = (st, vv, vbb, w) -> probeRechnen(e0, off, false, 0, st, vv, vbb, e0.verzMs(), e0.reaktionMs(),
                w, grenzDatei, e0.schritt());
        Vorschlag vs = empfehlungRechnen(b.laenge, Math.max(1, l), stoppVor, vAlt, vbAlt, weichenWahl, p);
        if (vs.weicheCode() != null) {
            vs.weiche().setzen(vs.weicheCode());
        }
        Bremsweg.Fall neu = vs.f();
        List<String> vonHand = new ArrayList<>();
        List<TcdSchreiber.Aenderung> auftraege = schreibauftraege(f0, neu, neu.e(), vorblock, vorHe, vs.v(),
                grenzDatei, grenzDatei, weichenWahl, vorSignal, vorEnde, vonHand, true);
        String text = aenderungen(f0, neu, neu.e(), vorblock, vorHe, vs.v(), grenzDatei, grenzDatei, weichenWahl,
                vorSignal, vorEnde, true);
        return new EmpfRichtung(nachNext, f0, neu, text, auftraege, vonHand);
    }

    /** Zeigt die Abschnitte links, abwechselnd weiß und hellblau, darunter „Übernehmen“. */
    private void empfehlungsListeZeigen(boolean nurRote) {
        if (links == null) {
            return;
        }
        if (klickHinweis != null) {
            klickHinweis.setVisible(false);
            klickHinweis.setManaged(false);
        }
        aenderungsTitel.setText(nurRote ? Tr.t("Nur Rote ändern", "Change red only")
                : Tr.t("Empfehlungen", "Recommendations"));
        // Für welchen Zug gerechnet wurde, deutlich oben (Anwender 20.12.2026)
        Label zugText = new Label(zugWahl == null
                ? Tr.t("Gerechnet für den ungünstigsten Zug je Block (längster Bremsweg) unter allen Zügen, die laut "
                + "Erlaubnis in den Block dürfen, auch wenn sie dort nur durchfahren. Andere Züge halten damit früher. Einen bestimmten Zug wählen Sie oben bei „Zug:“, dann den Knopf erneut drücken.",
                "Calculated for the least favourable train per block (longest braking distance), among all trains allowed "
                + "into the block by permission, even if they only pass through. Other trains stop earlier with it. Choose a specific train at the top under “Train:”, then press the button again.")
                : Tr.t("Gerechnet nur für den Zug „" + zugWahl + "“ (oben bei „Zug:“ gewählt). Andere Züge können "
                + "damit zu spät halten.", "Calculated only for the train “" + zugWahl + "” (chosen at the top under "
                + "“Train:”). Other trains may stop too late with it."));
        zugText.setWrapText(true);
        zugText.setMinHeight(Region.USE_PREF_SIZE);
        zugText.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #1f1f1f; -fx-padding: 6; "
                + "-fx-background-color: #ffe0b2; -fx-background-radius: 4; -fx-border-color: #e65100; "
                + "-fx-border-radius: 4; -fx-border-width: 2;");
        Label anleitungText = new Label(Tr.t("Jeden Abschnitt lesen und anklicken: Er wird hellgrün. Ein zweiter "
                + "Klick nimmt die Bestätigung zurück. Nur grüne Abschnitte werden geschrieben.", "Read each section "
                + "and click it: it turns light green. A second click takes the confirmation back. Only green "
                + "sections are written."));
        anleitungText.setWrapText(true);
        anleitungText.setMinHeight(Region.USE_PREF_SIZE);
        anleitungText.setStyle("-fx-font-size: 11px;");
        VBox box = new VBox(0);
        int nr = 0;
        for (EmpfAbschnitt a : empfAbschnitte) {
            a.nr = nr++;
            a.knoten = abschnittKnoten(a);
            box.getChildren().add(a.knoten);
        }
        if (!empfNichtGerechnet.isEmpty()) {
            Label fehl = new Label(Tr.t("Für diese Blöcke konnte das Programm keine Empfehlung rechnen (Programmfehler, "
                    + "bitte mit der Projektdatei melden): ", "The program could not calculate a recommendation for "
                    + "these blocks (program error, please report it with the project file): ")
                    + String.join(", ", empfNichtGerechnet));
            fehl.setWrapText(true);
            fehl.setMinHeight(Region.USE_PREF_SIZE);
            fehl.setStyle("-fx-font-weight: bold; -fx-text-fill: #c62828; -fx-padding: 8;");
            box.getChildren().add(fehl);
        } else if (empfAbschnitte.isEmpty()) {
            Label leer = new Label(nurRote ? Tr.t("Kein roter Block: nichts zu ändern.", "No red block: nothing to "
                    + "change.") : Tr.t("Alle Blöcke passen: keine Änderung nötig.", "All blocks fit: no change "
                    + "needed."));
            leer.setWrapText(true);
            leer.setPadding(new Insets(8));
            box.getChildren().add(leer);
        }
        ScrollPane sp = new ScrollPane(box);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        empfUebernehmen = Oberflaeche.farbe(new Button(), Oberflaeche.GRUEN);
        empfUebernehmen.setMaxWidth(Double.MAX_VALUE);
        empfUebernehmen.setFont(Font.font(null, FontWeight.BOLD, 13));
        empfUebernehmen.setMinHeight(34);
        empfUebernehmen.setOnAction(e -> empfehlungenSchreiben());
        empfUebernehmen.setDisable(empfAbschnitte.isEmpty());
        empfKnopfText();
        links.getChildren().setAll(aenderungsTitel, zugText, anleitungText, sp, empfUebernehmen);
        VBox.setVgrow(sp, Priority.ALWAYS);
        Oberflaeche.pastellAlle(links);
    }

    /** Ein Abschnitt: Block, je Richtung Urteil vorher/nachher, Änderungen, maximale Zuglänge, Arbeiten von Hand. */
    private VBox abschnittKnoten(EmpfAbschnitt a) {
        Block bk = erg.plan().block(a.block);
        Label kopf = new Label(Tr.t("Block ", "Block ") + a.block + (bk != null && "shunt".equals(bk.typ)
                ? Tr.t(" (Rangierblock)", " (shunting block)") : ""));
        kopf.setFont(Font.font(null, FontWeight.BOLD, 13));
        VBox v = new VBox(3, kopf);
        for (EmpfRichtung r : a.richtungen) {
            String richtung = r.nachNext() ? Tr.t("Fahrt nach „Nächste“", "Travel to “Next”")
                    : Tr.t("Fahrt nach „Vorherige“", "Travel to “Previous”");
            Label rk = new Label(richtung + " – " + Tr.t("Zug ", "train ") + r.alt().e().zug().name()
                    + (zugWahl == null ? Tr.t(" (ungünstigster)", " (least favourable)") : ""));
            rk.setFont(Font.font(null, FontWeight.BOLD, 11));
            rk.setWrapText(true);
            StringBuilder sb = new StringBuilder();
            sb.append(Tr.t("Bisher: ", "Before: ")).append(kurzUrteil(r.alt())).append("\n");
            sb.append(Tr.t("Danach: ", "After: ")).append(kurzUrteil(r.neu())).append("\n");
            sb.append(r.l().isEmpty() && r.vonHand().isEmpty() ? Tr.t("Keine Änderung möglich.", "No change possible.")
                    : r.aenderungen());
            if (r.neu().art() != null && r.neu().grund() == Bremsweg.Grund.STOPP) {
                sb.append("\n").append(Tr.t("Mit diesen Werten allein passt es nicht: Block verlängern oder die "
                        + "Bremsverzögerung der Lok prüfen (Einzelprüfung).", "These values alone are not enough: "
                        + "lengthen the block or check the deceleration of the loco (single check)."));
            }
            Double zl = r.neu().e().zug() == null ? null : r.neu().e().zug().laenge();
            sb.append("\n").append(Tr.t("Max. Zuglänge (Grenzzeichen bis Halt): ", "Max. train length (clearance "
                    + "to stop): ")).append(cm(r.neu().nutzbar()));
            if (zl != null) {
                sb.append(Tr.t(", Zug ", ", train ")).append(cm(zl));
            }
            for (String x : r.vonHand()) {
                sb.append("\n").append(Tr.t("Von Hand in iTrain: ", "By hand in iTrain: ")).append(x);
            }
            Label t = new Label(sb.toString());
            t.setWrapText(true);
            t.setStyle("-fx-font-size: 11px;");
            t.setMinHeight(Region.USE_PREF_SIZE);
            v.getChildren().addAll(rk, t);
        }
        // Lorenz, 20.12.2026: übrige Befunde der Kurzprüfung zum Block nennen, damit klar ist, was die Empfehlung
        // nicht löst
        List<String> weitere = new ArrayList<>();
        int anm = 0;
        // Setzt die Empfehlung in jeder Richtung ohne Stopp-Position eine, sind diese beiden Befunde damit gelöst
        boolean stoppGeloest = a.richtungen.stream().anyMatch(r -> stoppGeaendert(r.alt(), r.neu()))
                && ergebnisDatei().richtungen(a.block).stream().filter(r -> r.schlechtester() != null
                && r.schlechtester().durchrutschGefahr()).allMatch(r -> a.richtungen.stream().anyMatch(x ->
                x.nachNext() == r.nachNext() && stoppGeaendert(x.alt(), x.neu())));
        Set<String> stoppTitel = Set.of(Tr.t("Stopp-Position fehlt", "Stop position missing"),
                Tr.t("Stopp-Position am Blockende (Durchrutschgefahr)", "Stop position at the block end (risk of overrunning)"));
        for (Map.Entry<Integer, Vorpruefung.Befund> en : kurzTreffer(a.block)) {
            Vorpruefung.Befund bf = en.getValue();
            if (stoppGeloest && stoppTitel.contains(bf.titel())) {
                continue;
            }
            if (bf.titel().startsWith(Tr.t("Trägheit reicht", "Inertia")) || bf.titel().startsWith(Tr.t("Bremsweg",
                    "Braking")) || bf.titel().startsWith(Tr.t("Durchrutschweg", "Overrun"))) {
                continue;
            }
            if (bf.art() == Vorpruefung.Art.ANMERKUNG) {
                anm++;
            } else {
                weitere.add((bf.art() == Vorpruefung.Art.FEHLER ? "‼ " : "• ") + Tr.t("Nr. ", "No. ") + en.getKey()
                        + " " + bf.titel());
            }
        }
        if (!weitere.isEmpty() || anm > 0) {
            Label w = new Label(Tr.t("Nicht Teil dieser Empfehlung (Kurzprüfung, von Hand prüfen):", "Not part of this "
                    + "recommendation (quick check, check by hand):") + (weitere.isEmpty() ? "" : "\n"
                    + String.join("\n", weitere)) + (anm == 0 ? "" : "\n" + anm + Tr.t(" Anmerkung(en) zur Information",
                    " note(s) for information")));
            w.setWrapText(true);
            w.setMinHeight(Region.USE_PREF_SIZE);
            w.setStyle("-fx-font-size: 11px; -fx-text-fill: #8a4b00;");
            v.getChildren().add(w);
        }
        v.setPadding(new Insets(6, 8, 8, 8));
        v.setCursor(javafx.scene.Cursor.HAND);
        // Anwender 20.12.2026: Maus über dem Abschnitt hebt den Block im Gleisplan hervor
        v.setOnMouseEntered(e -> blockHervorheben(a.block));
        v.setOnMouseExited(e -> blockHervorheben(null));
        v.setOnMouseClicked(e -> {
            a.bestaetigt = !a.bestaetigt;
            abschnittFarbe(a);
            empfKnopfText();
            // Block im Gleisplan markieren
            gewaehlt = a.block;
            ansichten.forEach(BlockplanAnsicht::neuZeichnen);
        });
        // a.knoten erst hier setzen: abschnittFarbe braucht ihn (vorher NullPointerException, Anwender 20.12.2026:
        // „Empfehlungen macht gar nichts“)
        a.knoten = v;
        abschnittFarbe(a);
        return hellesFeld(v);
    }

    private void abschnittFarbe(EmpfAbschnitt a) {
        String farbe = a.bestaetigt ? EMPF_HELLGRUEN : a.nr % 2 == 0 ? EMPF_WEISS : EMPF_HELLBLAU;
        a.knoten.setStyle("-fx-background-color: " + farbe + "; -fx-border-color: transparent transparent #c8ced6 "
                + "transparent; -fx-border-width: 0 0 1 0; -fx-text-background-color: #1f1f1f;");
    }

    private void empfKnopfText() {
        if (empfUebernehmen == null) {
            return;
        }
        long n = empfAbschnitte.stream().filter(x -> x.bestaetigt).count();
        empfUebernehmen.setText("✔  " + Tr.t("Übernehmen", "Apply") + " (" + n + Tr.t(" von ", " of ")
                + empfAbschnitte.size() + ")");
    }

    /**
     * „Übernehmen“: alle grünen Abschnitte in die iTrain-Datei schreiben. Läuft iTrain, schreibt das Programm nichts
     * (Anfänger, Anwender 20.12.2026). Danach wird die Datei neu eingelesen.
     */
    private void empfehlungenSchreiben() {
        List<EmpfAbschnitt> gruen = empfAbschnitte.stream().filter(x -> x.bestaetigt).toList();
        javafx.scene.control.Alert info = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION);
        info.initOwner(stage);
        if (gruen.isEmpty()) {
            info.setHeaderText(Tr.t("Kein Abschnitt bestätigt", "No section confirmed"));
            info.setContentText(Tr.t("Bitte die Abschnitte lesen und anklicken; nur grüne Abschnitte werden "
                    + "geschrieben.", "Please read and click the sections; only green sections are written."));
            Farben.anwenden(info);
            info.showAndWait();
            return;
        }
        // Gleiche Stelle aus mehreren Blöcken (z. B. derselbe Vorblock): die kleinere Geschwindigkeit gilt
        Map<String, TcdSchreiber.Aenderung> eindeutig = new LinkedHashMap<>();
        List<String> vonHand = new ArrayList<>();
        for (EmpfAbschnitt a : gruen) {
            for (EmpfRichtung r : a.richtungen) {
                for (TcdSchreiber.Aenderung x : r.l()) {
                    String k = x.art() + "|" + x.objekt() + "|" + x.seite() + "|" + x.attribut();
                    TcdSchreiber.Aenderung da = eindeutig.get(k);
                    boolean tempo = x.art() == TcdSchreiber.Art.BLOCK_TEMPO || x.art() == TcdSchreiber.Art.WEICHE_TEMPO;
                    if (da == null || !tempo || wert(x) < wert(da)) {
                        eindeutig.put(k, x);
                    }
                }
                r.vonHand().stream().filter(x -> !vonHand.contains(x)).forEach(vonHand::add);
            }
        }
        List<TcdSchreiber.Aenderung> l = new ArrayList<>(eindeutig.values());
        if (datei == null) {
            info.setHeaderText(Tr.t("Keine Projektdatei bekannt", "No project file known"));
            info.setContentText(Tr.t("Die Verkehrsleitung wurde ohne Projektdatei geöffnet.", "Traffic control was "
                    + "opened without a project file."));
            info.showAndWait();
            return;
        }
        if (l.isEmpty()) {
            info.setHeaderText(Tr.t("Nichts zu schreiben", "Nothing to write"));
            info.setContentText(Tr.t("Die grünen Abschnitte enthalten keine Änderung, die das Programm schreiben "
                    + "kann.", "The green sections contain no change the program can write.")
                    + (vonHand.isEmpty() ? "" : "\n\n" + Tr.t("Von Hand in iTrain:", "By hand in iTrain:") + "\n• "
                    + String.join("\n• ", vonHand)));
            info.showAndWait();
            return;
        }
        // Anwender 20.12.2026 (Uwe: „alle übertragen“): genau zeigen, welche Abschnitte und Objekte geschrieben werden;
        // Änderungen an Vorblock oder Weiche betreffen auch Fahrten in andere Blöcke
        String gruenNamen = String.join(", ", gruen.stream().map(x -> x.block).toList());
        String objekte = String.join(", ", l.stream().map(TcdSchreiber.Aenderung::objekt).distinct().toList());
        int andere = anzahlUebernommen();
        javafx.scene.control.ButtonType ja = new javafx.scene.control.ButtonType(Tr.t("Ja", "Yes"),
                javafx.scene.control.ButtonBar.ButtonData.YES);
        javafx.scene.control.ButtonType nein = new javafx.scene.control.ButtonType(Tr.t("Nein", "No"),
                javafx.scene.control.ButtonBar.ButtonData.NO);
        javafx.scene.control.Alert frage = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION,
                Tr.t(gruen.size() + " Blöcke, " + l.size() + " Änderungen in\n" + datei + "\n\nGrüne Abschnitte: "
                + gruenNamen + "\nGeändert werden: " + objekte + "\n\nVorher wird eine Sicherung angelegt." + (andere == 0 ? "" : "\n\n" + andere + " andere übernommene Änderungen aus "
                + "der Einzelprüfung werden dabei verworfen."), gruen.size() + " blocks, " + l.size() + " changes in\n"
                + datei + "\n\nGreen sections: " + gruenNamen + "\nChanged: " + objekte + "\n\nA backup is made first." + (andere == 0 ? "" : "\n\n" + andere + " other changes taken "
                + "over in the single check are discarded.")), ja, nein);
        frage.initOwner(stage);
        frage.setTitle(Tr.t("Übernehmen", "Apply"));
        frage.setHeaderText(Tr.t("Sollen alle grünen Änderungen in die iTrain-Datei geschrieben werden?",
                "Should all green changes be written to the iTrain file?"));
        Oberflaeche.farbe((Button) frage.getDialogPane().lookupButton(ja), Oberflaeche.GRUEN);
        Oberflaeche.farbe((Button) frage.getDialogPane().lookupButton(nein), Oberflaeche.ROSA);
        Farben.anwenden(frage);
        if (frage.showAndWait().orElse(nein) != ja) {
            return;
        }
        if (itrainLaeuftMelden(stage)) {
            return;
        }
        try {
            java.nio.file.Path ordner = Einstellungen.arbeitsordner().resolve(Tr.t("Sicherungen", "Backups"));
            if (!platzFuerSicherung(stage, ordner)) {
                return;
            }
            TcdSchreiber.Ergebnis er = TcdSchreiber.schreiben(datei, l, TcdSchreiber.sicherungsName(datei, ordner, l));
            info.setHeaderText(Tr.t("Änderungen geschrieben", "Changes written"));
            info.setContentText(Tr.t(er.protokoll().size() + " Änderungen stehen jetzt in " + datei.getFileName()
                    + ".\nSicherung: " + er.sicherung(), er.protokoll().size() + " changes are now in "
                    + datei.getFileName() + ".\nBackup: " + er.sicherung())
                    + (vonHand.isEmpty() ? "" : "\n\n" + Tr.t("Bitte noch von Hand in iTrain:", "Please also do by "
                    + "hand in iTrain:") + "\n• " + String.join("\n• ", vonHand))
                    + "\n\n" + (neuLaden != null ? Tr.t("Die Datei wird jetzt neu eingelesen.", "The file is now "
                    + "reloaded.") : Tr.t("Für den neuen Stand „Gleisplan neu einlesen“ drücken.", "Press “Reload "
                    + "track plan” for the new state.")));
            info.showAndWait();
            empfAbschnitte.clear();
            uebernahmen.clear();
            uebernahmenGeaendert();
            schreibKnopfText();
            if (neuLaden != null) {
                neuEinlesen(false);
            } else {
                listeNormal();
                ansichten.forEach(BlockplanAnsicht::neuZeichnen);
            }
        } catch (java.io.IOException | RuntimeException ex) {
            javafx.scene.control.Alert fehler = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR);
            fehler.initOwner(stage);
            fehler.setHeaderText(Tr.t("Nicht geschrieben", "Not written"));
            fehler.setContentText(Tr.t("Die Datei wurde nicht geändert: ", "The file was not changed: ")
                    + ex.getMessage());
            Farben.anwenden(fehler);
            fehler.showAndWait();
        }
    }

    /**
     * Läuft iTrain, Meldung zeigen und true liefern: dann wird nichts geschrieben (Uwe, 20.12.2026: über „Parameter in
     * die iTrain-Datei schreiben“ ließ sich bei laufendem iTrain schreiben, bei „Übernehmen“ nicht).
     */
    private boolean itrainLaeuftMelden(Window owner) {
        if (!itrainLaeuft()) {
            return false;
        }
        javafx.scene.control.Alert lauf = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR);
        lauf.initOwner(owner);
        lauf.setHeaderText(Tr.t("iTrain läuft: nichts geschrieben", "iTrain is running: nothing written"));
        lauf.setContentText(Tr.t("Solange iTrain läuft, schreibt das Programm nichts in die Datei. iTrain würde "
                + "die Änderungen beim nächsten Speichern überschreiben.\n\nBitte iTrain beenden (bei der Frage "
                + "nach dem Speichern „Nein“) und dann erneut schreiben. Die Änderungen bleiben erhalten.",
                "While iTrain is running, the program writes nothing to the file. iTrain would overwrite the "
                + "changes the next time it saves.\n\nPlease close iTrain and then write again. The changes are "
                + "kept."));
        Farben.anwenden(lauf);
        lauf.showAndWait();
        return true;
    }

    /** Wert einer Geschwindigkeitsänderung zum Vergleichen; null (Freie Fahrt) = keine Grenze. */
    private static double wert(TcdSchreiber.Aenderung a) {
        return a.wert() == null ? Double.MAX_VALUE : a.wert();
    }

    /** Läuft iTrain? (Prozess mit „itrain“ im Befehl, ohne iTrain-Analyse und andere Zusatzprogramme.) */
    private static boolean itrainLaeuft() {
        try {
            return ProcessHandle.allProcesses().anyMatch(ph -> {
                String c = ph.info().commandLine().orElse(ph.info().command().orElse("")).toLowerCase(Locale.ROOT);
                return c.contains("itrain") && !c.contains("itrain-analyse") && !c.contains("itrain_analyse")
                        && !c.contains("itrain-logistik") && !c.contains("itrain_import") && !c.contains("itrain-automatik");
            });
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Knopf „Parameter in die iTrain-Datei schreiben“ (Anwender 15.12.2026): erst Warnung (iTrain darf nicht
     * laufen, OK/Abbrechen), dann die Liste der Änderungen mit „Jetzt schreiben“.
     */
    private boolean inDateiSchreiben() {
        // Alle übernommenen Änderungen; gleiche Stelle (z. B. dieselbe Lok aus zwei Blöcken): der zuletzt
        // übernommene Wert gilt
        Map<String, TcdSchreiber.Aenderung> eindeutig = new LinkedHashMap<>();
        Map<TcdSchreiber.Aenderung, String> herkunft = new java.util.IdentityHashMap<>();
        List<String> vonHand = new ArrayList<>();
        for (Uebernahme u : uebernahmen.values()) {
            for (TcdSchreiber.Aenderung a : u.l()) {
                String k = a.art() + "|" + a.objekt() + "|" + a.seite() + "|" + a.attribut();
                eindeutig.remove(k);
                eindeutig.put(k, a);
                herkunft.put(a, u.block());
            }
            for (String x : u.vonHand()) {
                if (!vonHand.contains(x)) {
                    vonHand.add(x);
                }
            }
        }
        List<TcdSchreiber.Aenderung> l = new ArrayList<>(eindeutig.values());
        boolean[] geschrieben = {false};
        javafx.scene.control.Alert info = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION);
        info.initOwner(stage);
        if (datei == null) {
            info.setHeaderText(Tr.t("Keine Projektdatei bekannt", "No project file known"));
            info.setContentText(Tr.t("Die Verkehrsleitung wurde ohne Projektdatei geöffnet.", "Traffic control was "
                    + "opened without a project file."));
            Farben.anwenden(info);
            info.showAndWait();
            return false;
        }
        if (l.isEmpty() && vonHand.isEmpty()) {
            info.setHeaderText(Tr.t("Keine Änderungen", "No changes"));
            info.setContentText(Tr.t("Es sind noch keine Änderungen für Schreiben übernommen. Block anklicken, in "
                    + "„Was wäre wenn“ einstellen und „Änderungen für Fahrtrichtung … übernehmen“ drücken; das geht für "
                    + "beliebig viele Blöcke und beide Fahrtrichtungen.", "No changes have been taken over for "
                    + "writing yet. Click a block, set it in “What if” and press “Use changes for direction …”; this works "
                    + "for any number of blocks and both directions."));
            info.showAndWait();
            return false;
        }
        if (itrainLaeuftMelden(stage)) {
            return false;
        }
        javafx.scene.control.Alert warnung = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.WARNING,
                "", javafx.scene.control.ButtonType.OK, javafx.scene.control.ButtonType.CANCEL);
        warnung.initOwner(stage);
        warnung.setTitle(Tr.t("Parameter in die iTrain-Datei schreiben", "Write parameters to the iTrain file"));
        warnung.setHeaderText(Tr.t("Vorsicht: iTrain darf für diesen Vorgang nicht laufen.", "Caution: iTrain must "
                + "not be running for this."));
        warnung.setContentText(Tr.t("Das Programm ändert die Datei\n" + datei + "\nLäuft iTrain mit dieser Datei, "
                + "überschreibt iTrain die Änderungen beim nächsten Speichern. Vorher wird eine Sicherung angelegt."
                + (itrainLaeuft() ? "\n\niTrain scheint gerade zu laufen. Bitte iTrain zuerst beenden." : ""),
                "The program changes the file\n" + datei + "\nIf iTrain is running with this file, iTrain "
                + "overwrites the changes the next time it saves. A backup is made first."
                + (itrainLaeuft() ? "\n\niTrain seems to be running. Please close iTrain first." : "")));
        Farben.anwenden(warnung);
        if (warnung.showAndWait().orElse(javafx.scene.control.ButtonType.CANCEL) != javafx.scene.control.ButtonType.OK) {
            return false;
        }
        // Liste der Änderungen je Block, erst dort „Jetzt schreiben“
        Stage st = new Stage();
        st.initOwner(stage);
        st.initModality(javafx.stage.Modality.WINDOW_MODAL);
        st.setTitle(Tr.t("Änderungen für ", "Changes for ") + datei.getFileName());
        VBox liste = new VBox(4);
        Label kopf = new Label(Tr.t("Diese Werte werden in die Datei geschrieben:", "These values are written to "
                + "the file:"));
        kopf.setFont(Font.font(null, FontWeight.BOLD, 13));
        liste.getChildren().add(kopf);
        String letzterBlock = null;
        for (TcdSchreiber.Aenderung a : l) {
            String blk = herkunft.get(a);
            if (!blk.equals(letzterBlock)) {
                Label bk = new Label(GLOBAL_BLOCK.equals(blk) ? Tr.t("Einstellungen (alle Blöcke ohne eigenen Wert)",
                        "Settings (all blocks without their own value)") : Tr.t("Block ", "Block ") + blk);
                bk.setFont(Font.font(null, FontWeight.BOLD, 12));
                bk.setPadding(new Insets(6, 0, 0, 0));
                liste.getChildren().add(bk);
                letzterBlock = blk;
            }
            boolean fremd = !a.objekt().equals(blk) || a.art() == TcdSchreiber.Art.WEICHE_TEMPO;
            boolean alle = a.art() == TcdSchreiber.Art.LOK_VERZOEGERUNG || a.art() == TcdSchreiber.Art.LOK_REAKTION
                    || a.art() == TcdSchreiber.Art.GLOBAL_TEMPO;
            if (a.art() == TcdSchreiber.Art.GLOBAL_TEMPO) {
                fremd = false;
            }
            Label z = new Label("•  " + a.text());
            z.setWrapText(true);
            z.setMaxWidth(Double.MAX_VALUE);
            z.setPadding(new Insets(3, 6, 3, 6));
            if (alle || fremd) {
                z.setStyle("-fx-background-color: " + (alle ? "#f8b4b4" : "#ffdc5c") + "; -fx-background-radius: 3; "
                        + "-fx-text-fill: #1f1f1f;");
            }
            liste.getChildren().add(z);
        }
        if (l.stream().anyMatch(a -> !a.objekt().equals(herkunft.get(a)) || a.art() == TcdSchreiber.Art.WEICHE_TEMPO
                || a.art() == TcdSchreiber.Art.LOK_VERZOEGERUNG || a.art() == TcdSchreiber.Art.LOK_REAKTION
                || a.art() == TcdSchreiber.Art.GLOBAL_TEMPO)) {
            Label hinweis = new Label(Tr.t("Gelb: an anderer Stelle als im genannten Block (Vorblock, Weiche). "
                    + "Rot: gilt für die Lok bzw. die ganze Anlage in allen Blöcken.", "Yellow: somewhere other than "
                    + "the block named (previous block, turnout). Red: applies to the loco or the whole layout in all "
                    + "blocks."));
            hinweis.setWrapText(true);
            hinweis.setStyle("-fx-font-size: 11px;");
            liste.getChildren().add(hinweis);
        }
        if (!vonHand.isEmpty()) {
            Label vh = new Label(Tr.t("Nicht automatisch, bitte in iTrain von Hand:", "Not automatic, please by "
                    + "hand in iTrain:"));
            vh.setFont(Font.font(null, FontWeight.BOLD, 12));
            liste.getChildren().add(vh);
            vonHand.forEach(x -> {
                Label z = new Label("•  " + x);
                z.setWrapText(true);
                liste.getChildren().add(z);
            });
        }
        Label sicher = new Label(Tr.t("Sicherung der bisherigen Datei: ", "Backup of the previous file: ")
                + Einstellungen.arbeitsordner().resolve(Tr.t("Sicherungen", "Backups")));
        sicher.setWrapText(true);
        sicher.setStyle("-fx-font-size: 11px;");
        TcdSchreiber.Ergebnis[] ergebnis = new TcdSchreiber.Ergebnis[1];
        Button jetzt = Oberflaeche.farbe(new Button("💾  " + Tr.t("Jetzt schreiben", "Write now")), Oberflaeche.GRUEN);
        jetzt.setDisable(l.isEmpty());
        Button abbruch = Oberflaeche.farbe(new Button(Tr.t("Abbrechen", "Cancel")), Oberflaeche.ROSA);
        abbruch.setOnAction(e -> st.close());
        jetzt.setOnAction(e -> {
            if (itrainLaeuftMelden(st)) {
                return;
            }
            try {
                java.nio.file.Path ordner = Einstellungen.arbeitsordner().resolve(Tr.t("Sicherungen", "Backups"));
                if (!platzFuerSicherung(st, ordner)) {
                    return;
                }
                TcdSchreiber.Ergebnis er = TcdSchreiber.schreiben(datei, l,
                        TcdSchreiber.sicherungsName(datei, ordner, l));
                st.close();
                geschrieben[0] = true;
                List<BlockFenster> betroffen = new ArrayList<>(offen.values());
                uebernahmen.clear();
                uebernahmenGeaendert();
                betroffen.forEach(BlockFenster::uebernommenAnzeigen);
                schreibKnopfText();
                aenderungsListeFuellen();
                ansichten.forEach(BlockplanAnsicht::neuZeichnen);
                status(Tr.t("Geschrieben: ", "Written: ") + er.protokoll().size() + Tr.t(" Änderungen in ",
                        " changes to ") + datei.getFileName() + Tr.t("; Sicherung: ", "; backup: ") + er.sicherung());
                ergebnis[0] = er;
            } catch (java.io.IOException | RuntimeException ex) {
                javafx.scene.control.Alert fehler = new javafx.scene.control.Alert(
                        javafx.scene.control.Alert.AlertType.ERROR);
                fehler.initOwner(st);
                fehler.setHeaderText(Tr.t("Nicht geschrieben", "Not written"));
                fehler.setContentText(Tr.t("Die Datei wurde nicht geändert: ", "The file was not changed: ")
                        + ex.getMessage());
                Farben.anwenden(fehler);
                fehler.showAndWait();
            }
        });
        Region lk = new Region();
        HBox.setHgrow(lk, Priority.ALWAYS);
        HBox unten = new HBox(8, lk, abbruch, jetzt);
        ScrollPane sp = new ScrollPane(liste);
        sp.setFitToWidth(true);
        VBox root = new VBox(8, sp, sicher, unten);
        VBox.setVgrow(sp, Priority.ALWAYS);
        root.setPadding(new Insets(12));
        Scene sc = new Scene(root, 700, 520);
        Farben.anwenden(sc);
        st.setScene(sc);
        st.showAndWait();
        // Erst jetzt melden: aus dem Knopf heraus liefe die Meldung, während sich dieses Fenster noch schließt, und
        // JavaFX hielte alle verzögerten Aufgaben (Größe, Farben) an, bis sie bestätigt ist
        if (ergebnis[0] != null) {
            javafx.scene.control.Alert ok = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.INFORMATION);
            ok.initOwner(stage);
            ok.setHeaderText(Tr.t("Änderungen geschrieben", "Changes written"));
            ok.setContentText(Tr.t(ergebnis[0].protokoll().size() + " Änderungen stehen jetzt in " + datei.getFileName()
                    + ".\nSicherung: " + ergebnis[0].sicherung() + "\n\n" + (nachSchreibenNeuLaden && neuLaden != null
                    ? "Die Datei wird jetzt neu eingelesen und die Verkehrsleitung neu gerechnet."
                    : "Für den neuen Stand „Gleisplan neu einlesen“ drücken."), ergebnis[0].protokoll().size()
                    + " changes are now in " + datei.getFileName() + ".\nBackup: " + ergebnis[0].sicherung() + "\n\n"
                    + (nachSchreibenNeuLaden && neuLaden != null ? "The file is now reloaded and traffic control "
                    + "recalculated." : "Press “Reload track plan” for the new state.")));
            Farben.anwenden(ok);
            ok.showAndWait();
        }
        return geschrieben[0];
    }

    /**
     * Höchstens {@link TcdSchreiber#MAX_SICHERUNGEN} Sicherungen je Datei (Anwender 15.12.2026). Sind es so viele,
     * meldet das Programm das und lässt den Anwender in einer Dateiauswahl Sicherungen löschen.
     */
    private boolean platzFuerSicherung(Window owner, java.nio.file.Path ordner) throws java.io.IOException {
        List<java.nio.file.Path> da = TcdSchreiber.sicherungen(datei, ordner);
        if (da.size() < TcdSchreiber.MAX_SICHERUNGEN) {
            return true;
        }
        javafx.scene.control.Alert voll = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.WARNING,
                "", javafx.scene.control.ButtonType.OK, javafx.scene.control.ButtonType.CANCEL);
        voll.initOwner(owner);
        voll.setHeaderText(Tr.t("Kann keine weiteren Backup-Dateien anlegen, bitte löschen.",
                "Cannot create any more backup files, please delete some."));
        voll.setContentText(Tr.t("Für " + datei.getFileName() + " gibt es schon " + da.size() + " Sicherungen (höchstens "
                + TcdSchreiber.MAX_SICHERUNGEN + "). Mit OK öffnet sich der Ordner; wählen Sie die Sicherungen aus, die "
                + "gelöscht werden sollen.", "There are already " + da.size() + " backups for " + datei.getFileName()
                + " (at most " + TcdSchreiber.MAX_SICHERUNGEN + "). OK opens the folder; select the backups to be "
                + "deleted."));
        Farben.anwenden(voll);
        if (voll.showAndWait().orElse(javafx.scene.control.ButtonType.CANCEL) != javafx.scene.control.ButtonType.OK) {
            return false;
        }
        javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
        fc.setTitle(Tr.t("Sicherungen zum Löschen auswählen", "Select backups to delete"));
        fc.setInitialDirectory(ordner.toFile());
        String n = datei.getFileName().toString();
        String endung = n.contains(".") ? n.substring(n.lastIndexOf('.')) : "";
        fc.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter(Tr.t("Sicherungen von ", "Backups of ")
                + n, "*" + TcdSchreiber.KENNUNG + "*" + endung));
        List<java.io.File> weg = fc.showOpenMultipleDialog(owner);
        if (weg != null) {
            java.util.Set<java.nio.file.Path> erlaubt = new HashSet<>(da);
            for (java.io.File fl : weg) {
                java.nio.file.Path p = fl.toPath();
                // nur Sicherungen dieser Datei aus dem Sicherungsordner
                if (erlaubt.contains(p)) {
                    java.nio.file.Files.deleteIfExists(p);
                }
            }
        }
        int rest = TcdSchreiber.sicherungen(datei, ordner).size();
        if (rest >= TcdSchreiber.MAX_SICHERUNGEN) {
            javafx.scene.control.Alert nein = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR);
            nein.initOwner(owner);
            nein.setHeaderText(Tr.t("Nicht geschrieben", "Not written"));
            nein.setContentText(Tr.t("Es gibt weiterhin " + rest + " Sicherungen. Ohne Sicherung schreibt das Programm "
                    + "nicht in die Datei.", "There are still " + rest + " backups. Without a backup the program does "
                    + "not write to the file."));
            Farben.anwenden(nein);
            nein.showAndWait();
            return false;
        }
        return true;
    }

    /** Zug, Fahrtrichtung und Offset je Meldertyp des Blocks (Marc, 26.12.2026). */
    private static String offsetSatz(BlockFenster f, Bremsweg.Zug z) {
        java.util.Set<String> typen = new java.util.LinkedHashSet<>();
        f.b.melderListe.forEach(m -> typen.add(z.offset(m.typ()).text()));
        return Tr.t("Zug ", "Train ") + z.name() + (z.vorwaerts() ? Tr.t(" fährt vorwärts", " runs forward")
                : Tr.t(" fährt rückwärts", " runs backward")) + (typen.isEmpty() ? "" : Tr.t("; Offset ", "; offset ")
                + String.join("; ", typen));
    }

    private String befundeText(BlockFenster f, boolean vergleich) {
        StringBuilder sb = new StringBuilder();
        if (vergleich) {
            sb.append(Tr.t("Vergleich „Was wäre wenn“ mit der Datei:", "Comparison “What if” with the file:"))
                    .append("\n");
            for (int i = 0; i < 2; i++) {
                if (f.original[i] == null) {
                    continue;
                }
                sb.append(i == 0 ? Tr.t("Fahrt nach „Nächste“", "Travel to “Next”") : Tr.t("Fahrt nach „Vorherige“",
                        "Travel to “Previous”")).append(": ").append(vergleich(f.original[i], f.aktuell[i])).append("\n");
            }
            sb.append("\n");
        }
        for (int i = 0; i < 2; i++) {
            if (f.aktuell[i] == null) {
                continue;
            }
            sb.append(i == 0 ? Tr.t("Fahrt nach „Nächste“", "Travel to “Next”") : Tr.t("Fahrt nach „Vorherige“",
                    "Travel to “Previous”")).append(": ").append(rechnung(f.aktuell[i])).append("\n");
            String bs = bahnsteigSatz(f.aktuell[i]);
            if (bs != null) {
                sb.append("   ").append(bs).append("\n");
            }
            sb.append("   ").append(offsetSatz(f, f.aktuell[i].e().zug())).append("\n");
        }
        if (ergebnis(f.zug, f.vorwaerts).richtungen(f.name).isEmpty()) {
            sb.append(Tr.t("Für diesen Block wurde kein Bremsweg gerechnet (keine Länge, kein Nachbar an der "
                    + "Einfahrt oder kein Zug mit Geschwindigkeitsprofil).", "No braking distance was calculated for "
                    + "this block (no length, no neighbour at the entry or no train with speed profile).")).append("\n");
        }
        // Messungen auf der Anlage (Anwender 17.12.2026)
        for (int sIdx : new int[]{1, 0}) {
            Bremsmessung m = Bremsmessung.zu(f.name, sIdx);
            if (m != null) {
                sb.append(sIdx == 1 ? Tr.t("Messung auf der Anlage, Fahrt nach „Nächste“", "Measurement on the layout, "
                        + "travel to “Next”") : Tr.t("Messung auf der Anlage, Fahrt nach „Vorherige“",
                        "Measurement on the layout, travel to “Previous”")).append(" (").append(m.zug).append("): ")
                        .append(String.join(" ", m.bewertung())).append("\n");
            }
        }
        sb.append(haltText(f));
        if (kurz != null) {
            // Lorenz, 20.12.2026: nach Gewicht geordnet – Fehler, Hinweise, Anmerkungen
            List<String> treffer = new ArrayList<>();
            for (Vorpruefung.Art art : new Vorpruefung.Art[]{Vorpruefung.Art.FEHLER, Vorpruefung.Art.HINWEIS,
                    Vorpruefung.Art.ANMERKUNG}) {
                List<String> teil = new ArrayList<>();
                for (Map.Entry<Integer, Vorpruefung.Befund> en : kurzTreffer(f.name)) {
                    Vorpruefung.Befund bf = en.getValue();
                    if (bf.art() == art) {
                        teil.add((art == Vorpruefung.Art.FEHLER ? "‼ " : "• ") + Tr.t("Nr. ", "No. ") + en.getKey()
                                + " " + bf.titel());
                    }
                }
                if (!teil.isEmpty()) {
                    treffer.add(Vorpruefung.art(art, Tr.deutsch()) + ":");
                    treffer.addAll(teil);
                }
            }
            sb.append("\n").append(Tr.t("Befunde der Kurzprüfung zu diesem Block (Stand der Datei):", "Findings of the "
                    + "quick check for this block (state of the file):")).append("\n");
            sb.append(treffer.isEmpty() ? Tr.t("keine", "none") : String.join("\n", treffer));
        }
        return sb.toString();
    }

    /** Befunde der Kurzprüfung, die den Block nennen, mit ihrer Nummer (1-basiert). */
    private List<Map.Entry<Integer, Vorpruefung.Befund>> kurzTreffer(String block) {
        List<Map.Entry<Integer, Vorpruefung.Befund>> l = new ArrayList<>();
        if (kurz == null) {
            return l;
        }
        int nr = 0;
        for (Vorpruefung.Befund bf : kurz.befunde()) {
            nr++;
            boolean nennt = enthaelt(bf.text(), block);
            if (!nennt && bf.tabelle() != null) {
                for (List<String> z : bf.tabelle().zeilen()) {
                    if (!z.isEmpty() && (z.get(0).equals(block) || z.stream().anyMatch(x -> enthaelt(x, block)))) {
                        nennt = true;
                        break;
                    }
                }
            }
            if (nennt) {
                l.add(Map.entry(nr, bf));
            }
        }
        return l;
    }

    /** Anzahl Fehler, Hinweise, Anmerkungen der Kurzprüfung zu einem Block. */
    private int[] kurzZaehlen(String block) {
        int[] z = new int[3];
        for (Map.Entry<Integer, Vorpruefung.Befund> en : kurzTreffer(block)) {
            z[en.getValue().art() == Vorpruefung.Art.FEHLER ? 0 : en.getValue().art() == Vorpruefung.Art.HINWEIS ? 1 : 2]++;
        }
        return z;
    }

    /**
     * Ludwig, 20.12.2026: Bahnsteig vorhanden, der gewählte Zug richtet sich aber nicht aus – sagen, warum er an der
     * Stopp-Position hält und wie man den Halt am Bahnsteig sieht (Handbuch S. 55, S. 121).
     */
    static String bahnsteigSatz(Bremsweg.Fall f) {
        Bremsweg.Bahnsteig bs = f.e().bahnsteig();
        Bremsweg.Zug z = f.e().zug();
        if (bs == null || bs.laenge() <= 0 || z == null || z.amBahnsteig()) {
            return null;
        }
        return Tr.t(z.name() + " hält an der Stopp-Position (Zuggattung ohne „Zug am Bahnsteig ausrichten“). Züge "
                + "mit dieser Option halten am Bahnsteig; dafür oben einen solchen Zug wählen.", z.name() + " stops at "
                + "the stop position (train type without “Align train at platform”). Trains with this option stop "
                + "at the platform; choose such a train at the top.");
    }

    /** Schwere eines Falls: 0 passt, 1 Anmerkung Trägheit, 2 Anmerkung Halt knapp, 3 Hinweis Halt zu kurz. */
    static int schwere(Bremsweg.Fall f) {
        if (f.durchrutschGefahr() || f.stoppVomAnfang()) {
            return 3;
        }
        if (f.art() == null) {
            return f.ueberDasEnde() ? 2 : 0;
        }
        if (f.grund() == Bremsweg.Grund.TRAEGHEIT) {
            return 1;
        }
        return f.art() == Vorpruefung.Art.HINWEIS ? 3 : 2;
    }

    private static String kurzUrteil(Bremsweg.Fall f) {
        String rutsch = f.stoppVomAnfang() ? Tr.t("Fehler: Stopp-Position zählt ab Blockanfang (Vorzeichen?)",
                "error: stop position counts from the block start (sign?)")
                : f.durchrutschGefahr() ? Tr.t("Hinweis: Stopp 0, Durchrutschgefahr am Blockende", "warning: "
                + "stop 0, risk of overrunning at the block end")
                : f.ueberDasEnde() ? Tr.t("Anmerkung: Durchrutschweg reicht " + cm(f.ueberEnde()) + " über das Ende",
                "note: overrun reaches " + cm(f.ueberEnde()) + " beyond the end") : null;
        if (rutsch != null && f.art() != null) {
            return rutsch + "; " + (f.grund() == Bremsweg.Grund.TRAEGHEIT ? Tr.t("Anmerkung: Trägheit reicht nicht",
                    "note: inertia not sufficient") : f.art() == Vorpruefung.Art.HINWEIS ? Tr.t("Halt zu kurz",
                    "stop too short") : Tr.t("Halt knapp", "stop tight"));
        }
        if (rutsch != null) {
            return rutsch;
        }
        return switch (schwere(f)) {
            case 0 -> Tr.t("passt", "fits");
            case 1 -> Tr.t("Anmerkung: Trägheit reicht nicht (iTrain bremst stärker, kann ruckeln)", "note: inertia "
                    + "not sufficient (iTrain brakes harder, may jerk)");
            case 2 -> Tr.t("Anmerkung: Halt knapp (innerhalb der Varianz)", "note: stop tight (within variance)");
            default -> Tr.t("Hinweis: Halt zu kurz", "warning: stop too short");
        };
    }

    /** „vorher → jetzt“ mit Urteil besser, schlechter oder gleich und neuen oder entfallenen Befunden. */
    static String vergleich(Bremsweg.Fall alt, Bremsweg.Fall neu) {
        int a = schwere(alt);
        int n = schwere(neu);
        String urteil;
        if (n < a) {
            urteil = Tr.t("besser", "better") + (n == 0 ? Tr.t(", Befund entfällt", ", finding removed") : "");
        } else if (n > a) {
            urteil = Tr.t("schlechter", "worse") + (a == 0 ? Tr.t(", neuer Befund", ", new finding") : "");
        } else {
            double d = alt.fehlt() - neu.fehlt();
            urteil = Math.abs(d) < 0.05 ? Tr.t("unverändert", "unchanged")
                    : d > 0 ? Tr.t("besser, ", "better, ") + cm(d) + Tr.t(" mehr Platz", " more space")
                    : Tr.t("schlechter, ", "worse, ") + cm(-d) + Tr.t(" weniger Platz", " less space");
        }
        String letzter = !alt.letzterZuKurz() && neu.letzterZuKurz()
                ? Tr.t("; neuer Befund: Halt auf dem letzten Rückmelder zu knapp (ab iTrain 6.0.6)",
                "; new finding: stop on the last feedback too tight (from iTrain 6.0.6)")
                : alt.letzterZuKurz() && !neu.letzterZuKurz()
                ? Tr.t("; entfällt: Halt auf dem letzten Rückmelder zu knapp", "; removed: stop on the last feedback "
                + "too tight") : "";
        return Tr.t("vorher ", "before ") + kurzUrteil(alt) + " → " + Tr.t("jetzt ", "now ") + kurzUrteil(neu)
                + "  (" + urteil + ")" + letzter;
    }

    private static boolean enthaelt(String text, String block) {
        if (text == null) {
            return false;
        }
        int i = text.indexOf(block);
        while (i >= 0) {
            boolean vorne = i == 0 || !Character.isLetterOrDigit(text.charAt(i - 1));
            int e = i + block.length();
            boolean hinten = e >= text.length() || !Character.isLetterOrDigit(text.charAt(e));
            if (vorne && hinten) {
                return true;
            }
            i = text.indexOf(block, i + 1);
        }
        return false;
    }

    static String cm(double v) {
        return String.format(Locale.GERMANY, "%.1f cm", v);
    }

    private String rechnung(Bremsweg.Fall f) {
        String urteil = f.art() == null ? Tr.t("passt", "fits")
                : f.grund() == Bremsweg.Grund.STOPP ? Tr.t("Halt zu kurz", "stop too short")
                : Tr.t("Trägheit reicht nicht", "inertia not sufficient");
        String rutsch = f.stoppVomAnfang() ? " → " + Tr.t("Fehler: ", "error: ") + f.stoppVomAnfangText()
                : Tr.t(", Durchrutschweg ±" + cm(f.durchrutsch()), ", overrun ±" + cm(f.durchrutsch()))
                + (f.durchrutschGefahr() ? Tr.t(" → Stopp 0 ist zu knapp, Stopp-Position auf -" + f.vorschlagStopp()
                + " cm", " → stop 0 is too tight, stop position at -" + f.vorschlagStopp() + " cm")
                : f.ueberDasEnde() ? Tr.t(" → reicht " + cm(f.ueberEnde()) + " über das Blockende (Anmerkung), "
                + "Stopp-Position auf -" + f.vorschlagStopp() + " cm", " → reaches " + cm(f.ueberEnde()) + " beyond "
                + "the block end (note), stop position at -" + f.vorschlagStopp() + " cm") : "");
        return Tr.t("Zug " + f.e().zug().name() + ", Einfahrt " + String.format(Locale.GERMANY, "%.0f", f.e().v())
                        + " km/h (" + f.e().vQuelle() + "), Platz " + cm(f.platz()) + ", Halt " + cm(f.bedarfStopp())
                        + ", Einfahrt mit Trägheit " + cm(f.bedarf()) + " → " + urteil,
                "train " + f.e().zug().name() + ", entry " + String.format(Locale.GERMANY, "%.0f", f.e().v())
                        + " km/h (" + f.e().vQuelle() + "), space " + cm(f.platz()) + ", stop " + cm(f.bedarfStopp())
                        + ", entry with inertia " + cm(f.bedarf()) + " → " + urteil) + rutsch;
    }

    // --- Was wäre wenn ---------------------------------------------------------------------------------------------

    private final class WasWaereWenn {
        final BlockFenster block;
        final Stage stage = new Stage();
        final VBox inhalt = new VBox(8);
        int richtungIndex = 0;
        /** Letzte Rechnung und Änderungsliste für „Änderungen anzeigen (PDF)“. */
        Bremsweg.Fall letzteBasis;
        Bremsweg.Fall letzte;
        String letzteAenderungen = "";
        String letzteVorblock;
        double letzteVorAlt;
        double letzteVorNeu;
        List<WeichenWahl> letzteWeichen = List.of();
        /** Änderungen zum Schreiben in die Projektdatei (Anwender 15.12.2026) und solche, die von Hand nötig sind. */
        List<TcdSchreiber.Aenderung> letzteAuftraege = List.of();
        List<String> letzteVonHand = List.of();

        WasWaereWenn(BlockFenster block) {
            this.block = block;
            richtungIndex = block.aktuell[0] != null || block.aktuell[1] == null ? 0 : 1;
            inhalt.setPadding(new Insets(10));
            ScrollPane sp = new ScrollPane(inhalt);
            sp.setFitToWidth(true);
            // Anwender 23.12.2026: immer linksbündig – der Inhalt ist nie breiter als das Fenster und rollt nur senkrecht
            sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            inhalt.setMinWidth(0);
            stage.setMinWidth(340);
            Scene sc = new Scene(sp, 430, 900);
            Farben.anwenden(sc);
            stage.setScene(sc);
            // Kein Besitzer-Fenster: Das Fenster lässt sich unabhängig vom Blockfenster und der Verkehrsleitung
            // verschieben und bleibt nicht davor kleben (Anwender 12.12.2026).
            stage.setTitle(Tr.t("Was wäre wenn", "What if") + " – " + block.name);
            if (!Fensterlage.merken(stage, "waswaere")) {
                stage.setX(block.stage.getX() + block.stage.getWidth() + 8);
                stage.setY(block.stage.getY());
            }
            stage.setOnHidden(e -> {
                block.waswaere = null;
            });
        }

        void zeigen() {
            block.richtungFuerRegler(richtungIndex == 0 ? 1 : 0);
            reglerAufbauen();
            stage.show();
            stage.toFront();
        }

        /**
         * Regler mit „weniger“ und „mehr“ an den Enden (Anwender 12.12.2026). Gespiegelte Regler (0 rechts) tragen die
         * Beschriftung lila mit „⇄ gespiegelt wie die Grafik“, damit sofort sichtbar ist, dass sie anders herum laufen.
         */
        private VBox skala(MarkRegler m) {
            boolean gespiegelt = m.s.getNodeOrientation() == javafx.geometry.NodeOrientation.RIGHT_TO_LEFT;
            Label links = new Label(gespiegelt ? Tr.t("◀ mehr", "◀ more") : Tr.t("◀ weniger", "◀ less"));
            Label rechts = new Label(gespiegelt ? Tr.t("weniger ▶", "less ▶") : Tr.t("mehr ▶", "more ▶"));
            Label mitte = new Label(gespiegelt ? Tr.t("⇄ gespiegelt wie die Grafik", "⇄ mirrored like the drawing") : "");
            String farbe = gespiegelt ? "#6b4fa8" : "#6b7280";
            for (Label l : List.of(links, rechts, mitte)) {
                l.setStyle("-fx-font-size: 10px; -fx-text-fill: " + farbe + ";" + (gespiegelt ? " -fx-font-weight: bold;" : ""));
            }
            Region a = new Region();
            Region b = new Region();
            HBox.setHgrow(a, Priority.ALWAYS);
            HBox.setHgrow(b, Priority.ALWAYS);
            HBox kopf = new HBox(links, a, mitte, b, rechts);
            kopf.setPadding(new Insets(0, 4, 0, 4));
            VBox v = new VBox(0, kopf, m);
            if (gespiegelt) {
                v.setStyle("-fx-background-color: rgba(107,79,168,0.08); -fx-background-radius: 4;");
            }
            return v;
        }

        /**
         * Stumpfgleis, Richtung nur Ausfahrt (Anwender 12.12.2026): Stopp-Position und Grenzzeichen lassen sich
         * trotzdem verstellen, damit man die Wirkung auf Halt und maximale Zuglänge sieht.
         */
        private void nurAusfahrtRegler(boolean nachNext) {
            int s = nachNext ? 1 : 0;
            double l = block.b.laenge;
            if (l <= 0) {
                return;
            }
            Double[] pos = block.b.positionen[s];
            Double stDatei = pos == null ? null : pos[2];
            double stoppDatei = stDatei == null || stDatei == 0 ? 0 : stDatei < 0 ? -stDatei : l - stDatei;
            double grenzDatei = pos == null || pos[0] == null ? 0 : pos[0];
            Slider stopp = slider(0, Math.max(1, l), block.stoppVor[s] != null ? block.stoppVor[s] : stoppDatei);
            Slider grenz = feinSlider(0, Math.max(1, l / 2), block.grenz[s] != null ? block.grenz[s] : grenzDatei);
            boolean nachRechts = nachNext != block.gespiegelt();
            javafx.geometry.NodeOrientation abEnde = nachRechts ? javafx.geometry.NodeOrientation.RIGHT_TO_LEFT
                    : javafx.geometry.NodeOrientation.LEFT_TO_RIGHT;
            stopp.setNodeOrientation(abEnde);
            // Grenzzeichen am Einfahrende (Handbuch S. 117): Regler läuft vom Anfang in Fahrtrichtung
            grenz.setNodeOrientation(abEnde == javafx.geometry.NodeOrientation.RIGHT_TO_LEFT
                    ? javafx.geometry.NodeOrientation.LEFT_TO_RIGHT : javafx.geometry.NodeOrientation.RIGHT_TO_LEFT);
            Label lStopp = new Label();
            Label lGrenz = new Label();
            Label lInfo = info("");
            Label aendern = new Label();
            aendern.setWrapText(true);
            Button zurueck = Oberflaeche.farbe(new Button(Tr.t("Zurücksetzen", "Reset")), Oberflaeche.ORANGE);
            zurueck.setOnAction(e -> {
                block.stoppVor[s] = null;
                block.grenz[s] = null;
                uebernehmen(block, "aus" + s, List.of(), List.of());
                reglerAufbauen();
                block.aktualisieren();
            });
            Button uebernehmenA = Oberflaeche.farbe(new Button("✔  " + richtungKnopf(nachNext)), Oberflaeche.GELB);
            uebernehmenA.setMaxWidth(Double.MAX_VALUE);
            uebernehmenA.setFont(Font.font(null, FontWeight.BOLD, 14));
            uebernehmenA.setPadding(new Insets(8, 12, 8, 12));
            uebernehmenA.setOnAction(e -> uebernehmen(block, "aus" + s, ausfahrtAuftraege(block, s), List.of()));
            inhalt.getChildren().addAll(feld(FELD_GELB, abschnitt(Tr.t("1. Blockparameter", "1. Block parameters")),
                    hervor(FELD_GELB_SATT, lStopp, skala(new MarkRegler(stopp))),
                    hervor(FELD_GELB_SATT, lGrenz, skala(new MarkRegler(grenz))), lInfo),
                    Oberflaeche.linie3d(), uebernehmenA, new javafx.scene.layout.FlowPane(8, 6, zurueck, zurBlockuebersicht()));
            Runnable rechnen = () -> {
                double sv = stopp.getValue();
                double gz = grenz.getValue();
                block.stoppVor[s] = Math.abs(sv - stoppDatei) < 0.05 ? null : sv;
                block.grenz[s] = Math.abs(gz - grenzDatei) < 0.05 ? null : gz;
                double st = l - sv;
                double wirksam = st - gz;
                lStopp.setText(Tr.t("Stopp-Position: Stopp vor dem Ende ", "Stop position: stop before the end ") + cm(sv));
                lGrenz.setText(Tr.t("Grenzzeichen (Abstand vom Anfang in Fahrtrichtung) ", "Clearance (distance from "
                        + "the start in travel direction) ") + cm(gz));
                lInfo.setText((sv < 0.05 ? Tr.t("Stopp 0 ist immer zu knapp. ", "Stop 0 is always too tight. ") : "")
                        + Tr.t("Nutzbare Länge (Grenzzeichen bis Stopp): ", "Usable length (clearance to stop): ")
                        + cm(Math.max(0, wirksam)));
                lInfo.setTextFill(sv < 0.05 || wirksam <= 0 ? Color.web("#c62828") : Color.web("#6b7280"));
                String seite = nachNext ? Tr.t("Richtung „Nächste“", "direction “Next”")
                        : Tr.t("Richtung „Vorherige“", "direction “Previous”");
                List<String> l2 = new ArrayList<>();
                if (block.stoppVor[s] != null) {
                    l2.add("   " + Tr.t("Stopp-Position: ", "stop position: ") + (sv < 0.05 ? "0"
                            : String.format(Locale.GERMANY, "%.1f cm", -sv)));
                }
                if (block.grenz[s] != null) {
                    l2.add("   " + Tr.t("Grenzzeichen: ", "clearance: ") + String.format(Locale.GERMANY, "%.1f cm", gz));
                }
                aendern.setText(l2.isEmpty() ? Tr.t("nichts (Werte der Datei)", "nothing (values of the file)")
                        : Tr.t("Im Block ", "In block ") + block.name + ", " + seite + ":\n" + String.join("\n", l2));
                block.ausstehend.put("aus" + s, new Uebernahme(block.name, "aus" + s, ausfahrtAuftraege(block, s),
                        List.of()));
                block.aktualisieren();
            };
            stopp.valueProperty().addListener((o, a, n) -> rechnen.run());
            grenz.valueProperty().addListener((o, a, n) -> rechnen.run());
            rechnen.run();
        }

        /**
         * Knopf „Änderungen für Fahrtrichtung „…“ übernehmen“ (Anwender 16.12.2026); übernimmt die Werte dieser
         * Fahrtrichtung in die Schreibliste der Verkehrsleitung.
         */
        private String richtungKnopf(boolean nachNext) {
            return Tr.t("Änderungen für Fahrtrichtung „" + (nachNext ? "Nächste" : "Vorherige") + "“ übernehmen",
                    "Use changes for direction “" + (nachNext ? "Next" : "Previous") + "”");
        }

        /** „Zurück zur Blockübersicht“: schließt „Was wäre wenn“, das Blockfenster bleibt offen. */
        private Button zurBlockuebersicht() {
            Button b = Oberflaeche.farbe(new Button("←  " + Tr.t("Zurück zur Blockübersicht", "Back to block view")),
                    Oberflaeche.ROSA);
            b.setOnAction(e -> stage.close());
            return b;
        }

        /** Warum in dieser Richtung nicht gerechnet wird. */
        private String ohneRechnung(int i) {
            if (i == 1 && "single".equals(block.b.richtung)) {
                return Tr.t("Der Block ist in iTrain nur für eine Fahrtrichtung freigegeben (Richtung „Nächste“). "
                        + "In Richtung „Vorherige“ fährt kein Zug ein.", "The block is only enabled for one direction "
                        + "in iTrain (direction “Next”). No train enters in direction “Previous”.");
            }
            Blockplan.Seite einfahrt = i == 0 ? Blockplan.Seite.PREV : Blockplan.Seite.NEXT;
            if (erg.plan().nachbarn(new Blockplan.Endpunkt(block.name, einfahrt)).isEmpty()) {
                return Tr.t("Nur Ausfahrt (Stumpfgleis): An der Einfahrt dieser Richtung liegt kein Nachbarblock. Der "
                        + "Zug fährt hier nur aus; einen Bremsweg gibt es nicht zu rechnen. Stopp-Position und "
                        + "Grenzzeichen gelten trotzdem, z. B. wenn ein rotes Signal oder ein belegter Block den Zug "
                        + "aufhält. Die Grafik zeigt den Bremsweg deshalb nur gestrichelt.", "Exit only (dead end): "
                        + "there is no neighbouring block at the entry of this direction. The train only leaves here; "
                        + "there is no braking distance to calculate. Stop position and clearance still apply, e.g. "
                        + "when a red signal or an occupied block holds the train. The drawing therefore shows the "
                        + "braking distance dashed only.");
            }
            return Tr.t("Für diese Richtung gibt es keinen Zug mit Geschwindigkeitsprofil und Bremsverzögerung.",
                    "There is no train with speed profile and deceleration for this direction.");
        }

        /** Abschnitt mit hellem Pastell-Hintergrund (Anwender 15.12.2026: Felder auseinanderhalten). */
        private VBox feld(String farbe, javafx.scene.Node... n) {
            VBox v = new VBox(4, n);
            v.setPadding(new Insets(6, 8, 8, 8));
            v.setStyle("-fx-background-color: " + farbe + "; -fx-background-radius: 6; -fx-text-background-color: "
                    + "#1f1f1f;");
            VBox.setMargin(v, new Insets(4, 0, 2, 0));
            return hellesFeld(v);
        }

        /** Hervorgehobenes Feld mit 3D-Rahmen und satterem Ton (Stopp-Position, Grenzzeichen). */
        private VBox hervor(String farbe, javafx.scene.Node... n) {
            VBox v = new VBox(3, n);
            v.setPadding(new Insets(5, 7, 6, 7));
            v.setStyle("-fx-background-color: " + farbe + "; -fx-background-radius: 4; -fx-border-radius: 4; "
                    + "-fx-border-width: 2; -fx-border-color: #fffbe6 #a8922e #a8922e #fffbe6; "
                    + "-fx-text-background-color: #1f1f1f;");
            v.setEffect(new javafx.scene.effect.DropShadow(4, 1, 1, Color.rgb(0, 0, 0, 0.25)));
            return hellesFeld(v);
        }

        private Label abschnitt(String text) {
            Label l = new Label(text);
            l.setFont(Font.font(null, FontWeight.BOLD, 13));
            l.setPadding(new Insets(2, 0, 0, 0));
            return l;
        }

        private Label info(String text) {
            Label l = new Label(text);
            l.setWrapText(true);
            l.setStyle("-fx-font-size: 11px; -fx-opacity: 0.85;");
            return l;
        }

        /**
         * Aufbau (Anwender 12.12.2026): Richtung und Zug, dann durch 3D-Striche getrennt 1. Blockparameter,
         * 2. Einstellungen im Vorblock, 3. Geschwindigkeiten, 4. Fahrzeugparameter; darunter das Ergebnis in einem
         * Textfeld, die Änderungen für iTrain und der Knopf „Änderungen anzeigen (PDF)“.
         */
        void reglerAufbauen() {
            reglerAufbauenInnen();
            // Beim zweiten Aufruf entstehen die Knöpfe neu, nachdem die Szene schon gefärbt wurde: sonst grau
            // (Anwender 16.12.2026)
            Oberflaeche.pastellAlle(inhalt);
            umbrechen(inhalt);
            javafx.application.Platform.runLater(() -> {
                Oberflaeche.pastellAlle(inhalt);
                umbrechen(inhalt);
            });
        }

        /** Texte und Ankreuzfelder brechen um statt über den Fensterrand zu ragen. */
        private void umbrechen(javafx.scene.layout.Pane p) {
            for (javafx.scene.Node n : p.getChildren()) {
                if (p instanceof VBox && (n instanceof Label || n instanceof javafx.scene.control.CheckBox)) {
                    ((javafx.scene.control.Labeled) n).setWrapText(true);
                } else if (p instanceof VBox && n instanceof Button b) {
                    // Breite Knöpfe („Änderungen für Fahrtrichtung … übernehmen“) im schmalen Fenster zweizeilig
                    b.setWrapText(true);
                    b.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
                    b.setMinWidth(0);
                    b.setMinHeight(Region.USE_PREF_SIZE);
                } else if (n instanceof VBox v) {
                    umbrechen(v);
                } else if (n instanceof GridPane g) {
                    // Beschriftung vor dem Auswahlfeld bleibt lesbar, das Feld gibt nach
                    for (javafx.scene.Node k : g.getChildren()) {
                        if (k instanceof Label l) {
                            l.setMinWidth(Region.USE_PREF_SIZE);
                        } else if (k instanceof ComboBox<?> c) {
                            c.setMinWidth(80);
                        }
                    }
                }
            }
        }

        private void reglerAufbauenInnen() {
            inhalt.getChildren().clear();
            Label h = new Label(Tr.t("Was wäre wenn", "What if"));
            h.setFont(Font.font(null, FontWeight.BOLD, 14));
            inhalt.getChildren().add(h);
            // Beide Fahrtrichtungen sind immer wählbar (Anwender 12.12.2026); ohne Rechnung steht der Grund da.
            ComboBox<String> richtung = new ComboBox<>();
            richtung.getItems().addAll(Tr.t("Fahrt nach „Nächste“", "Travel to “Next”"),
                    Tr.t("Fahrt nach „Vorherige“", "Travel to “Previous”"));
            richtung.getSelectionModel().select(richtungIndex);
            richtung.setMaxWidth(Double.MAX_VALUE);
            richtung.setOnAction(e -> {
                int neu = richtung.getSelectionModel().getSelectedIndex();
                if (neu >= 0 && neu != richtungIndex) {
                    richtungIndex = neu;
                    block.richtungFuerRegler(neu == 0 ? 1 : 0);
                    javafx.application.Platform.runLater(this::reglerAufbauen);
                }
            });
            GridPane g = new GridPane();
            g.setHgap(6);
            g.setVgap(4);
            g.addRow(0, new Label(Tr.t("Richtung", "Direction")), richtung);
            GridPane.setHgrow(richtung, Priority.ALWAYS);
            inhalt.getChildren().add(g);
            if (block.aktuell[richtungIndex] == null) {
                Label grund = new Label(ohneRechnung(richtungIndex));
                grund.setWrapText(true);
                inhalt.getChildren().add(grund);
                if (block.ausfahrt()[richtungIndex == 0 ? 1 : 0]) {
                    nurAusfahrtRegler(richtungIndex == 0);
                }
                return;
            }
            Bremsweg.Fall f0 = block.aktuell[richtungIndex];
            Bremsweg.Eingabe e0 = f0.e();
            boolean nachNext = richtungIndex == 0;
            int s = nachNext ? 1 : 0;
            Blockplan.Seite einfahrt = nachNext ? Blockplan.Seite.PREV : Blockplan.Seite.NEXT;
            Blockplan.Seite ausfahrt = einfahrt.andere();
            Bremsweg.Richtung rr = ergebnis(block.zug, block.vorwaerts).richtungen(block.name).stream()
                    .filter(r -> r.nachNext() == nachNext).findFirst().orElse(null);
            ComboBox<String> zug = new ComboBox<>();
            if (rr != null) {
                rr.faelle().forEach(x -> zug.getItems().add(x.e().zug().name()));
            }
            zug.setValue(e0.zug().name());
            zug.setMaxWidth(Double.MAX_VALUE);
            g.addRow(1, new Label(Tr.t("Zug", "Train")), zug);
            double l = e0.laenge();

            // 1. Blockparameter
            javafx.scene.control.CheckBox dynamisch = new javafx.scene.control.CheckBox(
                    Tr.t("Dynamisches Bremsen (Bremsposition nicht aktiviert)", "Dynamic braking (brake position not activated)"));
            dynamisch.setSelected(e0.bremse() == null);
            // Anwender 19.12.2026: „Stopp verboten“ in dieser Richtung ausprobieren (Handbuch S. 118)
            javafx.scene.control.CheckBox stoppVerboten = new javafx.scene.control.CheckBox(
                    Tr.t("Stopp verboten in dieser Richtung (Blockoption)", "Stop forbidden in this direction (block option)"));
            stoppVerboten.setSelected(block.b.keinHalt[s]);
            Label lStoppVerboten = info(Tr.t("iTrain hält hier dann keinen Zug an, die Prüfung rechnet diese Richtung "
                    + "nicht. Sinnvoll für kurze Blöcke, die nur durchfahren werden. Ist der Block dahinter belegt, muss "
                    + "der Zug schon vorher halten. Brems- und Stopp-Position trotzdem sinnvoll eintragen, falls der Zug "
                    + "hier für den nächsten Block abbremsen muss (Handbuch S. 118).", "iTrain then stops no train "
                    + "here, and the check does not calculate this direction. Useful for short blocks that are only "
                    + "passed through. If the block beyond is occupied, the train must stop earlier. Still enter sensible "
                    + "brake and stop positions in case the train has to brake here for the next block (manual p. 118)."));

            double bwert = e0.bremse() == null || e0.bremse() == 0 ? 0 : e0.bremse() > 0 ? e0.bremse() : l + e0.bremse();
            Slider bremse = slider(0, l, bwert);
            double stoppVor = e0.stopp() == null || e0.stopp() == 0 ? 0 : e0.stopp() < 0 ? -e0.stopp() : l - e0.stopp();
            Slider stopp = slider(0, Math.max(1, l), stoppVor);
            Double[] pos = block.b.positionen[s];
            double grenzDatei = pos == null || pos[0] == null ? 0 : pos[0];
            Slider grenz = feinSlider(0, Math.max(1, l / 2), block.grenz[s] != null ? block.grenz[s] : grenzDatei);
            // Lageregler wie in der Grafik (Anwender 12.12.2026): links liegt das Ende „Vorherige“, rechts „Nächste“.
            // Bremsbeginn und Grenzzeichen zählen ab der Einfahrt (Handbuch S. 117), der Stopp ab dem Ende in
            // Fahrtrichtung.
            boolean nachRechts = nachNext != block.gespiegelt();
            javafx.geometry.NodeOrientation abEinfahrt = nachRechts ? javafx.geometry.NodeOrientation.LEFT_TO_RIGHT
                    : javafx.geometry.NodeOrientation.RIGHT_TO_LEFT;
            javafx.geometry.NodeOrientation abEnde = nachRechts ? javafx.geometry.NodeOrientation.RIGHT_TO_LEFT
                    : javafx.geometry.NodeOrientation.LEFT_TO_RIGHT;
            bremse.setNodeOrientation(abEinfahrt);
            grenz.setNodeOrientation(abEinfahrt);
            stopp.setNodeOrientation(abEnde);
            Label lBremse = new Label();
            Label lStopp = new Label();
            Label lGrenz = new Label();
            Label lNutzbar = info("");

            // 2. Vorblock
            String vorblock = e0.vorblock();
            Blockplan.Endpunkt vorEnde = vorblock == null ? null : erg.plan().nachbarn(new Blockplan.Endpunkt(block.name,
                    einfahrt)).stream().filter(x -> x.block().equals(vorblock)).findFirst().orElse(null);
            double vorHe = vorEnde == null ? e0.v() : erg.tempo(vorblock, vorEnde.seite(), "expected-stop");
            Slider v = slider(5, Math.max(160, vorHe), vorHe);
            Label lV = new Label();
            Label lVQuelle = info(vorEnde == null ? "" : Tr.t("eingetragen ", "entered ")
                    + erg.quelle(vorblock, vorEnde.seite(), "expected-stop"));
            Label lVBegrenzt = info("");
            // Anwender 16.12.2026: deutlich zeigen, wenn eine höhere Geschwindigkeit gar nicht wirkt
            lVBegrenzt.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
            lVBegrenzt.setTextFill(Color.web("#b35f00"));
            Label lVbBegrenzt = info("");
            lVbBegrenzt.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
            lVbBegrenzt.setTextFill(Color.web("#b35f00"));
            // Hinführende Weichen mit ihrer Geschwindigkeit in der Lage auf dem Weg (Anwender 12.12.2026)
            List<Bremsweg.WeichenAngabe> weg = vorEnde == null ? List.of()
                    : erg.weichenAufWeg(block.name, einfahrt, vorEnde);
            double ermaessigt = vorEnde == null ? 0 : erg.ermaessigt(vorEnde);
            // Signal am Ende des Vorblocks: die Weichengeschwindigkeit wirkt auf seinen Zustand (Handbuch S. 101)
            String vorSignal = null;
            if (vorEnde != null) {
                XmlNode vk = erg.blockKnoten().get(vorblock);
                XmlNode vs = vk == null ? null : vk.findChild(vorEnde.seite().xml);
                XmlNode sg = vs == null ? null : vs.findChild("signal");
                vorSignal = sg == null || sg.getAttribute("name") == null ? "" : sg.getAttribute("name");
            }
            String vorSignalF = vorSignal;
            List<WeichenWahl> weichenWahl = new ArrayList<>();
            VBox weichenBox = new VBox(3);
            Label lWeichenKopf = info(vorblock == null ? "" : weg.isEmpty()
                    ? Tr.t("Hinführende Weiche: keine (direkte Verbindung)", "Leading turnout: none (direct connection)")
                    : Tr.t("Hinführende Weichen (vom Vorblock zum Block), Geschwindigkeit unter „Länge + "
                    + "Geschwindigkeit“:", "Leading turnouts (from the previous block to the block), speed under "
                    + "“Length + speed”:"));
            weichenBox.getChildren().add(lWeichenKopf);
            for (Bremsweg.WeichenAngabe w : weg) {
                if (w.zustand() == null) {
                    weichenBox.getChildren().add(info(w.weiche() + ": " + w.lageText() + Tr.t(" (nicht gerechnet)",
                            " (not calculated)")));
                    continue;
                }
                WeichenWahl ww = new WeichenWahl(w, ermaessigt);
                weichenWahl.add(ww);
                Label name = new Label(w.weiche() + ", " + w.lageText());
                name.setMinWidth(90);
                name.setWrapText(true);
                ww.auswahl.setMinWidth(150);
                HBox zeile = new HBox(6, name, ww.auswahl);
                zeile.setAlignment(Pos.CENTER_LEFT);
                ww.bisher.setPadding(new Insets(0, 0, 0, 136));
                weichenBox.getChildren().addAll(zeile, ww.bisher);
            }
            // 3. Geschwindigkeiten dieses Blocks
            double heBlock = erg.tempo(block.name, ausfahrt, "expected-stop");
            Label lHeBlock = info(Tr.t("„Halt erwarten“ in diesem Block: ", "“Expect stop” in this block: ")
                    + String.format(Locale.GERMANY, "%.0f km/h", heBlock) + ", " + erg.quelle(block.name, ausfahrt,
                    "expected-stop") + Tr.t(" (gilt für die Einfahrt in den nächsten Block, nicht für diese Rechnung)",
                    " (applies to the entry into the next block, not to this calculation)"));
            Slider vb = slider(5, Math.max(60, e0.vb()), e0.vb());
            Label lVb = new Label();
            Label lVbQuelle = info(Tr.t("eingetragen ", "entered ") + erg.quelle(block.name, ausfahrt, "brake"));

            // 4. Fahrzeugparameter
            Slider verz = slider(50, Math.max(2000, e0.verzMs()), e0.verzMs());
            // Anwender 19.12.2026: Stufenschrittweite der Trägheitssimulation ebenfalls ausprobieren
            Slider schritt = slider(1, Math.max(10, e0.schritt()), e0.schritt());
            schritt.setMajorTickUnit(1);
            schritt.setMinorTickCount(0);
            schritt.setSnapToTicks(true);
            Label lSchritt = new Label();
            Label lokTitel = abschnitt(Tr.t("4. Fahrzeugparameter", "4. Vehicle parameters") + " ("
                    + Tr.t("Lok ", "loco ") + e0.zug().lok().name() + ")");
            // Reaktionsverzögerung je Fahrtrichtung der Lok (forward/backward in der Datei)
            double reak0 = e0.reaktionMs();
            // Anwender 19.12.2026: bis 5000 ms (PIKO-Lok brauchte 2000 ms)
            Slider reak = slider(0, Math.max(5000, Math.max(reak0, Math.max(e0.zug().lok().reaktion(true),
                    e0.zug().lok().reaktion(false)))), reak0);
            Label lVerz = new Label();
            Label lReak = new Label();
            Label lBesch = info("");
            ComboBox<String> lokRichtung = fahrtAuswahl();
            lokRichtung.getSelectionModel().select(block.vorwaerts ? 0 : 1);
            lokRichtung.setMaxWidth(Double.MAX_VALUE);
            Label lOffset = new Label();
            lOffset.setWrapText(true);
            Label offsetFehler = new Label();
            offsetFehler.setWrapText(true);
            offsetFehler.setTextFill(Color.web("#c62828"));
            offsetFehler.setFont(Font.font(null, FontWeight.BOLD, 12));
            GridPane lokZeile = new GridPane();
            lokZeile.setHgap(6);
            lokZeile.addRow(0, new Label(Tr.t("Zug", "Train")), lokRichtung);
            GridPane.setHgrow(lokRichtung, Priority.ALWAYS);

            // Ergebnis
            TextArea ergebnis = new TextArea();
            ergebnis.setEditable(false);
            ergebnis.setWrapText(true);
            ergebnis.setPrefRowCount(4);
            Label aendern = new Label();
            aendern.setWrapText(true);
            Button zurueck = Oberflaeche.farbe(new Button(Tr.t("Zurücksetzen", "Reset")), Oberflaeche.ORANGE);
            zurueck.setOnAction(e -> {
                block.aktuell[0] = block.original[0];
                block.aktuell[1] = block.original[1];
                block.grenz[0] = null;
                block.grenz[1] = null;
                block.stoppVor[0] = null;
                block.stoppVor[1] = null;
                block.b.keinHalt[0] = block.keinHaltDatei[0];
                block.b.keinHalt[1] = block.keinHaltDatei[1];
                uebernahmeVerwerfen(block);
                reglerAufbauen();
                block.aktualisieren();
                block.text.setText(befundeText(block, false));
            });
            Button pdf = Oberflaeche.farbe(new Button("📄  " + Tr.t("Änderungen anzeigen (PDF)", "Show changes (PDF)")),
                    Oberflaeche.TUERKIS);
            pdf.setMaxWidth(Double.MAX_VALUE);
            // Anwender 15.12.2026: großer durchgehender Knopf; erst damit gehen die Änderungen in die Schreibliste
            Button uebernehmen = Oberflaeche.farbe(new Button("✔  " + richtungKnopf(nachNext)), Oberflaeche.GELB);
            uebernehmen.setMaxWidth(Double.MAX_VALUE);
            uebernehmen.setFont(Font.font(null, FontWeight.BOLD, 14));
            uebernehmen.setPadding(new Insets(8, 12, 8, 12));
            uebernehmen.setMinHeight(38);
            uebernehmen.setOnAction(e -> {
                if (letzte == null) {
                    return;
                }
                uebernehmen(block, nachNext ? "next" : "prev", letzteAuftraege, letzteVonHand);
            });
            pdf.setOnAction(e -> {
                if (letzte == null) {
                    return;
                }
                try {
                    java.nio.file.Path ziel = BlockBericht.aenderungen(layout, block.name, letzteAenderungen,
                            letzteBasis, letzte, letzteVorblock, letzteVorAlt, letzteVorNeu,
                            letzteWeichen.stream().filter(WeichenWahl::geaendert).map(WeichenWahl::zeile).toList());
                    status(Tr.t("Änderungen gespeichert: ", "Changes saved: ") + ziel);
                    Oberflaeche.oeffne(ziel.toFile(), null, false);
                } catch (java.io.IOException | RuntimeException ex) {
                    status(Tr.t("PDF nicht erstellt: ", "PDF not created: ") + ex.getMessage());
                }
            });
            Region l2 = new Region();
            HBox.setHgrow(l2, Priority.ALWAYS);
            // Regler mit roter Marke für den bisherigen Wert („Empfehlungen“, Anwender 12.12.2026)
            MarkRegler mBremse = new MarkRegler(bremse);
            MarkRegler mStopp = new MarkRegler(stopp);
            MarkRegler mGrenz = new MarkRegler(grenz);
            MarkRegler mV = new MarkRegler(v);
            MarkRegler mVb = new MarkRegler(vb);
            MarkRegler mVerz = new MarkRegler(verz);
            MarkRegler mSchritt = new MarkRegler(schritt);
            MarkRegler mReak = new MarkRegler(reak);
            Label lEmpf = new Label();
            lEmpf.setWrapText(true);
            lEmpf.setTextFill(Color.web("#c62828"));
            lEmpf.setVisible(false);
            lEmpf.setManaged(false);
            boolean[] dynVorher = {false, false};
            Label lDynBisher = new Label(Tr.t("(bisher: dynamisches Bremsen)", "(before: dynamic braking)"));
            lDynBisher.setTextFill(Color.web("#d32f2f"));
            lDynBisher.setFont(Font.font(null, FontWeight.BOLD, 12));
            lDynBisher.setVisible(false);
            lDynBisher.setManaged(false);
            Button empfehlung = Oberflaeche.farbe(new Button("★  " + Tr.t("Empfehlungen", "Recommendations")),
                    Oberflaeche.GRUEN);
            Button aktual = Oberflaeche.farbe(new Button("⟳  " + Tr.t("Aktualisieren", "Update")), Oberflaeche.BLAU);
            aktual.setOnAction(e -> {
                block.text.setText(befundeText(block, true));
                // sonst bliebe das Ergebnis des Vergleichs unsichtbar
                block.beschreibung(true, false);
            });

            inhalt.getChildren().addAll(
                    feld(FELD_GELB, abschnitt(Tr.t("1. Blockparameter", "1. Block parameters")),
                    info(Tr.t("Die Regler liegen wie in der Grafik: links das Ende „"
                            + (block.gespiegelt() ? "Nächste" : "Vorherige") + "“, rechts das Ende „"
                            + (block.gespiegelt() ? "Vorherige" : "Nächste") + "“. Fahrt nach „"
                            + (nachNext ? "Nächste" : "Vorherige") + "“: Einfahrt " + (nachRechts ? "links" : "rechts")
                            + ", Stopp " + (nachRechts ? "rechts" : "links") + ".",
                            "The sliders are laid out like the drawing: left the end “"
                            + (block.gespiegelt() ? "Next" : "Previous") + "”, right the end “"
                            + (block.gespiegelt() ? "Previous" : "Next") + "”. Travel to “" + (nachNext ? "Next" : "Previous")
                            + "”: entry " + (nachRechts ? "left" : "right") + ", stop " + (nachRechts ? "right" : "left")
                            + ".")),
                    stoppVerboten, lStoppVerboten, dynamisch, lDynBisher, lBremse, skala(mBremse),
                    hervor(FELD_GELB_SATT, lStopp, skala(mStopp)), hervor(FELD_GELB_SATT, lGrenz, skala(mGrenz)),
                    lNutzbar),
                    feld(FELD_ORANGE, abschnitt(Tr.t("2. Einstellungen im Vorblock", "2. Settings in the previous block")
                            + (vorblock == null ? "" : " " + vorblock)),
                    lV, skala(mV), lVQuelle, weichenBox, lVBegrenzt),
                    feld(FELD_ROSA, abschnitt(Tr.t("3. Geschwindigkeiten", "3. Speeds")),
                    lVb, skala(mVb), lVbBegrenzt, lVbQuelle, lHeBlock),
                    feld(FELD_BLAU, lokTitel,
                    info(Tr.t("Zwei Wege führen zum passenden Halt: den Block, den Vorblock oder die Weichen ändern "
                            + "(Abschnitte 1 bis 3) oder die Fahrzeugwerte der Lok anpassen. Werte, die Sie hier "
                            + "ändern, gelten für die Lok in allen Blöcken; sie erscheinen als Änderung „Bei der Lok“.",
                            "Two ways lead to a fitting stop: change the block, the previous block or the turnouts "
                            + "(sections 1 to 3), or adjust the vehicle values of the loco. Values you change here "
                            + "apply to the loco in all blocks; they appear as a change “At the loco”.")),
                    lVerz, skala(mVerz), lSchritt, skala(mSchritt), lBesch, lReak, skala(mReak), lokZeile, lOffset,
                    offsetFehler),
                    // Anwender 15.12.2026: „Ergebnis“ und „In iTrain ändern“ entfallen (stehen im PDF und in der
                    // Schreibliste); mehr Platz für die Regler
                    Oberflaeche.linie3d(), lEmpf, uebernehmen, pdf, new javafx.scene.layout.FlowPane(8, 6,
                            empfehlung, aktual, zurueck, zurBlockuebersicht()));

            boolean[] still = {false};
            // Rechnung mit beliebigen Werten (für die Regler und für „Empfehlungen“)
            Probe probe = (dyn, bremsW, stoppW, vW, vbW, verzW, reakW, weicheW) -> {
                Bremsweg.Fall basis = basis(block, nachNext, f0, zug.getValue());
                return probeRechnen(basis.e(), basis.e().offset(), dyn, bremsW, stoppW,
                        vW, vbW, verzW, reakW, weicheW, grenz.getValue(), (int) Math.round(schritt.getValue()));
            };
            Runnable rechnen = () -> {
                if (still[0]) {
                    return;
                }
                Bremsweg.Fall basis = basis(block, nachNext, f0, zug.getValue());
                Bremsweg.Eingabe b = basis.e();
                Bremsweg.Lok lk = b.zug().lok();
                boolean dyn = dynamisch.isSelected();
                double sv = stopp.getValue();
                Grenze wg = weichenGrenze(weichenWahl, null, null);
                Bremsweg.Fall f = probe.rechne(dyn, bremse.getValue(), sv, v.getValue(), vb.getValue(), verz.getValue(),
                        reak.getValue(), wg);
                Bremsweg.Eingabe n = f.e();
                double ein = n.v();
                block.aktuell[richtungIndex] = f;
                block.grenz[s] = Math.abs(grenz.getValue() - grenzDatei) < 0.05 ? null : grenz.getValue();
                bremse.setDisable(dyn);
                // Hinweis nur, solange dynamisches Bremsen ausgeschaltet ist; schaltet der Anwender es wieder ein,
                // entfällt er (Anwender 15.12.2026)
                lDynBisher.setVisible(dynVorher[0] && !dyn);
                lDynBisher.setManaged(dynVorher[0] && !dyn);
                lBremse.setText((dyn ? Tr.t("Bremsposition: 0 nicht aktiviert (dynamisches Bremsen)",
                        "Brake position: not activated (dynamic braking)")
                        : bremse.getValue() < 0.05 ? Tr.t("Bremsposition ist 0 (empfohlen)", "Brake position is 0 (recommended)")
                        : Tr.t("Bremsbeginn ", "Brake start ") + cm(bremse.getValue()) + Tr.t(" (nicht empfohlen)",
                        " (not recommended)")) + mBremse.bisher(BlockpruefungFenster::cm));
                lStopp.setText(Tr.t("Stopp-Position: Stopp vor dem Ende ", "Stop position: stop before the end ") + cm(sv)
                        + mStopp.bisher(BlockpruefungFenster::cm));
                lGrenz.setText(Tr.t("Grenzzeichen (Abstand vom Anfang in Fahrtrichtung) ", "Clearance (distance from "
                        + "the start in travel direction) ") + cm(grenz.getValue()));
                lNutzbar.setText(nutzbarText(f));
                lNutzbar.setTextFill(f.e().grenz() > 0 && f.nutzbar() <= 0.05 ? Color.web("#c62828")
                        : Color.web("#6b7280"));
                lV.setText(Tr.t("„Halt erwarten“ im Vorblock ", "“Expect stop” in the previous block ")
                        + String.format(Locale.GERMANY, "%.0f km/h", v.getValue()) + mV.bisher(BlockpruefungFenster::kmh));
                lVBegrenzt.setManaged(ein < v.getValue() - 1e-6);
                lVBegrenzt.setVisible(lVBegrenzt.isManaged());
                boolean durchWeiche = wg.text() != null && wg.kmh() <= ein + 1e-6;
                lVBegrenzt.setText(ein >= v.getValue() - 1e-6 ? "" : durchWeiche
                        ? Tr.t("Einfahrt mit ", "Entry at ") + String.format(Locale.GERMANY, "%.0f km/h", ein)
                        + Tr.t(", begrenzt durch ", ", limited by ") + wg.text()
                        : Tr.t("Der Zug fährt höchstens ", "The train runs at most ")
                        + String.format(Locale.GERMANY, "%.0f km/h", ein) + Tr.t(" (Zug, Zuggattung oder Lok); damit "
                        + "fährt er ein.", " (train, train type or loco); it enters at this speed."));
                weichenWahl.forEach(WeichenWahl::bisherZeigen);
                lVb.setText(Tr.t("Bremse (Bremsgeschwindigkeit) ", "Brake (brake speed) ")
                        + String.format(Locale.GERMANY, "%.0f km/h", vb.getValue()) + mVb.bisher(BlockpruefungFenster::kmh));
                boolean vbZuHoch = vb.getValue() > ein + 1e-6;
                lVbBegrenzt.setManaged(vbZuHoch);
                lVbBegrenzt.setVisible(vbZuHoch);
                lVbBegrenzt.setText(!vbZuHoch ? "" : Tr.t("Wirkt nur bis " + String.format(Locale.GERMANY, "%.0f km/h",
                        ein) + ": der Zug fährt mit dieser Geschwindigkeit ein und bremst nicht schneller, als er "
                        + "fährt. Höher wird es erst, wenn die Einfahrt schneller wird (Abschnitt 2).", "Only effective up "
                        + "to " + String.format(Locale.GERMANY, "%.0f km/h", ein) + ": the train enters at this speed and "
                        + "does not brake faster than it runs. It only gets higher when the entry gets faster (section 2)."));
                lVerz.setText(Tr.t("Trägheitssimulation: Bremsverzögerung ", "Inertia simulation: deceleration ")
                        + String.format(Locale.GERMANY, "%.0f ms", verz.getValue()) + Tr.t(" je Stufenschritt",
                        " per step increment") + mVerz.bisher(x -> String.format(Locale.GERMANY, "%.0f ms", x)));
                lSchritt.setText(Tr.t("Stufenschrittweite ", "Step increment ") + Math.round(schritt.getValue())
                        + Tr.t(" Fahrstufe(n) je Schritt", " speed step(s) per increment")
                        + mSchritt.bisher(x -> String.valueOf(Math.round(x))));
                // rote Marke = Wert der Lok in der Datei, sobald der Regler davon abweicht
                double verzDatei = basis.e().verzMs();
                mVerz.markiere(Math.abs(verz.getValue() - verzDatei) < 0.5 ? null : verzDatei);
                mSchritt.markiere(Math.round(schritt.getValue()) == basis.e().schritt() ? null
                        : (double) basis.e().schritt());
                lokTitel.setText(Tr.t("4. Fahrzeugparameter", "4. Vehicle parameters") + " (" + Tr.t("Lok ", "loco ")
                        + lk.name() + ")");
                lBesch.setText(Tr.t("Beschleunigung ", "Acceleration ") + (lk.beschleunigungMs() == null ? "–"
                        : String.format(Locale.GERMANY, "%.0f ms / %d", lk.beschleunigungMs(), lk.beschleunigungSchritt()))
                        + Tr.t(" (nur Anzeige, geht nicht in diese Rechnung ein)", " (display only, not part of this "
                        + "calculation)"));
                lReak.setText(Tr.t("Reaktionsverzögerung ", "Reaction delay ") + String.format(Locale.GERMANY, "%.0f ms",
                        reak.getValue()));
                Blockplan.Melder einM = Bremsweg.einfahrMelder(block.b, nachNext);
                Bremsweg.Offset of = b.zug().offset(einM == null ? null : einM.typ());
                lOffset.setText(Tr.t("Offset ", "Offset ") + of.text() + "\n" + Tr.t("(nur Anzeige, in iTrain bei Lok bzw. Wagen unter "
                        + "„Rückmeldung“)", "(display only, in iTrain for the loco or wagon under “Feedback”)"));
                offsetFehler.setText("occupancy".equals(of.typ()) && lk.name().equals(of.fahrzeug())
                        ? offsetText(lk.name(), lk.offsetVorn(), lk.offsetHinten()) : "");
                offsetFehler.setVisible(!offsetFehler.getText().isEmpty());
                offsetFehler.setManaged(offsetFehler.isVisible());
                ergebnis.setText(rechnung(f));
                String farbe = f.art() == null ? "#2f7d32" : f.grund() == Bremsweg.Grund.STOPP ? "#c0392b" : "#b26a00";
                ergebnis.setStyle("-fx-text-fill: " + farbe + "; -fx-font-weight: bold;");
                letzteBasis = basis;
                letzte = f;
                letzteAenderungen = aenderungen(basis, f, n, vorblock, vorHe, v.getValue(), grenzDatei,
                        grenz.getValue(), weichenWahl, vorSignalF, vorEnde, basis.e().zug().lokVorwaerts());
                List<String> vonHand = new ArrayList<>();
                letzteAuftraege = schreibauftraege(basis, f, n, vorblock, vorHe, v.getValue(), grenzDatei,
                        grenz.getValue(), weichenWahl, vorSignalF, vorEnde, vonHand, basis.e().zug().lokVorwaerts());
                letzteVonHand = vonHand;
                // Anwender 19.12.2026: „Stopp verboten“ in dieser Richtung als Blockoption
                if (block.b.keinHalt[s] != block.keinHaltDatei[s]) {
                    String richtStopp = nachNext ? Tr.t("„Nächste“", "“Next”") : Tr.t("„Vorherige“", "“Previous”");
                    letzteAuftraege.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_STOPP_VERBOTEN, block.name,
                            nachNext ? "next" : "prev", "nostop", block.b.keinHalt[s] ? 1.0 : null,
                            Tr.t("Block ", "Block ") + block.name + Tr.t(", Richtung ", ", direction ") + richtStopp
                            + ": " + (block.b.keinHalt[s] ? Tr.t("Stopp verboten", "stop forbidden")
                            : Tr.t("Stopp erlaubt", "stop allowed"))));
                }
                // Für „Änderungen übernehmen und zurück zur Verkehrsleitung“ im Blockfenster (Anwender 16.12.2026)
                block.ausstehend.put(nachNext ? "next" : "prev", new Uebernahme(block.name, nachNext ? "next" : "prev",
                        new ArrayList<>(letzteAuftraege), new ArrayList<>(vonHand)));
                letzteWeichen = weichenWahl;
                letzteVorblock = vorblock;
                letzteVorAlt = vorHe;
                letzteVorNeu = v.getValue();
                aendern.setText(letzteAenderungen);
                block.aktualisieren();
            };
            empfehlung.setOnAction(e -> {
                // Rechnung wie „Empfehlungen“ der Verkehrsleitung (Anwender 20.12.2026: gemeinsame Methode)
                double vbAlt = vb.getValue();
                double vAlt = v.getValue();
                double stoppAlt = stopp.getValue();
                double bAlt = bremse.getValue();
                boolean dynAlt = dynamisch.isSelected();
                Vorschlag vs = empfehlungRechnen(block.b.laenge, stopp.getMax(), stoppAlt, vAlt, vbAlt, weichenWahl,
                        (st, vv, vbb, w) -> probe.rechne(false, 0, st, vv, vbb, verz.getValue(), reak.getValue(), w));
                if (Math.abs(vs.stopp() - stoppAlt) > 0.05) {
                    still[0] = true;
                    mStopp.markiere(stoppAlt);
                    stopp.setValue(vs.stopp());
                    still[0] = false;
                }
                double neuVb = vs.vb();
                double neuV = vs.v();
                Integer weicheNeu = vs.weicheCode();
                WeichenWahl naechste = vs.weiche();
                Bremsweg.Fall f = vs.f();
                still[0] = true;
                dynVorher[0] = dynAlt;
                mBremse.markiere(dynAlt || Math.abs(bAlt) < 0.05 ? null : bAlt);
                mVb.markiere(Math.abs(neuVb - vbAlt) < 0.5 ? null : vbAlt);
                mV.markiere(Math.abs(neuV - vAlt) < 0.5 ? null : vAlt);
                if (weicheNeu != null) {
                    naechste.setzen(weicheNeu);
                }
                dynamisch.setSelected(false);
                bremse.setValue(0);
                vb.setValue(neuVb);
                v.setValue(neuV);
                still[0] = false;
                boolean nichts = Math.abs(stopp.getValue() - stoppAlt) < 0.05 && !dynAlt && Math.abs(bAlt) < 0.05 && Math.abs(neuVb - vbAlt) < 0.5
                        && Math.abs(neuV - vAlt) < 0.5 && weicheNeu == null;
                lEmpf.setText(f.art() != null
                        ? Tr.t("Mit Bremsposition, Bremse, Weichen und „Halt erwarten“ allein passt es nicht. Der Block ist für "
                        + "diesen Zug zu kurz: Block verlängern, Stopp-Position verschieben oder die Bremsverzögerung "
                        + "der Lok prüfen.", "Brake position, brake and “Expect stop” alone are not enough. The block "
                        + "is too short for this train: lengthen the block, move the stop position or check the "
                        + "deceleration of the loco.")
                        : nichts ? Tr.t("Die Werte der Datei passen schon; keine Änderung nötig.",
                        "The values of the file already fit; no change needed.")
                        : Tr.t("Empfehlung eingestellt. Die rote Marke an den Reglern zeigt die bisherige Einstellung.",
                        "Recommendation set. The red mark on the sliders shows the previous setting."));
                lEmpf.setVisible(true);
                lEmpf.setManaged(true);
                rechnen.run();
            });
            zug.setOnAction(e -> {
                Bremsweg.Fall basis = basis(block, nachNext, f0, zug.getValue());
                still[0] = true;
                // Anwender 19.12.2026: Fahrzeugparameter der Lok des gewählten Zugs (nicht der Lok des ersten Zugs)
                verz.setMax(Math.max(verz.getMax(), basis.e().verzMs()));
                verz.setValue(basis.e().verzMs());
                schritt.setMax(Math.max(schritt.getMax(), basis.e().schritt()));
                schritt.setValue(basis.e().schritt());
                reak.setMax(Math.max(reak.getMax(), basis.e().reaktionMs()));
                reak.setValue(basis.e().reaktionMs());
                mVerz.markiere(null);
                mSchritt.markiere(null);
                mReak.markiere(null);
                still[0] = false;
                rechnen.run();
            });
            dynamisch.setOnAction(e -> rechnen.run());
            stoppVerboten.setOnAction(e -> {
                block.b.keinHalt[s] = stoppVerboten.isSelected();
                rechnen.run();
                block.aktualisieren();
            });
            weichenWahl.forEach(w -> w.auswahl.setOnAction(e -> rechnen.run()));
            lokRichtung.setOnAction(e -> {
                boolean vw = lokRichtung.getSelectionModel().getSelectedIndex() != 1;
                if (vw == block.vorwaerts) {
                    return;
                }
                // Andere Fahrtrichtung: Offset und Profil kommen aus der Rechnung dieser Richtung, die
                // Reaktionsverzögerung nur, wenn sie abweicht
                double reakAlt = basis(block, nachNext, f0, zug.getValue()).e().reaktionMs();
                block.fahrtWechseln(vw);
                double reakNeu = basis(block, nachNext, f0, zug.getValue()).e().reaktionMs();
                if (Math.abs(reakNeu - reakAlt) > 0.5) {
                    still[0] = true;
                    reak.setValue(reakNeu);
                    still[0] = false;
                }
                rechnen.run();
            });
            for (Slider sl : List.of(bremse, stopp, grenz, v, vb, verz, schritt, reak)) {
                sl.valueProperty().addListener((o, a, nw) -> rechnen.run());
            }
            rechnen.run();
        }
    }

    /** Rechnung im „Was wäre wenn“ mit allen Reglerwerten. */
    @FunctionalInterface
    private interface Probe {
        Bremsweg.Fall rechne(boolean dynamisch, double bremse, double stoppVorEnde, double haltErwarten, double bremseKmh,
                             double verzMs, double reaktionMs, Grenze weiche);
    }

    /**
     * Rechnung mit beliebigen Werten (für die Regler im „Was wäre wenn“ und für „Empfehlungen“). {@code off} = Offset
     * der Lok in der gewählten Fahrtrichtung.
     */
    static Bremsweg.Fall probeRechnen(Bremsweg.Eingabe b, double off, boolean dyn, double bremsW, double stoppW,
                                      double vW, double vbW, double verzW, double reakW, Grenze weicheW,
                                      double grenzW, int schrittW) {
        Bremsweg.Lok lk = b.zug().lok();
        Double neuBremse = dyn ? null : bremsW < 0.05 ? 0.0 : bremsW;
        // Stopp genau am Ende: den Wert der Datei behalten (z. B. positiv = Blocklänge), sonst „nicht gesetzt“
        // Uwe, 22.12.2026: Double.valueOf, sonst entpackt Java den null-Zweig (Block ohne Stopp-Position → Absturz)
        Double neuStopp = stoppW >= 0.05 ? Double.valueOf(-stoppW)
                : b.stopp() != null && b.stopp() != 0 ? b.stopp() : null;
        // Einfahrt = „Halt erwarten“ im Vorblock, begrenzt durch den Zug und die Lok (wie in der Rechnung)
        double grenzeZug = Math.min(b.zug().limit() == null ? Double.MAX_VALUE : b.zug().limit(), lk.hoechste());
        double ein = Math.min(Math.min(vW, weicheW.kmh()), grenzeZug);
        String quelle = ein < Math.min(vW, weicheW.kmh()) - 1e-6 ? Tr.tr("Höchstgeschwindigkeit des Zuges")
                : weicheW.text() != null && weicheW.kmh() < vW - 1e-6 ? weicheW.text()
                : b.vorblock() == null ? b.vQuelle() : Tr.tr("„Halt erwarten“ in {0}", b.vorblock());
        Bremsweg.Eingabe n = new Bremsweg.Eingabe(b.block(), b.nachNext(), b.laenge(), b.ein(), neuBremse,
                neuStopp, ein, quelle, b.vorblock(), vbW, b.letzterMelder(), b.zug(),
                verzW, schrittW, reakW, off, b.massstab(), grenzW, b.bahnsteig(), b.melderAnfaenge(), b.melderOffsets());
        return Bremsweg.rechne(n, b.zug().routenBloecke().contains(b.block()));
    }

    /** Rechnung für „Empfehlungen“: Bremsposition 0, Fahrzeugwerte fest; Stopp, Einfahrt, Bremse und Weiche frei. */
    @FunctionalInterface
    interface EmpfProbe {
        Bremsweg.Fall rechne(double stoppVorEnde, double haltErwarten, double bremseKmh, Grenze weiche);
    }

    /** Ergebnis von {@link #empfehlungRechnen}; {@code weiche}/{@code weicheCode} nur, wenn eine Weiche geändert wird. */
    record Vorschlag(double stopp, double v, double vb, WeichenWahl weiche, Integer weicheCode, Bremsweg.Fall f) {
    }

    /**
     * Empfehlung für eine Fahrtrichtung. Reihenfolge wie die Tipps der Kurzprüfung (Ludwig, PM 10.12.2026):
     * Bremsposition 0, dann die Bremsgeschwindigkeit für den Halt, dann „Halt erwarten“ im Vorblock bzw. die Weiche
     * davor für die Trägheit. Die Stopp-Position rückt nur bei Halt im ersten Drittel (Vorzeichen) und bei
     * Durchrutschgefahr; Grenzzeichen und Fahrzeugwerte bleiben, wie sie sind.
     */
    static Vorschlag empfehlungRechnen(double lBlock, double stoppMax, double stoppAlt, double vAlt, double vbAlt,
                                       List<WeichenWahl> weichenWahl, EmpfProbe p) {
        double stopp = stoppAlt;
        // Halt im ersten Drittel (z. B. +1 statt −1, Anwender 16.12.2026): erst die Stopp-Position an das andere
        // Ende spiegeln, sonst bleibt kein Platz zum Bremsen und alle anderen Werte helfen nicht
        if (lBlock > 0 && stoppAlt > 0.05 && lBlock - stoppAlt < lBlock / 3) {
            stopp = Math.min(stoppMax, Math.max(1, lBlock - stoppAlt));
        }
        // Stopp-Position weit genug vor das Blockende (Durchrutschweg, Anwender 12.12.2026)
        Bremsweg.Fall f0p = p.rechne(stopp, vAlt, vbAlt, weichenGrenze(weichenWahl, null, null));
        if ((f0p.durchrutschGefahr() || f0p.ueberDasEnde()) && f0p.vorschlagStopp() != null
                && f0p.vorschlagStopp() > stopp) {
            stopp = Math.min(stoppMax, Math.max(f0p.vorschlagStopp(), stopp));
        }
        double neuVb = vbAlt;
        double neuV = vAlt;
        Grenze wg0 = weichenGrenze(weichenWahl, null, null);
        Bremsweg.Fall f = p.rechne(stopp, neuV, neuVb, wg0);
        while (f.bedarfStopp() > f.platz() + 1e-9 && neuVb > 5) {
            neuVb -= 1;
            f = p.rechne(stopp, neuV, neuVb, wg0);
        }
        // Höchste Einfahrt, mit der es ganz passt (ohne die Toleranz zu nutzen)
        double einOk = f.e().v();
        Bremsweg.Fall fe = f;
        while ((fe.art() != null || fe.bedarf() > fe.platz() + 1e-9) && einOk > 5) {
            einOk -= 1;
            fe = p.rechne(stopp, einOk, neuVb, new Grenze(Double.MAX_VALUE, null));
        }
        // Bevorzugt die Weiche direkt vor dem Block (betrifft nur Fahrten über diese Lage), sonst „Halt erwarten“
        // im Vorblock
        WeichenWahl naechste = weichenWahl.isEmpty() ? null : weichenWahl.get(weichenWahl.size() - 1);
        int code = (int) Math.floor(einOk / 10 + 1e-9);
        Integer weicheNeu = null;
        if (fe != f && naechste != null && code >= 1) {
            weicheNeu = Math.min(code, 13);
            f = p.rechne(stopp, neuV, neuVb, weichenGrenze(weichenWahl, naechste, weicheNeu));
        } else if (fe != f) {
            neuV = einOk;
            f = fe;
        }
        return new Vorschlag(stopp, neuV, neuVb, weicheNeu == null ? null : naechste, weicheNeu, f);
    }

    /** Grenze durch die Weichen: km/h (MAX_VALUE = keine) und Text für die Quelle der Einfahrt. */
    record Grenze(double kmh, String text) {
    }

    /** Grenze aus den Auswahlfeldern; {@code ersetzt}/{@code code} prüft einen anderen Wert für eine Weiche. */
    private static Grenze weichenGrenze(List<WeichenWahl> liste, WeichenWahl ersetzt, Integer code) {
        double g = Double.MAX_VALUE;
        String text = null;
        for (WeichenWahl w : liste) {
            Integer c = w == ersetzt ? code : w.code();
            Double k = Bremsweg.kmh(c, w.ermaessigt);
            if (k != null && k < g) {
                g = k;
                text = Tr.tr("Weiche {0}, {1}: {2}", w.angabe.weiche(), w.angabe.lageText(),
                        Bremsweg.WeichenAngabe.codeText(c, w.ermaessigt));
            }
        }
        return new Grenze(g, text);
    }

    /**
     * Auswahlfeld für die Geschwindigkeit einer Weiche in ihrer Lage auf dem Weg, wie in iTrain unter „Länge +
     * Geschwindigkeit“: Freie Fahrt, Ermäßigt, 1 = 10 … 13 = 130.
     */
    static final class WeichenWahl {
        final Bremsweg.WeichenAngabe angabe;
        final double ermaessigt;
        /** Auswahlfeld und Anzeige „bisher“; null ohne Anzeige (Empfehlungen der Verkehrsleitung). */
        final ComboBox<String> auswahl;
        final Label bisher;
        private Integer wahl;

        WeichenWahl(Bremsweg.WeichenAngabe angabe, double ermaessigt) {
            this(angabe, ermaessigt, true);
        }

        WeichenWahl(Bremsweg.WeichenAngabe angabe, double ermaessigt, boolean anzeige) {
            this.angabe = angabe;
            this.ermaessigt = ermaessigt;
            this.wahl = angabe.code();
            if (!anzeige) {
                auswahl = null;
                bisher = null;
                return;
            }
            auswahl = new ComboBox<>();
            bisher = new Label();
            auswahl.getItems().add(Bremsweg.WeichenAngabe.codeText(null, ermaessigt));
            auswahl.getItems().add(Bremsweg.WeichenAngabe.codeText(0, ermaessigt));
            for (int i = 1; i <= 13; i++) {
                auswahl.getItems().add(Bremsweg.WeichenAngabe.codeText(i, ermaessigt));
            }
            auswahl.getSelectionModel().select(index(angabe.code()));
            bisher.setTextFill(Color.web("#d32f2f"));
            bisher.setFont(Font.font(null, FontWeight.BOLD, 11));
        }

        private static int index(Integer code) {
            return code == null ? 0 : code == 0 ? 1 : code + 1;
        }

        Integer code() {
            if (auswahl == null) {
                return wahl;
            }
            int i = auswahl.getSelectionModel().getSelectedIndex();
            return i <= 0 ? null : i == 1 ? 0 : i - 1;
        }

        void setzen(int code) {
            if (auswahl == null) {
                wahl = code;
                return;
            }
            auswahl.getSelectionModel().select(index(code));
        }

        boolean geaendert() {
            return !java.util.Objects.equals(code(), angabe.code());
        }

        void bisherZeigen() {
            if (bisher == null) {
                return;
            }
            bisher.setText(geaendert() ? Tr.t("(bisher ", "(before ") + angabe.codeText() + ")" : "");
            bisher.setVisible(geaendert());
            bisher.setManaged(geaendert());
        }

        /** Zeile für die Änderungsliste und das PDF: Bezeichnung, bisher, neu. */
        List<String> zeile() {
            return List.of(Tr.t("Weiche ", "turnout ") + angabe.weiche() + " (" + angabe.lageText() + ")",
                    angabe.codeText(), Bremsweg.WeichenAngabe.codeText(code(), ermaessigt));
        }
    }

    private static String kmh(double v) {
        return String.format(Locale.GERMANY, "%.0f km/h", v);
    }

    /**
     * Regler mit einer roten senkrechten Marke für den bisherigen Wert (Anwender 12.12.2026: „Empfehlungen“ zeigt,
     * wo der Regler vorher stand).
     */
    private static final class MarkRegler extends javafx.scene.layout.StackPane {
        private final Slider s;
        private final javafx.scene.shape.Line linie = new javafx.scene.shape.Line();
        private Double alt;

        MarkRegler(Slider s) {
            super(s);
            this.s = s;
            linie.setStroke(Color.web("#d32f2f"));
            linie.setStrokeWidth(3);
            linie.setManaged(false);
            linie.setMouseTransparent(true);
            linie.setVisible(false);
            getChildren().add(linie);
        }

        void markiere(Double wert) {
            alt = wert;
            linie.setVisible(wert != null);
            requestLayout();
        }

        String bisher(java.util.function.DoubleFunction<String> format) {
            return alt == null ? "" : Tr.t("  (bisher ", "  (before ") + format.apply(alt) + ")";
        }

        @Override
        protected void layoutChildren() {
            super.layoutChildren();
            javafx.scene.Node track = s.lookup(".track");
            if (alt == null || track == null || s.getMax() <= s.getMin()) {
                return;
            }
            javafx.geometry.Bounds b = track.getBoundsInParent();
            double rad = b.getHeight() / 2;
            double fr = Math.max(0, Math.min(1, (alt - s.getMin()) / (s.getMax() - s.getMin())));
            if (s.getEffectiveNodeOrientation() != getEffectiveNodeOrientation()) {
                fr = 1 - fr;
            }
            double x = s.getLayoutX() + b.getMinX() + rad + fr * (b.getWidth() - 2 * rad);
            linie.setStartX(x);
            linie.setEndX(x);
            linie.setStartY(s.getLayoutY() + b.getMinY() - 6);
            linie.setEndY(s.getLayoutY() + b.getMaxY() + 6);
        }
    }

    private Bremsweg.Fall basis(BlockFenster block, boolean nachNext, Bremsweg.Fall f0, String zug) {
        return ergebnis(block.zug, block.vorwaerts).richtungen(block.name).stream()
                .filter(r -> r.nachNext() == nachNext).flatMap(r -> r.faelle().stream())
                .filter(x -> x.e().zug().name().equals(zug)).findFirst().orElse(f0);
    }

    /** „Offset 0 kann es nicht geben“ (Anwender 12.12.2026): Vor der ersten erkannten Achse liegt immer etwas Lok. */
    static String offsetText(String lok, double vorn, double hinten) {
        List<String> null0 = new ArrayList<>();
        if (vorn < 0.05) {
            null0.add(Tr.t("vorn", "front"));
        }
        if (hinten < 0.05) {
            null0.add(Tr.t("hinten", "rear"));
        }
        if (null0.isEmpty()) {
            return "";
        }
        return Tr.t("Offset 0 kann es nicht geben: Lok " + lok + ", Offset " + String.join(" und ", null0) + " ist 0. "
                        + "Zwischen Zugspitze und der ersten Achse, die der Rückmelder erkennt, liegt immer ein Stück "
                        + "Lok. Den Abstand in iTrain bei der Lok unter „Rückmeldung“ eintragen, sonst hält der Zug "
                        + "zu spät.",
                "An offset of 0 is not possible: loco " + lok + ", " + String.join(" and ", null0) + " offset is 0. "
                        + "There is always part of the loco between the front of the train and the first axle the "
                        + "feedback detects. Enter the distance for the loco under “Feedback” in iTrain, otherwise "
                        + "the train stops too late.");
    }

    private static Slider slider(double min, double max, double wert) {
        Slider s = new Slider(min, max, Math.max(min, Math.min(max, wert)));
        s.setMaxWidth(Double.MAX_VALUE);
        s.setMajorTickUnit(1);
        s.setMinorTickCount(0);
        s.setSnapToTicks(true);
        s.setBlockIncrement(1);
        return s;
    }

    /** Regler in Schritten von 0,1 cm. */
    private static Slider feinSlider(double min, double max, double wert) {
        Slider s = new Slider(min, max, Math.max(min, Math.min(max, wert)));
        s.setMaxWidth(Double.MAX_VALUE);
        s.setMajorTickUnit(0.1);
        s.setMinorTickCount(0);
        s.setSnapToTicks(true);
        s.setBlockIncrement(0.1);
        return s;
    }

    /**
     * Was in iTrain einzutragen wäre, damit die Datei der Einstellung der Regler entspricht, nach dem Ort in iTrain
     * gegliedert (Anwender 12.12.2026): dieser Block, der Vorblock, die Lok.
     */
    /**
     * Eingetragene Stopp-Position geändert? Nicht {@code stopp()} vergleichen: Bei Zügen, die am Bahnsteig halten, ist
     * das der Halt am Bahnsteig; eine empfohlene Stopp-Position ging dadurch verloren (22.12.2026, CS_B3 der
     * Beispielanlage: „Danach: passt“ und „Keine Änderung möglich“).
     */
    static boolean stoppGeaendert(Bremsweg.Fall alt, Bremsweg.Fall neu) {
        return Math.abs(alt.stoppEingetragen() - neu.stoppEingetragen()) > 0.05;
    }

    /**
     * Dieselben Änderungen wie {@link #aenderungen}, als Aufträge für {@link TcdSchreiber}. Was sich nicht in die
     * Datei schreiben lässt (Einstellungen des Programms, Signal vor der Weiche), landet in {@code vonHand}.
     */
    private List<TcdSchreiber.Aenderung> schreibauftraege(Bremsweg.Fall alt, Bremsweg.Fall neu, Bremsweg.Eingabe n,
            String vorblock, double vorHeAlt, double vorHeNeu, double grenzAlt, double grenzNeu,
            List<WeichenWahl> weichen, String vorSignal, Blockplan.Endpunkt vorEnde, List<String> vonHand,
            boolean vorwaerts) {
        Bremsweg.Eingabe a = alt.e();
        List<TcdSchreiber.Aenderung> l = new ArrayList<>();
        String seite = n.nachNext() ? "next" : "prev";
        String richtung = n.nachNext() ? Tr.t("„Nächste“", "“Next”") : Tr.t("„Vorherige“", "“Previous”");
        String imBlock = Tr.t("Block ", "Block ") + n.block() + Tr.t(", Richtung ", ", direction ") + richtung + ": ";
        boolean modusGleich = (a.bremse() == null) == (n.bremse() == null)
                && (a.bremse() == null || (a.bremse() == 0) == (n.bremse() == 0));
        if (!modusGleich || n.bremse() != null && n.bremse() != 0 && Math.abs(alt.bremsbeginn() - neu.bremsbeginn()) > 0.05) {
            l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_POSITION, n.block(), seite, "brake", n.bremse(),
                    imBlock + Tr.t("Bremsposition ", "brake position ") + (n.bremse() == null
                    ? Tr.t("0 nicht aktiviert (dynamisches Bremsen)", "0 not activated (dynamic braking)")
                    : String.format(Locale.GERMANY, "%.1f cm", n.bremse()))
                    + Tr.t(" (bisher ", " (before ") + BlockBericht.bremsposition(a) + ")"));
        }
        if (stoppGeaendert(alt, neu)) {
            double st = n.stopp() == null ? 0 : n.stopp();
            l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_POSITION, n.block(), seite, "stop", st,
                    imBlock + Tr.t("Stopp-Position ", "stop position ") + String.format(Locale.GERMANY, "%.1f cm", st)
                    + Tr.t(" (bisher ", " (before ") + (a.stopp() == null ? "0" : String.format(Locale.GERMANY,
                    "%.1f cm", a.stopp())) + ")"));
        }
        if (Math.abs(grenzAlt - grenzNeu) > 0.05) {
            l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_POSITION, n.block(), seite, "clearance", grenzNeu,
                    imBlock + Tr.t("Grenzzeichen ", "clearance ") + String.format(Locale.GERMANY, "%.1f cm", grenzNeu)
                    + Tr.t(" (bisher ", " (before ") + String.format(Locale.GERMANY, "%.1f cm", grenzAlt) + ")"));
        }
        if (Math.abs(a.vb() - n.vb()) > 0.5) {
            l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_TEMPO, n.block(), seite, "brake",
                    (double) Math.round(n.vb()), imBlock + Tr.t("Geschwindigkeit „Bremse“ ", "speed “brake” ")
                    + Math.round(n.vb()) + " km/h" + Tr.t(" (bisher ", " (before ") + Math.round(a.vb()) + " km/h)"));
        }
        if (Math.abs(vorHeAlt - vorHeNeu) > 0.5) {
            if (vorblock != null && vorEnde != null) {
                l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.BLOCK_TEMPO, vorblock, vorEnde.seite().xml,
                        "expected-stop", (double) Math.round(vorHeNeu), Tr.t("Vorblock ", "Previous block ") + vorblock
                        + ": " + Tr.t("Geschwindigkeit „Halt erwarten“ ", "speed “expect stop” ") + Math.round(vorHeNeu)
                        + " km/h" + Tr.t(" (bisher ", " (before ") + Math.round(vorHeAlt) + " km/h)"));
            } else {
                vonHand.add(Tr.t("„Halt erwarten“ ", "“Expect stop” ") + Math.round(vorHeNeu) + " km/h "
                        + Tr.t("in den Einstellungen von iTrain (gilt für alle Blöcke)",
                        "in the iTrain settings (applies to all blocks)"));
            }
        }
        boolean weicheGeaendert = false;
        for (WeichenWahl w : weichen) {
            if (w.geaendert()) {
                weicheGeaendert = true;
                if (w.angabe.zustand() == null) {
                    vonHand.add(Tr.t("Weiche ", "Turnout ") + w.angabe.weiche() + ": "
                            + Tr.t("Lage unbekannt, Geschwindigkeit von Hand eintragen", "position unknown, enter the "
                            + "speed by hand"));
                    continue;
                }
                l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.WEICHE_TEMPO, w.angabe.weiche(), w.angabe.zustand(),
                        null, w.code() == null ? null : (double) w.code(), Tr.t("Weiche ", "Turnout ")
                        + w.angabe.weiche() + ", " + w.angabe.lageText() + ": " + Bremsweg.WeichenAngabe.codeText(
                        w.code(), w.ermaessigt) + Tr.t(" (bisher ", " (before ") + w.angabe.codeText() + ")"));
            }
        }
        if (weicheGeaendert && vorblock != null) {
            vonHand.add(vorSignal == null || vorSignal.isEmpty()
                    ? Tr.t("Im Vorblock " + vorblock + " ein Signal mit ermäßigtem Zustand einrichten (Handbuch S. 101)",
                    "Set up a signal with a restricted state in the previous block " + vorblock + " (manual p. 101)")
                    : Tr.t("Signal " + vorSignal + " muss den ermäßigten Zustand zeigen können (Handbuch S. 101)",
                    "Signal " + vorSignal + " must be able to show the restricted state (manual p. 101)"));
        }
        String lok = a.zug().lok().name();
        if (Math.abs(a.verzMs() - n.verzMs()) > 0.5) {
            l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.LOK_VERZOEGERUNG, lok, null, null,
                    (double) Math.round(n.verzMs()), Tr.t("Lok ", "Loco ") + lok + ": " + Tr.t("Bremsverzögerung ",
                    "deceleration ") + Math.round(n.verzMs()) + " ms" + Tr.t(" (bisher ", " (before ")
                    + Math.round(a.verzMs()) + " ms; " + Tr.t("gilt in allen Blöcken)", "applies in all blocks)")));
        }
        if (a.schritt() != n.schritt()) {
            l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.LOK_VERZOEGERUNG, lok, null, "step",
                    (double) n.schritt(), Tr.t("Lok ", "Loco ") + lok + ": " + Tr.t("Stufenschrittweite ",
                    "step increment ") + n.schritt() + Tr.t(" (bisher ", " (before ") + a.schritt() + "; "
                    + Tr.t("gilt in allen Blöcken)", "applies in all blocks)")));
        }
        // Reaktionsverzögerung nur für die eingestellte Fahrtrichtung der Lok (forward bzw. backward)
        double reakAlt = a.zug().lok().reaktion(vorwaerts);
        if (Math.abs(reakAlt - n.reaktionMs()) > 0.5) {
            l.add(new TcdSchreiber.Aenderung(TcdSchreiber.Art.LOK_REAKTION, lok, null,
                    vorwaerts ? "forward" : "backward", (double) Math.round(n.reaktionMs()),
                    Tr.t("Lok ", "Loco ") + lok + ": " + Tr.t("Reaktionsverzögerung ", "reaction delay ")
                    + (vorwaerts ? Tr.t("vorwärts ", "forward ") : Tr.t("rückwärts ", "backward "))
                    + Math.round(n.reaktionMs()) + " ms" + Tr.t(" (bisher ", " (before ") + Math.round(reakAlt)
                    + " ms; " + Tr.t("gilt in allen Blöcken)", "applies in all blocks)")));
        }
        return l;
    }

    private String aenderungen(Bremsweg.Fall alt, Bremsweg.Fall neu, Bremsweg.Eingabe n, String vorblock,
                               double vorHeAlt, double vorHeNeu, double grenzAlt, double grenzNeu,
                               List<WeichenWahl> weichen, String vorSignal, Blockplan.Endpunkt vorEnde,
                               boolean vorwaerts) {
        Bremsweg.Eingabe a = alt.e();
        String seite = n.nachNext() ? Tr.t("Richtung „Nächste“", "direction “Next”")
                : Tr.t("Richtung „Vorherige“", "direction “Previous”");
        List<String> block = new ArrayList<>();
        boolean modusGleich = (a.bremse() == null) == (n.bremse() == null)
                && (a.bremse() == null || (a.bremse() == 0) == (n.bremse() == 0));
        if (!modusGleich || n.bremse() != null && n.bremse() != 0 && Math.abs(alt.bremsbeginn() - neu.bremsbeginn()) > 0.05) {
            block.add(Tr.t("Bremsposition: ", "brake position: ") + (n.bremse() == null ? Tr.t("deaktivieren", "deactivate")
                    : n.bremse() == 0 ? Tr.t("aktivieren mit 0", "activate with 0")
                    : String.format(Locale.GERMANY, "%.1f cm", n.bremse())));
        }
        if (stoppGeaendert(alt, neu)) {
            block.add(Tr.t("Stopp-Position: ", "stop position: ") + (n.stopp() == null ? "0"
                    : String.format(Locale.GERMANY, "%.1f cm", n.stopp())));
        }
        if (Math.abs(grenzAlt - grenzNeu) > 0.05) {
            block.add(Tr.t("Grenzzeichen: ", "clearance: ") + String.format(Locale.GERMANY, "%.1f cm", grenzNeu));
        }
        if (Math.abs(a.vb() - n.vb()) > 0.5) {
            block.add(Tr.t("Geschwindigkeiten, Bremse: ", "speeds, brake: ") + Math.round(n.vb()) + " km/h");
        }
        List<String> vor = new ArrayList<>();
        if (Math.abs(vorHeAlt - vorHeNeu) > 0.5) {
            vor.add(Tr.t("Geschwindigkeiten, „Halt erwarten“: ", "speeds, “Expect stop”: ") + Math.round(vorHeNeu)
                    + " km/h");
        }
        List<String> weichenText = new ArrayList<>();
        for (WeichenWahl w : weichen) {
            if (w.geaendert()) {
                weichenText.add(Tr.t("Bei der Weiche ", "For the turnout ") + w.angabe.weiche() + Tr.t(": Länge + "
                        + "Geschwindigkeit, ", ": length + speed, ") + w.angabe.lageText() + ": "
                        + Bremsweg.WeichenAngabe.codeText(w.code(), w.ermaessigt));
            }
        }
        // Weichengeschwindigkeit geändert: das Signal vor der Weiche (Ende des Vorblocks) muss sie anzeigen
        // (Handbuch S. 101: „wirkt sich auf den Signalzustand vor der Weiche aus“; Anwender 12.12.2026)
        if (!weichenText.isEmpty() && vorblock != null && vorEnde != null) {
            String ende = vorEnde.seite() == Blockplan.Seite.NEXT ? Tr.t("„Nächste“", "“Next”")
                    : Tr.t("„Vorherige“", "“Previous”");
            vor.add(vorSignal == null || vorSignal.isEmpty()
                    ? Tr.t("Am Ende " + ende + " ist kein Signal eingetragen: ein Signal mit ermäßigtem Zustand "
                    + "einrichten (z. B. Hp2 / gelb), damit der Zug die Weichengeschwindigkeit schon vor der Weiche "
                    + "einhält (Handbuch S. 101)", "No signal is entered at the end " + ende + ": set up a signal with "
                    + "a restricted state (e.g. Hp2 / yellow) so that the train keeps the turnout speed before the "
                    + "turnout (manual p. 101)")
                    : Tr.t("Signal " + vorSignal + " (Ende " + ende + ") muss den ermäßigten Zustand zeigen können "
                    + "(z. B. Hp2 / gelb); die Weichengeschwindigkeit wirkt auf dieses Signal (Handbuch S. 101)",
                    "Signal " + vorSignal + " (end " + ende + ") must be able to show the restricted state (e.g. "
                    + "Hp2 / yellow); the turnout speed acts on this signal (manual p. 101)"));
        }
        List<String> lok = new ArrayList<>();
        if (Math.abs(a.verzMs() - n.verzMs()) > 0.5) {
            lok.add(Tr.t("Trägheitssimulation, Bremsverzögerung: ", "inertia simulation, deceleration: ")
                    + Math.round(n.verzMs()) + " ms");
        }
        if (Math.abs(a.zug().lok().reaktion(vorwaerts) - n.reaktionMs()) > 0.5) {
            lok.add(Tr.t("Reaktionsverzögerung ", "reaction delay ")
                    + (vorwaerts ? Tr.t("vorwärts: ", "forward: ") : Tr.t("rückwärts: ", "backward: "))
                    + Math.round(n.reaktionMs()) + " ms");
        }
        StringBuilder sb = new StringBuilder();
        if (!block.isEmpty()) {
            sb.append(Tr.t("Im Block ", "In block ")).append(n.block()).append(", ").append(seite).append(":\n");
            block.forEach(x -> sb.append("   ").append(x).append("\n"));
        }
        if (!vor.isEmpty()) {
            sb.append(vorblock == null ? Tr.t("In den Einstellungen des Programms:", "In the program settings:")
                    : Tr.t("Im Vorblock ", "In the previous block ") + vorblock + ":").append("\n");
            vor.forEach(x -> sb.append("   ").append(x).append("\n"));
        }
        weichenText.forEach(x -> sb.append(x).append("\n"));
        if (!lok.isEmpty()) {
            sb.append(Tr.t("Bei der Lok ", "For the loco ")).append(a.zug().lok().name()).append(":\n");
            lok.forEach(x -> sb.append("   ").append(x).append("\n"));
        }
        return sb.isEmpty() ? Tr.t("nichts (Werte der Datei)", "nothing (values of the file)") : sb.toString().stripTrailing();
    }
}
