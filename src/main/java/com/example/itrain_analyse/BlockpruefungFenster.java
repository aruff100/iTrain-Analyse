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
    static final Color HINWEIS = Color.web("#fbe3bd");
    static final Color ANMERKUNG = Color.web("#cfe2f7");
    static final Color FEHLER = Color.web("#f5cccc");

    private final Bremsweg.Ergebnis erg;
    private final Vorpruefung.Ergebnis kurz;
    private final String layout;
    private final Stage stage = new Stage();
    private final List<BlockplanAnsicht> ansichten = new ArrayList<>();
    private final Map<String, BlockFenster> offen = new LinkedHashMap<>();
    private final Set<String> defekt = new HashSet<>();
    private String gewaehlt;

    private BlockpruefungFenster(Bremsweg.Ergebnis erg, Vorpruefung.Ergebnis kurz, String layout) {
        this.erg = erg;
        this.kurz = kurz;
        this.layout = layout;
        defekteBloecke();
    }

    static void zeige(Window owner, java.nio.file.Path tcd, Vorpruefung.Ergebnis kurz, String layout)
            throws java.io.IOException {
        Anlage a = Anlage.lies(tcd);
        new BlockpruefungFenster(Bremsweg.analysiere(XmlNode.aus(a.wurzel)), kurz, layout).aufbauen(owner);
    }

    /**
     * Blöcke, die so nicht funktionieren: in einem Fehler der Kurzprüfung genannt (erste Tabellenspalte oder Text)
     * oder der Halt aus der Bremsgeschwindigkeit passt nicht (Hinweis „Bremsweg bis zum Halt zu kurz“).
     */
    private void defekteBloecke() {
        Set<String> namen = erg.plan().bloecke().keySet();
        if (kurz != null) {
            for (Vorpruefung.Befund bf : kurz.befunde()) {
                if (bf.art() != Vorpruefung.Art.FEHLER) {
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
                    }
                }
            }
        }
        for (List<Bremsweg.Richtung> rl : erg.bloecke().values()) {
            for (Bremsweg.Richtung r : rl) {
                Bremsweg.Fall f = r.schlechtester();
                if (f != null && f.art() == Vorpruefung.Art.HINWEIS && f.grund() == Bremsweg.Grund.STOPP) {
                    defekt.add(r.block());
                }
            }
        }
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
        TabPane tabs = new TabPane();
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
            ansichten.add(an);
            tabs.getTabs().add(new Tab(bilder.get(i), an.getView()));
        }
        if (bilder.isEmpty()) {
            BlockplanAnsicht an = new BlockplanAnsicht(plan, "", true, this::farbe, () -> gewaehlt, ev);
            an.setDefekt(defekt::contains);
            ansichten.add(an);
            tabs.getTabs().add(new Tab(Tr.t("Blöcke", "Blocks"), an.getView()));
        }
        Button plus = Oberflaeche.farbe(new Button("+"), Oberflaeche.BLAU);
        plus.setOnAction(e -> ansichten.forEach(a -> a.zoom(1.2)));
        Button minus = Oberflaeche.farbe(new Button("−"), Oberflaeche.BLAU);
        minus.setOnAction(e -> ansichten.forEach(a -> a.zoom(1 / 1.2)));
        Rectangle rot = new Rectangle(18, 12, Color.WHITE);
        rot.setStroke(Color.web("#d32f2f"));
        rot.setStrokeWidth(3);
        HBox rotLegende = new HBox(5, rot, new Label(Tr.t("funktioniert so nicht", "does not work like this")));
        rotLegende.setAlignment(Pos.CENTER_LEFT);
        Region luecke = new Region();
        HBox.setHgrow(luecke, Priority.ALWAYS);
        HBox legende = new HBox(14, rotLegende, legende(OK, Tr.t("Bremsweg passt", "braking distance fits")),
                legende(ANMERKUNG, Tr.t("knapp oder nur Trägheit", "tight or inertia only")),
                legende(HINWEIS, Tr.t("Halt zu kurz", "stop too short")),
                legende(null, Tr.t("nicht gerechnet", "not calculated")), luecke, minus, plus);
        legende.setAlignment(Pos.CENTER_LEFT);
        Label kopf = new Label(Tr.t("Verkehrsleitung", "Traffic control") + ": " + layout + "  (1:"
                + String.format(Locale.GERMANY, "%.0f", erg.massstab()) + ")");
        kopf.setFont(Font.font(null, FontWeight.BOLD, 16));
        Label anleitung = new Label(Tr.t("Block anklicken: Er öffnet sich in einem eigenen Fenster. Mehrere Blöcke "
                + "lassen sich nebeneinander öffnen. Rot umrandete Blöcke funktionieren so nicht (" + defekt.size()
                + ").", "Click a block: it opens in its own window. Several blocks can be opened side by side. "
                + "Blocks with a red border do not work like this (" + defekt.size() + ")."));
        anleitung.setWrapText(true);
        Button schliessen = Oberflaeche.farbe(new Button(I18n.t("knopf.fertig")), Oberflaeche.ROSA);
        schliessen.setOnAction(e -> stage.close());
        Region l2 = new Region();
        HBox.setHgrow(l2, Priority.ALWAYS);
        HBox knoepfe = new HBox(8, l2, schliessen);
        VBox root = new VBox(6, kopf, anleitung, legende, tabs, knoepfe);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        root.setPadding(new Insets(10));
        // Ohne Besitzer-Fenster, damit sich Verkehrsleitung, Block- und Was-wäre-wenn-Fenster frei anordnen lassen
        // (Anwender 12.12.2026); schließt die Verkehrsleitung, schließen auch ihre Blockfenster.
        stage.setTitle(Tr.t("Verkehrsleitung", "Traffic control") + " – " + layout);
        Scene sc = new Scene(root, 1200, 760);
        Farben.anwenden(sc);
        stage.setScene(sc);
        Fensterlage.merken(stage, "verkehrsleitung");
        stage.setOnHidden(e -> new ArrayList<>(offen.values()).forEach(f -> f.stage.close()));
        stage.show();
    }

    private static HBox legende(Color c, String text) {
        Rectangle r = new Rectangle(18, 12, c == null ? Color.WHITE : c);
        r.setStroke(Color.web("#4b5563"));
        HBox h = new HBox(5, r, new Label(text));
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    private void oeffneBlock(String name) {
        gewaehlt = name;
        ansichten.forEach(BlockplanAnsicht::neuZeichnen);
        BlockFenster f = offen.get(name);
        if (f != null) {
            f.stage.toFront();
            return;
        }
        Block b = erg.plan().block(name);
        if (b == null) {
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
        /** Aktuelle Rechnung je Richtung (0 = nach next, 1 = nach prev) mit den Werten der Regler. */
        final Bremsweg.Fall[] aktuell = new Bremsweg.Fall[2];
        final Bremsweg.Fall[] original = new Bremsweg.Fall[2];
        WasWaereWenn waswaere;

        BlockFenster(Block b) {
            this.b = b;
            this.name = b.name;
            for (Bremsweg.Richtung r : erg.richtungen(name)) {
                int i = r.nachNext() ? 0 : 1;
                aktuell[i] = r.schlechtester();
                original[i] = aktuell[i];
            }
        }

        void zeigen(int nr) {
            Label titel = new Label(name + (b.laenge <= 0 ? "" : String.format(Locale.GERMANY, "  –  %.1f cm",
                    b.laenge)) + (defekt.contains(name) ? "  –  " + Tr.t("funktioniert so nicht", "does not work like this")
                    : ""));
            titel.setFont(Font.font(null, FontWeight.BOLD, 14));
            if (defekt.contains(name)) {
                titel.setTextFill(Color.web("#c62828"));
            }
            text.setEditable(false);
            text.setWrapText(true);
            text.setPrefRowCount(8);
            Button was = Oberflaeche.farbe(new Button("⚙  " + Tr.t("Was wäre wenn", "What if")), Oberflaeche.ORANGE);
            was.setOnAction(e -> {
                if (waswaere == null) {
                    waswaere = new WasWaereWenn(this);
                }
                waswaere.zeigen();
            });
            Button zu = Oberflaeche.farbe(new Button(I18n.t("knopf.fertig")), Oberflaeche.ROSA);
            zu.setOnAction(e -> stage.close());
            Region l = new Region();
            HBox.setHgrow(l, Priority.ALWAYS);
            HBox knoepfe = new HBox(8, was, l, zu);
            VBox root = new VBox(6, titel, new ScrollPane(canvas), text, knoepfe);
            VBox.setVgrow(text, Priority.ALWAYS);
            root.setPadding(new Insets(10));
            Scene sc = new Scene(root, BlockAnzeiger.BREITE + 40, BlockAnzeiger.HOEHE + 260);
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
            stage.show();
        }

        void aktualisieren() {
            BlockAnzeiger.zeichnen(canvas.getGraphicsContext2D(), b, aktuell[0], aktuell[1]);
            text.setText(befundeText(this));
        }
    }

    /** Befunde der Kurzprüfung, die diesen Block nennen, und die Rechnung je Richtung. */
    private String befundeText(BlockFenster f) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 2; i++) {
            if (f.aktuell[i] == null) {
                continue;
            }
            sb.append(i == 0 ? Tr.t("Fahrt nach „Nächste“", "Travel to “Next”") : Tr.t("Fahrt nach „Vorherige“",
                    "Travel to “Previous”")).append(": ").append(rechnung(f.aktuell[i])).append("\n");
        }
        if (erg.richtungen(f.name).isEmpty()) {
            sb.append(Tr.t("Für diesen Block wurde kein Bremsweg gerechnet (keine Länge, kein Nachbar an der "
                    + "Einfahrt oder kein Zug mit Geschwindigkeitsprofil).", "No braking distance was calculated for "
                    + "this block (no length, no neighbour at the entry or no train with speed profile).")).append("\n");
        }
        if (kurz != null) {
            List<String> treffer = new ArrayList<>();
            int nr = 0;
            for (Vorpruefung.Befund bf : kurz.befunde()) {
                nr++;
                boolean nennt = enthaelt(bf.text(), f.name);
                if (!nennt && bf.tabelle() != null) {
                    for (List<String> z : bf.tabelle().zeilen()) {
                        if (!z.isEmpty() && (z.get(0).equals(f.name) || z.stream().anyMatch(x -> enthaelt(x, f.name)))) {
                            nennt = true;
                            break;
                        }
                    }
                }
                if (nennt) {
                    treffer.add((bf.art() == Vorpruefung.Art.FEHLER ? "‼ " : "• ") + Tr.t("Nr. ", "No. ") + nr + " "
                            + Vorpruefung.art(bf.art(), Tr.deutsch()) + ": " + bf.titel());
                }
            }
            sb.append("\n").append(Tr.t("Befunde der Kurzprüfung zu diesem Block:", "Findings of the quick check for "
                    + "this block:")).append("\n");
            sb.append(treffer.isEmpty() ? Tr.t("keine", "none") : String.join("\n", treffer));
        }
        return sb.toString();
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

    private static String cm(double v) {
        return String.format(Locale.GERMANY, "%.1f cm", v);
    }

    private String rechnung(Bremsweg.Fall f) {
        String urteil = f.art() == null ? Tr.t("passt", "fits")
                : f.grund() == Bremsweg.Grund.STOPP ? Tr.t("Halt zu kurz", "stop too short")
                : Tr.t("Trägheit reicht nicht", "inertia not sufficient");
        return Tr.t("Zug " + f.e().zug().name() + ", Einfahrt " + String.format(Locale.GERMANY, "%.0f", f.e().v())
                        + " km/h (" + f.e().vQuelle() + "), Platz " + cm(f.platz()) + ", Halt " + cm(f.bedarfStopp())
                        + ", Einfahrt mit Trägheit " + cm(f.bedarf()) + " → " + urteil,
                "train " + f.e().zug().name() + ", entry " + String.format(Locale.GERMANY, "%.0f", f.e().v())
                        + " km/h (" + f.e().vQuelle() + "), space " + cm(f.platz()) + ", stop " + cm(f.bedarfStopp())
                        + ", entry with inertia " + cm(f.bedarf()) + " → " + urteil);
    }

    // --- Was wäre wenn ---------------------------------------------------------------------------------------------

    private final class WasWaereWenn {
        final BlockFenster block;
        final Stage stage = new Stage();
        final VBox inhalt = new VBox(8);
        int richtungIndex = 0;
        /** Fahrtrichtung der Lok: true = vorwärts (Offset vorn), false = rückwärts (Offset hinten). */
        boolean vorwaerts = true;

        WasWaereWenn(BlockFenster block) {
            this.block = block;
            richtungIndex = block.aktuell[0] != null || block.aktuell[1] == null ? 0 : 1;
            inhalt.setPadding(new Insets(10));
            ScrollPane sp = new ScrollPane(inhalt);
            sp.setFitToWidth(true);
            Scene sc = new Scene(sp, 400, 820);
            Farben.anwenden(sc);
            stage.setScene(sc);
            // Kein Besitzer-Fenster: Das Fenster lässt sich unabhängig vom Blockfenster und der Verkehrsleitung
            // verschieben und bleibt nicht davor kleben (Anwender 12.12.2026).
            stage.setTitle(Tr.t("Was wäre wenn", "What if") + " – " + block.name);
            if (!Fensterlage.merken(stage, "waswaere")) {
                stage.setX(block.stage.getX() + block.stage.getWidth() + 8);
                stage.setY(block.stage.getY());
            }
            stage.setOnHidden(e -> block.waswaere = null);
        }

        void zeigen() {
            reglerAufbauen();
            stage.show();
            stage.toFront();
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
                return Tr.t("An der Einfahrt dieser Richtung liegt kein Nachbarblock (Stumpfgleis oder Blockende ohne "
                        + "Verbindung). In dieser Richtung fährt kein Zug in den Block ein, deshalb gibt es nichts zu "
                        + "rechnen.", "There is no neighbouring block at the entry of this direction (dead end or "
                        + "block end without connection). No train enters the block in this direction, so there is "
                        + "nothing to calculate.");
            }
            return Tr.t("Für diese Richtung gibt es keinen Zug mit Geschwindigkeitsprofil und Bremsverzögerung.",
                    "There is no train with speed profile and deceleration for this direction.");
        }

        void reglerAufbauen() {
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
                    javafx.application.Platform.runLater(this::reglerAufbauen);
                }
            });
            GridPane g = new GridPane();
            g.setHgap(6);
            g.setVgap(4);
            int z = 0;
            g.addRow(z++, new Label(Tr.t("Richtung", "Direction")), richtung);
            GridPane.setHgrow(richtung, Priority.ALWAYS);
            inhalt.getChildren().add(g);
            if (block.aktuell[richtungIndex] == null) {
                Label grund = new Label(ohneRechnung(richtungIndex));
                grund.setWrapText(true);
                inhalt.getChildren().add(grund);
                return;
            }
            Bremsweg.Fall f0 = block.aktuell[richtungIndex];
            Bremsweg.Eingabe e0 = f0.e();
            Bremsweg.Richtung rr = erg.richtungen(block.name).stream()
                    .filter(r -> r.nachNext() == (richtungIndex == 0)).findFirst().orElse(null);
            ComboBox<String> zug = new ComboBox<>();
            if (rr != null) {
                rr.faelle().forEach(x -> zug.getItems().add(x.e().zug().name()));
            }
            zug.setValue(e0.zug().name());
            zug.setMaxWidth(Double.MAX_VALUE);
            ComboBox<String> lokRichtung = new ComboBox<>();
            lokRichtung.getItems().addAll(Tr.t("vorwärts (Offset vorn)", "forward (front offset)"),
                    Tr.t("rückwärts (Offset hinten)", "backward (rear offset)"));
            lokRichtung.getSelectionModel().select(vorwaerts ? 0 : 1);
            lokRichtung.setMaxWidth(Double.MAX_VALUE);

            double l = e0.laenge();
            ComboBox<String> modus = new ComboBox<>();
            modus.getItems().addAll(Tr.t("deaktiviert", "deactivated"), "0", Tr.t("Wert", "value"));
            modus.getSelectionModel().select(e0.bremse() == null ? 0 : e0.bremse() == 0 ? 1 : 2);
            double bwert = e0.bremse() == null || e0.bremse() == 0 ? l / 2 : e0.bremse() > 0 ? e0.bremse() : l + e0.bremse();
            Slider bremse = slider(0, l, bwert);
            double stoppVor = e0.stopp() == null || e0.stopp() == 0 ? 0 : e0.stopp() < 0 ? -e0.stopp() : l - e0.stopp();
            Slider stopp = slider(0, Math.max(1, l), stoppVor);
            Slider v = slider(5, Math.max(160, e0.v()), e0.v());
            Slider vb = slider(5, Math.max(60, e0.vb()), e0.vb());
            Slider verz = slider(50, Math.max(2000, e0.verzMs()), e0.verzMs());
            Slider reak = slider(0, Math.max(2000, e0.reaktionMs()), e0.reaktionMs());
            Bremsweg.Lok lok0 = e0.zug().lok();
            Slider offVorn = feinSlider(0, Math.max(15, lok0.offsetVorn() * 2), lok0.offsetVorn());
            Slider offHinten = feinSlider(0, Math.max(15, lok0.offsetHinten() * 2), lok0.offsetHinten());

            g.addRow(z++, new Label(Tr.t("Zug", "Train")), zug);
            g.addRow(z++, new Label(Tr.t("Lok fährt", "Loco runs")), lokRichtung);
            g.addRow(z++, new Label(Tr.t("Bremsposition", "Brake position")), modus);
            Label lBremse = new Label();
            Label lStopp = new Label();
            Label lV = new Label();
            Label lVb = new Label();
            Label lVerz = new Label();
            Label lReak = new Label();
            Label lOffV = new Label();
            Label lOffH = new Label();
            Label offsetFehler = new Label();
            offsetFehler.setWrapText(true);
            offsetFehler.setTextFill(Color.web("#c62828"));
            offsetFehler.setFont(Font.font(null, FontWeight.BOLD, 12));
            VBox schieber = new VBox(2, lBremse, bremse, lStopp, stopp, lV, v, lVb, vb, lVerz, verz, lReak, reak,
                    lOffV, offVorn, lOffH, offHinten, offsetFehler);
            Label ergebnis = new Label();
            ergebnis.setWrapText(true);
            ergebnis.setFont(Font.font(null, FontWeight.BOLD, 12));
            Label aendern = new Label();
            aendern.setWrapText(true);
            Button zurueck = Oberflaeche.farbe(new Button(Tr.t("Zurücksetzen", "Reset")), Oberflaeche.ORANGE);
            zurueck.setOnAction(e -> {
                block.aktuell[0] = block.original[0];
                block.aktuell[1] = block.original[1];
                vorwaerts = true;
                reglerAufbauen();
                block.aktualisieren();
            });
            inhalt.getChildren().addAll(schieber, ergebnis, new Label(Tr.t("In iTrain ändern:", "Change in iTrain:")),
                    aendern, zurueck);

            boolean[] still = {false};
            Runnable rechnen = () -> {
                if (still[0]) {
                    return;
                }
                Bremsweg.Fall basis = basis(rr, f0, zug.getValue());
                Bremsweg.Eingabe b = basis.e();
                vorwaerts = lokRichtung.getSelectionModel().getSelectedIndex() != 1;
                int m = modus.getSelectionModel().getSelectedIndex();
                Double neuBremse = m == 0 ? null : m == 1 ? 0.0 : Math.max(0.1, bremse.getValue());
                double sv = stopp.getValue();
                Double neuStopp = sv < 0.05 ? null : -sv;
                double off = vorwaerts ? offVorn.getValue() : offHinten.getValue();
                Bremsweg.Eingabe n = new Bremsweg.Eingabe(b.block(), b.nachNext(), b.laenge(), b.ein(), neuBremse,
                        neuStopp, v.getValue(), b.vQuelle(), b.vorblock(), vb.getValue(), b.letzterMelder(), b.zug(),
                        verz.getValue(), b.schritt(), reak.getValue(), off, b.massstab());
                Bremsweg.Fall f = Bremsweg.rechne(n, b.zug().routenBloecke().contains(b.block()));
                block.aktuell[richtungIndex] = f;
                bremse.setDisable(m != 2);
                lBremse.setText(Tr.t("Bremsbeginn", "Brake start") + " " + cm(bremse.getValue()));
                lStopp.setText(Tr.t("Stopp vor dem Ende", "Stop before end") + " " + cm(sv));
                lV.setText(Tr.t("„Halt erwarten“", "“Expect stop”") + String.format(Locale.GERMANY, " %.0f km/h", v.getValue()));
                lVb.setText(Tr.t("Bremsgeschwindigkeit", "Brake speed") + String.format(Locale.GERMANY, " %.0f km/h",
                        vb.getValue()));
                lVerz.setText(Tr.t("Bremsverzögerung", "Deceleration") + String.format(Locale.GERMANY, " %.0f ms / %d",
                        verz.getValue(), b.schritt()));
                lReak.setText(Tr.t("Reaktionsverzögerung", "Reaction delay") + String.format(Locale.GERMANY, " %.0f ms",
                        reak.getValue()));
                lOffV.setText(Tr.t("Offset vorn (Fahrt vorwärts)", "Front offset (forward)") + " " + cm(offVorn.getValue())
                        + (vorwaerts ? "  ◀" : ""));
                lOffH.setText(Tr.t("Offset hinten (Fahrt rückwärts)", "Rear offset (backward)") + " "
                        + cm(offHinten.getValue()) + (vorwaerts ? "" : "  ◀"));
                offsetFehler.setText(offsetText(b.zug().lok().name(), offVorn.getValue(), offHinten.getValue()));
                offsetFehler.setVisible(!offsetFehler.getText().isEmpty());
                offsetFehler.setManaged(offsetFehler.isVisible());
                ergebnis.setText(rechnung(f));
                ergebnis.setTextFill(f.art() == null ? Color.web("#2f7d32") : f.grund() == Bremsweg.Grund.STOPP
                        ? Color.web("#c0392b") : Color.web("#b26a00"));
                aendern.setText(aenderungen(basis, f, n, offVorn.getValue(), offHinten.getValue()));
                block.aktualisieren();
            };
            zug.setOnAction(e -> {
                Bremsweg.Fall basis = basis(rr, f0, zug.getValue());
                Bremsweg.Lok lk = basis.e().zug().lok();
                still[0] = true;
                v.setValue(basis.e().v());
                verz.setValue(basis.e().verzMs());
                reak.setValue(basis.e().reaktionMs());
                offVorn.setMax(Math.max(15, lk.offsetVorn() * 2));
                offVorn.setValue(lk.offsetVorn());
                offHinten.setMax(Math.max(15, lk.offsetHinten() * 2));
                offHinten.setValue(lk.offsetHinten());
                still[0] = false;
                rechnen.run();
            });
            modus.setOnAction(e -> rechnen.run());
            lokRichtung.setOnAction(e -> rechnen.run());
            for (Slider s : List.of(bremse, stopp, v, vb, verz, reak, offVorn, offHinten)) {
                s.valueProperty().addListener((o, a, n) -> rechnen.run());
            }
            rechnen.run();
        }
    }

    private static Bremsweg.Fall basis(Bremsweg.Richtung rr, Bremsweg.Fall f0, String zug) {
        return rr == null ? f0 : rr.faelle().stream().filter(x -> x.e().zug().name().equals(zug)).findFirst()
                .orElse(f0);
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

    /** Regler in Schritten von 0,1 (für den Offset in cm). */
    private static Slider feinSlider(double min, double max, double wert) {
        Slider s = new Slider(min, max, Math.max(min, Math.min(max, wert)));
        s.setMaxWidth(Double.MAX_VALUE);
        s.setMajorTickUnit(0.1);
        s.setMinorTickCount(0);
        s.setSnapToTicks(true);
        s.setBlockIncrement(0.1);
        return s;
    }

    /** Was in iTrain einzutragen wäre, damit die Datei der Einstellung der Regler entspricht. */
    private String aenderungen(Bremsweg.Fall alt, Bremsweg.Fall neu, Bremsweg.Eingabe n, double offVorn,
                               double offHinten) {
        List<String> l = new ArrayList<>();
        Bremsweg.Eingabe a = alt.e();
        String seite = n.nachNext() ? Tr.t("Richtung „Nächste“", "direction “Next”")
                : Tr.t("Richtung „Vorherige“", "direction “Previous”");
        boolean modusGleich = (a.bremse() == null) == (n.bremse() == null)
                && (a.bremse() == null || (a.bremse() == 0) == (n.bremse() == 0));
        if (!modusGleich || n.bremse() != null && n.bremse() != 0 && Math.abs(alt.bremsbeginn() - neu.bremsbeginn()) > 0.05) {
            l.add(Tr.t("Block " + n.block() + ", " + seite + ", Bremsposition: ", "Block " + n.block() + ", " + seite
                    + ", brake position: ") + (n.bremse() == null ? Tr.t("deaktivieren", "deactivate")
                    : String.format(Locale.GERMANY, "%.1f cm", n.bremse())));
        }
        if (Math.abs(alt.stopp() - neu.stopp()) > 0.05) {
            l.add(Tr.t("Block " + n.block() + ", " + seite + ", Stopp-Position: ", "Block " + n.block() + ", " + seite
                    + ", stop position: ") + (n.stopp() == null ? "0" : String.format(Locale.GERMANY, "%.1f cm",
                    n.stopp())));
        }
        if (Math.abs(a.v() - n.v()) > 0.5) {
            l.add(a.vorblock() == null ? Tr.t("„Halt erwarten“: ", "“Expect stop”: ") + Math.round(n.v()) + " km/h"
                    : Tr.t("Block " + a.vorblock() + ", „Halt erwarten“: ", "Block " + a.vorblock()
                    + ", “Expect stop”: ") + Math.round(n.v()) + " km/h");
        }
        if (Math.abs(a.vb() - n.vb()) > 0.5) {
            l.add(Tr.t("Block " + n.block() + ", Bremsgeschwindigkeit: ", "Block " + n.block() + ", brake speed: ")
                    + Math.round(n.vb()) + " km/h");
        }
        if (Math.abs(a.verzMs() - n.verzMs()) > 0.5) {
            l.add(Tr.t("Lok " + a.zug().lok().name() + ", Trägheit Bremsen: ", "Loco " + a.zug().lok().name()
                    + ", braking inertia: ") + Math.round(n.verzMs()) + " ms");
        }
        if (Math.abs(a.reaktionMs() - n.reaktionMs()) > 0.5) {
            l.add(Tr.t("Lok " + a.zug().lok().name() + ", Reaktionsverzögerung: ", "Loco " + a.zug().lok().name()
                    + ", reaction delay: ") + Math.round(n.reaktionMs()) + " ms");
        }
        Bremsweg.Lok lk = a.zug().lok();
        if (Math.abs(lk.offsetVorn() - offVorn) > 0.05) {
            l.add(Tr.t("Lok " + lk.name() + ", Rückmeldung, Offset vorn: ", "Loco " + lk.name()
                    + ", feedback, front offset: ") + String.format(Locale.GERMANY, "%.1f cm", offVorn));
        }
        if (Math.abs(lk.offsetHinten() - offHinten) > 0.05) {
            l.add(Tr.t("Lok " + lk.name() + ", Rückmeldung, Offset hinten: ", "Loco " + lk.name()
                    + ", feedback, rear offset: ") + String.format(Locale.GERMANY, "%.1f cm", offHinten));
        }
        return l.isEmpty() ? Tr.t("nichts (Werte der Datei)", "nothing (values of the file)") : String.join("\n", l);
    }
}
