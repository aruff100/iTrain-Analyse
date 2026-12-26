package com.example.itrain_analyse;

import com.example.itrain_analyse.Blockplan.Block;
import com.example.itrain_analyse.Blockplan.Endpunkt;
import com.example.itrain_analyse.Blockplan.Lage;
import com.example.itrain_analyse.Blockplan.Seite;
import com.example.itrain_analyse.Blockplan.Verbindung;
import com.example.itrain_analyse.Blockplan.Zug;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Baut den {@link Blockplan} aus einer geladenen iTrain-Datei.
 * <p>
 * Verbindungen: jeder Block hat in &lt;prev&gt; und &lt;next&gt; einen &lt;side-block&gt;-Baum. Darin
 * führen verschachtelte &lt;turnout&gt; zu Blättern &lt;block name side&gt; = dem Nachbarblock und dessen
 * Ende. iTrain speichert diese Bäume selbst (aus dem Gleisbild berechnet); jede Verbindung steht in
 * der Regel bei beiden Blöcken und wird hier nur einmal übernommen.
 * <p>
 * Lage: im Gleisbild (switchboards/switchboard/track) stehen alle Kacheln als eine fortlaufende Kette;
 * &lt;grid gridX gridY&gt; setzt die Position neu, jede Kachel belegt "size" Zellen in "direction",
 * "follow" bestimmt nur den Schritt nach der letzten Zelle. Blöcke ohne eigenes &lt;grid&gt; setzen am
 * Ende des vorigen Elements fort (geprüft an KloaGere_komplett.tcdz). Geprüft an Kurpfalz_860_V6.tcdz (iTrain 6): die erste Zelle liegt am Ende
 * "prev", die letzte am Ende "next".
 */
public final class BlockplanLeser {

    private static final Map<String, int[]> SCHRITT = Map.of(
            "E", new int[]{1, 0}, "W", new int[]{-1, 0}, "N", new int[]{0, -1}, "S", new int[]{0, 1},
            "NE", new int[]{1, -1}, "NW", new int[]{-1, -1}, "SE", new int[]{1, 1}, "SW", new int[]{-1, 1});

    private BlockplanLeser() {
    }

    public static Blockplan lies(XmlNode root) {
        Blockplan plan = new Blockplan();
        XmlNode ci = root.findChild("control-items");
        if (ci == null) {
            plan.hinweise.add("Die Datei enthält keine control-items.");
            return plan;
        }
        // Rückmelder: Länge, Seite und Typ aus control-items/feedbacks
        Map<String, String[]> melderDaten = new HashMap<>();
        XmlNode feedbacks = ci.findChild("feedbacks");
        if (feedbacks != null) {
            for (XmlNode f : feedbacks.getChildren()) {
                if ("feedback".equals(f.getTagName()) && f.getAttribute("name") != null) {
                    XmlNode l = f.findChild("length");
                    melderDaten.put(f.getAttribute("name"), new String[]{l == null ? null : l.getTextContent(),
                            nz(f.getAttribute("side")), nz(f.getAttribute("type"))});
                }
            }
        }
        // Rückmelder vom Typ Taster (button) zeichnet iTrain ohne Gleisstück (Anwender 16.12.2026)
        java.util.Set<String> taster = new java.util.HashSet<>();
        melderDaten.forEach((n, d) -> {
            if ("button".equals(d[2])) {
                taster.add(n);
            }
        });
        TASTER.set(taster);
        XmlNode blocks = ci.findChild("blocks");
        Map<String, List<String[]>> roh = new LinkedHashMap<>();
        if (blocks != null) {
            for (XmlNode b : blocks.getChildren()) {
                if (!"block".equals(b.getTagName()) || b.getAttribute("name") == null) {
                    continue;
                }
                Block block = new Block(b.getAttribute("name"));
                block.typ = nz(b.getAttribute("type"));
                block.richtung = nz(b.getAttribute("direction"));
                XmlNode len = b.findChild("length");
                block.laenge = zahl(len == null ? null : len.getTextContent());
                XmlNode fbs = b.findChild("feedbacks");
                if (fbs != null) {
                    for (XmlNode f : fbs.getChildren()) {
                        if ("feedback".equals(f.getTagName())) {
                            block.melder.add(nz(f.getAttribute("name")));
                            block.melderPositionen.add(zahl(f.getAttribute("position")));
                        }
                    }
                    melderImBlock(block, fbs, melderDaten);
                }
                XmlNode shunt = b.findChild("shunt");
                if (shunt != null && shunt.getAttribute("distance") != null) {
                    block.rangierabstand = zahl(shunt.getAttribute("distance"));
                }
                block.polaritaet = nz(b.getAttribute("polarity"));
                for (Seite s : Seite.values()) {
                    XmlNode sx = b.findChild(s.xml);
                    XmlNode pos = sx == null ? null : sx.findChild("positions");
                    if (pos != null) {
                        block.positionen[s == Seite.PREV ? 0 : 1] = new Double[]{wert(pos, "clearance"),
                                wert(pos, "brake"), wert(pos, "stop")};
                    }
                    // Anwender 17.12.2026: „nicht halten“ je Fahrtrichtung
                    block.keinHalt[s == Seite.PREV ? 0 : 1] = sx != null && "true".equals(sx.getAttribute("nostop"));
                }
                XmlNode opts = b.findChild("options");
                if (opts != null) {
                    for (XmlNode o : opts.getChildren()) {
                        if ("option".equals(o.getTagName()) && o.getTextContent() != null) {
                            block.optionen.add(o.getTextContent().trim());
                        }
                    }
                }
                XmlNode desc = b.findChild("description");
                block.beschreibung = desc == null ? "" : nz(desc.getTextContent());
                plan.bloecke.put(block.name, block);
                for (Seite s : Seite.values()) {
                    XmlNode seite = b.findChild(s.xml);
                    XmlNode sb = seite == null ? null : seite.findChild("side-block");
                    if (sb != null) {
                        // Direkte Form <side-block name="B2" side="prev"/> (der Nachbar steht am side-block selbst),
                        // sonst verschachtelt über Weichen (iTrain-Analyse, Prompt XML-Kurzreferenz)
                        if (sb.getAttribute("name") != null) {
                            Seite ns = Seite.ausXml(sb.getAttribute("side"));
                            fuegeHinzu(plan, new Endpunkt(block.name, s),
                                    new Endpunkt(sb.getAttribute("name"), ns == null ? Seite.PREV : ns), new ArrayList<>());
                        }
                        sammle(plan, new Endpunkt(block.name, s), sb, new ArrayList<>(), new ArrayList<>());
                    }
                }
            }
        }
        leseDrehscheiben(ci);
        keineWeichen(plan, ci);
        leseGleisbilder(plan, root.findChild("switchboards"));
        leseZuege(plan, ci);
        for (String kat : List.of("stations", "train-routes", "actions")) {
            Map<String, String> m = new LinkedHashMap<>();
            XmlNode k = ci.findChild(kat);
            if (k != null) {
                for (XmlNode e : k.getChildren()) {
                    if (e.getAttribute("name") != null) {
                        XmlNode d = e.findChild("description");
                        m.put(e.getAttribute("name"), d == null ? "" : nz(d.getTextContent()));
                    }
                }
            }
            plan.namen.put(kat, m);
        }
        XmlNode stations = ci.findChild("stations");
        if (stations != null) {
            for (XmlNode st : stations.getChildren()) {
                if (!"station".equals(st.getTagName()) || st.getAttribute("name") == null) {
                    continue;
                }
                Map<String, String> gl = new LinkedHashMap<>();
                XmlNode bl = st.findChild("blocks");
                if (bl != null) {
                    for (XmlNode x : bl.getChildren()) {
                        if ("block".equals(x.getTagName()) && x.getAttribute("name") != null) {
                            gl.put(x.getAttribute("name"), nz(x.getAttribute("side")));
                        }
                    }
                }
                plan.bahnhoefe.put(st.getAttribute("name"), new Blockplan.Bahnhof(st.getAttribute("name"),
                        nz(st.getAttribute("type")), nz(st.getAttribute("selection")), gl));
            }
        }
        for (Block b : plan.bloecke.values()) {
            if (b.lagen.isEmpty()) {
                plan.hinweise.add("Block " + b.name + " steht in keinem Gleisbild.");
            }
        }
        return plan;
    }

    /**
     * Sammelt die Blöcke unter einem side-block-Baum. {@code lagen} läuft parallel zu {@code pfad}: Die Lage einer
     * Weiche ist der Platz des Zweigs, in den der Weg weiterführt, plus ihr Attribut offset (Index des ersten
     * aufgeführten Zweigs; bei Fahrt gegen die Spitze steht nur ein Zweig mit offset da). Beispiel Thalhausen:
     * &lt;turnout name="SB1/L19" offset="1"&gt; mit einem Kind = Abzweig. -1 = keine Weiche (z. B. Relais).
     */
    /** Relais und Schiebebühnen sammeln: sie stehen in Blockverbindungen wie Weichen, sind aber keine. */
    private static void keineWeichen(Blockplan plan, XmlNode n) {
        if (n == null) {
            return;
        }
        for (XmlNode c : n.getChildren()) {
            String name = c.getAttribute("name");
            if (name != null && ("relay".equals(c.getTagName()) || "shift-table".equals(c.getTagName()))) {
                plan.keineWeichen.add(name);
                if ("shift-table".equals(c.getTagName())) {
                    plan.schiebebuehnenNamen.add(name);
                }
            }
            keineWeichen(plan, c);
        }
    }

    private static void sammle(Blockplan plan, Endpunkt von, XmlNode knoten, List<String> pfad, List<Integer> lagen) {
        boolean weiche = "turnout".equals(knoten.getTagName()) && !pfad.isEmpty();
        int basis = 0;
        if (weiche && knoten.getAttribute("offset") != null) {
            try {
                basis = Integer.parseInt(knoten.getAttribute("offset").trim());
            } catch (NumberFormatException ex) {
                basis = 0;
            }
        }
        int platz = 0;
        for (XmlNode c : knoten.getChildren()) {
            String tag = c.getTagName();
            int zweig = basis + platz++;
            List<Integer> l = lagen;
            if (weiche) {
                l = new ArrayList<>(lagen);
                l.set(l.size() - 1, zweig);
            }
            if ("block".equals(tag)) {
                String name = c.getAttribute("name");
                if (name == null) {
                    continue;
                }
                Seite s = Seite.ausXml(c.getAttribute("side"));
                Endpunkt nach = new Endpunkt(name, s == null ? Seite.PREV : s);
                fuegeHinzu(plan, von, nach, pfad, l);
            } else if (c.getAttribute("name") != null) {
                List<String> weiter = new ArrayList<>(pfad);
                weiter.add(c.getAttribute("name"));
                List<Integer> wl = new ArrayList<>(l);
                wl.add(-1);
                sammle(plan, von, c, weiter, wl);
            } else {
                sammle(plan, von, c, pfad, l);
            }
        }
    }

    private static boolean belegt(String typ) {
        return typ == null || typ.isBlank() || "occupancy".equals(typ);
    }

    /**
     * Rückmelder eines Blocks mit Lage: Position aus dem Block (fehlt sie, schließt der Melder an den
     * vorigen an), Länge aus dem Rückmelder (fehlt sie, reicht er bis zum nächsten Melder bzw. Blockende).
     */
    private static void melderImBlock(Block block, XmlNode fbs, Map<String, String[]> daten) {
        List<Object[]> roh = new ArrayList<>();
        double weiter = 0;
        for (XmlNode f : fbs.getChildren()) {
            if (!"feedback".equals(f.getTagName()) || f.getAttribute("name") == null) {
                continue;
            }
            String[] d = daten.getOrDefault(f.getAttribute("name"), new String[]{null, "", ""});
            double pos = f.getAttribute("position") != null ? zahl(f.getAttribute("position")) : weiter;
            double len = d[0] != null ? zahl(d[0]) : 0;
            roh.add(new Object[]{f.getAttribute("name"), pos, len, d[1], d[2]});
            weiter = pos + len;
        }
        roh.sort(java.util.Comparator.comparingDouble(o -> (double) o[1]));
        for (int i = 0; i < roh.size(); i++) {
            Object[] o = roh.get(i);
            double pos = (double) o[1];
            double len = (double) o[2];
            // Nur Belegtmelder haben eine Länge; Lichtschranke, Reedkontakt usw. nur eine Position (Handbuch S. 115;
            // Marc, 26.12.2026). Fehlt die Länge eines Belegtmelders, reicht er bis zum nächsten Belegtmelder.
            if (len <= 0 && belegt((String) o[4])) {
                double ende = block.laenge;
                for (int j = i + 1; j < roh.size(); j++) {
                    if (belegt((String) roh.get(j)[4])) {
                        ende = (double) roh.get(j)[1];
                        break;
                    }
                }
                len = Math.max(0, ende - pos);
            }
            block.melderListe.add(new Blockplan.Melder((String) o[0], pos, len, (String) o[3], (String) o[4]));
        }
    }

    private static void fuegeHinzu(Blockplan plan, Endpunkt a, Endpunkt b, List<String> weichen) {
        fuegeHinzu(plan, a, b, weichen, List.of());
    }

    private static void fuegeHinzu(Blockplan plan, Endpunkt a, Endpunkt b, List<String> weichen, List<Integer> lagen) {
        for (int i = 0; i < plan.verbindungen.size(); i++) {
            Verbindung v = plan.verbindungen.get(i);
            boolean gleicheEnden = (v.a().equals(a) && v.b().equals(b)) || (v.a().equals(b) && v.b().equals(a));
            if (!gleicheEnden) {
                continue;
            }
            if (new TreeSet<>(v.weichen()).equals(new TreeSet<>(weichen))) {
                return;
            }
            // Manche Dateien führen dieselbe Verbindung einmal mit und einmal ohne Weichen: die Fassung mit
            // Weichen gilt, sonst würde sie als direkte (gestrichelte) Verbindung gezeichnet.
            if (weichen.isEmpty()) {
                return;
            }
            if (v.weichen().isEmpty()) {
                plan.verbindungen.set(i, new Verbindung(a, b, List.copyOf(weichen), List.copyOf(lagen)));
                return;
            }
        }
        plan.verbindungen.add(new Verbindung(a, b, List.copyOf(weichen), List.copyOf(lagen)));
    }

    /** Namen der Rückmelder vom Typ „button“ (Taster): im Gleisbild ohne Gleisstück. */
    private static final ThreadLocal<java.util.Set<String>> TASTER = ThreadLocal.withInitial(java.util.HashSet::new);

    /** Rückmelde-Element eines Tasters: kein Gleis, nur Anzeige. */
    private static boolean tasterElement(XmlNode item) {
        if (!"feedback-item".equals(item.getTagName())) {
            return false;
        }
        XmlNode f = item.findChild("feedback");
        return f != null && TASTER.get().contains(f.getAttribute("name"));
    }

    /** Abgänge der Drehscheiben: Name → Schritte, letzter Wert = Anzahl Schritte je Umdrehung. */
    private static final ThreadLocal<Map<String, List<Integer>>> DS_ABGAENGE = ThreadLocal.withInitial(HashMap::new);

    private static void leseDrehscheiben(XmlNode ci) {
        Map<String, List<Integer>> m = new HashMap<>();
        DS_ABGAENGE.set(m);
        for (XmlNode kat : ci.getChildren()) {
            for (XmlNode t : kat.getChildren()) {
                XmlNode con = "turntable".equals(t.getTagName()) ? t.findChild("connections") : null;
                if (con == null || t.getAttribute("name") == null) {
                    continue;
                }
                List<Integer> schritte = new ArrayList<>();
                for (XmlNode c : con.getChildren()) {
                    if (c.getAttribute("step") != null) {
                        schritte.add((int) zahl(c.getAttribute("step")));
                    }
                }
                schritte.add((int) Math.max(1, zahl(con.getAttribute("max"))));
                m.put(t.getAttribute("name"), schritte);
            }
        }
    }

    private static void leseGleisbilder(Blockplan plan, XmlNode switchboards) {
        if (switchboards == null) {
            return;
        }
        int nr = 0;
        for (XmlNode sb : switchboards.getChildren()) {
            if (!"switchboard".equals(sb.getTagName())) {
                continue;
            }
            nr++;
            String titel = sb.getAttribute("title");
            if (titel == null || titel.isBlank()) {
                titel = "Gleisbild " + nr;
            }
            while (plan.gleisbilder.contains(titel)) {
                titel = titel + " (" + nr + ")";
            }
            plan.gleisbilder.add(titel);
            Map<String, int[]> weichen = new HashMap<>();
            plan.weichen.put(titel, weichen);
            List<double[]> frei = new ArrayList<>();
            plan.freieGleise.put(titel, frei);
            List<Blockplan.Drehscheibe> scheiben = new ArrayList<>();
            plan.drehscheiben.put(titel, scheiben);
            List<double[]> buehnen = new ArrayList<>();
            plan.schiebebuehnen.put(titel, buehnen);
            List<double[]> bsFlaechen = new ArrayList<>();
            plan.bahnsteige.put(titel, bsFlaechen);
            // Schiebebühnen stehen meist in der Ebene <other> (Walter: „Zugmagazin“), mit eigenem <grid>
            XmlNode andere = sb.findChild("other");
            if (andere != null) {
                double gx = 0;
                double gy = 0;
                for (XmlNode e : andere.getChildren()) {
                    if ("grid".equals(e.getTagName())) {
                        gx = zahl(e.getAttribute("gridX"));
                        gy = zahl(e.getAttribute("gridY"));
                    } else if ("platform-item".equals(e.getTagName())) {
                        bsFlaechen.add(new double[]{gx, gy, Math.max(1, zahl(e.getAttribute("gridWidth"))),
                                Math.max(1, zahl(e.getAttribute("gridHeight")))});
                    } else if ("shift-table-item".equals(e.getTagName())) {
                        buehnen.add(new double[]{gx, gy, Math.max(1, zahl(e.getAttribute("gridWidth"))),
                                Math.max(1, zahl(e.getAttribute("gridHeight")))});
                    }
                }
            }
            XmlNode track = sb.findChild("track");
            if (track == null) {
                continue;
            }
            // Ein Lauf über das ganze Gleisbild: iTrain speichert die Kacheln als fortlaufende Kette.
            // <grid> setzt die Position neu; Elemente ohne eigenes <grid> setzen dort fort, wo das
            // vorige aufgehört hat (z. B. Blöcke einer Gleiswendel).
            Lauf lauf = new Lauf();
            Strang freiStrang = new Strang();
            Map<String, Strang> blockStraenge = new LinkedHashMap<>();
            for (XmlNode e : track.getChildren()) {
                String tag = e.getTagName();
                if ("grid".equals(tag)) {
                    lauf.setze(e, freiStrang, false);
                    continue;
                }
                if ("shift-table-item".equals(tag)) {
                    // Schiebebühne / Zugmagazin: Fläche merken, als Rahmen gezeichnet (Walter: „Zugmagazin“)
                    buehnen.add(new double[]{lauf.x, lauf.y, Math.max(1, zahl(e.getAttribute("gridWidth"))),
                            Math.max(1, zahl(e.getAttribute("gridHeight")))});
                    freiStrang.bruch();
                    continue;
                }
                if ("platform-item".equals(tag)) {
                    bsFlaechen.add(new double[]{lauf.x, lauf.y, Math.max(1, zahl(e.getAttribute("gridWidth"))),
                            Math.max(1, zahl(e.getAttribute("gridHeight")))});
                }
                if ("turntable-item".equals(tag)) {
                    // Drehscheibe direkt im Gleisbild, ohne Gruppe (Uwe 23.12.2026, J & S Eisenbahn: Scheibe fehlte)
                    freiStrang.bruch();
                    lauf.herein = null;
                    Blockplan.Drehscheibe ds = drehscheibe(e, lauf.x, lauf.y, null);
                    if (ds != null) {
                        scheiben.add(ds);
                        weichen.putIfAbsent(ds.name(), new int[]{(int) Math.round(ds.x()), (int) Math.round(ds.y())});
                    }
                    continue;
                }
                if (tag.endsWith("-item")) {
                    // einzelne benannte Gleisstücke ohne Block = Anzeigen (z. B. Gleisnummern), kein Gleis
                    boolean anzeige = "track-item".equals(tag) && e.findChild("track") != null;
                    lauf.kachel(e, anzeige ? new Strang() : freiStrang, null, weichen);
                    if ("link-item".equals(tag)) {
                        plan.linksOhneBlock.merge(titel, 1, Integer::sum);
                    }
                    continue;
                }
                // Ein Block kann in mehreren Elementen gleichen Namens stehen (iTrain teilt ihn z. B. hinter
                // einem Prellbock auf); alle Teile gehören zu einem Strang.
                String name = e.getAttribute("name");
                boolean istBlock = "block".equals(tag) && name != null && plan.bloecke.containsKey(name);
                Strang s = istBlock ? blockStraenge.computeIfAbsent(name, n -> new Strang()) : new Strang();
                List<XmlNode> items = e.getChildren();
                for (int ii = 0; ii < items.size(); ii++) {
                    XmlNode item = items.get(ii);
                    if ("grid".equals(item.getTagName())) {
                        // Vor einer Drehscheibe nie eine Lücke überbrücken: die Scheibe ist kein Gleisstück
                        // in Fortsetzung des vorigen Teils (sonst Strich quer über die Scheibe).
                        boolean vorScheibe = ii + 1 < items.size()
                                && "turntable-item".equals(items.get(ii + 1).getTagName());
                        lauf.setze(item, s, !vorScheibe);
                    } else if ("turntable-item".equals(item.getTagName())) {
                        s.bruch();
                        lauf.herein = null;
                        Blockplan.Drehscheibe ds = drehscheibe(item, lauf.x, lauf.y, "block".equals(tag) ? name : null);
                        if (ds != null) {
                            scheiben.add(ds);
                            weichen.putIfAbsent(ds.name(), new int[]{(int) Math.round(ds.x()), (int) Math.round(ds.y())});
                            s.add(new int[]{(int) Math.round(ds.x()), (int) Math.round(ds.y())}, "E");
                        }
                    } else if (item.getTagName().endsWith("-item")) {
                        lauf.kachel(item, s, "turnout".equals(tag) ? e.getAttribute("name") : null, weichen);
                        if ("link-item".equals(item.getTagName())) {
                            s.linkMarkieren();
                            if (istBlock) {
                                plan.linksJeBlock.merge(name, 1, Integer::sum);
                            } else {
                                plan.linksOhneBlock.merge(titel, 1, Integer::sum);
                            }
                        }
                    }
                }
                if (!istBlock) {
                    frei.addAll(s.kacheln);
                }
                // nach einem Element beginnt ein freies Gleisstück immer neu
                freiStrang.bruch();
            }
            frei.addAll(freiStrang.kacheln);
            for (Map.Entry<String, Strang> bs : blockStraenge.entrySet()) {
                if (!bs.getValue().leer()) {
                    plan.bloecke.get(bs.getKey()).lagen.put(titel, bs.getValue().lage());
                }
            }
            lauf.kreuzungenAufloesen();
            lauf.boegenAufloesen();
            lauf.anzeigenEntfernen(frei);
            // auch, wenn iTrain den Melder in die Liste eines Blocks geschrieben hat (Steinthal, HB Bl14)
            for (Map.Entry<String, Strang> bs : blockStraenge.entrySet()) {
                if (!bs.getValue().leer()) {
                    lauf.anzeigenEntfernen(plan.bloecke.get(bs.getKey()).lagen.get(titel).striche());
                }
            }
            for (Blockplan.Drehscheibe ds : scheiben) {
                lauf.offeneEnden(ds);
            }
            plan.bruecken.put(titel, lauf.bruecken);
        }
    }

    /** Kacheln, die kein Gleis sind: sie belegen eine Zelle, werden aber nicht als Strecke gezeichnet. */
    private static final java.util.Set<String> KEIN_GLEIS = java.util.Set.of("text-item", "building-item",
            "light-item", "action-item", "image-item", "clock-item", "aspect-item", "booster-item",
            "control-item", "platform-item", "shape-item", "sound-item", "station-item", "relay-item");

    /**
     * Drehscheibe: Kreis mit Durchmesser = Höhe des Bereichs, Stummel bis an den Rand des Bereichs.
     * Winkel je Abgang (im Uhrzeigersinn ab Osten) = 270° + (Schritt + offset) · 360°/Schritte: Schritt 0 liegt
     * oben, offset dreht in ganzen Schritten. Geprüft an Arbeitszimmer (24 Schritte, offset 1, Anwender
     * 16.12.2026), Kurpfalz_860_V6 (48, offset 8) und Singen-Seetal (30, offset 28) gegen die Gleisenden am Rand.
     */
    private static Blockplan.Drehscheibe drehscheibe(XmlNode item, int x, int y, String block) {
        XmlNode t = item.findChild("turntable");
        if (t == null || t.getAttribute("name") == null) {
            return null;
        }
        double w = Math.max(1, zahl(item.getAttribute("gridWidth")));
        double h = Math.max(1, zahl(item.getAttribute("gridHeight")));
        double r = Math.min(w, h) / 2.0;
        double stummel = Math.max(1, (Math.max(w, h) - Math.min(w, h)) / 2.0);
        List<Double> winkel = new ArrayList<>();
        List<Integer> ab = DS_ABGAENGE.get().get(t.getAttribute("name"));
        if (ab != null && ab.size() > 1) {
            int max = ab.get(ab.size() - 1);
            double offset = zahl(item.getAttribute("offset"));
            for (int i = 0; i < ab.size() - 1; i++) {
                winkel.add(270.0 + (ab.get(i) + offset) * 360.0 / max);
            }
        }
        return new Blockplan.Drehscheibe(t.getAttribute("name"), x + (w - 1) / 2.0, y + (h - 1) / 2.0, r, stummel, winkel,
                new ArrayList<>(), block);
    }

    private static int[] schritt(String richtung) {
        return richtung == null ? null : SCHRITT.get(richtung);
    }

    /** Himmelsrichtungen im Uhrzeigersinn, für Weichenabzweige (rechts = +45°, links = -45°). */
    private static final List<String> KOMPASS = List.of("N", "NE", "E", "SE", "S", "SW", "W", "NW");

    private static String drehe(String richtung, int achtel) {
        int i = KOMPASS.indexOf(richtung);
        return i < 0 ? null : KOMPASS.get(Math.floorMod(i + achtel, 8));
    }

    /** Laufende Position im Raster. */
    private static final class Lauf {
        int x;
        int y;
        /** Fahrtrichtung, mit der die Kette in die aktuelle Zelle hineinläuft (für Bögen). */
        int[] herein;

        void setze(XmlNode grid, Strang s, boolean imElement) {
            int nx = (int) zahl(grid.getAttribute("gridX"));
            int ny = (int) zahl(grid.getAttribute("gridY"));
            int dx = nx - x;
            int dy = ny - y;
            // Innerhalb eines Blocks darf iTrain Zellen überspringen (Beschriftung, Kreuzung, Brücke).
            // Liegt der neue Start in Fahrtrichtung, ist es dasselbe Gleis: die Lücke wird überbrückt.
            int k = 0;
            if (imElement && herein != null && !s.leer()) {
                for (int i = 1; i <= 8; i++) {
                    if (dx == herein[0] * i && dy == herein[1] * i) {
                        k = i;
                        break;
                    }
                }
            }
            if (k > 0) {
                s.kacheln.add(new double[]{x - herein[0] / 2.0, y - herein[1] / 2.0, nx - herein[0] / 2.0, ny - herein[1] / 2.0});
                // Übersprungene Zellen gelten als durchgehendes Gleis, sonst wirken die Enden davor und
                // dahinter wie offene Gleisenden (z. B. Gleisnummer vor einer Drehscheibe).
                for (int i = 0; i < k; i++) {
                    anschluss(x + herein[0] * i, y + herein[1] * i, herein);
                    anschluss(x + herein[0] * i, y + herein[1] * i, new int[]{-herein[0], -herein[1]});
                }
            } else if (dx != 0 || dy != 0) {
                s.bruch();
                herein = null;
            }
            x = nx;
            y = ny;
        }

        /**
         * Eine Kachel: "size" Zellen in Richtung "direction". "follow" gibt nur an, in welche Richtung es
         * nach der letzten Zelle weitergeht (Signal oder Weiche entgegen der Kette, oder Sprung zum
         * nächsten Element). Jede Zelle wird wie im Gleisbild als kurzes Stück von Kante zu Kante
         * gezeichnet, Bögen knicken in der ersten Zelle, Weichen bekommen ihre Abzweige.
         */
        /** Anschlüsse je Zelle als Bitmaske der 8 Richtungen (Index in KOMPASS), für die Bögen. */
        private final Map<Long, Integer> anschluesse = new HashMap<>();
        /** Kreuzungen: Lage der zweiten Achse wird nach dem Lauf aus den Nachbarzellen bestimmt. */
        private final List<Object[]> offeneKreuzungen = new ArrayList<>();
        /** Bögen ohne "start": Eintritt wird nach dem Lauf aus den Nachbarzellen bestimmt. */
        private final List<Object[]> offeneBoegen = new ArrayList<>();
        /** Rückmelder außerhalb von Blöcken: Kacheln, erste und letzte Zelle, Richtung. */
        private final List<Object[]> freieMelder = new ArrayList<>();
        /** Gleisstücke auf einer Brücke (layer), über den anderen Gleisen zu zeichnen. */
        final List<double[]> bruecken = new ArrayList<>();

        private static long schluessel(int x, int y) {
            return ((long) x << 32) ^ (y & 0xffffffffL);
        }

        private static int index(int[] v) {
            for (int i = 0; i < 8; i++) {
                int[] k = SCHRITT.get(KOMPASS.get(i));
                if (k[0] == v[0] && k[1] == v[1]) {
                    return i;
                }
            }
            return -1;
        }

        private static int[] vektor(int index) {
            return SCHRITT.get(KOMPASS.get(Math.floorMod(index, 8)));
        }

        private void anschluss(int x, int y, int[] v) {
            if (v != null) {
                anschluesse.merge(schluessel(x, y), 1 << index(v), (p, q) -> p | q);
            }
        }

        private boolean hatAnschluss(int x, int y, int richtung) {
            Integer m = anschluesse.get(schluessel(x, y));
            return m != null && (m & (1 << Math.floorMod(richtung, 8))) != 0;
        }

        /**
         * Nach dem Lauf: Eintritt jedes offenen Bogens = die Seite, an der eine Nachbarzelle wirklich
         * anschließt (gerade weiter, 45° oder 90° Knick). Ohne passenden Nachbarn gilt die Richtung der
         * Kette davor.
         */
        void kreuzungenAufloesen() {
            for (Object[] o : offeneKreuzungen) {
                int x = (int) o[0];
                int y = (int) o[1];
                int d = (int) o[2];
                boolean fest = (boolean) o[6];
                // Doppelkreuzungsweichen kreuzen immer unter 45°, feste Kreuzungen auch unter 90°
                int[] kandidaten = fest ? new int[]{-1, 1, 2} : new int[]{-1, 1};
                int bester = -1;
                int besteZahl = -1;
                for (int k : kandidaten) {
                    int q = Math.floorMod(d + k, 8);
                    int zahl = 0;
                    for (int p : new int[]{q, q + 4}) {
                        int[] v = vektor(p);
                        if (hatAnschluss(x + v[0], y + v[1], p + 4)) {
                            zahl++;
                        }
                    }
                    if (zahl > besteZahl) {
                        besteZahl = zahl;
                        bester = q;
                    }
                }
                int[] q = vektor(bester);
                int[] dv = vektor(d);
                double[] achse = (double[]) o[3];
                achse[0] = x - q[0] / 2.0;
                achse[1] = y - q[1] / 2.0;
                achse[2] = x + q[0] / 2.0;
                achse[3] = y + q[1] / 2.0;
                anschluss(x, y, q);
                anschluss(x, y, new int[]{-q[0], -q[1]});
                // Bogenverbindungen der Doppelkreuzungsweiche: die beiden flachen Übergänge (135°)
                double[] s1 = (double[]) o[4];
                double[] s2 = (double[]) o[5];
                if (s1 != null) {
                    setzeBogen(s1, x, y, new int[]{-dv[0], -dv[1]}, q);
                }
                if (s2 != null) {
                    setzeBogen(s2, x, y, dv, new int[]{-q[0], -q[1]});
                }
            }
        }

        private static void setzeBogen(double[] k, int x, int y, int[] von, int[] nach) {
            k[0] = x + von[0] / 2.0;
            k[1] = y + von[1] / 2.0;
            k[2] = x;
            k[3] = y;
            k[4] = x + nach[0] / 2.0;
            k[5] = y + nach[1] / 2.0;
        }

        /**
         * Rückmelder ohne Gleis an beiden Enden sind nur Anzeigen (iTrain zeigt eine Raute), kein Gleis
         * (Uwe 22.12.2026, Steinthal: „Melder, die keinen Gleisanschluss haben“).
         */
        void anzeigenEntfernen(List<double[]> frei) {
            for (Object[] o : freieMelder) {
                int[] a = (int[]) o[1];
                int[] e = (int[]) o[2];
                int[] d = (int[]) o[3];
                int p = index(d);
                if (!hatAnschluss(a[0] - d[0], a[1] - d[1], p) && !hatAnschluss(e[0] + d[0], e[1] + d[1], p + 4)) {
                    @SuppressWarnings("unchecked")
                    List<double[]> weg = (List<double[]>) o[0];
                    frei.removeIf(k -> weg.stream().anyMatch(w -> w == k));
                }
            }
        }

        void boegenAufloesen() {
            for (Object[] o : offeneBoegen) {
                double[] k = (double[]) o[0];
                int x = (int) o[1];
                int y = (int) o[2];
                int aus = (int) o[3];
                int vorher = (int) o[4];
                int gegen = aus + 4;
                int bester = -1;
                int besteWertung = Integer.MAX_VALUE;
                for (int dreh : new int[]{0, 1, -1, 2, -2}) {
                    int p = Math.floorMod(gegen + dreh, 8);
                    int[] v = vektor(p);
                    if (hatAnschluss(x + v[0], y + v[1], p + 4)) {
                        int wertung = vorher < 0 ? Math.abs(dreh) : Math.abs(Math.floorMod(p - (vorher + 4) + 4, 8) - 4);
                        if (wertung < besteWertung) {
                            besteWertung = wertung;
                            bester = p;
                        }
                    }
                }
                if (bester < 0) {
                    bester = vorher >= 0 ? vorher + 4 : gegen;
                }
                int[] e = vektor(bester);
                k[0] = x + e[0] / 2.0;
                k[1] = y + e[1] / 2.0;
                // Eintritt als Anschluss eintragen, sonst gilt das Nachbargleis als offenes Ende
                anschluss(x, y, e);
            }
        }

        /** Offene Gleisenden nahe der Drehscheibe, die zur Scheibe hin zeigen. */
        void offeneEnden(Blockplan.Drehscheibe ds) {
            double reichweite = ds.radius() + ds.stummel() + 3;
            for (Map.Entry<Long, Integer> e : anschluesse.entrySet()) {
                int x = (int) (e.getKey() >> 32);
                int y = (int) (long) e.getKey().intValue();
                for (int p = 0; p < 8; p++) {
                    if ((e.getValue() & (1 << p)) == 0) {
                        continue;
                    }
                    int[] v = vektor(p);
                    if (hatAnschluss(x + v[0], y + v[1], p + 4)) {
                        continue;
                    }
                    double ex = x + v[0] / 2.0;
                    double ey = y + v[1] / 2.0;
                    double dx = ds.x() - ex;
                    double dy = ds.y() - ey;
                    double abstand = Math.hypot(dx, dy);
                    if (abstand > reichweite || abstand < ds.radius() - 0.5) {
                        continue;
                    }
                    // Das Gleis muss ungefähr auf die Scheibe zeigen (höchstens ca. 45° daneben). Kurze
                    // Gleisstücke neben der Scheibe, etwa ein Endlagenmelder als Legende, bleiben frei.
                    if ((v[0] * dx + v[1] * dy) / (Math.hypot(v[0], v[1]) * abstand) < 0.7) {
                        continue;
                    }
                    ds.enden().add(new double[]{ex, ey, v[0], v[1]});
                }
            }
        }

        void kachel(XmlNode item, Strang s, String weichenName, Map<String, int[]> weichen) {
            String tag = item.getTagName();
            String richtung = item.getAttribute("direction");
            int[] d = schritt(richtung);
            int[] f = item.getAttribute("follow") != null ? schritt(item.getAttribute("follow")) : d;
            int size = (int) Math.max(1, zahl(item.getAttribute("size")));
            boolean gleis = !KEIN_GLEIS.contains(tag) && !tasterElement(item);
            if (!gleis) {
                s.bruch();
            }
            int[] erste = {x, y};
            int[] letzte = erste;
            int vorher = s.kacheln.size();
            for (int i = 0; i < size; i++) {
                int[] zelle = {x, y};
                letzte = zelle;
                if (gleis) {
                    s.add(zelle, "block-item".equals(tag) ? richtung : null);
                    if ("turnout-item".equals(tag) && i > 0 && d != null) {
                        // Weiche über mehrere Felder (size > 1): Abzweig nur im ersten Feld, danach gerades Gleis
                        // (Uwe 22.12.2026, Steinthal WB14 und WB10; vorher ein Abzweig je Feld)
                        s.kacheln.add(new double[]{x - d[0] / 2.0, y - d[1] / 2.0, x + d[0] / 2.0, y + d[1] / 2.0});
                        anschluss(x, y, d);
                        anschluss(x, y, new int[]{-d[0], -d[1]});
                    } else if ("turnout-item".equals(tag)) {
                        weiche(s, zelle, richtung, item.getAttribute("type"));
                    } else if ("buffer-item".equals(tag) && d != null) {
                        // Prellbock: Gleis bis kurz vor die Kante in Blickrichtung, dort ein Querbalken
                        int[] q = schritt(drehe(richtung, 2));
                        s.kacheln.add(new double[]{x - d[0] / 2.0, y - d[1] / 2.0, x + d[0] * 0.2, y + d[1] * 0.2});
                        s.kacheln.add(new double[]{x + d[0] * 0.2 - q[0] * 0.3, y + d[1] * 0.2 - q[1] * 0.3,
                                x + d[0] * 0.2 + q[0] * 0.3, y + d[1] * 0.2 + q[1] * 0.3});
                        anschluss(x, y, new int[]{-d[0], -d[1]});
                    } else if ("link-item".equals(tag) && d != null) {
                        // Verknüpfung (Link) zu einer anderen Stelle: Gleis bis zur Mitte, dort ein Ring
                        s.kacheln.add(new double[]{x - d[0] / 2.0, y - d[1] / 2.0, x, y});
                        s.kacheln.add(new double[]{x, y, 0.28});
                        anschluss(x, y, new int[]{-d[0], -d[1]});
                    } else if (tag.contains("curve") && i == 0 && d != null) {
                        // Bogen: von der Eintrittskante über die Zellmitte zur Austrittskante
                        double[] k = {x - d[0] / 2.0, y - d[1] / 2.0, x, y, x + d[0] / 2.0, y + d[1] / 2.0};
                        if (item.getAttribute("start") != null && schritt(item.getAttribute("start")) != null) {
                            int[] ein = schritt(item.getAttribute("start"));
                            k[0] = x - ein[0] / 2.0;
                            k[1] = y - ein[1] / 2.0;
                            anschluss(x, y, new int[]{-ein[0], -ein[1]});
                        } else {
                            offeneBoegen.add(new Object[]{k, x, y, index(d), herein == null ? -1 : index(herein)});
                        }
                        s.kacheln.add(k);
                        anschluss(x, y, d);
                    } else if (d != null) {
                        double[] k = {x - d[0] / 2.0, y - d[1] / 2.0, x + d[0] / 2.0, y + d[1] / 2.0};
                        s.kacheln.add(k);
                        if (item.getAttribute("layer") != null) {
                            bruecken.add(k);
                        }
                        anschluss(x, y, d);
                        anschluss(x, y, new int[]{-d[0], -d[1]});
                    }
                }
                if ("turnout-item".equals(tag) && i == 0) {
                    XmlNode t = item.findChild("turnout");
                    String n = t != null && t.getAttribute("name") != null ? t.getAttribute("name") : weichenName;
                    if (n != null) {
                        weichen.putIfAbsent(n, zelle);
                    }
                }
                int[] schritt = i == size - 1 ? f : d;
                if (schritt != null) {
                    x += schritt[0];
                    y += schritt[1];
                }
            }
            if ("feedback-item".equals(tag) && gleis && d != null) {
                freieMelder.add(new Object[]{new ArrayList<>(s.kacheln.subList(vorher, s.kacheln.size())), erste, letzte, d});
            }
            // Signal/Weiche entgegen der Kette: weiter in "follow"; sonst bleibt die Richtung der Kachel
            boolean entgegen = f != null && d != null && f[0] == -d[0] && f[1] == -d[1];
            herein = entgegen ? f : d;
            if (!gleis) {
                s.bruch();
            }
        }

        /**
         * Weiche: Stammgleis, gerader Strang und Abzweig(e) als Bogen vom Stammgleis aus. Kreuzung
         * ("cross-fixed") = zwei Achsen; Doppelkreuzungsweiche zusätzlich die beiden Bogenverbindungen.
         */
        private void weiche(Strang s, int[] z, String richtung, String typ) {
            int[] d = schritt(richtung);
            if (d == null) {
                return;
            }
            String t = typ == null ? "" : typ;
            if (t.startsWith("curved")) {
                // Bogenweiche: kein gerader Strang, beide Stränge biegen ab (45° und 90°)
                int seite = t.contains("left") ? -1 : 1;
                s.kacheln.add(new double[]{z[0] - d[0] / 2.0, z[1] - d[1] / 2.0, z[0], z[1]});
                anschluss(z[0], z[1], new int[]{-d[0], -d[1]});
                for (int k = 1; k <= 2; k++) {
                    int[] q = schritt(drehe(richtung, seite * k));
                    s.kacheln.add(new double[]{z[0] - d[0] / 2.0, z[1] - d[1] / 2.0, z[0], z[1], z[0] + q[0] / 2.0, z[1] + q[1] / 2.0});
                    anschluss(z[0], z[1], q);
                }
                return;
            }
            if (t.startsWith("y")) {
                // Y-Weiche: kein gerader Strang, beide Stränge 45° links und rechts
                s.kacheln.add(new double[]{z[0] - d[0] / 2.0, z[1] - d[1] / 2.0, z[0], z[1]});
                anschluss(z[0], z[1], new int[]{-d[0], -d[1]});
            } else {
                s.kacheln.add(new double[]{z[0] - d[0] / 2.0, z[1] - d[1] / 2.0, z[0] + d[0] / 2.0, z[1] + d[1] / 2.0});
                anschluss(z[0], z[1], d);
                anschluss(z[0], z[1], new int[]{-d[0], -d[1]});
            }
            if (t.contains("cross") || t.contains("slip")) {
                // Zweite Achse erst nach dem Lauf aus den Nachbarn bestimmen (45° oder 90° zur ersten)
                double[] achse = new double[4];
                double[] slip1 = t.contains("slip") ? new double[6] : null;
                double[] slip2 = t.contains("double") ? new double[6] : null;
                s.kacheln.add(achse);
                if (slip1 != null) {
                    s.kacheln.add(slip1);
                }
                if (slip2 != null) {
                    s.kacheln.add(slip2);
                }
                offeneKreuzungen.add(new Object[]{z[0], z[1], index(d), achse, slip1, slip2, !t.contains("slip")});
                return;
            }
            List<String> abzweige = new ArrayList<>();
            if (t.contains("right") || t.contains("three") || t.startsWith("y")) {
                abzweige.add(drehe(richtung, 1));
            }
            if (t.contains("left") || t.contains("three") || t.startsWith("y")) {
                abzweige.add(drehe(richtung, -1));
            }
            for (String a : abzweige) {
                int[] q = schritt(a);
                if (q != null) {
                    s.kacheln.add(new double[]{z[0] - d[0] / 2.0, z[1] - d[1] / 2.0, z[0], z[1], z[0] + q[0] / 2.0, z[1] + q[1] / 2.0});
                    anschluss(z[0], z[1], q);
                }
            }
        }
    }

    /** Sammelt die Zellen eines Elements als Linienzüge. */
    private static final class Strang {
        private final List<List<int[]>> striche = new ArrayList<>();
        final List<double[]> kacheln = new ArrayList<>();
        private List<int[]> aktuell;
        private final java.util.Set<int[]> symbol = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        private String richtung;
        private final Map<int[], String> symbolRichtung = new java.util.IdentityHashMap<>();

        void add(int[] zelle, String blockRichtung) {
            if (aktuell == null) {
                aktuell = new ArrayList<>();
                striche.add(aktuell);
            }
            aktuell.add(zelle);
            if (blockRichtung != null) {
                symbol.add(zelle);
                symbolRichtung.put(zelle, blockRichtung);
                richtung = blockRichtung;
            }
        }

        void bruch() {
            aktuell = null;
        }

        /** Link-Zellen (Gleisverknüpfung) des Blocks: dort springt das Gleis an eine andere Stelle. */
        private final java.util.Set<int[]> links = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

        void linkMarkieren() {
            if (aktuell != null && !aktuell.isEmpty()) {
                links.add(aktuell.get(aktuell.size() - 1));
            }
        }

        /** Freies Ende eines anderen Teils, das über einen Link mit {@code ende} verbunden ist; sonst null. */
        private int[][] ueberLink(List<int[]> haupt, int[] ende) {
            if (!links.contains(ende)) {
                return null;
            }
            for (List<int[]> st : striche) {
                if (st == haupt || st.isEmpty()) {
                    continue;
                }
                int[] a = st.get(0);
                int[] b = st.get(st.size() - 1);
                if (links.contains(a) && !links.contains(b)) {
                    return new int[][]{b, a};
                }
                if (links.contains(b) && !links.contains(a)) {
                    return new int[][]{a, b};
                }
            }
            return null;
        }

        boolean leer() {
            return striche.isEmpty();
        }

        List<List<int[]>> striche() {
            return striche;
        }

        /** Hauptstrang = längster Linienzug (der mit dem Blocksymbol, falls es eines gibt). */
        Lage lage() {
            List<int[]> haupt = null;
            for (List<int[]> st : striche) {
                boolean mitSymbol = st.stream().anyMatch(symbol::contains);
                boolean hauptMitSymbol = haupt != null && haupt.stream().anyMatch(symbol::contains);
                if (haupt == null || (mitSymbol && !hauptMitSymbol)
                        || (mitSymbol == hauptMitSymbol && st.size() > haupt.size())) {
                    haupt = st;
                }
            }
            int bs = -1;
            int be = -1;
            for (int i = 0; i < haupt.size(); i++) {
                if (symbol.contains(haupt.get(i))) {
                    if (bs < 0) {
                        bs = i;
                    }
                    be = i;
                }
            }
            if (bs < 0) {
                bs = 0;
                be = haupt.size() - 1;
            }
            // Jede zusammenhängende Folge von Symbolzellen ist ein eigenes Blocksymbol
            List<Blockplan.Symbol> symbole = new ArrayList<>();
            int gs = -1;
            for (int i = 0; i <= haupt.size(); i++) {
                boolean sym = i < haupt.size() && symbol.contains(haupt.get(i));
                if (sym && gs < 0) {
                    gs = i;
                } else if (!sym && gs >= 0) {
                    symbole.add(new Blockplan.Symbol(gs, i - 1, symbolRichtung.get(haupt.get(gs))));
                    gs = -1;
                }
            }
            if (!symbole.isEmpty()) {
                bs = symbole.get(0).start();
                be = symbole.get(0).ende();
            }
            int[][] vorn = ueberLink(haupt, haupt.get(0));
            int[][] hinten = ueberLink(haupt, haupt.get(haupt.size() - 1));
            List<int[]> linkPaare = new ArrayList<>();
            if (vorn != null) {
                linkPaare.add(haupt.get(0));
                linkPaare.add(vorn[1]);
            }
            if (hinten != null) {
                linkPaare.add(haupt.get(haupt.size() - 1));
                linkPaare.add(hinten[1]);
            }
            // Weitere Teile des Blocks mit eigenem Blocksymbol (z. B. hinter einem Link, Walter BL39 oben links)
            List<Lage> teile = new ArrayList<>();
            for (List<int[]> st : striche) {
                if (st == haupt || st.stream().noneMatch(symbol::contains)) {
                    continue;
                }
                List<Blockplan.Symbol> ts = new ArrayList<>();
                int g0 = -1;
                for (int i = 0; i <= st.size(); i++) {
                    boolean sym = i < st.size() && symbol.contains(st.get(i));
                    if (sym && g0 < 0) {
                        g0 = i;
                    } else if (!sym && g0 >= 0) {
                        ts.add(new Blockplan.Symbol(g0, i - 1, symbolRichtung.get(st.get(g0))));
                        g0 = -1;
                    }
                }
                teile.add(new Lage(st, ts.get(0).start(), ts.get(0).ende(), ts.get(0).richtung(), List.of(), ts));
            }
            return new Lage(haupt, bs, be, symbole.isEmpty() ? richtung : symbole.get(0).richtung(),
                    new ArrayList<>(kacheln), List.copyOf(symbole), vorn == null ? null : vorn[0],
                    hinten == null ? null : hinten[0], linkPaare, teile);
        }
    }

    private static void leseZuege(Blockplan plan, XmlNode ci) {
        Map<String, Double> laengen = new HashMap<>();
        for (String kat : List.of("locomotives", "wagons")) {
            XmlNode k = ci.findChild(kat);
            if (k == null) {
                continue;
            }
            for (XmlNode f : k.getChildren()) {
                XmlNode len = f.findChild("length");
                if (f.getAttribute("name") != null && len != null) {
                    laengen.put(f.getTagName() + ":" + f.getAttribute("name"), zahl(len.getTextContent()));
                }
            }
        }
        XmlNode trains = ci.findChild("trains");
        if (trains == null) {
            return;
        }
        for (XmlNode t : trains.getChildren()) {
            if (t.getAttribute("name") == null) {
                continue;
            }
            Zug z = new Zug(t.getAttribute("name"));
            XmlNode tt = t.findChild("train-type");
            z.gattung = tt == null ? "" : nz(tt.getAttribute("name"));
            XmlNode comp = t.findChild("composition");
            if (comp != null) {
                for (XmlNode v : comp.getChildren()) {
                    Double l = laengen.get(v.getTagName() + ":" + v.getAttribute("name"));
                    if (l != null) {
                        z.laenge += l;
                    }
                }
            }
            XmlNode routes = t.findChild("routes");
            if (routes != null) {
                for (XmlNode r : routes.getChildren()) {
                    if (r.getAttribute("name") != null) {
                        z.routen.add(r.getAttribute("name"));
                    }
                }
            }
            XmlNode perm = t.findChild("permissions");
            if (perm != null) {
                z.erlaubnisArt = perm.getAttribute("access-type");
                for (XmlNode b : perm.getChildren()) {
                    if ("block".equals(b.getTagName()) && b.getAttribute("name") != null) {
                        z.erlaubnisBloecke.add(b.getAttribute("name"));
                    }
                }
            }
            plan.zuege.put(z.name, z);
        }
    }

    private static Double wert(XmlNode n, String attr) {
        String v = n.getAttribute(attr);
        return v == null || v.isBlank() ? null : zahl(v);
    }

    static String nz(String s) {
        return s == null ? "" : s;
    }

    static double zahl(String s) {
        if (s == null || s.isBlank()) {
            return 0;
        }
        try {
            return Double.parseDouble(s.trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
