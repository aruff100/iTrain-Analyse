package com.example.itrain_analyse;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Schreibt Änderungen aus „Was wäre wenn“ in die iTrain-Projektdatei zurück (Anwender 15.12.2026: Knopf „Parameter
 * in die iTrain-Datei schreiben“). Geändert wird nur der Text der betroffenen Attribute, der Rest der Datei bleibt
 * Zeichen für Zeichen erhalten. Vorher legt das Programm eine Sicherung an. iTrain darf dabei nicht laufen.
 */
public final class TcdSchreiber {

    private TcdSchreiber() {
    }

    /** Art einer Änderung. */
    public enum Art {
        /** Bremsposition, Stopp-Position, Grenzzeichen einer Blockrichtung. */
        BLOCK_POSITION,
        /** Geschwindigkeit („brake“, „expected-stop“ …) eines Blocks bzw. einer Blockrichtung. */
        BLOCK_TEMPO,
        /** Geschwindigkeit einer Weiche in einer Lage (Code 0 = Ermäßigt, 1–13, null = Freie Fahrt). */
        WEICHE_TEMPO,
        /** Bremsverzögerung der Trägheitssimulation einer Lok (ms). */
        LOK_VERZOEGERUNG,
        /** Reaktionsverzögerung einer Lok (ms). */
        LOK_REAKTION,
        /**
         * Globale Geschwindigkeit aus „Bearbeiten“ > „Einstellungen“ > „Zug“ (&lt;settings&gt;&lt;train&gt;&lt;speeds&gt;;
         * Handbuch S. 29); {@code attribut} = Art ("expected-stop", "brake" …), {@code objekt} wird nicht verwendet.
         */
        GLOBAL_TEMPO,
        /** „Stopp verboten“ einer Blockrichtung (&lt;prev nostop="true"&gt;; Handbuch S. 118); wert null = entfernen. */
        BLOCK_STOPP_VERBOTEN
    }

    /**
     * Eine Änderung. {@code seite} = "prev"/"next" (Blockrichtung) bzw. Weichenlage; {@code attribut} = Name des
     * Attributs ("brake", "stop", "clearance" bzw. Geschwindigkeitsart); {@code wert} = neuer Wert, null = entfernen
     * (Bremsposition: dynamisch; Weiche: Freie Fahrt). {@code text} = Beschreibung für die Liste vor dem Schreiben.
     */
    public record Aenderung(Art art, String objekt, String seite, String attribut, Double wert, String text) {
    }

    /** Ergebnis: geschriebene Datei, Sicherung und je Änderung ein Protokolleintrag. */
    public record Ergebnis(Path datei, Path sicherung, List<String> protokoll) {
    }

    /** Liest den XML-Text der Projektdatei (.tcdz: einziger .tcd-Eintrag; .tcd/.xml: Datei selbst). */
    static String lesen(Path datei) throws IOException {
        if (istZip(datei)) {
            try (ZipFile z = new ZipFile(datei.toFile())) {
                ZipEntry e = tcdEintrag(z);
                try (InputStream in = z.getInputStream(e)) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        return Files.readString(datei, StandardCharsets.UTF_8);
    }

    /** Höchstzahl der Sicherungen je Projektdatei (Anwender 15.12.2026). */
    public static final int MAX_SICHERUNGEN = 10;

    /** Kennung im Dateinamen der Sicherungen: {@code <Name>_Sicherung_<Zeit>_<Inhalt>.<Endung>}. */
    static final String KENNUNG = "_Sicherung_";

    /** Vorhandene Sicherungen dieser Projektdatei im Ordner, älteste zuerst. */
    public static List<Path> sicherungen(Path datei, Path ordner) throws IOException {
        List<Path> l = new ArrayList<>();
        if (!Files.isDirectory(ordner)) {
            return l;
        }
        String praefix = basis(datei) + KENNUNG;
        try (var s = Files.list(ordner)) {
            s.filter(p -> p.getFileName().toString().startsWith(praefix)).sorted().forEach(l::add);
        }
        return l;
    }

    private static String basis(Path datei) {
        String name = datei.getFileName().toString();
        int punkt = name.lastIndexOf('.');
        return punkt < 0 ? name : name.substring(0, punkt);
    }

    /**
     * Name der nächsten Sicherung: Zeitstempel und was geändert wird (z. B. „Block-BL22_Weiche-W20_Lok-V100“),
     * damit man sie im Ordner wiederfindet.
     */
    public static Path sicherungsName(Path datei, Path ordner, List<Aenderung> aenderungen) {
        java.util.LinkedHashSet<String> teile = new java.util.LinkedHashSet<>();
        for (Aenderung a : aenderungen) {
            teile.add((switch (a.art()) {
                case BLOCK_POSITION, BLOCK_TEMPO, BLOCK_STOPP_VERBOTEN -> "Block-";
                case WEICHE_TEMPO -> "Weiche-";
                case LOK_VERZOEGERUNG, LOK_REAKTION -> "Lok-";
                case GLOBAL_TEMPO -> "Einstellungen";
            }) + (a.art() == Art.GLOBAL_TEMPO ? "" : a.objekt()));
        }
        String inhalt = String.join("_", teile).replaceAll("[\\\\/:*?\"<>|\\s]+", "-");
        if (inhalt.length() > 60) {
            inhalt = inhalt.substring(0, 60);
        }
        String name = datei.getFileName().toString();
        int punkt = name.lastIndexOf('.');
        String stempel = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return ordner.resolve(basis(datei) + KENNUNG + stempel + (inhalt.isEmpty() ? "" : "_" + inhalt)
                + (punkt < 0 ? "" : name.substring(punkt)));
    }

    /**
     * Wendet die Änderungen an und schreibt die Datei zurück; die alte Datei wird vorher nach {@code sicherung}
     * kopiert. Schlägt eine Änderung fehl, wird nichts geschrieben.
     */
    public static Ergebnis schreiben(Path datei, List<Aenderung> aenderungen, Path sicherung)
            throws IOException {
        String alt = lesen(datei);
        List<String> protokoll = new ArrayList<>();
        String neu = anwenden(alt, aenderungen, protokoll);
        Files.createDirectories(sicherung.getParent());
        String name = datei.getFileName().toString();
        Files.copy(datei, sicherung, StandardCopyOption.REPLACE_EXISTING);
        Path tmp = datei.resolveSibling(name + ".tmp");
        if (istZip(datei)) {
            try (ZipFile z = new ZipFile(datei.toFile());
                 OutputStream os = Files.newOutputStream(tmp);
                 ZipOutputStream zo = new ZipOutputStream(os, StandardCharsets.UTF_8)) {
                if (z.getComment() != null) {
                    zo.setComment(z.getComment());
                }
                ZipEntry tcd = tcdEintrag(z);
                Enumeration<? extends ZipEntry> es = z.entries();
                while (es.hasMoreElements()) {
                    ZipEntry e = es.nextElement();
                    ZipEntry n = new ZipEntry(e.getName());
                    n.setTime(e.getName().equals(tcd.getName()) ? System.currentTimeMillis() : e.getTime());
                    zo.putNextEntry(n);
                    if (e.getName().equals(tcd.getName())) {
                        zo.write(neu.getBytes(StandardCharsets.UTF_8));
                    } else {
                        try (InputStream in = z.getInputStream(e)) {
                            in.transferTo(zo);
                        }
                    }
                    zo.closeEntry();
                }
            }
        } else {
            Files.writeString(tmp, neu, StandardCharsets.UTF_8);
        }
        Files.move(tmp, datei, StandardCopyOption.REPLACE_EXISTING);
        return new Ergebnis(datei, sicherung, protokoll);
    }

    private static boolean istZip(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            byte[] b = in.readNBytes(2);
            return b.length == 2 && b[0] == 'P' && b[1] == 'K';
        }
    }

    private static ZipEntry tcdEintrag(ZipFile z) throws IOException {
        ZipEntry erster = null;
        Enumeration<? extends ZipEntry> es = z.entries();
        while (es.hasMoreElements()) {
            ZipEntry e = es.nextElement();
            if (e.isDirectory()) {
                continue;
            }
            if (e.getName().toLowerCase(Locale.ROOT).endsWith(".tcd")) {
                return e;
            }
            if (erster == null) {
                erster = e;
            }
        }
        if (erster == null) {
            throw new IOException("Leeres Archiv");
        }
        return erster;
    }

    // --- Änderungen im Text ------------------------------------------------------------------------------------

    /** Wendet alle Änderungen auf den XML-Text an. Wirft eine IOException, wenn ein Objekt nicht gefunden wird. */
    static String anwenden(String xml, List<Aenderung> aenderungen, List<String> protokoll) throws IOException {
        String t = xml;
        for (Aenderung a : aenderungen) {
            t = switch (a.art()) {
                case BLOCK_POSITION -> blockPosition(t, a);
                case BLOCK_TEMPO -> blockTempo(t, a);
                case WEICHE_TEMPO -> weicheTempo(t, a);
                case LOK_VERZOEGERUNG -> lokVerzoegerung(t, a);
                case LOK_REAKTION -> lokReaktion(t, a);
                case GLOBAL_TEMPO -> globalTempo(t, a);
                case BLOCK_STOPP_VERBOTEN -> blockStoppVerboten(t, a);
            };
            protokoll.add(a.text());
        }
        return t;
    }

    /** Name so, wie iTrain ihn schreibt (Sonderzeichen als Zeichenreferenz). */
    static String xmlName(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                default -> {
                    if (c > 126) {
                        sb.append("&#").append((int) c).append(';');
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    /** Bereich [Beginn, Ende) eines Elements mit Namen innerhalb von [von, bis); Ende hinter dem schließenden Tag. */
    static int[] element(String t, int von, int bis, String tag, String name, String pflichtAttribut) throws IOException {
        for (String n : new String[]{xmlName(name), name}) {
            Pattern p = Pattern.compile("<" + tag + "\\s+name=\"" + Pattern.quote(n) + "\"([^>]*)>");
            Matcher m = p.matcher(t);
            m.region(von, bis);
            while (m.find()) {
                // Definition statt Verweis: mit Pflichtattribut (z. B. type) oder, wenn iTrain es weglässt (normaler
                // Block ohne type, Anwender 20.12.2026: „block „BM010“ nicht gefunden“), ein Element mit Inhalt
                // ohne side= (Verweise wie <block name="…" side="next"/> sind leer)
                if (pflichtAttribut != null && !m.group(1).contains(pflichtAttribut + "=")
                        && (m.group(1).endsWith("/") || m.group(1).contains("side="))) {
                    continue;
                }
                int start = m.start();
                if (m.group(1).endsWith("/")) {
                    return new int[]{start, m.end()};
                }
                return new int[]{start, ende(t, m.end(), tag)};
            }
        }
        throw new IOException(tag + " „" + name + "“ nicht gefunden");
    }

    /** Position hinter dem passenden {@code </tag>} ab {@code ab} (gleichnamige Kinder werden mitgezählt). */
    private static int ende(String t, int ab, String tag) throws IOException {
        Pattern p = Pattern.compile("<(/?)" + Pattern.quote(tag) + "(?=[\\s>/])([^>]*)>");
        Matcher m = p.matcher(t);
        m.region(ab, t.length());
        int tiefe = 1;
        while (m.find()) {
            if (m.group(1).isEmpty()) {
                if (!m.group(2).endsWith("/")) {
                    tiefe++;
                }
            } else if (--tiefe == 0) {
                return m.end();
            }
        }
        throw new IOException("Ende von <" + tag + "> nicht gefunden");
    }

    /** Bereich des Abschnitts {@code <liste count=…>} unter control-items (z. B. blocks, accessories, locomotives). */
    private static int[] liste(String t, String liste) throws IOException {
        int ci = t.indexOf("<control-items");
        if (ci < 0) {
            throw new IOException("control-items nicht gefunden");
        }
        Matcher m = Pattern.compile("<" + liste + "(\\s[^>]*)?>").matcher(t);
        if (!m.find(ci)) {
            throw new IOException(liste + " nicht gefunden");
        }
        return new int[]{m.end(), ende(t, m.end(), liste)};
    }

    /**
     * Direktes Kind {@code <tag …>} des Elements, dessen Start-Tag bei {@code eltern} beginnt und bei {@code bis}
     * endet (Tiefe 1, verschachtelte Teile werden übersprungen), oder null.
     */
    private static int[] kind(String t, int eltern, int bis, String tag) throws IOException {
        int pos = tagEnde(t, eltern);
        Matcher m = Pattern.compile("<(/?)([A-Za-z][\\w-]*)([^>]*)>|<!--.*?-->|<\\?.*?\\?>", Pattern.DOTALL).matcher(t);
        m.region(pos, bis);
        int tiefe = 0;
        while (m.find()) {
            if (m.group(2) == null) {
                continue;
            }
            boolean schliessend = !m.group(1).isEmpty();
            boolean leer = m.group(3).endsWith("/");
            if (schliessend) {
                tiefe--;
                if (tiefe < 0) {
                    return null;
                }
                continue;
            }
            if (tiefe == 0 && m.group(2).equals(tag)) {
                return leer ? new int[]{m.start(), m.end()} : new int[]{m.start(), ende(t, m.end(), tag)};
            }
            if (!leer) {
                tiefe++;
            }
        }
        return null;
    }

    /** Start-Tag [Beginn, Ende) eines Elements, das bei {@code start} beginnt. */
    private static int tagEnde(String t, int start) {
        return t.indexOf('>', start) + 1;
    }

    /** Setzt oder entfernt ein Attribut im Start-Tag bei [start, tagEnde). */
    static String attribut(String t, int start, String name, String wert) {
        int te = tagEnde(t, start);
        String tag = t.substring(start, te);
        Pattern p = Pattern.compile("\\s" + Pattern.quote(name) + "=\"[^\"]*\"");
        Matcher m = p.matcher(tag);
        String neu;
        if (m.find()) {
            neu = wert == null ? tag.substring(0, m.start()) + tag.substring(m.end())
                    : tag.substring(0, m.start()) + " " + name + "=\"" + wert + "\"" + tag.substring(m.end());
        } else if (wert == null) {
            return t;
        } else {
            int einf = tag.endsWith("/>") ? tag.length() - 2 : tag.length() - 1;
            neu = tag.substring(0, einf) + " " + name + "=\"" + wert + "\"" + tag.substring(einf);
        }
        return t.substring(0, start) + neu + t.substring(te);
    }

    private static String zahl(double d) {
        return String.format(Locale.ROOT, "%.1f", d);
    }

    private static String einrueckung(String t, int pos) {
        int z = t.lastIndexOf('\n', pos - 1);
        int i = z + 1;
        while (i < t.length() && (t.charAt(i) == ' ' || t.charAt(i) == '\t')) {
            i++;
        }
        return t.substring(z + 1, i);
    }

    private static String blockPosition(String t, Aenderung a) throws IOException {
        int[] l = liste(t, "blocks");
        int[] b = element(t, l[0], l[1], "block", a.objekt(), "type");
        int[] s = kind(t, b[0], b[1], a.seite());
        if (s == null) {
            throw new IOException("Block „" + a.objekt() + "“: Richtung " + a.seite() + " fehlt");
        }
        int[] p = kind(t, s[0], s[1], "positions");
        String wert = a.wert() == null ? null : zahl(a.wert());
        if (p == null) {
            if (t.substring(s[0], s[1]).endsWith("/>")) {
                throw new IOException("Block „" + a.objekt() + "“: Richtung " + a.seite() + " ohne Inhalt");
            }
            int ein = tagEnde(t, s[0]);
            String e = einrueckung(t, s[0]) + "  ";
            String neu = "\n" + e + "<positions unit=\"cm\"" + (wert == null ? "" : " " + a.attribut() + "=\"" + wert
                    + "\"") + "/>";
            return t.substring(0, ein) + neu + t.substring(ein);
        }
        return attribut(t, p[0], a.attribut(), wert);
    }

    /** Geschwindigkeit im Block: in der Richtung, wenn sie dort steht, sonst im Block (wird bei Bedarf angelegt). */
    /** „Stopp verboten“ an &lt;prev&gt; bzw. &lt;next&gt; eines Blocks setzen oder entfernen (Anwender 19.12.2026). */
    private static String blockStoppVerboten(String t, Aenderung a) throws IOException {
        int[] l = liste(t, "blocks");
        int[] b = element(t, l[0], l[1], "block", a.objekt(), "type");
        int[] s = kind(t, b[0], b[1], a.seite());
        if (s == null) {
            throw new IOException(Tr.t("Blockrichtung nicht gefunden: ", "Block direction not found: ") + a.objekt()
                    + " " + a.seite());
        }
        return attribut(t, s[0], "nostop", a.wert() == null ? null : "true");
    }

    /** Globale Geschwindigkeit in &lt;settings&gt;&lt;train&gt;&lt;speeds/&gt; setzen (Anwender 19.12.2026). */
    private static String globalTempo(String t, Aenderung a) throws IOException {
        int st = t.indexOf("<settings");
        if (st < 0) {
            throw new IOException(Tr.t("Einstellungen nicht gefunden", "Settings not found"));
        }
        int stEnde = t.indexOf("</settings>", st);
        int[] zug = kind(t, st, stEnde < 0 ? t.length() : stEnde, "train");
        if (zug == null) {
            throw new IOException(Tr.t("Einstellungen „Zug“ nicht gefunden", "Settings “train” not found"));
        }
        String wert = a.wert() == null ? null : zahl(a.wert());
        int[] sp = kind(t, zug[0], zug[1], "speeds");
        if (sp != null) {
            return attribut(t, sp[0], a.attribut(), wert);
        }
        if (wert == null) {
            return t;
        }
        String kopf = t.substring(zug[0], tagEnde(t, zug[0]));
        String neu = "<speeds " + a.attribut() + "=\"" + wert + "\" unit=\"km_h\"/>";
        if (kopf.endsWith("/>")) {
            String offen = kopf.substring(0, kopf.length() - 2).stripTrailing() + ">";
            return t.substring(0, zug[0]) + offen + neu + "</train>" + t.substring(zug[0] + kopf.length());
        }
        int ein = tagEnde(t, zug[0]);
        return t.substring(0, ein) + neu + t.substring(ein);
    }

    private static String blockTempo(String t, Aenderung a) throws IOException {
        int[] l = liste(t, "blocks");
        int[] b = element(t, l[0], l[1], "block", a.objekt(), "type");
        String wert = a.wert() == null ? null : zahl(a.wert());
        if (a.seite() != null) {
            int[] s = kind(t, b[0], b[1], a.seite());
            if (s != null) {
                int[] sp = kind(t, s[0], s[1], "speeds");
                if (sp != null && t.substring(sp[0], tagEnde(t, sp[0])).contains(" " + a.attribut() + "=")) {
                    return attribut(t, sp[0], a.attribut(), wert);
                }
            }
        }
        // Speeds des Blocks: direktes Kind (vor <prev>/<next>), nicht die einer Richtung
        int grenze = b[1];
        for (String r : new String[]{"prev", "next"}) {
            int[] s = kind(t, b[0], b[1], r);
            if (s != null) {
                grenze = Math.min(grenze, s[0]);
            }
        }
        int[] sp = kind(t, b[0], grenze, "speeds");
        if (sp != null) {
            return attribut(t, sp[0], a.attribut(), wert);
        }
        if (wert == null) {
            return t;
        }
        int[] fb = kind(t, b[0], grenze, "decouplers");
        if (fb == null) {
            fb = kind(t, b[0], grenze, "feedbacks");
        }
        int ein = fb != null ? fb[0] : grenze;
        String e = einrueckung(t, b[0]) + "  ";
        String neu = "<speeds " + a.attribut() + "=\"" + wert + "\" unit=\"km_h\"/>\n" + e;
        if (fb == null) {
            neu = "<speeds " + a.attribut() + "=\"" + wert + "\" unit=\"km_h\"/>\n" + einrueckung(t, ein);
        }
        return t.substring(0, ein) + neu + t.substring(ein);
    }

    /** Weichengeschwindigkeit je Lage; schreibt die Liste {@code <speeds count>} in der Langform neu. */
    private static String weicheTempo(String t, Aenderung a) throws IOException {
        int[] l = liste(t, "accessories");
        int[] w = element(t, l[0], l[1], "turnout", a.objekt(), null);
        if (t.substring(w[0], tagEnde(t, w[0])).endsWith("/>")) {
            throw new IOException("Weiche „" + a.objekt() + "“ ohne Inhalt");
        }
        int[] sp = kind(t, w[0], w[1], "speeds");
        Map<String, String> werte = new LinkedHashMap<>();
        if (sp != null) {
            String alt = t.substring(sp[0], sp[1]);
            Matcher kurz = Pattern.compile("<speeds[^>]*\\sstate=\"([^\"]*)\"[^>]*\\svalue=\"([^\"]*)\"").matcher(alt);
            if (kurz.find()) {
                werte.put(kurz.group(1), kurz.group(2));
            }
            Matcher m = Pattern.compile("<speed\\s[^>]*state=\"([^\"]*)\"[^>]*value=\"([^\"]*)\"").matcher(alt);
            while (m.find()) {
                werte.put(m.group(1), m.group(2));
            }
        }
        if (a.wert() == null) {
            werte.remove(a.seite());
        } else {
            werte.put(a.seite(), String.valueOf(Math.round(a.wert())));
        }
        String e = sp != null ? einrueckung(t, sp[0]) : einrueckung(t, w[0]) + "  ";
        StringBuilder neu = new StringBuilder();
        if (werte.isEmpty()) {
            neu.append("<speeds count=\"0\"/>");
        } else {
            neu.append("<speeds count=\"").append(werte.size()).append("\">");
            werte.forEach((k, v) -> neu.append("\n").append(e).append("  <speed state=\"").append(k)
                    .append("\" value=\"").append(v).append("\"/>"));
            neu.append("\n").append(e).append("</speeds>");
        }
        if (sp != null) {
            return t.substring(0, sp[0]) + neu + t.substring(sp[1]);
        }
        int zu = t.lastIndexOf("</turnout>", w[1]);
        return t.substring(0, zu) + "  " + neu + "\n" + einrueckung(t, w[0]) + t.substring(zu);
    }

    private static int[] lok(String t, String name) throws IOException {
        int[] l = liste(t, "locomotives");
        int[] lk = element(t, l[0], l[1], "locomotive", name, null);
        if (t.substring(lk[0], tagEnde(t, lk[0])).endsWith("/>")) {
            throw new IOException("Lok „" + name + "“ ohne Inhalt");
        }
        return lk;
    }

    private static String lokVerzoegerung(String t, Aenderung a) throws IOException {
        int[] lk = lok(t, a.objekt());
        int[] d = kind(t, lk[0], lk[1], "deceleration");
        long ms = Math.round(a.wert());
        // Anwender 19.12.2026: Stufenschrittweite (step) der Trägheitssimulation
        if ("step".equals(a.attribut())) {
            if (d != null) {
                return attribut(t, d[0], "step", String.valueOf(ms));
            }
            int ein = lk[1] - "</locomotive>".length();
            return t.substring(0, ein) + "  <deceleration delay=\"0\" step=\"" + ms + "\" unit=\"ms\"/>\n"
                    + einrueckung(t, lk[0]) + t.substring(ein);
        }
        if (d != null) {
            String tag = t.substring(d[0], tagEnde(t, d[0]));
            boolean sek = tag.contains("unit=\"s\"");
            return attribut(t, d[0], "delay", sek ? String.format(Locale.ROOT, "%.3f", ms / 1000.0)
                    : String.valueOf(ms));
        }
        int ein = lk[1] - "</locomotive>".length();
        String e = einrueckung(t, lk[0]);
        return t.substring(0, ein) + "  <deceleration delay=\"" + ms + "\" step=\"1\" unit=\"ms\"/>\n" + e
                + t.substring(ein);
    }

    /**
     * Reaktionsverzögerung der Lok. {@code a.attribut()} = "forward" oder "backward": nur diese Richtung ändern
     * (Anwender 19.12.2026); null = beide (ältere Änderungen). Die Form &lt;delay value/&gt; (beide Richtungen gleich)
     * wird dazu in forward/backward aufgeteilt.
     */
    private static String lokReaktion(String t, Aenderung a) throws IOException {
        int[] lk = lok(t, a.objekt());
        int[] d = kind(t, lk[0], lk[1], "delay");
        String ms = String.valueOf(Math.round(a.wert()));
        String richtung = a.attribut();
        if (d != null) {
            String tag = t.substring(d[0], tagEnde(t, d[0]));
            boolean sek = tag.contains("unit=\"s\"");
            String w = sek ? String.format(Locale.ROOT, "%.3f", a.wert() / 1000.0) : ms;
            Matcher mv = Pattern.compile("\\svalue=\"([^\"]*)\"").matcher(tag);
            if (mv.find()) {
                String alt = mv.group(1);
                t = attribut(t, d[0], "value", null);
                t = attribut(t, d[0], "forward", alt);
                t = attribut(t, d[0], "backward", alt);
            }
            if (richtung == null || "forward".equals(richtung)) {
                t = attribut(t, d[0], "forward", w);
            }
            if (richtung == null || "backward".equals(richtung)) {
                t = attribut(t, d[0], "backward", w);
            }
            return t;
        }
        int ein = lk[1] - "</locomotive>".length();
        String e = einrueckung(t, lk[0]);
        return t.substring(0, ein) + "  <delay forward=\"" + ms + "\" backward=\"" + ms + "\" unit=\"ms\"/>\n" + e
                + t.substring(ein);
    }
}
