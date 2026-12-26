package com.example.itrain_analyse;

import com.example.itrain_analyse.Blockplan.Block;
import com.example.itrain_analyse.Blockplan.Endpunkt;
import com.example.itrain_analyse.Blockplan.Lage;
import com.example.itrain_analyse.Blockplan.Seite;
import com.example.itrain_analyse.Blockplan.Verbindung;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseButton;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.transform.Scale;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Zeichnet ein Gleisbild der Anlage als Blockplan: die Strecke jedes Blocks wie im iTrain-Gleisbild
 * (dünne Linie), darüber das Blocksymbol als umrandeter Kasten mit Namen, an beiden Blockenden ein
 * Anschlusspunkt (Konnektor) und Verbindungen über die Weichen. Übernommen aus iTrain-Automatik
 * (Anwender 11.12.2026); hier färbt die Visuelle Blockprüfung jeden Block nach seinem Befund, ein Klick wählt ihn.
 */
public final class BlockplanAnsicht {

    /** Rückmeldungen an das Hauptfenster. */
    public interface Ereignisse {
        void klick(String block);

        void kontext(String block, Node quelle, double screenX, double screenY);
    }


    private static final double ZELLE = 24;
    private static final double RAND = 40;
    private static final double KASTEN_HOEHE = 20;

    private final Blockplan plan;
    private final String gleisbild;
    private final boolean mitBloeckenOhneLage;
    /** Füllfarbe je Block (Befund) oder null für die Grundfarbe. */
    private final java.util.function.Function<String, Color> farbe;
    /** Gewählter Block (kräftig umrandet) oder null. */
    private final Supplier<String> gewaehlt;
    /** Blöcke, die so nicht funktionieren: zusätzliche rote Umrandung (Anwender 12.12.2026). */
    private java.util.function.Predicate<String> defekt = n -> false;

    /**
     * Farbe je Block und Fahrtrichtung (Index wie positionen: 0 = nach „Vorherige“, 1 = nach „Nächste“) für das
     * Dreieck am jeweiligen Ende (Anwender 12.12.2026); null = kein Dreieck. Ist sie gesetzt, entfällt die rote
     * Umrandung.
     */
    private java.util.function.BiFunction<String, Integer, Color> richtungsFarbe;

    public void setRichtungsFarbe(java.util.function.BiFunction<String, Integer, Color> f) {
        this.richtungsFarbe = f;
        neuZeichnen();   // sonst bleibt die erste Zeichnung (rote Umrandung) bis zum nächsten Zoom stehen
    }

    /** Zusatz im Tooltip der Dreiecke eines Blocks, z. B. der Grund für Rot; null = kein Zusatz (Uwe, 23.12.2026). */
    private java.util.function.Function<String, String> richtungsGrund = n -> null;

    public void setRichtungsGrund(java.util.function.Function<String, String> f) {
        this.richtungsGrund = f == null ? n -> null : f;
    }

    /** Blöcke mit übernommenen Änderungen: grüner Haken über dem Kasten (Anwender 16.12.2026). */
    private java.util.function.Predicate<String> bearbeitet = n -> false;

    public void setBearbeitet(java.util.function.Predicate<String> bearbeitet) {
        this.bearbeitet = bearbeitet == null ? n -> false : bearbeitet;
        neuZeichnen();
    }

    /**
     * Maximale Zuglänge je Block in cm (null = keine Angabe); gezeichnet als Maßlinie mit Zahl über dem Kasten
     * (Anwender 20.12.2026).
     */
    private java.util.function.Function<String, Double> masslinie;

    public void setMasslinie(java.util.function.Function<String, Double> f) {
        this.masslinie = f;
        neuZeichnen();
    }

    /** Länge des gewählten Zuges in cm; null = kein bestimmter Zug gewählt oder Länge unbekannt. */
    private java.util.function.Supplier<Double> gewaehlteZuglaenge = () -> null;

    public void setGewaehlteZuglaenge(java.util.function.Supplier<Double> s) {
        gewaehlteZuglaenge = s;
    }

    /** Ist der gewählte Zug länger als die nutzbare Länge des Blocks (Anwender 22.12.2026: Maß dann rot)? */
    private boolean zugZuLang(Double nutzbar) {
        Double z = gewaehlteZuglaenge.get();
        return z != null && nutzbar != null && !nutzbar.isNaN() && z > nutzbar + 0.05;
    }

    /** Tooltip der Maßangabe; bei zu langem Zug mit Erklärung. */
    private String massTooltip(double nutzbar) {
        String t = Tr.tr("Maximale Zuglänge (Grenzzeichen bis Halt)")
                + String.format(Locale.GERMANY, ": %.0f cm", nutzbar);
        if (zugZuLang(nutzbar)) {
            t += "\n" + String.format(Locale.GERMANY, Tr.t("Rot: Der gewählte Zug ist mit %.0f cm länger. Er darf hier "
                    + "halten, gibt aber die Weiche vor dem Block erst bei der Ausfahrt frei.", "Red: the selected "
                    + "train is longer (%.0f cm). It may stop here but releases the turnout before the block only when "
                    + "it leaves."), gewaehlteZuglaenge.get());
        }
        return t;
    }

    /** Maßlinien ein-/ausblenden (Knopf „Maße“, Uwe 22.12.2026). */
    private boolean masseZeigen = true;

    public void setMasseZeigen(boolean an) {
        if (masseZeigen != an) {
            masseZeigen = an;
            neuZeichnen();
        }
    }

    /** Gezeichnete Maßangaben je Block; nach dem Zeichnen entfallen die, die einen anderen Block überdecken. */
    private final List<Mass> masse = new ArrayList<>();
    /** Beschriftung je Block, damit die Zuglänge im Kasten daneben passt. */
    private final Map<String, Text> namen = new HashMap<>();

    /** Hervorgehobener Block (Maus über einem Abschnitt der Empfehlungsliste, Anwender 20.12.2026) oder null. */
    private String hervor;
    private Rectangle hervorRahmen;

    /** Hebt einen Block hervor, ohne den Plan neu zu zeichnen; null nimmt die Hervorhebung zurück. */
    public void hervorheben(String block) {
        hervor = block;
        if (hervorRahmen != null) {
            flaeche.getChildren().remove(hervorRahmen);
            hervorRahmen = null;
        }
        double[] k = block == null ? null : kaesten.get(block);
        if (k == null) {
            return;
        }
        hervorRahmen = new Rectangle(k[0] - 6, k[1] - 6, k[2] + 12, k[3] + 12);
        hervorRahmen.setArcWidth(14);
        hervorRahmen.setArcHeight(14);
        hervorRahmen.setFill(Color.web("#ff9800", 0.18));
        hervorRahmen.setStroke(Color.web("#ff6f00"));
        hervorRahmen.setStrokeWidth(4);
        hervorRahmen.setEffect(new javafx.scene.effect.DropShadow(12, Color.web("#ff9800")));
        hervorRahmen.setMouseTransparent(true);
        flaeche.getChildren().add(hervorRahmen);
    }

    /** Liegt der Block in diesem Gleisbild? */
    public boolean zeigt(String block) {
        return kaesten.containsKey(block);
    }

    public void setDefekt(java.util.function.Predicate<String> defekt) {
        this.defekt = defekt == null ? n -> false : defekt;
        neuZeichnen();
    }
    private final Ereignisse ereignisse;

    private final Pane flaeche = new Pane();
    private final Group zoomGruppe = new Group(flaeche);
    private final Scale scale = new Scale(1, 1, 0, 0);
    private final ScrollPane scroll = new ScrollPane(new Group(zoomGruppe));
    /** Kasten-Grenzen je Block (für die Rahmen der Automatiken). */
    private final Map<String, double[]> kaesten = new HashMap<>();

    public BlockplanAnsicht(Blockplan plan, String gleisbild, boolean mitBloeckenOhneLage,
                            java.util.function.Function<String, Color> farbe, Supplier<String> gewaehlt,
                            Ereignisse ereignisse) {
        this.plan = plan;
        this.gleisbild = gleisbild;
        this.mitBloeckenOhneLage = mitBloeckenOhneLage;
        this.farbe = farbe;
        this.gewaehlt = gewaehlt;
        this.ereignisse = ereignisse;
        zoomGruppe.getTransforms().add(scale);
        scroll.setPannable(true);
        scroll.addEventFilter(ScrollEvent.SCROLL, e -> {
            if (e.isControlDown()) {
                zoom(e.getDeltaY() > 0 ? 1.15 : 1 / 1.15);
                e.consume();
            }
        });
        neuZeichnen();
        // Anwender 20.12.2026: beim Öffnen den ganzen Gleisplan eingepasst zeigen (einmal, sobald der Bereich
        // seine Größe hat; jeder Reiter für sich)
        scroll.viewportBoundsProperty().addListener(new javafx.beans.value.ChangeListener<>() {
            @Override
            public void changed(javafx.beans.value.ObservableValue<? extends javafx.geometry.Bounds> o,
                                javafx.geometry.Bounds a, javafx.geometry.Bounds b) {
                if (b.getWidth() > 20 && b.getHeight() > 20) {
                    scroll.viewportBoundsProperty().removeListener(this);
                    einpassen();
                }
            }
        });
    }

    /** Zoom so, dass der ganze Gleisplan in den sichtbaren Bereich passt (Anwender 20.12.2026). */
    public void einpassen() {
        javafx.geometry.Bounds v = scroll.getViewportBounds();
        double w = flaeche.getPrefWidth();
        double h = flaeche.getPrefHeight();
        if (v == null || v.getWidth() <= 0 || v.getHeight() <= 0 || w <= 0 || h <= 0) {
            return;
        }
        double z = Math.max(0.1, Math.min(3.0, Math.min(v.getWidth() / w, v.getHeight() / h) * 0.98));
        scale.setX(z);
        scale.setY(z);
        scroll.setHvalue(0);
        scroll.setVvalue(0);
    }

    public Node getView() {
        return scroll;
    }

    public void zoom(double faktor) {
        double z = Math.max(0.1, Math.min(3.0, scale.getX() * faktor));
        scale.setX(z);
        scale.setY(z);
    }

    public void zoomZuruecksetzen() {
        scale.setX(1);
        scale.setY(1);
    }

    private static double px(double zelle) {
        return RAND + (zelle + 0.5) * ZELLE;
    }

    public void neuZeichnen() {
        flaeche.getChildren().clear();
        kaesten.clear();
        masse.clear();
        namen.clear();
        boolean dunkel = Einstellungen.dunkel();
        Color gleis = dunkel ? Color.web("#7b8794") : Color.web("#9aa5b1");
        Color verbindung = dunkel ? Color.web("#9aa5b1") : Color.web("#6b7280");
        Color schrift = dunkel ? Color.web("#e0e0e0") : Color.web("#1a1a1a");
        flaeche.setStyle("-fx-background-color: " + (dunkel ? "#262626" : "#fbfbfb") + ";");

        double maxX = 0;
        double maxY = 0;
        Map<String, int[]> weichen = plan.weichen(gleisbild);

        // 1. Verbindungen über Weichen (unter allem anderen)
        for (Verbindung v : plan.verbindungen()) {
            int[] a = ende(v.a());
            int[] b = ende(v.b());
            if (a == null && b == null) {
                continue;
            }
            boolean anScheibe = plan.drehscheiben(gleisbild).stream()
                    .anyMatch(ds -> ds.name().equals(v.a().block()) || ds.name().equals(v.b().block()));
            // Über eine Schiebebühne (Zugmagazin) verbunden: die Bühne ist als Rahmen gezeichnet, keine Linien
            if (anScheibe || v.weichen().stream().anyMatch(plan::schiebebuehne)) {
                continue;
            }

            if (a == null || b == null) {
                int[] da = a != null ? a : b;
                Endpunkt fremd = a != null ? v.b() : v.a();
                Text t = new Text(px(da[0]) + 6, px(da[1]) - 6, "→ " + fremd.block());
                t.setFill(verbindung);
                t.setFont(Font.font(9));
                flaeche.getChildren().add(t);
                continue;
            }
            // Das Gleis selbst ist gezeichnet; gestrichelt nur, wenn eine Weiche im Gleisbild fehlt
            // oder zwei Blockenden ohne Weiche nicht aneinanderstoßen.
            // Relais im Weg sind keine Weichen und fehlen deshalb nicht im Gleisbild
            boolean vollstaendig = v.weichen().stream().allMatch(w -> weichen.containsKey(w) || plan.keineWeiche(w));
            boolean nah = Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1])) <= 2;
            if (vollstaendig && (!v.weichen().isEmpty() || nah)) {
                continue;
            }
            Polyline p = new Polyline();
            p.getPoints().addAll(px(a[0]), px(a[1]));
            for (String w : v.weichen()) {
                int[] wz = weichen.get(w);
                if (wz != null) {
                    p.getPoints().addAll(px(wz[0]), px(wz[1]));
                }
            }
            p.getPoints().addAll(px(b[0]), px(b[1]));
            p.setStroke(verbindung);
            p.setStrokeWidth(1.5);
            p.getStrokeDashArray().setAll(5.0, 4.0);
            flaeche.getChildren().add(p);
        }

        // Schiebebühnen / Zugmagazine als Rahmen (die Gleise darin sind die Blöcke)
        for (double[] sb : plan.schiebebuehnen(gleisbild)) {
            Rectangle rahmen = new Rectangle(px(sb[0] - 0.5), px(sb[1] - 0.5), sb[2] * ZELLE, sb[3] * ZELLE);
            rahmen.setFill(dunkel ? Color.web("#2f2f2f") : Color.web("#f1f3f5"));
            rahmen.setStroke(gleis);
            rahmen.setStrokeWidth(3);
            rahmen.setArcWidth(6);
            rahmen.setArcHeight(6);
            rahmen.setMouseTransparent(true);
            flaeche.getChildren().add(rahmen);
            maxX = Math.max(maxX, px(sb[0] + sb[2]));
            maxY = Math.max(maxY, px(sb[1] + sb[3]));
        }

        // 2. Freie Gleisstücke (Weichen, Bögen, Verbindungen) und die Strecken der Blöcke wie im Gleisbild
        Color freiFarbe = gleis;
        for (double[] k : plan.freieGleise(gleisbild)) {
            flaeche.getChildren().add(linie(k, freiFarbe, 3));
            for (int i = 0; i + 1 < k.length; i += 2) {
                maxX = Math.max(maxX, px(k[i]));
                maxY = Math.max(maxY, px(k[i + 1]));
            }
        }
        for (Blockplan.Drehscheibe ds : plan.drehscheiben(gleisbild)) {
            double cx = px(ds.x());
            double cy = px(ds.y());
            // Liegen Gleisenden an der Scheibe, wird sie etwas kleiner gezeichnet und jedes Ende radial
            // angeschlossen; sonst (eigenes Gleisbild nur mit der Scheibe) Stummel nach den Abgangswinkeln.
            boolean mitEnden = !ds.enden().isEmpty();
            double r = (mitEnden ? Math.max(1, ds.radius() - 0.6) : ds.radius()) * ZELLE;
            Circle kreis = new Circle(cx, cy, r);
            kreis.setFill(Color.TRANSPARENT);
            kreis.setStroke(gleis);
            kreis.setStrokeWidth(2);
            flaeche.getChildren().add(kreis);
            Polyline buehne = new Polyline(cx - r * 0.92, cy, cx + r * 0.92, cy);
            buehne.setStroke(gleis);
            buehne.setStrokeWidth(3);
            flaeche.getChildren().add(buehne);
            List<double[]> stummel = new ArrayList<>();
            if (mitEnden) {
                double[] rand = randWinkel(ds.enden(), ds.winkel(), ds.x(), ds.y());
                // Passen Anzahl Enden und Abgänge nicht zusammen, jedes Ende an den nächsten Abgang (höchstens
                // 25° daneben) anschließen; Abgänge ohne Gleisende bekommen einen kurzen Stummel (Anwender
                // 16.12.2026, Arbeitszimmer: 6 Abgänge, 5 erkannte Gleisenden).
                java.util.Set<Integer> belegt = new java.util.HashSet<>();
                if (rand == null) {
                    rand = new double[ds.enden().size()];
                    for (int i = 0; i < ds.enden().size(); i++) {
                        double[] e = ds.enden().get(i);
                        double ew = Math.toDegrees(Math.atan2(e[1] - ds.y(), e[0] - ds.x()));
                        int best = -1;
                        double bestDiff = 25;
                        for (int j = 0; j < ds.winkel().size(); j++) {
                            double diff = Math.abs(norm(ew - ds.winkel().get(j) + 180) - 180);
                            if (diff < bestDiff && !belegt.contains(j)) {
                                bestDiff = diff;
                                best = j;
                            }
                        }
                        if (best >= 0) {
                            belegt.add(best);
                            rand[i] = Math.toRadians(ds.winkel().get(best));
                        } else {
                            rand[i] = Math.toRadians(ew);
                        }
                    }
                    double l = r + Math.max(0.6, Math.min(1.2, ds.stummel())) * ZELLE;
                    for (int j = 0; j < ds.winkel().size(); j++) {
                        if (!belegt.contains(j)) {
                            double a = Math.toRadians(ds.winkel().get(j));
                            stummel.add(new double[]{cx + Math.cos(a) * r, cy + Math.sin(a) * r, cx + Math.cos(a) * l,
                                    cy + Math.sin(a) * l});
                        }
                    }
                }
                for (int i = 0; i < ds.enden().size(); i++) {
                    double[] e = ds.enden().get(i);
                    double ex = px(e[0]);
                    double ey = px(e[1]);
                    double a = rand[i];
                    double rx = cx + Math.cos(a) * r;
                    double ry = cy + Math.sin(a) * r;
                    // Wie in iTrain: das Gleis läuft in seiner Richtung weiter und biegt im Bogen in den
                    // Abgang der Scheibe ein (Kurve tangential zum Gleis und radial an der Scheibe).
                    double d = Math.hypot(rx - ex, ry - ey) / 2;
                    double vl = Math.hypot(e[2], e[3]);
                    javafx.scene.shape.CubicCurve kurve = new javafx.scene.shape.CubicCurve(ex, ey,
                            ex + e[2] / vl * d * 1.2, ey + e[3] / vl * d * 1.2,
                            rx + Math.cos(a) * d * 0.6, ry + Math.sin(a) * d * 0.6, rx, ry);
                    kurve.setFill(null);
                    kurve.setStroke(gleis);
                    kurve.setStrokeWidth(3);
                    kurve.setStrokeLineCap(StrokeLineCap.ROUND);
                    flaeche.getChildren().add(kurve);
                }
            } else {
                double l = (ds.radius() + ds.stummel()) * ZELLE;
                for (double w : ds.winkel()) {
                    double a = Math.toRadians(w);
                    stummel.add(new double[]{cx + Math.cos(a) * r, cy + Math.sin(a) * r, cx + Math.cos(a) * l, cy + Math.sin(a) * l});
                }
            }
            for (double[] k : stummel) {
                Polyline st = new Polyline(k);
                st.setStroke(gleis);
                st.setStrokeWidth(3);
                st.setStrokeLineCap(StrokeLineCap.ROUND);
                flaeche.getChildren().add(st);
            }
            // Block der Drehscheibe auf der Bühne, ausgegraut: Positionen setzt iTrain fest auf die Mitte
            // (Handbuch iTrain 6.0, Drehscheibe > Block), der Anwender kann sie nicht ändern (Anwender 15.12.2026)
            if (ds.block() != null) {
                Block db = plan.block(ds.block());
                if (db == null) {
                    db = new Block(ds.block());
                    db.typ = "turntable";
                }
                double bw = Math.max(ZELLE * 1.6, r * 1.1);
                kasten(db, cx - bw / 2, cy - ZELLE * 0.32, bw, ZELLE * 0.64, true, schrift, false);
            }
            double aussen = (ds.radius() + ds.stummel()) * ZELLE;
            maxX = Math.max(maxX, cx + aussen);
            maxY = Math.max(maxY, cy + aussen);
        }
        for (Block b : plan.bloecke().values()) {
            Lage l = b.lagen.get(gleisbild);
            if (l == null) {
                continue;
            }
            for (double[] k : l.striche()) {
                flaeche.getChildren().add(linie(k, gleis, 3));
                for (int i = 0; i + 1 < k.length; i += 2) {
                    maxX = Math.max(maxX, px(k[i]));
                    maxY = Math.max(maxY, px(k[i + 1]));
                }
            }
        }

        // Brücken über den anderen Gleisen: Lücke in Hintergrundfarbe, Gleis, seitliche Geländer
        Color hintergrund = dunkel ? Color.web("#262626") : Color.web("#fbfbfb");
        for (double[] k : plan.bruecken(gleisbild)) {
            javafx.scene.shape.Shape luecke = linie(k, hintergrund, 12);
            luecke.setStrokeLineCap(StrokeLineCap.BUTT);
            flaeche.getChildren().add(luecke);
            flaeche.getChildren().add(linie(k, gleis, 3));
            double dx = k[2] - k[0];
            double dy = k[3] - k[1];
            double n = Math.hypot(dx, dy);
            double ox = -dy / n * 0.28;
            double oy = dx / n * 0.28;
            for (int seite = -1; seite <= 1; seite += 2) {
                javafx.scene.shape.Shape g = linie(new double[]{k[0] + ox * seite, k[1] + oy * seite, k[2] + ox * seite, k[3] + oy * seite}, gleis, 1.2);
                g.setStrokeLineCap(StrokeLineCap.BUTT);
                flaeche.getChildren().add(g);
            }
        }

        // 3. Weichen als kleine Rauten
        for (Map.Entry<String, int[]> w : weichen.entrySet()) {
            if (plan.drehscheiben(gleisbild).stream().anyMatch(ds -> ds.name().equals(w.getKey()))) {
                continue; // Drehscheibe: Kreis statt Raute
            }
            double x = px(w.getValue()[0]);
            double y = px(w.getValue()[1]);
            Polygon raute = new Polygon(x, y - 4, x + 4, y, x, y + 4, x - 4, y);
            raute.setFill(verbindung);
            Tooltip.install(raute, new Tooltip(w.getKey()));
            flaeche.getChildren().add(raute);
        }

        // 4. Blöcke als Kästen mit Konnektoren
        List<Block> ohneLage = new ArrayList<>();
        for (Block b : plan.bloecke().values()) {
            Lage l = b.lagen.get(gleisbild);
            if (l == null) {
                if (b.lagen.isEmpty() && mitBloeckenOhneLage) {
                    ohneLage.add(b);
                }
                continue;
            }
            // Teile mit eigenem Blocksymbol (z. B. hinter einem Link) bekommen ebenfalls einen Kasten
            List<Object[]> symbole = new ArrayList<>();
            for (Blockplan.Symbol sym : l.alleSymbole()) {
                symbole.add(new Object[]{l, sym, true});
            }
            for (Lage t : l.teile()) {
                for (Blockplan.Symbol sym : t.alleSymbole()) {
                    symbole.add(new Object[]{t, sym, false});
                }
            }
            for (Object[] eintrag : symbole) {
                Lage lt = (Lage) eintrag[0];
                Blockplan.Symbol sym = (Blockplan.Symbol) eintrag[1];
                boolean hauptTeil = (Boolean) eintrag[2];
                double[] m = lt.mitte(sym);
                // Block auf einer Drehscheibe: Kasten genau in die Mitte der Scheibe
                for (Blockplan.Drehscheibe ds : plan.drehscheiben(gleisbild)) {
                    if (Math.abs(ds.x() - m[0]) <= 0.6 && Math.abs(ds.y() - m[1]) <= 0.6) {
                        m = new double[]{ds.x(), ds.y()};
                    }
                }
                Text mass = new Text(b.name);
                mass.setFont(Font.font(null, FontWeight.BOLD, 11));
                double laenge = Math.max(lt.symbolZellen(sym) * ZELLE, mass.getLayoutBounds().getWidth() + 14);
                boolean waag = sym.waagerecht();
                double w = waag ? laenge : KASTEN_HOEHE;
                double h = waag ? KASTEN_HOEHE : laenge;
                kasten(b, px(m[0]) - w / 2, px(m[1]) - h / 2, w, h, waag, schrift, false);
                String r = sym.richtung() == null ? "E" : sym.richtung();
                boolean umgekehrt = waag ? r.contains("W") : "N".equals(r);
                richtungsPfeil(b, px(m[0]) - w / 2, px(m[1]) - h / 2, w, h, waag, umgekehrt);
                if (hauptTeil) {
                    endenBeschriften(b, px(m[0]) - w / 2, px(m[1]) - h / 2, w, h, waag, umgekehrt);
                    masslinieZeichnen(b, px(m[0]) - w / 2, px(m[1]) - h / 2, w, h, waag, schrift);
                }
                if (hauptTeil && !b.melderListe.isEmpty()) {
                    // Melder in Fahrrichtung prev → next; die Kette läuft in Richtung des Blocksymbols
                    melderLeiste(b, px(m[0]) - w / 2, px(m[1]) - h / 2, w, h, waag, umgekehrt);
                }
            }
        }
        double y = maxY + 2 * ZELLE;
        double x = RAND;
        if (!ohneLage.isEmpty()) {
            Text t = new Text(RAND, y - 6, Tr.tr("Blöcke ohne Gleisbild:"));
            t.setFill(schrift);
            flaeche.getChildren().add(t);
        }
        for (Block b : ohneLage) {
            double w = Math.max(90, b.name.length() * 7.5 + 16);
            kasten(b, x, y, w, KASTEN_HOEHE, true, schrift, true);
            x += w + 12;
            if (x > Math.max(maxX, 900)) {
                x = RAND;
                y += KASTEN_HOEHE + 12;
            }
            maxX = Math.max(maxX, x);
        }
        maxY = Math.max(maxY, y + KASTEN_HOEHE);

        // Automatiken und Bahnhöfe werden nicht umrandet, sondern über die Farben der Blöcke gezeigt
        // (Legende unter der Verkehrsleitung).
        masseAusduennen();
        flaeche.setPrefSize(maxX + RAND * 2, maxY + RAND * 2);
        hervorRahmen = null;
        hervorheben(hervor);
    }

    /** Maßlinie |—| mit der maximalen Zuglänge über (waagerecht) bzw. links neben (senkrecht) dem Kasten. */
    private void masslinieZeichnen(Block b, double x, double y, double w, double h, boolean waag, Color schrift) {
        Double laenge = !masseZeigen || masslinie == null ? null : masslinie.apply(b.name);
        if (laenge == null) {
            return;
        }
        Color c = schrift.deriveColor(0, 1, 1, 0.8);
        if (laenge.isNaN()) {
            // Uwe 22.12.2026: „Halt verboten“ in beiden Richtungen – statt der Maßlinie sagen, warum keine da ist
            Text k = new Text(Tr.t("kein Halt", "no stop"));
            k.setFont(Font.font(null, FontWeight.NORMAL, 9));
            k.setFill(c);
            double kw = k.getLayoutBounds().getWidth();
            if (waag) {
                k.setX(x + w / 2 - kw / 2);
                k.setY(y - 4);
            } else {
                k.setX(x - 8 - kw / 2 - 4);
                k.setY(y + h / 2 + 3);
                k.setRotate(-90);
            }
            Tooltip.install(k, new Tooltip(Tr.t("In diesem Block ist das Halten in beiden Richtungen verboten (Option "
                    + "„Halt verboten“). Darum gibt es keinen Bremsweg und keine maximale Zuglänge.", "Stopping is not "
                    + "allowed in this block in either direction. So there is no braking distance and no maximum train "
                    + "length.")));
            flaeche.getChildren().add(k);
            masse.add(new Mass(b.name, x, y, w, h, waag, List.of(k), k.getText(), null));
            return;
        }
        if (zugZuLang(laenge)) {
            c = Color.web(Einstellungen.dunkel() ? "#ff8a80" : "#d32f2f");
        }
        List<javafx.scene.shape.Line> linien = new ArrayList<>();
        Text t = new Text(String.format(Locale.GERMANY, "%.0f cm", laenge));
        t.setFont(Font.font(null, FontWeight.BOLD, 9));
        t.setFill(c);
        double tw = t.getLayoutBounds().getWidth();
        if (waag) {
            double ly = y - 5;
            linien.add(new javafx.scene.shape.Line(x + 2, ly, x + w - 2, ly));
            linien.add(new javafx.scene.shape.Line(x + 2, ly - 3, x + 2, ly + 3));
            linien.add(new javafx.scene.shape.Line(x + w - 2, ly - 3, x + w - 2, ly + 3));
            t.setX(x + w / 2 - tw / 2);
            t.setY(ly - 3);
        } else {
            double lx = x - 5;
            linien.add(new javafx.scene.shape.Line(lx, y + 2, lx, y + h - 2));
            linien.add(new javafx.scene.shape.Line(lx - 3, y + 2, lx + 3, y + 2));
            linien.add(new javafx.scene.shape.Line(lx - 3, y + h - 2, lx + 3, y + h - 2));
            t.setX(lx - 3 - tw / 2 - 4);
            t.setY(y + h / 2 + 3);
            t.setRotate(-90);
        }
        for (javafx.scene.shape.Line l : linien) {
            l.setStroke(c);
            l.setStrokeWidth(1);
            l.setMouseTransparent(true);
        }
        Tooltip.install(t, new Tooltip(massTooltip(laenge)));
        flaeche.getChildren().addAll(linien);
        flaeche.getChildren().add(t);
        List<javafx.scene.Node> knoten = new ArrayList<>(linien);
        knoten.add(t);
        masse.add(new Mass(b.name, x, y, w, h, waag, knoten, t.getText(), laenge));
    }

    /** Maßangabe eines Blocks mit Lage des Kastens, damit sie bei Platzmangel ausweichen kann. */
    private record Mass(String block, double x, double y, double w, double h, boolean waag, List<javafx.scene.Node> knoten,
                        String text, Double laenge) {
    }

    /**
     * Maßangaben, die über einem anderen Block liegen würden (Uwe 22.12.2026), weichen aus: zuerst auf die andere
     * Seite des Blocks, sonst als Zahl neben den Namen im Kasten. Passt auch das nicht, bleibt der Tooltip des Blocks.
     */
    private void masseAusduennen() {
        List<double[]> belegt = new ArrayList<>();
        List<Mass> verdeckt = new ArrayList<>();
        for (Mass m : masse) {
            double[] r = umriss(m.knoten());
            if (frei(r, m.block(), belegt)) {
                belegt.add(r);
            } else {
                verdeckt.add(m);
            }
        }
        for (Mass m : verdeckt) {
            boolean linie = m.knoten().size() > 1;
            for (javafx.scene.Node n : m.knoten()) {
                boolean schrift = n instanceof Text;
                if (m.waag()) {
                    n.setTranslateY(m.h() + (!schrift ? 10 : linie ? 22 : 15));
                } else {
                    n.setTranslateX(m.w() + (schrift ? 24 : 10));
                }
            }
            double[] r = umriss(m.knoten());
            if (frei(r, m.block(), belegt)) {
                belegt.add(r);
                continue;
            }
            flaeche.getChildren().removeAll(m.knoten());
            imKasten(m);
        }
    }

    private static double[] umriss(List<javafx.scene.Node> knoten) {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (javafx.scene.Node n : knoten) {
            Bounds bb = n.getBoundsInParent();
            x0 = Math.min(x0, bb.getMinX());
            y0 = Math.min(y0, bb.getMinY());
            x1 = Math.max(x1, bb.getMaxX());
            y1 = Math.max(y1, bb.getMaxY());
        }
        return new double[]{x0, y0, x1, y1};
    }

    /** Liegt der Umriss weder über einem anderen Block noch über einer schon gesetzten Maßangabe? */
    private boolean frei(double[] u, String block, List<double[]> belegt) {
        for (Map.Entry<String, double[]> k : kaesten.entrySet()) {
            double[] r = k.getValue();
            if (!k.getKey().equals(block) && u[0] < r[0] + r[2] && u[2] > r[0] && u[1] < r[1] + r[3] && u[3] > r[1]) {
                return false;
            }
        }
        for (double[] r : belegt) {
            if (u[0] < r[2] && u[2] > r[0] && u[1] < r[3] && u[3] > r[1]) {
                return false;
            }
        }
        return true;
    }

    /** Zuglänge klein neben den Namen in den Kasten schreiben, wenn beides nebeneinander passt. */
    private void imKasten(Mass m) {
        Text name = namen.get(m.block());
        if (name == null) {
            return;
        }
        Text t = new Text(m.text());
        boolean zuLang = zugZuLang(m.laenge());
        t.setFont(Font.font(null, zuLang ? FontWeight.BOLD : FontWeight.NORMAL, 9));
        t.setFill(zuLang ? Color.web("#c62828") : name.getFill());
        double nw = name.getLayoutBounds().getWidth();
        double tw = t.getLayoutBounds().getWidth();
        double luecke = 5;
        double platz = (m.waag() ? m.w() : m.h()) - 18;
        if (nw + luecke + tw > platz && m.text().endsWith(" cm")) {
            // schmaler Kasten: nur die Zahl, die Einheit steht im Tooltip
            t.setText(m.text().substring(0, m.text().length() - 3));
            tw = t.getLayoutBounds().getWidth();
        }
        double gesamt = nw + luecke + tw;
        if (gesamt > platz) {
            return;
        }
        if (m.waag()) {
            double x0 = m.x() + (m.w() - gesamt) / 2;
            name.setX(x0);
            t.setX(x0 + nw + luecke);
            t.setY(name.getY());
        } else {
            // um 90° gedreht, zu lesen von unten nach oben: Name unten, Länge darüber
            double mitteX = name.getX() + nw / 2;
            double unten = m.y() + (m.h() + gesamt) / 2;
            double versatz = unten - nw / 2 - (m.y() + m.h() / 2);
            name.setY(name.getY() + versatz);
            t.setX(mitteX - tw / 2);
            t.setY(unten - nw - luecke - tw / 2 + 3);
            t.setRotate(-90);
        }
        Tooltip.install(t, new Tooltip(m.laenge() == null ? m.text() : massTooltip(m.laenge())));
        t.setOnMouseClicked(e -> ereignisse.klick(m.block()));
        flaeche.getChildren().add(t);
    }

    /**
     * Fahrtrichtung des Blocks als Pfeil zum Ende "next" am Kastenrand: gefüllt = Einrichtungsverkehr,
     * hohl = bevorzugte Richtung, kein Pfeil = beide Richtungen.
     */
    private void richtungsPfeil(Block b, double x, double y, double w, double h, boolean waag, boolean umgekehrt) {
        boolean einrichtung = "single".equals(b.richtung);
        if (!einrichtung && !"preferred".equals(b.richtung)) {
            // Beide Richtungen: kleiner hohler Doppelpfeil an beiden Enden (Anwender 12.12.2026)
            for (boolean u : new boolean[]{false, true}) {
                double g2 = 4;
                double[] q;
                if (waag) {
                    double cy = y + h / 2 - 2;
                    q = u ? new double[]{x + 3, cy, x + 3 + g2, cy - g2, x + 3 + g2, cy + g2}
                            : new double[]{x + w - 3, cy, x + w - 3 - g2, cy - g2, x + w - 3 - g2, cy + g2};
                } else {
                    double cx = x + w / 2 - 2;
                    q = u ? new double[]{cx, y + 3, cx - g2, y + 3 + g2, cx + g2, y + 3 + g2}
                            : new double[]{cx, y + h - 3, cx - g2, y + h - 3 - g2, cx + g2, y + h - 3 - g2};
                }
                Polygon pp = new Polygon(q);
                pp.setFill(Color.TRANSPARENT);
                pp.setStroke(Color.web("#9aa5b1"));
                pp.setStrokeWidth(1);
                pp.setMouseTransparent(true);
                flaeche.getChildren().add(pp);
            }
            return;
        }
        double g = 5;
        double[] pts;
        if (waag) {
            double cy = y + h / 2 - 2;
            pts = umgekehrt ? new double[]{x + 3, cy, x + 3 + g, cy - g, x + 3 + g, cy + g}
                    : new double[]{x + w - 3, cy, x + w - 3 - g, cy - g, x + w - 3 - g, cy + g};
        } else {
            double cx = x + w / 2 - 2;
            pts = umgekehrt ? new double[]{cx, y + 3, cx - g, y + 3 + g, cx + g, y + 3 + g}
                    : new double[]{cx, y + h - 3, cx - g, y + h - 3 - g, cx + g, y + h - 3 - g};
        }
        Polygon p = new Polygon(pts);
        p.setFill(einrichtung ? Color.web("#4b5563") : Color.TRANSPARENT);
        p.setStroke(Color.web("#4b5563"));
        p.setStrokeWidth(1);
        p.setMouseTransparent(true);
        Tooltip.install(p, new Tooltip(Tr.tr(einrichtung ? "Einrichtungsverkehr" : "bevorzugte Richtung")));
        flaeche.getChildren().add(p);
    }

    /**
     * Enden des Blocks beschriften (Anwender 12.12.2026): „V“ am Ende „Vorherige“, „N“ am Ende „Nächste“, klein
     * außerhalb des Kastens; der Tooltip nennt das Ende ausgeschrieben.
     */
    private void endenBeschriften(Block b, double x, double y, double w, double h, boolean waag, boolean umgekehrt) {
        String[] k = Tr.deutsch() ? new String[]{"V", "N"} : new String[]{"P", "N"};
        String[] tip = {Tr.tr("Ende „Vorherige“"), Tr.tr("Ende „Nächste“")};
        for (int i = 0; i < 2; i++) {
            // i = 0: Ende prev, i = 1: Ende next; ohne Umkehr liegt next rechts bzw. unten
            boolean hinten = (i == 1) != umgekehrt;
            Color fc = richtungsFarbe == null ? null : richtungsFarbe.apply(b.name, i);
            double abstand = 2;
            if (fc != null) {
                // Dreieck in Fahrtrichtung zu diesem Ende: grün passt, orange Änderung empfohlen, rot geht nicht
                double g = 6;
                double[] pts;
                if (waag) {
                    double cy = y + h / 2;
                    double bx = hinten ? x + w + 2 : x - 2;
                    double sp = hinten ? bx + g * 1.4 : bx - g * 1.4;
                    pts = new double[]{bx, cy - g, bx, cy + g, sp, cy};
                } else {
                    double cx = x + w / 2;
                    double by = hinten ? y + h + 2 : y - 2;
                    double sp = hinten ? by + g * 1.4 : by - g * 1.4;
                    pts = new double[]{cx - g, by, cx + g, by, cx, sp};
                }
                Polygon d = new Polygon(pts);
                d.setFill(fc);
                d.setStroke(fc.darker());
                d.setStrokeWidth(1);
                String grund = richtungsGrund.apply(b.name);
                Tooltip.install(d, new Tooltip(Tr.tr(i == 1 ? "Fahrt nach „Nächste“" : "Fahrt nach „Vorherige“")
                        + (grund == null ? "" : "\n" + grund)));
                flaeche.getChildren().add(d);
                abstand = 2 + g * 1.4 + 2;
            }
            Text t = new Text(k[i]);
            t.setFont(Font.font(null, FontWeight.BOLD, 9));
            t.setFill(Color.web("#6b4fa8"));
            Bounds tb = t.getLayoutBounds();
            if (waag) {
                t.setX(hinten ? x + w + abstand : x - tb.getWidth() - abstand);
                t.setY(y + 9);
            } else {
                t.setX(x + w / 2 - tb.getWidth() / 2 + 9);
                t.setY(hinten ? y + h + abstand + 8 : y - abstand);
            }
            Tooltip.install(t, new Tooltip(tip[i]));
            flaeche.getChildren().add(t);
        }
    }

    /** Anzeigename des iTrain-Bahnhofstyps. */
    static String bahnhofTyp(String typ) {
        return switch (typ == null ? "" : typ) {
            case "shadow" -> "Schattenbahnhof";
            case "passengers" -> "Personenbahnhof";
            case "freight" -> "Güterbahnhof";
            case "yard" -> "Rangierbahnhof";
            case "depot" -> "Betriebswerk";
            default -> typ == null || typ.isBlank() ? "Bahnhof" : typ;
        };
    }

    /** Konvexe Hülle (Andrew's monotone chain), im Uhrzeigersinn. */
    private static List<double[]> huelle(List<double[]> p) {
        List<double[]> pts = new ArrayList<>(p);
        pts.sort((u, v) -> u[0] != v[0] ? Double.compare(u[0], v[0]) : Double.compare(u[1], v[1]));
        int n = pts.size();
        double[][] h = new double[2 * n][];
        int k = 0;
        for (double[] q : pts) {
            while (k >= 2 && kreuz(h[k - 2], h[k - 1], q) <= 0) {
                k--;
            }
            h[k++] = q;
        }
        for (int i = n - 2, t = k + 1; i >= 0; i--) {
            double[] q = pts.get(i);
            while (k >= t && kreuz(h[k - 2], h[k - 1], q) <= 0) {
                k--;
            }
            h[k++] = q;
        }
        return new ArrayList<>(java.util.Arrays.asList(h).subList(0, Math.max(0, k - 1)));
    }

    private static double kreuz(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    /** Farben der Melder: kurze Melder (Eingangs- bzw. Haltemelder) orange, die übrigen abwechselnd blau/grün. */
    private static final String MELDER_KURZ = "#f6c48f";
    private static final String[] MELDER_LANG = {"#9cc9ef", "#b9dcb0"};

    /** Farben der Melderleiste für die Legende: blau, grün, orange. */
    static List<String> melderFarben() {
        return List.of(MELDER_LANG[0], MELDER_LANG[1], MELDER_KURZ);
    }

    /**
     * Rückmelder eines Blocks als Leiste direkt am Blocksymbol (unter bzw. rechts neben dem Kasten): jeder
     * Melder ein Abschnitt, Breite nach seiner Länge in cm, in Fahrrichtung prev → next wie im Gleisbild.
     */
    private void melderLeiste(Block b, double x, double y, double w, double h, boolean waag, boolean umgekehrt) {
        boolean nachZahl = b.laenge <= 0;
        double gesamt = nachZahl ? b.melderListe.size() : b.laenge;
        if (!nachZahl) {
            for (Blockplan.Melder m : b.melderListe) {
                gesamt = Math.max(gesamt, m.bis());
            }
        }
        double dicke = 5;
        double rand = 3;
        double lang = (waag ? w : h) - 2 * rand;
        int nr = 0;
        for (Blockplan.Melder m : b.melderListe) {
            double von = nachZahl ? nr : m.position();
            double bis = nachZahl ? nr + 1 : m.bis();
            double a = Math.max(0, Math.min(1, von / gesamt));
            double e = Math.max(a, Math.min(1, bis / gesamt));
            if (umgekehrt) {
                double t = 1 - e;
                e = 1 - a;
                a = t;
            }
            double s0 = rand + a * lang + 0.5;
            double s1 = Math.max(s0 + 3, rand + e * lang - 0.5);
            boolean kurz = b.melderListe.size() > 1 && m.laenge() > 0 && (m.laenge() <= 40 || m.laenge() <= gesamt * 0.25);
            // Punktmelder (Lichtschranke usw.) haben nur eine Position: schmaler Strich (Marc, 26.12.2026)
            boolean punkt = m.punkt() && !nachZahl;
            if (punkt) {
                s0 = rand + a * lang - 1;
                s1 = s0 + 2;
            }
            Rectangle r = waag ? new Rectangle(x + s0, y + h - dicke - 2, s1 - s0, dicke)
                    : new Rectangle(x + w - dicke - 2, y + s0, dicke, s1 - s0);
            r.setFill(m.punkt() ? Color.web("#c2185b") : Color.web(kurz ? MELDER_KURZ : MELDER_LANG[nr % 2]));
            r.setStroke(Color.web("#6b7280"));
            r.setStrokeWidth(0.5);
            StringBuilder tip = new StringBuilder(b.name).append("\n").append(Tr.tr("Rückmelder:"))
                    .append(' ').append(m.name())
                    .append("\n").append(Tr.tr("Position:"))
                    .append(String.format(Locale.GERMANY, " %.1f cm", m.position()))
                    .append("\n").append(Tr.tr("Länge:"))
                    .append(m.laenge() > 0 ? String.format(Locale.GERMANY, " %.1f cm", m.laenge()) : " –");
            if (m.punkt()) {
                tip.append("  (").append(m.typText()).append(')');
            }
            if (!m.seite().isBlank()) {
                tip.append("\n").append(Tr.tr("Seite:")).append(' ').append(Tr.tr(switch (m.seite()) {
                    case "left" -> "links";
                    case "center" -> "Mitte";
                    case "right" -> "rechts";
                    default -> m.seite();
                }));
            }
            Tooltip.install(r, new Tooltip(tip.toString()));
            // vorerst wie ein Klick auf den Block; später Auswahl des Melders für Bedingungen
            r.setOnMouseClicked(ev -> {
                if (ev.getButton() == MouseButton.PRIMARY && ev.getClickCount() == 1 && ev.isStillSincePress()) {
                    ereignisse.klick(b.name);
                }
            });
            r.setOnContextMenuRequested(ev -> ereignisse.kontext(b.name, r, ev.getScreenX(), ev.getScreenY()));
            r.setStyle("-fx-cursor: hand;");
            flaeche.getChildren().add(r);
            nr++;
        }
    }

    /** Gleisstück: 3 Werte = Ring (Link), 2 Punkte = gerade, 3 Punkte = Bogen (Eintritt, Zellmitte als Kontrollpunkt, Austritt). */
    private javafx.scene.shape.Shape linie(double[] punkte, Color farbe, double breite) {
        javafx.scene.shape.Shape form;
        if (punkte.length == 3) {
            Circle ring = new Circle(px(punkte[0]), px(punkte[1]), punkte[2] * ZELLE);
            ring.setFill(null);
            ring.setStroke(farbe);
            ring.setStrokeWidth(breite);
            return ring;
        }
        if (punkte.length == 6) {
            javafx.scene.shape.QuadCurve q = new javafx.scene.shape.QuadCurve(px(punkte[0]), px(punkte[1]),
                    px(punkte[2]), px(punkte[3]), px(punkte[4]), px(punkte[5]));
            q.setFill(null);
            form = q;
        } else {
            Polyline p = new Polyline();
            for (int i = 0; i < punkte.length; i += 2) {
                p.getPoints().addAll(px(punkte[i]), px(punkte[i + 1]));
            }
            form = p;
        }
        form.setStroke(farbe);
        form.setStrokeWidth(breite);
        form.setStrokeLineCap(StrokeLineCap.ROUND);
        return form;
    }

    /**
     * Winkel (Bogenmaß) am Scheibenrand für jedes offene Gleisende: Die Abstände der Abgänge stammen aus
     * den Schritten der Drehscheibe; Drehung und Drehsinn werden so gewählt, dass die Abgänge am besten zur
     * Lage der Gleisenden passen. Passt die Anzahl nicht, null (dann radial anschließen).
     */
    static double[] randWinkel(List<double[]> enden, List<Double> winkel, double mx, double my) {
        int n = enden.size();
        if (n == 0 || winkel.size() != n) {
            return null;
        }
        Integer[] ord = new Integer[n];
        double[] ew = new double[n];
        for (int i = 0; i < n; i++) {
            ord[i] = i;
            double[] e = enden.get(i);
            ew[i] = norm(Math.toDegrees(Math.atan2(e[1] - my, e[0] - mx)));
        }
        java.util.Arrays.sort(ord, (p, q) -> Double.compare(ew[p], ew[q]));
        double besterFehler = Double.MAX_VALUE;
        double[] beste = null;
        for (int sinn = -1; sinn <= 1; sinn += 2) {
            double[] p = new double[n];
            for (int j = 0; j < n; j++) {
                p[j] = norm(sinn * winkel.get(j));
            }
            java.util.Arrays.sort(p);
            for (int k = 0; k < n; k++) {
                // mittlere Drehung (Kreismittel der Differenzen)
                double sx = 0;
                double sy = 0;
                for (int i = 0; i < n; i++) {
                    double diff = Math.toRadians(ew[ord[i]] - p[(i + k) % n]);
                    sx += Math.cos(diff);
                    sy += Math.sin(diff);
                }
                double c = Math.toDegrees(Math.atan2(sy, sx));
                double fehler = 0;
                double[] erg = new double[n];
                for (int i = 0; i < n; i++) {
                    double w = p[(i + k) % n] + c;
                    double diff = norm(ew[ord[i]] - w + 180) - 180;
                    fehler += diff * diff;
                    erg[ord[i]] = Math.toRadians(w);
                }
                if (fehler < besterFehler) {
                    besterFehler = fehler;
                    beste = erg;
                }
            }
        }
        // Weicht ein Abgang mehr als 40° vom Gleisende ab, passt das Muster nicht: lieber radial.
        return besterFehler / n > 40 * 40 ? null : beste;
    }

    private static double norm(double grad) {
        double g = grad % 360;
        return g < 0 ? g + 360 : g;
    }

    private int[] ende(Endpunkt e) {
        Block b = plan.block(e.block());
        Lage l = b == null ? null : b.lagen.get(gleisbild);
        return l == null ? null : l.ende(e.seite());
    }

    /**
     * Blöcke auf Drehscheiben und Schiebebühnen: iTrain setzt Brems- und Stopp-Position fest auf die Mitte, die Felder
     * sind im Blockeditor nicht sichtbar (Handbuch iTrain 6.0); die Visuelle Blockprüfung zeigt sie nur grau an.
     */
    static boolean unveraenderlich(Block b) {
        return b != null && ("turntable".equals(b.typ) || "transfer_table".equals(b.typ) || "transfer".equals(b.typ)
                || "shift_table".equals(b.typ));
    }

    private void kasten(Block b, double x, double y, double w, double h, boolean waag, Color schrift, boolean gestrichelt) {
        boolean dunkel = Einstellungen.dunkel();
        boolean imAktiven = b.name.equals(gewaehlt.get());
        Rectangle r = new Rectangle(x, y, w, h);
        r.setArcWidth(8);
        r.setArcHeight(8);
        Color text = schrift;
        Color f = farbe.apply(b.name);
        boolean grau = unveraenderlich(b);
        if (grau) {
            r.setFill(dunkel ? Color.web("#4a4a4a") : Color.web("#dcdcdc"));
            text = Color.web(dunkel ? "#9a9a9a" : "#8a8a8a");
        } else if (f != null) {
            r.setFill(f);
            text = Color.web("#1a1a1a");
        } else {
            r.setFill(dunkel ? Color.web("#3c3f41") : Color.WHITE);
        }
        r.setStroke(imAktiven ? Color.web("#7c5cc4") : grau ? Color.web("#a0a0a0")
                : (dunkel ? Color.web("#8a8f94") : Color.web("#4b5563")));
        r.setStrokeWidth(imAktiven ? 3 : 1.2);
        if (gestrichelt) {
            r.getStrokeDashArray().setAll(5.0, 3.0);
        }
        Text t = new Text(b.name);
        t.setFont(Font.font(null, FontWeight.BOLD, 11));
        t.setFill(text);
        t.setMouseTransparent(true);
        Bounds tb = t.getLayoutBounds();
        double platz = b.melderListe.isEmpty() || gestrichelt ? 0 : 3;
        if (waag) {
            t.setX(x + (w - tb.getWidth()) / 2);
            t.setY(y + h / 2 + tb.getHeight() / 2 - 3 - platz);
        } else {
            t.setX(x + w / 2 - tb.getWidth() / 2 - platz);
            t.setY(y + h / 2 + tb.getHeight() / 2 - 3);
            t.setRotate(-90);
        }
        StringBuilder tip = new StringBuilder(b.name);
        if (!b.beschreibung.isBlank()) {
            tip.append("\n").append(b.beschreibung);
        }
        tip.append("\n").append(Tr.tr("Typ:")).append(' ').append(b.typ.isBlank() ? "–" : b.typ)
                .append("\n").append(Tr.tr("Länge:")).append(' ')
                .append(b.laenge > 0 ? String.format(Locale.GERMANY, "%.1f cm", b.laenge) : "–")
                .append("\n").append(Tr.tr("Melder:")).append(' ').append(b.melderAnzahl())
                .append("\n").append(Tr.tr("Fahrtrichtung:")).append(' ').append(Tr.tr(switch (b.richtung) {
                    case "single" -> "Einrichtungsverkehr";
                    case "preferred" -> "bevorzugte Richtung";
                    default -> "beide Richtungen";
                }));
        Double zuglaenge = masslinie == null ? null : masslinie.apply(b.name);
        if (zuglaenge != null && !zuglaenge.isNaN()) {
            tip.append("\n").append(Tr.t("Maximale Zuglänge:", "Maximum train length:"))
                    .append(String.format(Locale.GERMANY, " %.0f cm", zuglaenge));
            if (zugZuLang(zuglaenge)) {
                tip.append(String.format(Locale.GERMANY, Tr.t(" (gewählter Zug %.0f cm: zu lang)",
                        " (selected train %.0f cm: too long)"), gewaehlteZuglaenge.get()));
            }
        }
        if (b.rangierabstand != null) {
            tip.append("\n").append(Tr.tr("Rangierabstand:"))
                    .append(String.format(Locale.GERMANY, " %.1f cm", b.rangierabstand));
        }
        Tooltip.install(r, new Tooltip(tip.toString()));
        r.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 1 && e.isStillSincePress()) {
                ereignisse.klick(b.name);
            }
        });
        r.setOnContextMenuRequested(e -> ereignisse.kontext(b.name, r, e.getScreenX(), e.getScreenY()));
        r.setStyle("-fx-cursor: hand;");
        if (richtungsFarbe == null && defekt.test(b.name)) {
            Rectangle rot = new Rectangle(x - 4, y - 4, w + 8, h + 8);
            rot.setArcWidth(12);
            rot.setArcHeight(12);
            rot.setFill(Color.TRANSPARENT);
            rot.setStroke(Color.web("#d32f2f"));
            rot.setStrokeWidth(3);
            rot.setMouseTransparent(true);
            flaeche.getChildren().add(rot);
        }
        flaeche.getChildren().addAll(r, t);
        namen.put(b.name, t);
        if (bearbeitet.test(b.name)) {
            // rechts oben, damit die Maßlinie über dem Kasten frei bleibt (Anwender 20.12.2026)
            double hx = x + w;
            double hy = y - 2;
            javafx.scene.shape.Circle kreis = new javafx.scene.shape.Circle(hx, hy, 8, Color.web("#2e9d4f"));
            kreis.setStroke(Color.WHITE);
            kreis.setStrokeWidth(1.2);
            javafx.scene.shape.Polyline haken = new javafx.scene.shape.Polyline(hx - 4, hy, hx - 1, hy + 3, hx + 4, hy - 3);
            haken.setStroke(Color.WHITE);
            haken.setStrokeWidth(2);
            kreis.setMouseTransparent(true);
            haken.setMouseTransparent(true);
            Tooltip.install(kreis, new Tooltip(Tr.tr("Änderungen für Schreiben übernommen")));
            flaeche.getChildren().addAll(kreis, haken);
        }
        kaesten.merge(b.name, new double[]{x, y, w, h}, (alt, neu) -> {
            double x0 = Math.min(alt[0], neu[0]);
            double y0 = Math.min(alt[1], neu[1]);
            return new double[]{x0, y0, Math.max(alt[0] + alt[2], neu[0] + neu[2]) - x0,
                    Math.max(alt[1] + alt[3], neu[1] + neu[3]) - y0};
        });
    }
}
