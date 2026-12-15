package com.example.itrain_analyse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bremsen messen über die XTC-Schnittstelle von iTrain (Anwender 15.12.2026). Je Zug eine Verbindung zu iTrain
 * (Vorgabe 127.0.0.1:7128); erkannt wird jeder Halt in einem Block: iTrain setzt die Sollgeschwindigkeit auf 0, die
 * Istgeschwindigkeit fällt bis zum Stillstand. Daraus die Verzögerung des letzten Abschnitts in km/h je Sekunde
 * (Vorbild). Mitschnitte vom 15.12.2026 (Buero_N_Anlage): BR 221_N 9,9, BR216 13,4, SVT137 4,1 km/h/s; die Trägheit
 * der Lok allein ergibt 2 bis 5 km/h/s, iTrain bremst beim Halt also teils deutlich stärker.
 */
public final class XtcMessung {

    public static final String HOST = "127.0.0.1";
    public static final int PORT = 7128;

    /** Ein gemessener Halt. Strecken in cm ab dem Einfahrende des Blocks, Geschwindigkeiten in km/h (Vorbild). */
    public record Halt(String zug, String block, String richtung, double laenge, Double bremse, double stopp,
                       double vEin, double vHalt, Double posBremsbeginn, Double posHaltBeginn, double posStand,
                       double verzoegerung, long zeit) {

        /** Abweichung der Halteposition von der Stopp-Position in cm (+ = zu weit). */
        public double abweichung() {
            return posStand - stopp;
        }
    }

    /** Auswertung der Meldungen eines Zugs; zeilenweise füttern, liefert je erkanntem Halt ein {@link Halt}. */
    public static final class Auswerter {
        private static final Pattern BLOCK = Pattern.compile("<block name=\"([^\"]*)\" length=\"([\\d.]+)\" "
                + "type=\"\\w+\" direction=\"(\\w+)\"(?: brake=\"(-?[\\d.]+)\")? stop=\"(-?[\\d.]+)\"");
        private static final Pattern POS = Pattern.compile("<position>(-?[\\d.]+)</position>");
        private static final Pattern SOLL = Pattern.compile("desired=\"([\\d.]+)\"");
        private static final Pattern IST = Pattern.compile("actual=\"([\\d.]+)\"");

        private final String zug;
        private String block;
        private String richtung;
        private double laenge;
        private Double bremse;
        private double stopp;
        private Double pos;
        private double soll;
        private double ist;
        private double vEin;
        private Double posBremsbeginn;
        private Double posHaltBeginn;
        private double vHalt;
        private final List<long[]> proben = new ArrayList<>();
        private final List<Double> werte = new ArrayList<>();
        private boolean imHalt;

        public Auswerter(String zug) {
            this.zug = zug;
        }

        /** Eine Zeile der Schnittstelle mit Empfangszeit in ms; Rückgabe: Halt, wenn der Zug gerade stehen blieb. */
        public Halt zeile(long ms, String x) {
            Halt fertig = null;
            Matcher m = BLOCK.matcher(x);
            if (m.find()) {
                block = entities(m.group(1));
                laenge = Double.parseDouble(m.group(2));
                richtung = m.group(3);
                bremse = m.group(4) == null ? null : Double.parseDouble(m.group(4));
                double s = Double.parseDouble(m.group(5));
                stopp = s == 0 ? laenge : s > 0 ? s : laenge + s;
                pos = null;
                vEin = ist;
                posBremsbeginn = null;
                posHaltBeginn = null;
                imHalt = false;
            }
            m = POS.matcher(x);
            if (m.find()) {
                pos = Double.parseDouble(m.group(1));
            }
            m = SOLL.matcher(x);
            if (m.find()) {
                double neu = Double.parseDouble(m.group(1));
                if (block != null && neu < soll) {
                    if (neu == 0) {
                        imHalt = true;
                        posHaltBeginn = pos;
                        vHalt = ist;
                        proben.clear();
                        werte.clear();
                    } else if (posBremsbeginn == null) {
                        posBremsbeginn = pos;
                    }
                }
                soll = neu;
            }
            m = IST.matcher(x);
            if (m.find()) {
                double neu = Double.parseDouble(m.group(1));
                if (imHalt) {
                    if (neu > 0) {
                        proben.add(new long[]{ms});
                        werte.add(neu);
                    } else if (ist > 0) {
                        fertig = halt(ms);
                        imHalt = false;
                    }
                }
                ist = neu;
            }
            return fertig;
        }

        private Halt halt(long ms) {
            // Verzögerung als Steigung der Ausgleichsgeraden über alle Proben über 0 (der letzte Sprung auf 0 ist
            // keine Bremsung; die erste Probe kommt oft nur wenige ms nach dem Befehl und verfälscht zwei Punkte)
            if (proben.size() < 3 || pos == null || pos > laenge + 1) {
                return null;
            }
            if (proben.get(1)[0] - proben.get(0)[0] < 50) {
                proben.remove(0);
                werte.remove(0);
            }
            int n = proben.size();
            double t0 = proben.get(0)[0];
            double st = 0;
            double sv = 0;
            for (int i = 0; i < n; i++) {
                st += (proben.get(i)[0] - t0) / 1000.0;
                sv += werte.get(i);
            }
            double mt = st / n;
            double mv = sv / n;
            double z = 0;
            double q = 0;
            for (int i = 0; i < n; i++) {
                double t = (proben.get(i)[0] - t0) / 1000.0 - mt;
                z += t * (werte.get(i) - mv);
                q += t * t;
            }
            if (q <= 0 || z >= 0) {
                return null;
            }
            return new Halt(zug, block, richtung, laenge, bremse, stopp, vEin, vHalt, posBremsbeginn, posHaltBeginn,
                    pos, -z / q, ms);
        }
    }

    /** Laufende Messung aller Züge; {@link #stopp()} beendet sie. */
    public static final class Messung {
        private final List<Socket> verbindungen = Collections.synchronizedList(new ArrayList<>());
        private volatile boolean ende;

        public void stopp() {
            ende = true;
            synchronized (verbindungen) {
                for (Socket s : verbindungen) {
                    try {
                        s.close();
                    } catch (IOException ignoriert) {
                        // schon zu
                    }
                }
            }
        }
    }

    private XtcMessung() {
    }

    /** Alle Züge, die iTrain kennt; leer oder Ausnahme, wenn iTrain nicht erreichbar ist. */
    public static List<String> zuege(String host, int port) throws IOException {
        List<String> z = new ArrayList<>();
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 3000);
            s.setSoTimeout(500);
            senden(s.getOutputStream(), "<trains/>");
            StringBuilder sb = new StringBuilder();
            byte[] b = new byte[8192];
            long bis = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < bis && !sb.toString().contains("</trains>")) {
                try {
                    int n = s.getInputStream().read(b);
                    if (n < 0) {
                        break;
                    }
                    sb.append(new String(b, 0, n, StandardCharsets.UTF_8));
                } catch (SocketTimeoutException ex) {
                    // weiter warten
                }
            }
            Matcher m = Pattern.compile("<train\\s+name=\"([^\"]*)\"").matcher(sb);
            while (m.find()) {
                String n = entities(m.group(1));
                if (!z.contains(n)) {
                    z.add(n);
                }
            }
        }
        return z;
    }

    /**
     * Startet je Zug eine Verbindung in einem eigenen Thread. Jeder erkannte Halt geht an {@code halt} (aus dem
     * Thread des Zugs), Fehler als Text an {@code fehler}.
     */
    public static Messung starte(String host, int port, List<String> zuege, Consumer<Halt> halt,
                                 Consumer<String> fehler) {
        Messung mg = new Messung();
        for (String zug : zuege) {
            Thread t = new Thread(() -> folge(host, port, zug, mg, halt, fehler), "xtc-" + zug);
            t.setDaemon(true);
            t.start();
        }
        return mg;
    }

    private static void folge(String host, int port, String zug, Messung mg, Consumer<Halt> halt,
                              Consumer<String> fehler) {
        Auswerter a = new Auswerter(zug);
        try (Socket s = new Socket()) {
            mg.verbindungen.add(s);
            s.connect(new InetSocketAddress(host, port), 3000);
            s.setSoTimeout(500);
            senden(s.getOutputStream(), "<train name=\"" + maskiere(zug) + "\"/>");
            InputStream in = s.getInputStream();
            ByteArrayOutputStream zeile = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            while (!mg.ende) {
                int n;
                try {
                    n = in.read(b);
                } catch (SocketTimeoutException ex) {
                    continue;
                }
                if (n < 0) {
                    break;
                }
                for (int i = 0; i < n; i++) {
                    if (b[i] == '\n') {
                        Halt h = a.zeile(System.currentTimeMillis(), zeile.toString(StandardCharsets.UTF_8).strip());
                        zeile.reset();
                        if (h != null) {
                            halt.accept(h);
                        }
                    } else {
                        zeile.write(b[i]);
                    }
                }
            }
        } catch (IOException ex) {
            if (!mg.ende) {
                fehler.accept(zug + ": " + ex.getMessage());
            }
        }
    }

    private static void senden(OutputStream out, String text) throws IOException {
        out.write((text + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    static String maskiere(String s) {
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

    static String entities(String s) {
        Matcher m = Pattern.compile("&#(\\d+);").matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(m.group(1)))));
        }
        m.appendTail(sb);
        return sb.toString().replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&");
    }

    // --- Gespeicherte Messwerte je Anlage und Lok ---------------------------------------------------------------

    /** Datei der Messwerte einer Anlage im Arbeitsordner (Unterordner „Bremsmessungen“). */
    public static Path datei(Path ordner, Path anlage) {
        String n = anlage.getFileName().toString().replaceFirst("\\.tcdz?$", "");
        return ordner.resolve("Bremsmessungen").resolve(n + ".properties");
    }

    /** Gespeicherte Verzögerung beim Halt je Lok (km/h je Sekunde); leer, wenn noch nichts gemessen ist. */
    public static Map<String, Double> laden(Path datei) {
        Map<String, Double> m = new TreeMap<>();
        if (datei == null || !Files.isRegularFile(datei)) {
            return m;
        }
        Properties p = new Properties();
        try (var r = Files.newBufferedReader(datei, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException ex) {
            return m;
        }
        for (String k : p.stringPropertyNames()) {
            String[] t = p.getProperty(k).split(";");
            try {
                m.put(k, Double.parseDouble(t[0]));
            } catch (NumberFormatException ignoriert) {
                // kaputter Eintrag
            }
        }
        return m;
    }

    /** Speichert je Lok den Median der gemessenen Verzögerungen mit Anzahl und Datum; andere Loks bleiben. */
    public static void speichern(Path datei, Map<String, List<Double>> jeLok) throws IOException {
        Properties p = new Properties();
        if (Files.isRegularFile(datei)) {
            try (var r = Files.newBufferedReader(datei, StandardCharsets.UTF_8)) {
                p.load(r);
            }
        }
        String heute = java.time.LocalDate.now().toString();
        for (Map.Entry<String, List<Double>> e : jeLok.entrySet()) {
            if (e.getValue().isEmpty()) {
                continue;
            }
            p.setProperty(e.getKey(), String.format(Locale.ROOT, "%.2f;%d;%s", median(e.getValue()),
                    e.getValue().size(), heute));
        }
        Files.createDirectories(datei.getParent());
        try (var w = Files.newBufferedWriter(datei, StandardCharsets.UTF_8)) {
            p.store(w, "iTrain-Analyse: Verzoegerung beim Halt je Lok in km/h je Sekunde (Median;Anzahl;Datum)");
        }
    }

    /** Löscht die gespeicherten Werte einzelner Loks. */
    public static void entfernen(Path datei, List<String> loks) throws IOException {
        if (!Files.isRegularFile(datei)) {
            return;
        }
        Properties p = new Properties();
        try (var r = Files.newBufferedReader(datei, StandardCharsets.UTF_8)) {
            p.load(r);
        }
        loks.forEach(p::remove);
        try (var w = Files.newBufferedWriter(datei, StandardCharsets.UTF_8)) {
            p.store(w, "iTrain-Analyse: Verzoegerung beim Halt je Lok in km/h je Sekunde (Median;Anzahl;Datum)");
        }
    }

    public static double median(List<Double> w) {
        List<Double> s = new ArrayList<>(w);
        Collections.sort(s);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2;
    }
}
