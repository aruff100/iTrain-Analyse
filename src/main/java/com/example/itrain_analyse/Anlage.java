package com.example.itrain_analyse;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Inhalt einer iTrain-Projektdatei (.tcd), soweit ihn die Vorprüfung braucht (Anwender 18.11.2026, Weg 3). Liest
 * nur und rechnet nichts; die Regeln stehen in {@link Vorpruefung}. Die XML-Formen sind aus Projektdateien
 * iTrain 4.1 bis 6.0.4 abgeleitet (siehe XML-KURZREFERENZ im Prompt).
 */
public final class Anlage {

    /** Schnittstelle mit Rückmelder-Verzögerung ({@code <feedback-delay on off>}); fehlende Werte sind null. */
    public record Schnittstelle(String name, String typ, Integer ein, Integer aus, boolean verzoegerungVorhanden) {
    }

    /** Rückmelder; adresse ist "Adresse" oder BiDiB-Id, null wenn keine. Eigene Verzögerung: ein/aus, sonst null. */
    public record Melder(String name, String typ, String schnittstelle, String adresse, boolean eigeneVerzoegerung,
            Integer ein, Integer aus, Double laenge) {
    }

    /** Zubehör (Weiche, Signal, Relais …); adresse null, wenn keine eingetragen ist. */
    /** datei: Sound mit eigener Audiodatei (spielt der Rechner ab, braucht keine Adresse). */
    /**
     * haelfte: halbe DCC-Adresse aus {@code <interface connected="red|green">} (nur dieser Ausgang der Adresse ist
     * belegt), sonst null = ganze Adresse (Walters Datei, Forum t=30438).
     */
    public record Zubehoer(String art, String name, String typ, String schnittstelle, String adresse,
            Set<String> optionen, boolean datei, String haelfte) {
    }

    /** Nachbarblock in einer Blockrichtung: Name und die Seite des Nachbarn, die anliegt (prev/next/both/null). */
    public record Nachbar(String block, String seite) {
    }

    /** Bahnsteig in einer Blockrichtung (cm). */
    public record Bahnsteig(double start, double laenge) {
    }

    /** Eine Richtung eines Blocks ("prev" oder "next"). Werte in cm; null, wenn nicht gesetzt. */
    public record Richtung(String seite, Double grenzzeichen, Double bremsen, Double stopp, Bahnsteig bahnsteig,
            boolean kritisch, List<Nachbar> nachbarn, List<String> signale, boolean stoppVerboten) {
    }

    /**
     * Geschwindigkeitsmessung (Handbuch S. 75–77): typ "center" (zentraler Melder C mit Seitenmeldern 1 und 2),
     * "duo" (zwei Rückmelder) oder "device"; Abstände in cm, null wenn nicht gesetzt.
     */
    public record Messung(String name, String typ, String melder1, String melderC, String melder2, Double abstand1,
            Double abstand2) {
    }

    /** Rückmelder im Block mit Position ab Blockanfang (cm), null wenn keine Position. */
    public record BlockMelder(String name, Double position) {
    }

    /**
     * richtungsart: Attribut direction ("single" = nur Richtung "Nächste" befahrbar, Handbuch S. 112),
     * polaritaet: Attribut polarity ("normal", "inverted", "unknown"), beide null wenn nicht in der Datei.
     */
    public record Block(String name, String typ, String spurweite, boolean aktiv, Double laenge,
            List<BlockMelder> melder, Richtung prev, Richtung next, Set<String> optionen, String richtungsart,
            String polaritaet) {

        public boolean nurNaechste() {
            return "single".equals(richtungsart);
        }

        public Richtung richtung(String seite) {
            return "prev".equals(seite) ? prev : next;
        }

        public boolean richtungswechselVerboten() {
            return optionen.contains("no_dir_change");
        }
    }

    /** Block mit Richtung (side null = beide), z. B. in Bahnhöfen, Routen und Erlaubnissen. */
    public record BlockSeite(String block, String seite) {
    }

    public record Bahnhof(String name, String typ, List<BlockSeite> bloecke) {
    }

    /** Erlaubnis: VERBOTEN = "Keine Erlaubnis zu", EXKLUSIV = "Nur Erlaubnis zu", UNKLAR = Bedeutung nicht belegt. */
    public enum ErlaubnisArt { VERBOTEN, EXKLUSIV, UNKLAR }

    public record Erlaubnis(ErlaubnisArt art, List<BlockSeite> bloecke) {

        /** Darf der Block in dieser Richtung befahren werden? Bei UNKLAR immer true. */
        public boolean erlaubt(String block, String seite) {
            boolean gelistet = bloecke.stream().anyMatch(b -> b.block().equals(block)
                    && (b.seite() == null || seite == null || b.seite().equals(seite)));
            return switch (art) {
                case VERBOTEN -> !gelistet;
                case EXKLUSIV -> gelistet;
                case UNKLAR -> true;
            };
        }
    }

    public record Gattung(String name, Set<String> optionen, Erlaubnis erlaubnis) {
    }

    public record Lok(String name, boolean aktiv, String spurweite, String typ, String schnittstelle,
            String adresse, Double laenge, int fahrstufen, boolean offsetVorhanden, Erlaubnis erlaubnis,
            Integer reaktionVor, Integer reaktionRueck, Integer decoderStufen, Integer traegheitAnfahren,
            Integer traegheitBremsen, Integer schrittweite, Integer cv3, Integer cv4, boolean analog) {

        /** Größere der beiden Reaktionsverzögerungen in ms, null wenn nicht in der Datei. */
        public Integer reaktionMax() {
            if (reaktionVor == null) {
                return reaktionRueck;
            }
            return reaktionRueck == null ? reaktionVor : Math.max(reaktionVor, reaktionRueck);
        }
    }

    public record Wagen(String name, boolean aktiv, String spurweite, Double laenge, Erlaubnis erlaubnis) {
    }

    /** Teil einer Zusammenstellung: LOK, WAGEN oder ANONYM (eigene Länge). */
    public record Teil(String art, String name, Double laenge) {
    }

    public record Zug(String name, boolean aktiv, String spurweite, String gattung, List<Teil> teile,
            List<String> routen, Erlaubnis erlaubnis) {
    }

    /** Routeneintrag: BLOCK, AUSWAHL (Liste) oder BAHNHOF; marker "start"/"finish" oder null. */
    public record Eintrag(String art, String name, List<BlockSeite> bloecke, Set<String> optionen, boolean warten,
            String marker) {
    }

    public record Route(String name, String typ, boolean aktiv, List<Eintrag> eintraege, int wiederholung,
            Integer reservierung, Integer reservierungStart, String richtungswechsel, Set<String> optionen) {

        public boolean rangieren() {
            return "shunt".equals(typ);
        }
    }

    public final String datei;
    public final String version;
    /** Wurzelelement der Datei, für die Bremsweg-Rechnung und die Visuelle Blockprüfung. */
    public final Element wurzel;
    public final String massstab;
    public final String spurweite;
    public final List<Schnittstelle> schnittstellen = new ArrayList<>();
    public final List<Melder> melder = new ArrayList<>();
    public final List<Zubehoer> zubehoer = new ArrayList<>();
    public final Map<String, Block> bloecke = new LinkedHashMap<>();
    public final List<Bahnhof> bahnhoefe = new ArrayList<>();
    public final Map<String, Gattung> gattungen = new LinkedHashMap<>();
    public final Map<String, Lok> loks = new LinkedHashMap<>();
    public final Map<String, Wagen> wagen = new LinkedHashMap<>();
    public final List<Zug> zuege = new ArrayList<>();
    public final Map<String, Route> routen = new LinkedHashMap<>();
    public final int aktionen;
    /** Funktionsnamen je Lok bzw. Wagen (Registerkarte "Funktionen"). */
    public final Map<String, Set<String>> fahrzeugFunktionen = new HashMap<>();
    /** Funktionsnamen in den Start- und Stopp-Aktionen je Zug ("" = ohne Namen). */
    public final Map<String, List<String>> zugFunktionen = new LinkedHashMap<>();
    /** Funktionsnamen in den Aktionen der Routeneinträge je Route ("" = ohne Namen). */
    public final Map<String, List<String>> routenFunktionen = new LinkedHashMap<>();
    /** Objektnamen mit Leerzeichen am Anfang oder Ende, als "Art: 'Name'". */
    public final List<String> leerzeichenNamen = new ArrayList<>();
    /** Zugoption "Korrigiere Züge basierend auf RailCom" (settings/train/options). */
    public final boolean railcomKorrektur;
    /** Aktiv geschaltete Aktionen, deren Bedingung nur aus "Zufällig" besteht. */
    public final List<String> aktionenNurZufall = new ArrayList<>();
    /** Aktionen, die sich mit "Aktion ausführen" selbst aufrufen. */
    public final List<String> aktionenSelbstaufruf = new ArrayList<>();
    /** Lok-Funktionsschritte in Aktionen: Aktion, Lok, Funktion (nur mit genannter Lok, nur aktive Zeilen). */
    public final List<List<String>> lokAktionFunktionen = new ArrayList<>();
    /**
     * Schritte jeder Aktion in Reihenfolge, nur Funktionen und Zugrouten (Anwender 29.11.2026, Forum p=284697):
     * [art, ziel, wert, zustand] mit art "LOKFUNKTION" (ziel Lok), "ZUGFUNKTION" (ziel Zug) oder "ROUTE" (ziel Zug,
     * wert Routenname oder leer bei "starten").
     */
    public final Map<String, List<List<String>>> aktionSchritte = new LinkedHashMap<>();
    /** Funktionen, die ein Zug in seinen Stopp-Aktionen ausschaltet (Zug-Editor, Registerkarte "Aktionen", S. 58). */
    public final Map<String, Set<String>> zugStoppAus = new LinkedHashMap<>();
    /** Booster und ihr beim Speichern gesicherter Zustand (on, off, alarm), in Dateireihenfolge. */
    public final Map<String, String> boosterZustand = new LinkedHashMap<>();
    /** Blöcke je Booster (Angabe „Booster“ im Blockeditor). */
    public final Map<String, List<String>> boosterBloecke = new LinkedHashMap<>();
    /** Blöcke, die im Gleisbild als Blockgruppe gezeichnet sind (switchboards/track/block). */
    public final Set<String> bloeckeGezeichnet = new LinkedHashSet<>();
    /** Blöcke mit einem Pfeilelement in ihrer Blockgruppe (Handbuch S. 109). */
    public final Set<String> bloeckeMitPfeil = new LinkedHashSet<>();
    /** Blöcke, deren Gruppe eine Drehscheibe oder Schiebebühne enthält (Pfeil im Element enthalten, S. 138–145). */
    public final Set<String> bloeckeBuehne = new LinkedHashSet<>();
    /** Block -> Weichen, die im Gleisbild zwischen zwei Feldern dieser Blockgruppe liegen (S. 107). */
    public final Map<String, Set<String>> weichenImBlock = new LinkedHashMap<>();
    /**
     * Je Weiche im Block das Element hinter der Weiche, das zur Blockgruppe gehört (Forum t=30703, Ludwig: die
     * falsche Gruppierung muss benannt werden): {Block, Weiche, Elementart, Elementname oder "", Gleisbild, x, y,
     * Lage zur Weiche (N/S/E/W/NE/…)}.
     */
    public final List<String[]> weichenImBlockDetail = new ArrayList<>();
    /**
     * Falsch gruppierte Gleisfelder (Forum t=30703, Ludwig Test_GF_5): Feld einer Blockgruppe, das nicht an der
     * Strecke dieses Blocks liegt. {Block, Gleisbild, x, y, Element, liegt an, "1" = mitten im anderen Block}.
     */
    public final List<String[]> blockFeldFremd = new ArrayList<>();
    /** Gleisfelder ohne Gruppe mit Lage: {Gleisbild, x, y, liegt an, einBlock (Name, wenn beidseitig derselbe)}. */
    public final List<String[]> gleiseOhneGruppeDetail = new ArrayList<>();
    /** Freie Gleisfelder zwischen zwei Feldern desselben Blocks: "Gleisbild|x|y". */
    public final Set<String> gleisLuecken = new HashSet<>();
    /** Rückmelder, die beim Zubehör eingetragen sind (Endposition, Lage- oder Weichenbelegtmelder). */
    public final Set<String> zubehoerMelder = new LinkedHashSet<>();
    /** Blockseiten, deren Weichenweg an einer Weiche ohne folgenden Block endet: [Block, Seite, Weiche]. */
    public final List<String[]> weichenwegOhneBlock = new ArrayList<>();
    /**
     * Weichen- und Kreuzungssymbole im Gleisbild, denen kein Objekt zugeordnet ist (Forum p=286424, Freddy):
     * {Gleisbild, x, y, Typ des Elements}.
     */
    public final List<String[]> weichenOhneNamen = new ArrayList<>();
    /**
     * Übrige Gleisbildelemente, denen kein Objekt zugeordnet ist: {Gleisbild, x, y, Elementart (Tag)}. Nicht dabei:
     * Gleise, Pfeile, Texte, Bilder (haben kein Objekt), Links (eigene Prüfung) und Routen-Elemente, denn die
     * gehören im Block ohne eigenen Namen dazu (Abgleich mit 80 Anlagen, 28.12.2026).
     */
    public final List<String[]> elementeOhneNamen = new ArrayList<>();
    /**
     * Zwei Gleisbildelemente derselben Richtung im selben Feld (Handbuch S. 91, Ebenen): {Gleisbild, x, y, Elementart
     * oben, Elementart unten}. Verschiedene Richtungen sind eine Brücke und richtig.
     */
    public final List<String[]> elementeUebereinander = new ArrayList<>();
    /** Routen, die im letzten Element nicht immer warten (keine Wartezeit oder Chance unter 100 %). */
    public final List<String> routenOhneWartenAmEnde = new ArrayList<>();
    /** Routen mit Wartezeit im ersten Element. */
    public final List<String> routenWartenAmAnfang = new ArrayList<>();
    /**
     * Aktive Aktionen, die nur ein Rückmelder auslöst und die trotzdem den „Aktuellen Zug“ oder die „Aktuelle
     * Lokomotive“ ansprechen, ohne sie vorher zu setzen: {Aktion, Rückmelder}.
     */
    public final List<String[]> aktionenOhneZug = new ArrayList<>();
    /** Rückmelder, die bei einer Weiche eingetragen sind (Belegtmelder oder Lagemelder). */
    public final Set<String> weichenMelder = new LinkedHashSet<>();
    /** Weichen ohne Länge (feste Kreuzungen ausgenommen). */
    public final List<String> weichenOhneLaenge = new ArrayList<>();
    /** Blockverbindungen über eine Weiche ohne Namen: {Block, Seite, Nachbarblock}. */
    public final List<String[]> verbindungOhneWeichenname = new ArrayList<>();
    /** Anschluss (serieller Port oder Host:Port) -> Schnittstellen, die ihn nutzen. */
    public final Map<String, List<String>> schnittstellenJeAnschluss = new LinkedHashMap<>();
    /** Gleiselemente ohne Gruppe (weder Block noch Weiche) je Gleisbild: Titel -> Anzahl Felder (Handbuch S. 108). */
    public final Map<String, Integer> gleiseOhneGruppe = new LinkedHashMap<>();
    /** Das Gleisbild enthält mindestens einen Abschnitt switchboard/track. */
    public boolean gleisbildVorhanden;
    /** Weichen, die als Gruppe gespeichert sind, aber kein Gleis zugeordnet haben (Forum t=30682, Punkt 3a). */
    public final List<String> weichenGruppeOhneGleis = new ArrayList<>();
    /** Block -> Rückmelder, deren Symbol in derselben Zeile bzw. Spalte direkt neben dem Blocksymbol liegt. */
    public final Map<String, List<String>> melderNebenBlock = new LinkedHashMap<>();
    /** Block -> Seiten ("prev"/"next") mit der Option „Freigabe durch Rückmelder“ (feedback_release, S. 117–118). */
    public final Map<String, Set<String>> freigabeDurchMelder = new LinkedHashMap<>();
    /** Bahnhof -> Blöcke, die im Rahmen seines Bahnhofselements liegen (Handbuch S. 123–124). */
    public final Map<String, Set<String>> bahnhofRahmenBloecke = new LinkedHashMap<>();
    /** Bahnhof -> alle Blöcke, die in einem Gleisbild mit seinem Bahnhofselement gezeichnet sind. */
    public final Map<String, Set<String>> bahnhofRahmenGleisbildBloecke = new LinkedHashMap<>();
    /** Weichengruppen, die mehr als ein Weichenelement enthalten (Handbuch S. 108: nie zwei Weichen gruppieren). */
    public final List<String> weichenGruppenMehrfach = new ArrayList<>();
    /** Geschwindigkeitsmessungen (Menü Bearbeiten > Messungen). */
    public final List<Messung> messungen = new ArrayList<>();

    private Anlage(String datei, Element wurzel) {
        this.datei = datei;
        this.wurzel = wurzel;
        this.version = wurzel.getAttribute("version");
        Element settings = kind(wurzel, "settings");
        this.massstab = settings == null ? null : text(kind(settings, "scale"));
        Element zug = settings == null ? null : kind(settings, "train");
        this.spurweite = zug == null ? null : leer(zug.getAttribute("gauge"));
        this.railcomKorrektur = zug != null && optionen(zug).contains("correct_with_railcom");
        liesGleisbild(kind(wurzel, "switchboards"));
        Element items = kind(wurzel, "control-items");
        if (items == null) {
            this.aktionen = 0;
            return;
        }
        for (Element e : kinder(kind(items, "interfaces"), null)) {
            Element d = kind(e, "feedback-delay");
            schnittstellen.add(new Schnittstelle(e.getAttribute("name"), e.getAttribute("type"),
                    d == null ? null : zahl(d.getAttribute("on")), d == null ? null : zahl(d.getAttribute("off")),
                    d != null));
            Element ser = kind(e, "serial");
            Element net = kind(e, "network");
            String anschluss = ser != null && !ser.getAttribute("port").isEmpty() ? ser.getAttribute("port")
                    : net != null && !net.getAttribute("host").isEmpty()
                            ? net.getAttribute("host") + (net.getAttribute("port").isEmpty() ? ""
                                    : ":" + net.getAttribute("port"))
                            : null;
            if (anschluss != null && !"demo".equals(e.getAttribute("type"))) {
                schnittstellenJeAnschluss.computeIfAbsent(anschluss, k -> new ArrayList<>()).add(e.getAttribute("name"));
            }
        }
        for (Element e : kinder(kind(items, "feedbacks"), "feedback")) {
            Element i = kind(e, "interface");
            Element d = kind(e, "delay");
            melder.add(new Melder(e.getAttribute("name"), leer(e.getAttribute("type")),
                    i == null ? null : leer(i.getAttribute("name")), adresse(e, i), d != null,
                    d == null ? null : zahl(d.getAttribute("on")), d == null ? null : zahl(d.getAttribute("off")),
                    laenge(e)));
        }
        for (Element e : kinder(kind(items, "accessories"), null)) {
            NodeList fl = e.getElementsByTagName("feedback");
            for (int j = 0; j < fl.getLength(); j++) {
                String fn = ((Element) fl.item(j)).getAttribute("name");
                if (!fn.isEmpty()) {
                    zubehoerMelder.add(fn);
                    if (e.getTagName().equals("turnout")) {
                        weichenMelder.add(fn);
                    }
                }
            }
            if (e.getTagName().equals("turnout") && !"cross-fixed".equals(e.getAttribute("type"))
                    && kinder(e, "length").isEmpty()) {
                weichenOhneLaenge.add(e.getAttribute("name"));
            }
            Element i = kind(e, "interface");
            zubehoer.add(new Zubehoer(e.getTagName(), e.getAttribute("name"), leer(e.getAttribute("type")),
                    i == null ? null : leer(i.getAttribute("name")), adresse(e, i), optionen(e),
                    !e.getAttribute("file").isEmpty(), i == null ? null : leer(i.getAttribute("connected"))));
        }
        for (Element e : kinder(kind(items, "blocks"), "block")) {
            List<BlockMelder> bm = new ArrayList<>();
            for (Element f : kinder(kind(e, "feedbacks"), "feedback")) {
                bm.add(new BlockMelder(f.getAttribute("name"), dezimal(f.getAttribute("position"))));
            }
            Block b = new Block(e.getAttribute("name"), leer(e.getAttribute("type")), leer(e.getAttribute("gauge")),
                    !"false".equals(e.getAttribute("active")), laenge(e), bm, richtung(kind(e, "prev"), "prev"),
                    richtung(kind(e, "next"), "next"), optionen(e), leer(e.getAttribute("direction")),
                    leer(e.getAttribute("polarity")));
            bloecke.put(b.name(), b);
            for (String seite : List.of("prev", "next")) {
                Element sd = kind(e, seite);
                if (sd == null) {
                    continue;
                }
                Set<String> ueber = new LinkedHashSet<>();
                for (Element sb : kinder(sd, "side-block")) {
                    sammleOhneWeichenname(sb, false, ueber);
                }
                ueber.forEach(n -> verbindungOhneWeichenname.add(new String[]{b.name(), seite, n}));
                NodeList tl = sd.getElementsByTagName("turnout");
                for (int j = 0; j < tl.getLength(); j++) {
                    Element t = (Element) tl.item(j);
                    if (kinder(t, null).isEmpty() && !t.getAttribute("name").isEmpty()) {
                        weichenwegOhneBlock.add(new String[]{b.name(), seite, t.getAttribute("name")});
                    }
                }
            }
            for (String seite : List.of("prev", "next")) {
                Element r = kind(e, seite);
                if (r != null && "true".equals(r.getAttribute("feedback_release"))) {
                    freigabeDurchMelder.computeIfAbsent(b.name(), k -> new LinkedHashSet<>()).add(seite);
                }
            }
            Element bo = kind(e, "booster");
            if (bo != null && !bo.getAttribute("name").isEmpty()) {
                boosterBloecke.computeIfAbsent(bo.getAttribute("name"), k -> new ArrayList<>()).add(b.name());
            }
        }
        for (Element e : kinder(kind(items, "measurements"), "measurement")) {
            Element f = kind(e, "feedbacks");
            messungen.add(new Messung(e.getAttribute("name"), leer(e.getAttribute("type")), melderName(f, "feedback1"),
                    melderName(f, "feedbackC"), melderName(f, "feedback2"),
                    f == null ? null : dezimal(f.getAttribute("distance1")),
                    f == null ? null : dezimal(f.getAttribute("distance2"))));
        }
        for (Element e : kinder(kind(items, "boosters"), "booster")) {
            boosterZustand.put(e.getAttribute("name"), leer(e.getAttribute("state")));
        }
        for (Element e : kinder(kind(items, "stations"), "station")) {
            bahnhoefe.add(new Bahnhof(e.getAttribute("name"), leer(e.getAttribute("type")),
                    blockSeiten(kind(e, "blocks"))));
        }
        for (Element e : kinder(kind(items, "train-types"), "train-type")) {
            gattungen.put(e.getAttribute("name"), new Gattung(e.getAttribute("name"), optionen(e), erlaubnis(e)));
        }
        for (Element e : kinder(kind(items, "locomotives"), "locomotive")) {
            Element i = kind(e, "interface");
            Element sc = kind(e, "speed-control");
            Element fb = kind(e, "feedback");
            Element rv = kind(e, "delay");
            loks.put(e.getAttribute("name"), new Lok(e.getAttribute("name"), !"false".equals(e.getAttribute("active")),
                    leer(e.getAttribute("gauge")), leer(e.getAttribute("type")),
                    i == null ? null : leer(i.getAttribute("name")), adresse(e, i), laenge(e),
                    sc == null ? 0 : kinder(sc, "speed").size(), offsetGesetzt(fb),
                    erlaubnis(e), reaktion(rv, "forward"), reaktion(rv, "backward"),
                    ganzzahl(kind(e, "decoder"), "steps"), ganzzahl(kind(e, "acceleration"), "delay"),
                    ganzzahl(kind(e, "deceleration"), "delay"), ganzzahl(kind(e, "acceleration"), "step"),
                    cv(e, "3"), cv(e, "4"),
                    kind(e, "decoder") != null && "analog".equals(kind(e, "decoder").getAttribute("protocol"))));
        }
        for (Element e : kinder(kind(items, "wagons"), "wagon")) {
            wagen.put(e.getAttribute("name"), new Wagen(e.getAttribute("name"),
                    !"false".equals(e.getAttribute("active")), leer(e.getAttribute("gauge")), laenge(e),
                    erlaubnis(e)));
        }
        for (Element e : kinder(kind(items, "trains"), "train")) {
            List<Teil> teile = new ArrayList<>();
            for (Element t : kinder(kind(e, "composition"), null)) {
                switch (t.getTagName()) {
                    case "locomotive" -> teile.add(new Teil("LOK", t.getAttribute("name"),
                            lokLaenge(t.getAttribute("name"))));
                    case "wagon" -> teile.add(new Teil("WAGEN", t.getAttribute("name"),
                            wagenLaenge(t.getAttribute("name"))));
                    default -> teile.add(new Teil("ANONYM", leer(t.getAttribute("name")),
                            t.hasAttribute("length") ? inCm(dezimal(t.getAttribute("length")),
                                    t.getAttribute("unit")) : laenge(t)));
                }
            }
            List<String> rs = new ArrayList<>();
            for (Element r : kinder(kind(e, "routes"), "route")) {
                rs.add(r.getAttribute("name"));
            }
            Element g = kind(e, "train-type");
            zuege.add(new Zug(e.getAttribute("name"), !"false".equals(e.getAttribute("active")),
                    leer(e.getAttribute("gauge")), g == null ? null : leer(g.getAttribute("name")), teile, rs,
                    erlaubnis(e)));
        }
        for (Element e : kinder(kind(items, "train-routes"), "route")) {
            List<Eintrag> ein = new ArrayList<>();
            List<Integer> chancen = new ArrayList<>();
            for (Element t : kinder(kind(e, "items"), null)) {
                String art = switch (t.getTagName()) {
                    case "block" -> "BLOCK";
                    case "blocks" -> "AUSWAHL";
                    case "station" -> "BAHNHOF";
                    default -> null;
                };
                if (art == null) {
                    continue;
                }
                List<BlockSeite> bs = "BLOCK".equals(art)
                        ? List.of(new BlockSeite(t.getAttribute("name"), leer(t.getAttribute("side"))))
                        : blockSeiten(t);
                if ("BAHNHOF".equals(art) && bs.isEmpty()) {
                    bs = bahnhoefe.stream().filter(b -> b.name().equals(t.getAttribute("name"))).findFirst()
                            .map(Bahnhof::bloecke).orElse(List.of());
                }
                String name = t.getAttribute("name");
                if (name.isEmpty()) {
                    List<String> n = bs.stream().map(BlockSeite::block).toList();
                    name = n.size() <= 3 ? String.join(" / ", n)
                            : String.join(" / ", n.subList(0, 2)) + " / … (" + n.size() + ")";
                }
                chancen.add(chance(kind(t, "wait")));
                ein.add(new Eintrag(art, name, bs, optionen(t), wartezeit(kind(t, "wait")),
                        leer(t.getAttribute("marker"))));
            }
            // Beides stimmt mit der Diagnose von iTrain überein (Marcels Anlage: 50 von 50 Meldungen, 28.12.2026)
            if (!chancen.isEmpty()) {
                if (chancen.get(chancen.size() - 1) < 100) {
                    routenOhneWartenAmEnde.add(e.getAttribute("name"));
                }
                if (chancen.get(0) > 0) {
                    routenWartenAmAnfang.add(e.getAttribute("name"));
                }
            }
            Element rep = kind(e, "repeat");
            Element res = kind(e, "reservation");
            Element dc = kind(e, "direction-change");
            routen.put(e.getAttribute("name"), new Route(e.getAttribute("name"), leer(e.getAttribute("type")),
                    !"false".equals(e.getAttribute("active")), ein,
                    rep == null || zahl(rep.getAttribute("count")) == null ? 1 : zahl(rep.getAttribute("count")),
                    res == null ? null : zahl(res.getAttribute("count")),
                    res == null ? null : zahl(res.getAttribute("start")), dc == null ? null : leer(text(dc)),
                    optionen(e)));
        }
        this.aktionen = kinder(kind(items, "actions"), "action").size();
        for (Element ak : kinder(kind(items, "actions"), "action")) {
            String an = ak.getAttribute("name");
            Element bed = kind(ak, "condition");
            if (bed != null) {
                List<String> arten = new ArrayList<>();
                NodeList alle = bed.getElementsByTagName("*");
                for (int i = 0; i < alle.getLength(); i++) {
                    Element c = (Element) alle.item(i);
                    String tg = c.getTagName();
                    if (!List.of("and", "or", "not").contains(tg) && c.getParentNode() instanceof Element pe
                            && (pe == bed || List.of("and", "or", "not").contains(pe.getTagName()))
                            && aktiv(c, bed)) {
                        arten.add(tg);
                    }
                }
                if (!arten.isEmpty() && arten.stream().allMatch("random"::equals)) {
                    aktionenNurZufall.add(an);
                }
            }
            ohneZug(ak, an, bed);
            // Nur "Aktion ausführen" zählt (<action name> direkt in <items>). "Aktion aktiv/inaktiv schalten"
            // (<action-active>) und "Aktion stoppen" (<action-stop>) nennen die Aktion auch, rufen sie aber nicht
            // auf (Forum t=30438, WalterHz).
            Element itemsAk = kind(ak, "items");
            NodeList schritte = itemsAk == null ? null : itemsAk.getElementsByTagName("action");
            for (int i = 0; schritte != null && i < schritte.getLength(); i++) {
                Element x = (Element) schritte.item(i);
                boolean aufruf = x.getParentNode() instanceof Element pe
                        && !List.of("action-active", "action-stop").contains(pe.getTagName());
                if (aufruf && an.equals(x.getAttribute("name")) && aktiv(x, ak)) {
                    aktionenSelbstaufruf.add(an);
                    break;
                }
            }
            List<List<String>> schrittListe = new ArrayList<>();
            for (Element x : kinder(kind(ak, "items"), null)) {
                if ("false".equals(x.getAttribute("active"))) {
                    continue;
                }
                String tag = x.getTagName();
                Element lokZiel = kind(x, "locomotive");
                Element zugZiel = kind(x, "train");
                if ("locomotive-function".equals(tag) && lokZiel != null) {
                    schrittListe.add(List.of("LOKFUNKTION", lokZiel.getAttribute("name"), x.getAttribute("name"),
                            x.getAttribute("state")));
                } else if ("train-function".equals(tag) && zugZiel != null) {
                    schrittListe.add(List.of("ZUGFUNKTION", zugZiel.getAttribute("name"), x.getAttribute("name"),
                            x.getAttribute("state")));
                } else if ("train-route".equals(tag) && zugZiel != null) {
                    schrittListe.add(List.of("ROUTE", zugZiel.getAttribute("name"), x.getAttribute("name"),
                            x.getAttribute("action")));
                }
            }
            aktionSchritte.put(an, schrittListe);
            NodeList lf = ak.getElementsByTagName("locomotive-function");
            for (int i = 0; i < lf.getLength(); i++) {
                Element x = (Element) lf.item(i);
                Element lok = kind(x, "locomotive");
                if (lok != null && !lok.getAttribute("name").isEmpty() && aktiv(x, ak)) {
                    lokAktionFunktionen.add(List.of(an, lok.getAttribute("name"), x.getAttribute("name")));
                }
            }
        }
        for (String liste : List.of("locomotives", "wagons")) {
            for (Element e : kinder(kind(items, liste), null)) {
                Set<String> fn = new HashSet<>();
                for (Element f : kinder(kind(e, "functions"), "function")) {
                    // inaktive Funktionen zählen nicht (Release Notes 6.0.2)
                    if (!f.getAttribute("name").isEmpty() && !"false".equals(f.getAttribute("active"))) {
                        fn.add(f.getAttribute("name"));
                    }
                }
                fahrzeugFunktionen.put(e.getAttribute("name"), fn);
            }
        }
        for (Element e : kinder(kind(items, "trains"), "train")) {
            zugFunktionen.put(e.getAttribute("name"), funktionen(kind(e, "actions")));
            Set<String> aus = new LinkedHashSet<>();
            for (Element f : kinder(kind(kind(e, "actions"), "stop"), "train-function")) {
                if ("off".equals(f.getAttribute("state")) && !"false".equals(f.getAttribute("active"))) {
                    aus.add(f.getAttribute("name"));
                }
            }
            if (!aus.isEmpty()) {
                zugStoppAus.put(e.getAttribute("name"), aus);
            }
        }
        for (Element e : kinder(kind(items, "train-routes"), "route")) {
            routenFunktionen.put(e.getAttribute("name"), funktionen(e));
        }
        Map<String, String> arten = Map.of("feedbacks", "Rückmelder", "accessories", "Zubehör", "blocks", "Block",
                "locomotives", "Lok", "wagons", "Wagen", "trains", "Zug", "train-routes", "Route", "actions", "Aktion",
                "stations", "Bahnhof");
        arten.forEach((liste, art) -> {
            for (Element e : kinder(kind(items, liste), null)) {
                String n = e.getAttribute("name");
                if (!n.isEmpty() && !n.equals(n.strip())) {
                    leerzeichenNamen.add(art + " '" + n + "'");
                }
            }
        });
        Collections.sort(leerzeichenNamen);
    }

    /** Namen aller train-function-Elemente unterhalb von e, in Dokumentreihenfolge. */
    /** true, wenn mindestens ein Rückmeldungs-Offset (vorn oder hinten) ungleich 0 eingetragen ist. */
    private static boolean offsetGesetzt(Element fb) {
        for (Element o : kinder(fb, "offset")) {
            for (String a : List.of("front", "rear", "front-left", "front-right", "rear-left", "rear-right")) {
                Double d = o.hasAttribute(a) ? dezimal(o.getAttribute(a)) : null;
                if (d != null && d != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Gespeicherter Decoderwert (Registerkarte "Konfiguration"), null wenn nicht ausgelesen. */
    private static Integer cv(Element lok, String nr) {
        for (Element p : kinder(kind(lok, "configuration"), "parameter")) {
            if (nr.equals(p.getAttribute("nr"))) {
                return ganzzahl(p, "value");
            }
        }
        return null;
    }

    private static Integer ganzzahl(Element e, String attr) {
        if (e == null || !e.hasAttribute(attr)) {
            return null;
        }
        Double d = dezimal(e.getAttribute(attr));
        return d == null ? null : (int) Math.round(d);
    }

    private static List<String> funktionen(Element e) {
        List<String> l = new ArrayList<>();
        if (e == null) {
            return l;
        }
        NodeList nl = e.getElementsByTagName("train-function");
        for (int i = 0; i < nl.getLength(); i++) {
            Element f = (Element) nl.item(i);
            if (aktiv(f, e)) {
                l.add(f.getAttribute("name"));
            }
        }
        return l;
    }

    /**
     * false, wenn das Element oder ein umgebendes Element bis {@code bis} mit active="false" abgeschaltet ist
     * (Aktionszeilen lassen sich seit iTrain 6.0.0 zum Testen abschalten, Release Notes 6.0.0 und 6.0.3).
     */
    private static boolean aktiv(Element e, Element bis) {
        for (org.w3c.dom.Node n = e; n instanceof Element x; n = n.getParentNode()) {
            if ("false".equals(x.getAttribute("active"))) {
                return false;
            }
            if (x == bis) {
                break;
            }
        }
        return true;
    }

    /**
     * Gleisbild: Gruppen unter switchboard/track. Direkte Kinder von track sind entweder Gruppen (block, turnout,
     * signal, ...) mit grid und Elementen oder freie Elemente mit vorangehendem grid. Frei liegende Gleise sind im
     * Editor schwarz; in einem gut definierten Gleisbild hat jedes Nicht-Weichen-Element eine Farbe (S. 108).
     * Eine einzelne Weiche steht als turnout-item mit turnout name; eine gruppierte Weiche als Gruppe turnout name,
     * ihre Gleise in derselben Gruppe (spitze Seite) oder in einer Gruppe mit state (Zweig). Lage im Raster: grid
     * setzt das Feld, jedes weitere Element folgt in Richtung follow bzw. direction, size zählt die Felder.
     */
    private void liesGleisbild(Element switchboards) {
        Set<String> gleis = Set.of("straight-item", "curve-item", "buffer-item");
        // In einer Weichengruppe ist auch ein Rückmelder Gleis (Christian, Forum 25.12.2026, Phantasia W1, W23, W33)
        Map<String, Boolean> weicheMitGleis = new LinkedHashMap<>();
        for (Element sb : kinder(switchboards, "switchboard")) {
            Element track = kind(sb, "track");
            if (track == null) {
                continue;
            }
            gleisbildVorhanden = true;
            int frei = 0;
            Raster r = new Raster();
            r.titel = leer(sb.getAttribute("title"));
            for (Element k : kinder(track, null)) {
                String tag = k.getTagName();
                if (tag.equals("grid")) {
                    r.setze(k);
                    continue;
                }
                if (k.hasAttribute("name") && !tag.endsWith("-item")) {
                    // Gruppe: beginnt mit grid oder setzt die Zeichnung fort
                    String n = k.getAttribute("name");
                    if (kinder(k, null).isEmpty() || !kinder(k, null).get(0).getTagName().equals("grid")) {
                        r.fortsetzen();
                    }
                    for (Element e : kinder(k, null)) {
                        if (e.getTagName().equals("grid")) {
                            r.setze(e);
                        } else {
                            List<int[]> felder = r.lege(e, tag.equals("block") ? n : null);
                            if (!e.getTagName().equals(tag + "-item")) {
                                merkeOhneNamen(r.titel, e, felder);
                            }
                        }
                    }
                    if (tag.equals("block")) {
                        bloeckeGezeichnet.add(n);
                        if (!kinder(k, "direction-item").isEmpty()) {
                            bloeckeMitPfeil.add(n);
                        }
                        if (!kinder(k, "turntable-item").isEmpty() || !kinder(k, "transfer-table-item").isEmpty()) {
                            bloeckeBuehne.add(n);
                        }
                    } else if (tag.equals("turnout")) {
                        if (kinder(k, "turnout-item").size() > 1 && !weichenGruppenMehrfach.contains(n)) {
                            weichenGruppenMehrfach.add(n);
                        }
                        // Jedes weitere Feld der Gruppe zählt, auch ein Signal, ein Entkuppler oder ein Fahrwegsymbol auf dem
                        // Gleis (Stefan, 29.12.2026: W 30 mit Ausfahr-Gruppensignal statt eines Gleisstücks)
                        boolean gleise = kinder(k, null).stream().anyMatch(e -> !e.getTagName().equals("grid")
                                && !e.getTagName().equals("turnout-item"));
                        weicheMitGleis.merge(n, gleise, Boolean::logicalOr);
                    }
                    continue;
                }
                if (gleis.contains(tag)) {
                    frei += groesse(k);
                    r.freieFelder.addAll(r.lege(k, null));
                } else {
                    List<int[]> felder = r.lege(k, null);
                    Element w = tag.equals("turnout-item") ? kind(k, "turnout") : null;
                    if (tag.equals("turnout-item") && (w == null || w.getAttribute("name").isBlank())
                            && !felder.isEmpty()) {
                        weichenOhneNamen.add(new String[]{r.titel == null ? "?" : r.titel,
                                String.valueOf(felder.get(0)[0]), String.valueOf(felder.get(0)[1]),
                                k.getAttribute("type")});
                    }
                    merkeOhneNamen(r.titel, k, felder);
                }
            }
            if (frei > 0) {
                String titel = leer(sb.getAttribute("title"));
                gleiseOhneGruppe.merge(titel == null ? "?" : titel, frei, Integer::sum);
            }
            r.melderNebenBlock(melderNebenBlock);
            // Bahnhofselemente stehen unter switchboard/other, mit eigenem grid vor jedem Element
            int[] pos = null;
            for (Element k : kinder(kind(sb, "other"), null)) {
                if (k.getTagName().equals("grid")) {
                    pos = new int[]{Raster.zahl0(k.getAttribute("gridX")), Raster.zahl0(k.getAttribute("gridY"))};
                } else if (k.getTagName().equals("station-item") && pos != null) {
                    r.rahmen(k, pos[0], pos[1]);
                }
            }
            r.bahnhofRahmen(bahnhofRahmenBloecke, bahnhofRahmenGleisbildBloecke);
            r.weichenImBlock(weichenImBlock, weichenImBlockDetail);
            r.uebereinander(elementeUebereinander);
            r.gruppenPruefen(blockFeldFremd, gleiseOhneGruppeDetail, gleisLuecken);
        }
        weicheMitGleis.forEach((n, g) -> {
            if (!g) {
                weichenGruppeOhneGleis.add(n);
            }
        });
    }

    /** Elementarten, die ein Objekt mit Namen brauchen (Weichen siehe {@link #weichenOhneNamen}). */
    private static final Set<String> BRAUCHT_NAMEN = Set.of("block-item", "feedback-item", "curved-feedback-item",
            "signal-item", "combi-signal-item", "warning-signal-item", "shunt-signal-item", "turntable-item",
            "transfer-table-item", "shift-table-item", "crossing-item", "decoupler-item");

    private void merkeOhneNamen(String titel, Element e, List<int[]> felder) {
        if (!BRAUCHT_NAMEN.contains(e.getTagName()) || felder.isEmpty() || !e.getAttribute("name").isBlank()
                || kinder(e, null).stream().anyMatch(k -> !k.getAttribute("name").isBlank())) {
            return;
        }
        elementeOhneNamen.add(new String[]{titel == null ? "?" : titel, String.valueOf(felder.get(0)[0]),
                String.valueOf(felder.get(0)[1]), e.getTagName()});
    }

    private static int groesse(Element e) {
        try {
            return Math.max(1, Integer.parseInt(e.getAttribute("size")));
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    /** Rasterfelder der Gleisbildelemente eines Gleisbilds (nur gerade Richtungen werden für den Abstand genutzt). */
    private static final class Raster {
        private int x, y;
        private boolean gesetzt;
        private int[] schritt;
        private final List<Object[]> bloecke = new ArrayList<>();   // name, richtung, felder
        private final List<Object[]> melder = new ArrayList<>();    // name, felder
        private final Map<String, List<int[]>> blockFelder = new LinkedHashMap<>();
        private final List<Object[]> rahmen = new ArrayList<>();    // bahnhof, x, y, breite, höhe
        private final List<Object[]> weichen = new ArrayList<>();   // name, felder
        /** Element je Feld einer Blockgruppe: {Elementart (Tag), Name oder ""}. */
        private final Map<String, String[]> feldElement = new HashMap<>();
        String titel;

        private static int[] vektor(String r) {
            if (r == null) {
                return null;
            }
            return switch (r) {
                case "E" -> new int[]{1, 0};
                case "W" -> new int[]{-1, 0};
                case "N" -> new int[]{0, -1};
                case "S" -> new int[]{0, 1};
                case "NE" -> new int[]{1, -1};
                case "NW" -> new int[]{-1, -1};
                case "SE" -> new int[]{1, 1};
                case "SW" -> new int[]{-1, 1};
                default -> null;
            };
        }

        void setze(Element grid) {
            try {
                x = Integer.parseInt(grid.getAttribute("gridX"));
                y = Integer.parseInt(grid.getAttribute("gridY"));
                gesetzt = true;
            } catch (NumberFormatException ex) {
                gesetzt = false;
            }
            schritt = null;
        }

        void fortsetzen() {
            // Position und Schritt bleiben vom vorigen Element erhalten
        }

        /** Gleisfelder ohne Gruppe (frei im track). */
        final List<int[]> freieFelder = new ArrayList<>();
        /** Gerade Elemente je Feld für die Prüfung „übereinander“: {Elementart, Achse}. */
        private final Map<String, List<String[]>> geradeElemente = new LinkedHashMap<>();
        private static final Set<String> GERADE = Set.of("straight-item", "feedback-item", "signal-item",
                "combi-signal-item", "block-item", "buffer-item", "direction-item");

        private static String achse(String richtung) {
            return switch (richtung == null ? "" : richtung) {
                case "", "E", "W" -> "EW";
                case "N", "S" -> "NS";
                case "NE", "SW" -> "NE";
                case "NW", "SE" -> "NW";
                default -> richtung;
            };
        }

        /** Zwei gerade Elemente derselben Achse im selben Feld (Handbuch S. 91). */
        void uebereinander(List<String[]> ziel) {
            geradeElemente.forEach((feld, l) -> {
                for (int i = 0; i < l.size(); i++) {
                    for (int k = i + 1; k < l.size(); k++) {
                        if (l.get(i)[1].equals(l.get(k)[1])) {
                            String[] c = feld.split(",");
                            ziel.add(new String[]{titel == null ? "?" : titel, c[0], c[1], l.get(k)[0], l.get(i)[0]});
                            return;
                        }
                    }
                }
            });
        }

        /** Richtungen je Feld (direction und start), für die Gleisverbindung zwischen Nachbarfeldern. */
        private final Map<String, List<int[]>> feldRichtung = new HashMap<>();

        List<int[]> lege(Element e, String block) {
            if (!gesetzt) {
                return List.of();
            }
            int[] ankunft = schritt;
            if (schritt != null) {
                x += schritt[0];
                y += schritt[1];
            }
            String richtung = e.getAttribute("direction");
            int[] d = vektor(richtung);
            if (d == null) {
                d = new int[]{1, 0};
            }
            int n = groesse(e);
            List<int[]> felder = new ArrayList<>();
            for (int k = 0; k < n; k++) {
                felder.add(new int[]{x + d[0] * k, y + d[1] * k});
            }
            int[] letztes = felder.get(felder.size() - 1);
            x = letztes[0];
            y = letztes[1];
            for (int[] c : felder) {
                List<int[]> rl = feldRichtung.computeIfAbsent(c[0] + "," + c[1], k -> new ArrayList<>());
                rl.add(d);
                // Bogen: verbunden mit dem Feld, aus dem er erreicht wird (start, sonst die Ankunftsrichtung)
                int[] st = vektor(e.getAttribute("start"));
                if (st == null && e.getTagName().startsWith("curve")) {
                    st = ankunft;
                }
                if (st != null) {
                    rl.add(st);
                }
            }
            if (GERADE.contains(e.getTagName())) {
                for (int k = 0; k < felder.size(); k++) {
                    geradeElemente.computeIfAbsent(felder.get(k)[0] + "," + felder.get(k)[1], q -> new ArrayList<>())
                            .add(new String[]{k == 0 ? e.getTagName() : "straight-item", achse(richtung)});
                }
            }
            int[] f = vektor(e.hasAttribute("follow") ? e.getAttribute("follow") : richtung);
            schritt = f == null ? d : f;
            // Bei verlängerten Elementen (size > 1) zeichnet iTrain das Symbol nur im ersten Feld,
            // die übrigen Felder sind normale Gleisstücke (geprüft am Gleisbild, 09.12.2026).
            List<int[]> symbol = List.of(felder.get(0));
            String tag = e.getTagName();
            if (tag.equals("station-item")) {
                rahmen(e, felder.get(0)[0], felder.get(0)[1]);
            }
            if (block != null) {
                blockFelder.computeIfAbsent(block, k -> new ArrayList<>()).addAll(felder);
                String name = "";
                for (Element c : kinder(e, null)) {
                    if (c.hasAttribute("name")) {
                        name = c.getAttribute("name");
                        break;
                    }
                }
                for (int[] c : felder) {
                    feldElement.put(c[0] + "," + c[1], new String[]{tag, name});
                }
            }
            if (tag.equals("turnout-item")) {
                Element w = kind(e, "turnout");
                if (w != null && w.hasAttribute("name")) {
                    weichen.add(new Object[]{w.getAttribute("name"), felder});
                }
            }
            if (tag.equals("block-item") && block != null) {
                bloecke.add(new Object[]{block, richtung, symbol});
            } else if (tag.equals("feedback-item")) {
                Element fb = kind(e, "feedback");
                if (fb != null && fb.hasAttribute("name")) {
                    melder.add(new Object[]{fb.getAttribute("name"), symbol});
                }
            }
            return felder;
        }

        /**
         * Gruppierung gegen den Gleisverlauf prüfen (Forum t=30703, Ludwig Test_GF_5): Ein Feld einer Blockgruppe,
         * das mit keinem anderen Feld derselben Gruppe verbunden ist, aber an einem Feld einer anderen Gruppe liegt,
         * ist vermutlich der falschen Gruppe zugeordnet. Freie Gleisfelder (ohne Gruppe) werden mit ihren
         * Nachbarblöcken gemeldet.
         */
        void gruppenPruefen(List<String[]> fremd, List<String[]> frei, Set<String> luecken) {
            Map<String, String> feldBlock = new HashMap<>();
            blockFelder.forEach((b, fs) -> fs.forEach(c -> feldBlock.put(c[0] + "," + c[1], b)));
            List<String[]> kandidaten = new ArrayList<>();
            Map<String, Boolean> eingeklemmt = new HashMap<>();
            for (Map.Entry<String, List<int[]>> en : blockFelder.entrySet()) {
                String b = en.getKey();
                Set<String> eigene = new HashSet<>();
                en.getValue().forEach(c -> eigene.add(c[0] + "," + c[1]));
                if (eigene.size() < 2) {
                    continue;
                }
                for (String f : new java.util.TreeSet<>(eigene)) {
                    String[] art = feldElement.getOrDefault(f, new String[]{"", ""});
                    if (art[0].equals("link-item") || art[0].endsWith("table-item")) {
                        continue;   // Links verbinden über das Gleisbild hinweg
                    }
                    Set<String> nachbarn = verbundeneNachbarn(f);
                    boolean eigenerNachbar = nachbarn.stream().anyMatch(eigene::contains)
                            || eigenerUeberLuecke(f, eigene);
                    if (eigenerNachbar) {
                        continue;
                    }
                    Set<String> andere = new java.util.TreeSet<>();
                    nachbarn.forEach(n -> {
                        String o = feldBlock.get(n);
                        if (o != null && !o.equals(b)) {
                            andere.add(o);
                        }
                    });
                    if (andere.isEmpty()) {
                        continue;
                    }
                    String[] el = feldElement.getOrDefault(f, new String[]{"?", ""});
                    String[] xy = f.split(",");
                    kandidaten.add(new String[]{b, titel == null ? "" : titel, xy[0], xy[1], el[0],
                            String.join(", ", andere), f});
                    long gleiche = nachbarn.stream().map(feldBlock::get).filter(o -> o != null && andere.contains(o)).count();
                    eingeklemmt.put(f, andere.size() == 1 && gleiche >= 2);
                }
            }
            // Liegt ein Feld zwischen zwei Feldern einer anderen Gruppe, ist es sicher falsch zugeordnet. Ein
            // Nachbarfeld dieser anderen Gruppe, das nur deswegen allein steht, wird nicht gemeldet.
            for (String[] k : kandidaten) {
                boolean folge = !eingeklemmt.get(k[6]) && kandidaten.stream().anyMatch(o -> eingeklemmt.get(o[6])
                        && o[5].equals(k[0]) && verbundeneNachbarn(o[6]).contains(k[6]));
                if (!folge) {
                    String[] z = java.util.Arrays.copyOf(k, 7);
                    z[6] = eingeklemmt.get(k[6]) ? "1" : "0";
                    fremd.add(z);
                }
            }
            for (int[] c : freieFelder) {
                String f = c[0] + "," + c[1];
                Set<String> andere = new java.util.TreeSet<>();
                int[] treffer = {0};
                verbundeneNachbarn(f).forEach(n -> {
                    String o = feldBlock.get(n);
                    if (o != null) {
                        andere.add(o);
                        treffer[0]++;
                    }
                });
                if (andere.size() == 1 && treffer[0] >= 2) {
                    luecken.add((titel == null ? "" : titel) + "|" + c[0] + "|" + c[1]);
                }
                frei.add(new String[]{titel == null ? "" : titel, String.valueOf(c[0]), String.valueOf(c[1]),
                        String.join(", ", andere)});
            }
        }

        /**
         * Lorenz, 22.12.2026: Ein Gleisstrang darf im Gleisbild durch eine Beschriftung (oder ein leeres Feld)
         * unterbrochen sein; iTrain verbindet die Gruppe trotzdem. Deshalb in Richtung der Elemente über Felder ohne
         * Gleis hinweg (bis 4 Felder) nach einem Feld derselben Gruppe suchen. Ein Gleisfeld dazwischen beendet die
         * Suche.
         */
        private boolean eigenerUeberLuecke(String f, Set<String> eigene) {
            String[] xy = f.split(",");
            int x0 = Integer.parseInt(xy[0]);
            int y0 = Integer.parseInt(xy[1]);
            for (int[] d : feldRichtung.getOrDefault(f, List.of())) {
                for (int vz : new int[]{1, -1}) {
                    for (int k = 1; k <= 4; k++) {
                        String c = (x0 + vz * k * d[0]) + "," + (y0 + vz * k * d[1]);
                        if (feldRichtung.containsKey(c)) {
                            if (k > 1 && eigene.contains(c)) {
                                return true;
                            }
                            break;
                        }
                    }
                }
            }
            return false;
        }

        /** Nachbarfelder in den Richtungen der Elemente dieses Felds (beide Enden). */
        private Set<String> verbundeneNachbarn(String f) {
            Set<String> n = new HashSet<>();
            String[] xy = f.split(",");
            int x0 = Integer.parseInt(xy[0]);
            int y0 = Integer.parseInt(xy[1]);
            for (int[] d : feldRichtung.getOrDefault(f, List.of())) {
                n.add((x0 + d[0]) + "," + (y0 + d[1]));
                n.add((x0 - d[0]) + "," + (y0 - d[1]));
            }
            return n;
        }

        static int zahl0(String w) {
            try {
                return Integer.parseInt(w);
            } catch (NumberFormatException ex) {
                return Integer.MIN_VALUE / 2;
            }
        }

        void rahmen(Element e, int x0, int y0) {
            Element st = kind(e, "station");
            if (st != null && st.hasAttribute("name")) {
                rahmen.add(new Object[]{st.getAttribute("name"), x0, y0,
                        zahl(e.getAttribute("gridWidth")), zahl(e.getAttribute("gridHeight"))});
            }
        }

        private static int zahl(String w) {
            try {
                return Math.max(1, Integer.parseInt(w));
            } catch (NumberFormatException ex) {
                return 1;
            }
        }

        /** Weichen, deren Feld auf einer Linie zwischen zwei Feldern derselben Blockgruppe liegt. */
        @SuppressWarnings("unchecked")
        void weichenImBlock(Map<String, Set<String>> ziel, List<String[]> detail) {
            Map<String, String> feldBlock = new HashMap<>();
            blockFelder.forEach((b, fs) -> fs.forEach(c -> feldBlock.put(c[0] + "," + c[1], b)));
            Set<String> weichenFelder = new HashSet<>();
            for (Object[] w : weichen) {
                for (int[] c : (List<int[]>) w[1]) {
                    weichenFelder.add(c[0] + "," + c[1]);
                }
            }
            int[][] linien = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
            Set<String> gemeldet = new HashSet<>();
            for (Object[] w : weichen) {
                for (int[] c : (List<int[]>) w[1]) {
                    if (feldBlock.containsKey(c[0] + "," + c[1])) {
                        continue;
                    }
                    for (int[] d : linien) {
                        int[] fv = {c[0] - d[0], c[1] - d[1]};
                        int[] fn = {c[0] + d[0], c[1] + d[1]};
                        String vor = feldBlock.get(fv[0] + "," + fv[1]);
                        String nach = feldBlock.get(fn[0] + "," + fn[1]);
                        if (vor != null && vor.equals(nach)) {
                            ziel.computeIfAbsent(vor, k -> new TreeSet<>()).add((String) w[0]);
                            // Welche Seite ist der kleinere Teil der Gruppe (ohne Weichenfelder)? Das ist das
                            // Element hinter der Weiche.
                            Set<String> teilV = teil(vor, fv, feldBlock, weichenFelder);
                            Set<String> teilN = teil(vor, fn, feldBlock, weichenFelder);
                            if (teilV.equals(teilN)) {
                                continue;
                            }
                            Set<String> klein = teilV.size() <= teilN.size() ? teilV : teilN;
                            int[] seite = klein == teilV ? new int[]{-d[0], -d[1]} : d;
                            for (String f : new java.util.TreeSet<>(klein)) {
                                if (!gemeldet.add(vor + "|" + w[0] + "|" + f)) {
                                    continue;
                                }
                                String[] el = feldElement.getOrDefault(f, new String[]{"?", ""});
                                String[] xy = f.split(",");
                                detail.add(new String[]{vor, (String) w[0], el[0], el[1], titel == null ? "" : titel,
                                        xy[0], xy[1], lage(seite)});
                            }
                        }
                    }
                }
            }
        }

        /** Zusammenhängende Felder einer Blockgruppe ab einem Feld, ohne über Weichenfelder zu gehen. */
        private static Set<String> teil(String block, int[] start, Map<String, String> feldBlock,
                                        Set<String> weichenFelder) {
            Set<String> gesehen = new HashSet<>();
            java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
            q.add(start);
            while (!q.isEmpty()) {
                int[] c = q.poll();
                String k = c[0] + "," + c[1];
                if (!block.equals(feldBlock.get(k)) || weichenFelder.contains(k) || !gesehen.add(k)) {
                    continue;
                }
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        if (dx != 0 || dy != 0) {
                            q.add(new int[]{c[0] + dx, c[1] + dy});
                        }
                    }
                }
            }
            return gesehen;
        }

        private static String lage(int[] d) {
            String ns = d[1] < 0 ? "N" : d[1] > 0 ? "S" : "";
            String ow = d[0] > 0 ? "E" : d[0] < 0 ? "W" : "";
            return ns + ow;
        }

        /** Welche Blöcke (beliebiges Feld der Blockgruppe) liegen im Rahmen eines Bahnhofselements. */
        void bahnhofRahmen(Map<String, Set<String>> imRahmen, Map<String, Set<String>> imGleisbild) {
            for (Object[] f : rahmen) {
                String st = (String) f[0];
                int x0 = (Integer) f[1], y0 = (Integer) f[2], w = (Integer) f[3], h = (Integer) f[4];
                Set<String> drin = imRahmen.computeIfAbsent(st, k -> new LinkedHashSet<>());
                imGleisbild.computeIfAbsent(st, k -> new LinkedHashSet<>()).addAll(blockFelder.keySet());
                blockFelder.forEach((b, fs) -> {
                    for (int[] c : fs) {
                        if (c[0] >= x0 && c[0] < x0 + w && c[1] >= y0 && c[1] < y0 + h) {
                            drin.add(b);
                            break;
                        }
                    }
                });
            }
        }

        @SuppressWarnings("unchecked")
        void melderNebenBlock(Map<String, List<String>> ziel) {
            for (Object[] b : bloecke) {
                String r = (String) b[1];
                boolean waagerecht = r.equals("E") || r.equals("W");
                boolean senkrecht = r.equals("N") || r.equals("S");
                if (!waagerecht && !senkrecht) {
                    continue;   // diagonal: Lage nicht sicher genug
                }
                List<int[]> bf = (List<int[]>) b[2];
                for (Object[] m : melder) {
                    for (int[] mf : (List<int[]>) m[1]) {
                        boolean neben = false;
                        for (int[] f : bf) {
                            if (waagerecht && mf[1] == f[1] && Math.abs(mf[0] - f[0]) == 1) {
                                neben = true;
                            } else if (senkrecht && mf[0] == f[0] && Math.abs(mf[1] - f[1]) == 1) {
                                neben = true;
                            }
                        }
                        boolean aufBlock = bf.stream().anyMatch(f -> f[0] == mf[0] && f[1] == mf[1]);
                        if (neben && !aufBlock) {
                            List<String> l = ziel.computeIfAbsent((String) b[0], k -> new ArrayList<>());
                            if (!l.contains((String) m[0])) {
                                l.add((String) m[0]);
                            }
                        }
                    }
                }
            }
        }
    }

    public static Anlage lies(Path tcd) throws IOException {
        try (InputStream in = Files.newInputStream(tcd)) {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(false);
            f.setExpandEntityReferences(false);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            DocumentBuilder b = f.newDocumentBuilder();
            return new Anlage(tcd.getFileName().toString(), b.parse(in).getDocumentElement());
        } catch (ParserConfigurationException | SAXException ex) {
            throw new IOException(ex.getMessage(), ex);
        }
    }

    public long signale() {
        return zubehoer.stream().filter(z -> z.art().equals("signal")).count();
    }

    public Lok lok(String name) {
        return loks.get(name);
    }

    private Double lokLaenge(String name) {
        Lok l = loks.get(name);
        return l == null ? null : l.laenge();
    }

    private Double wagenLaenge(String name) {
        Wagen w = wagen.get(name);
        return w == null ? null : w.laenge();
    }

    // --- Lesen --------------------------------------------------------------------------------------------------

    private static Richtung richtung(Element e, String seite) {
        if (e == null) {
            return new Richtung(seite, null, null, null, null, false, List.of(), List.of(), false);
        }
        Element p = kind(e, "positions");
        Bahnsteig bs = null;
        // Ohne Attribut side steht „Bahnsteig: keiner“; Start und Länge bleiben dann aus früheren Einträgen stehen
        // (geprüft mit iTrain 6.0.5, 10.12.2026).
        if (p != null && kind(p, "platform") != null && !kind(p, "platform").getAttribute("side").isEmpty()) {
            Element pl = kind(p, "platform");
            Double s = dezimal(pl.getAttribute("start"));
            Double l = dezimal(pl.getAttribute("length"));
            bs = new Bahnsteig(s == null ? 0 : s, l == null ? 0 : l);
        }
        List<Nachbar> nb = new ArrayList<>();
        for (Element sb : kinder(e, "side-block")) {
            if (sb.hasAttribute("name")) {
                nb.add(new Nachbar(sb.getAttribute("name"), leer(sb.getAttribute("side"))));
            }
            sammleBloecke(sb, nb);
        }
        List<String> sig = new ArrayList<>();
        for (Element s : kinder(e, null)) {
            if (s.getTagName().endsWith("signal") && s.hasAttribute("name")) {
                sig.add(s.getTagName() + ":" + s.getAttribute("name"));
            }
        }
        return new Richtung(seite, p == null ? null : dezimal(p.getAttribute("clearance")),
                p == null ? null : dezimal(p.getAttribute("brake")), p == null ? null : dezimal(p.getAttribute("stop")),
                bs, "true".equals(e.getAttribute("critical")), nb, sig, "true".equals(e.getAttribute("nostop")));
    }

    /** Nachbarblöcke, deren Weg über eine Weiche ohne Namen führt (Forum p=286424, Freddy). */
    private static void sammleOhneWeichenname(Element e, boolean ohneName, Set<String> ziel) {
        for (Element k : kinder(e, null)) {
            if (k.getTagName().equals("block")) {
                if (ohneName && !k.getAttribute("name").isEmpty()) {
                    ziel.add(k.getAttribute("name"));
                }
            } else {
                sammleOhneWeichenname(k, ohneName
                        || k.getTagName().equals("turnout") && k.getAttribute("name").isBlank(), ziel);
            }
        }
    }

    /** Alle Blöcke in verschachtelten Weichen und Drehscheiben unter einem side-block. */
    private static void sammleBloecke(Element e, List<Nachbar> ziel) {
        for (Element k : kinder(e, null)) {
            if (k.getTagName().equals("block") && k.hasAttribute("name")) {
                Nachbar n = new Nachbar(k.getAttribute("name"), leer(k.getAttribute("side")));
                if (!ziel.contains(n)) {
                    ziel.add(n);
                }
            } else {
                sammleBloecke(k, ziel);
            }
        }
    }

    /** Wahrscheinlichkeit der Wartezeit in Prozent (Handbuch S. 156), 0 ohne Wartezeit, 100 ohne Angabe. */
    private static int chance(Element w) {
        if (!wartezeit(w)) {
            return 0;
        }
        Double c = dezimal(w.getAttribute("chance"));
        return c == null ? 100 : (int) Math.round(c);
    }

    /** Bedingung nur aus Rückmeldern, Ausführung mit „Aktuell“, ohne dass vorher ein Block den Zug liefert. */
    private void ohneZug(Element ak, String name, Element bed) {
        if (bed == null || "false".equals(ak.getAttribute("active"))) {
            return;
        }
        List<String> melder = new ArrayList<>();
        NodeList alle = bed.getElementsByTagName("*");
        for (int i = 0; i < alle.getLength(); i++) {
            Element c = (Element) alle.item(i);
            if (List.of("and", "or", "not").contains(c.getTagName()) || !aktiv(c, bed)) {
                continue;
            }
            if (!c.getTagName().equals("feedback")) {
                return;
            }
            melder.add(c.getAttribute("name"));
        }
        if (melder.isEmpty()) {
            return;
        }
        for (Element x : kinder(kind(ak, "items"), null)) {
            String tag = x.getTagName();
            if ("false".equals(x.getAttribute("active"))) {
                continue;
            }
            if (tag.equals("block-actual") || tag.equals("lane-actual") || tag.equals("action")) {
                return;     // setzt den aktuellen Zug bzw. fügt Zeilen einer anderen Aktion ein
            }
            boolean zug = tag.startsWith("train-") || tag.startsWith("route-") || tag.startsWith("shunt-");
            boolean lok = tag.startsWith("locomotive-");
            if (zug && kind(x, "train") == null || lok && kind(x, "locomotive") == null) {
                aktionenOhneZug.add(new String[]{name, String.join(", ", melder)});
                return;
            }
        }
    }

    /** Hat der Eintrag eine Wartezeit (duration, min oder max größer 0)? Ein {@code <wait>} nur mit Aktionen nicht. */
    private static boolean wartezeit(Element w) {
        if (w == null) {
            return false;
        }
        for (String a : List.of("duration", "min", "max")) {
            Double d = dezimal(w.getAttribute(a));
            if (d != null && d > 0) {
                return true;
            }
        }
        return false;
    }

    private static List<BlockSeite> blockSeiten(Element e) {
        List<BlockSeite> l = new ArrayList<>();
        for (Element b : kinder(e, "block")) {
            l.add(new BlockSeite(b.getAttribute("name"), leer(b.getAttribute("side"))));
        }
        return l;
    }

    private static Erlaubnis erlaubnis(Element e) {
        Element p = kind(e, "permissions");
        if (p == null || p.hasAttribute("allowance")) {
            return null;
        }
        ErlaubnisArt art;
        if (p.hasAttribute("access-type")) {
            art = switch (p.getAttribute("access-type")) {
                case "forbidden" -> ErlaubnisArt.VERBOTEN;
                case "exclusive" -> ErlaubnisArt.EXKLUSIV;
                default -> ErlaubnisArt.UNKLAR;
            };
        } else if ("true".equals(p.getAttribute("access-forbidden"))) {
            art = ErlaubnisArt.VERBOTEN;
        } else {
            art = ErlaubnisArt.UNKLAR;
        }
        List<BlockSeite> b = blockSeiten(p);
        return b.isEmpty() ? null : new Erlaubnis(art, b);
    }

    private static Set<String> optionen(Element e) {
        Set<String> s = new LinkedHashSet<>();
        for (Element o : kinder(kind(e, "options"), "option")) {
            s.add(text(o));
        }
        return s;
    }

    /**
     * Adresse aus {@code <interface address>} oder {@code <interface><address nr>}. Bei BiDiB ist {@code <id>} am
     * Objekt die Kennung des Knotens, nicht die Adresse (LudwigR, Forum 20.11.2026): Sie wird nur vorangestellt, damit
     * gleiche Nummern an verschiedenen Knoten nicht als doppelt gelten. Ohne Adresse in der Schnittstelle gilt die
     * Kennung selbst (Objekte, die BiDiB nur über die Kennung anspricht).
     */
    private static String adresse(Element objekt, Element i) {
        Element eigeneId = kind(objekt, "id");
        String knoten = eigeneId == null ? null : leer(text(eigeneId));
        String nr = null;
        if (i != null) {
            if (!i.getAttribute("address").isEmpty()) {
                nr = i.getAttribute("address");
            } else {
                // <address nr="…"/> oder <address>70</address>; mehrere Einträge (z. B. zwei Decoder einer Lok)
                // werden mit "+" verbunden
                List<String> l = new ArrayList<>();
                for (Element a : kinder(i, "address")) {
                    String w = !a.getAttribute("nr").isEmpty() ? a.getAttribute("nr") : leer(text(a));
                    if (w != null) {
                        l.add(w);
                    }
                }
                if (!l.isEmpty()) {
                    nr = String.join("+", l);
                }
            }
        }
        if (nr != null) {
            return knoten == null ? nr : knoten + " / " + nr;
        }
        if (knoten != null) {
            return knoten;
        }
        Element id = i == null ? null : kind(i, "id");
        return id == null ? null : leer(text(id));
    }

    /** Länge aus {@code <length unit="cm|mm|m">}, in cm. */
    private static Double laenge(Element e) {
        Element l = kind(e, "length");
        if (l == null) {
            return null;
        }
        return inCm(dezimal(text(l)), l.getAttribute("unit"));
    }

    private static Double inCm(Double v, String einheit) {
        if (v == null) {
            return null;
        }
        return switch (einheit == null ? "" : einheit) {
            case "mm" -> v / 10;
            case "m" -> v * 100;
            default -> v;
        };
    }

    private static String melderName(Element feedbacks, String tag) {
        Element m = kind(feedbacks, tag);
        return m == null ? null : leer(m.getAttribute("name"));
    }

    static Element kind(Element e, String name) {
        if (e == null) {
            return null;
        }
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element k && k.getTagName().equals(name)) {
                return k;
            }
        }
        return null;
    }

    static List<Element> kinder(Element e, String name) {
        List<Element> l = new ArrayList<>();
        if (e == null) {
            return l;
        }
        NodeList nl = e.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            if (nl.item(i) instanceof Element k && (name == null || k.getTagName().equals(name))) {
                l.add(k);
            }
        }
        return l;
    }

    private static String text(Element e) {
        return e == null ? null : e.getTextContent().strip();
    }

    private static String leer(String s) {
        return s == null || s.isEmpty() ? null : s;
    }

    /** Reaktionsverzögerung der Lok in ms: {@code <delay value=…>} oder {@code <delay forward=… backward=…>}. */
    static Integer reaktion(Element d, String richtung) {
        if (d == null) {
            return null;
        }
        Double w = dezimal(d.getAttribute(richtung));
        if (w == null) {
            w = dezimal(d.getAttribute("value"));
        }
        if (w == null) {
            return null;
        }
        return (int) Math.round("s".equals(d.getAttribute("unit")) ? w * 1000 : w);
    }

    static Integer zahl(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return (int) Math.round(Double.parseDouble(s.strip()));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static Double dezimal(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(s.strip());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
