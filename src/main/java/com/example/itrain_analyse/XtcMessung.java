package com.example.itrain_analyse;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zeichnet über iTrains XML TrainControl (Optionen → Voreinstellungen → Fernbedienung → XML TrainControl, Port 7128)
 * eine Einfahrt mit Halt auf (Anwender 17.12.2026). Verbindung und Meldungen wie in iTrain-Logistik: nach
 * {@code <train name="…"/>} schickt iTrain den Zustand des Zugs und danach jede Änderung als eigene Zeile, u. a.
 * {@code <block name length direction brake stop>}, {@code <speed desired actual/>} und {@code <position>cm</position>}.
 *
 * <p>Ablauf: warten, bis der Zug in den gewählten Block in der gewählten Richtung einfährt; dann jede Änderung von
 * Geschwindigkeit und Position aufzeichnen, bis Soll und Ist 0 sind. Verlässt der Zug den Block ohne Halt oder läuft
 * die gerechnete Position weit über das Blockende (iTrain hat den Zug verloren), wird abgebrochen.
 */
public final class XtcMessung {

    public static final int PORT_VORGABE = 7128;

    public enum Stand { WARTEN, AUFZEICHNEN, FERTIG }

    private final String zug;
    private final String block;
    private final boolean nachNext;
    private final double laenge;
    private final Consumer<XtcMessung> aufAenderung;
    private volatile Socket socket;
    private volatile Stand stand = Stand.WARTEN;
    private volatile Bremsmessung messung;
    private volatile String meldung = "";

    // Zustand des Parsers
    private double ist;
    private double soll;
    private Double pos;
    /** Zuglänge laut iTrain (cm), aus der ersten Antwort; gekoppelte Züge zählen mit. */
    private Double zugLaenge;
    private long t0;
    private long tPos = -1000;
    private final List<Double> schritte = new ArrayList<>();

    /** Bahnsteig dieser Fahrtrichtung oder null; damit erkennt die Messung einen Halt am Bahnsteig. */
    public Bremsweg.Bahnsteig bahnsteig;

    public XtcMessung(String zug, String block, boolean nachNext, double laenge, Consumer<XtcMessung> aufAenderung) {
        this.zug = zug;
        this.block = block;
        this.nachNext = nachNext;
        this.laenge = laenge;
        this.aufAenderung = aufAenderung == null ? m -> { } : aufAenderung;
    }

    public Stand stand() {
        return stand;
    }

    /** Name des Zugs dieser Aufzeichnung. */
    public String zug() {
        return zug;
    }

    public Bremsmessung messung() {
        return messung;
    }

    /** Letzte Statusmeldung für Dialog und Handy. */
    public String meldung() {
        return meldung;
    }

    public double ist() {
        return ist;
    }

    public Double pos() {
        return pos;
    }

    public double soll() {
        return soll;
    }

    // ------------------------------------------------------------------ Netz

    /** Begrüßung von iTrain lesen: Version oder null, wenn XML TrainControl nicht antwortet. */
    public static String begruessung(String host, int port, int timeoutMs) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host(host), port), timeoutMs);
            s.setSoTimeout(timeoutMs);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String z = r.readLine();
            Matcher m = Pattern.compile("<application\\s+name=\"([^\"]*)\"\\s+version=\"([^\"]*)\"").matcher(
                    z == null ? "" : z);
            return m.find() ? entities(m.group(1)) + " " + entities(m.group(2)) : null;
        } catch (IOException ex) {
            return null;
        }
    }

    /** Zugnamen aus iTrain ({@code <trains/>}). */
    public static List<String> zuege(String host, int port) throws IOException {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host(host), port), 2000);
            s.setSoTimeout(2000);
            s.getOutputStream().write("<trains/>\n".getBytes(StandardCharsets.UTF_8));
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            List<String> l = new ArrayList<>();
            String z;
            while ((z = r.readLine()) != null) {
                if (z.contains("<trains")) {
                    Matcher m = Pattern.compile("<train\\s+name=\"([^\"]*)\"").matcher(z.substring(z.indexOf("<trains")));
                    while (m.find()) {
                        l.add(entities(m.group(1)));
                    }
                    break;
                }
            }
            return l;
        }
    }

    private static String host(String h) {
        return h == null || h.isBlank() ? "localhost" : h.trim();
    }

    /** Startet die Aufzeichnung in einem eigenen Thread. */
    public void starte(String host, int port) {
        meldung = Tr.t("Verbinde mit iTrain …", "Connecting to iTrain …");
        Thread.ofVirtual().name("xtc-messung").start(() -> {
            try (Socket s = new Socket()) {
                socket = s;
                s.connect(new InetSocketAddress(host(host), port), 3000);
                OutputStream out = s.getOutputStream();
                out.write(("<train name=\"" + escape(zug) + "\"/>\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                meldung = Tr.t("Fahre den Zug „", "Drive the train “") + zug + Tr.t("“ mit iTrain in den Block ",
                        "” with iTrain into block ") + block + Tr.t(" (Fahrt nach „", " (travel to “")
                        + (nachNext ? Tr.t("Nächste", "Next") : Tr.t("Vorherige", "Previous"))
                        + Tr.t("“) und lass ihn dort halten.", "”) and let it stop there.");
                aufAenderung.accept(this);
                BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                String z;
                long start = System.currentTimeMillis();
                while (stand != Stand.FERTIG && (z = r.readLine()) != null) {
                    verarbeite(z, System.currentTimeMillis() - start);
                }
            } catch (IOException ex) {
                if (stand != Stand.FERTIG) {
                    meldung = Tr.t("Verbindung zu iTrain getrennt: ", "Connection to iTrain lost: ") + ex.getMessage();
                    stand = Stand.FERTIG;
                    aufAenderung.accept(this);
                }
            }
        });
    }

    public void stoppe() {
        if (stand != Stand.FERTIG) {
            stand = Stand.FERTIG;
            meldung = Tr.t("Abgebrochen.", "Cancelled.");
        }
        Socket s = socket;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ex) {
                // egal
            }
        }
    }

    // ------------------------------------------------------------------ Meldungen auswerten

    private static final Pattern TEIL = Pattern.compile(
            "<block\\b([^>]*?)/?>|<speed\\b([^>]*?)/>|<position>([^<]*)</position>|<position/>|<info type=\"warning\">([^<]*)</info>");

    /** Eine Zeile von iTrain verarbeiten; t = ms seit Verbindungsbeginn. Öffentlich für Tests. */
    public void verarbeite(String zeile, long t) {
        if (stand == Stand.FERTIG || zeile == null) {
            return;
        }
        // Erste Antwort mit dem ganzen Zustand: der Block darin ist keine Einfahrt
        boolean zustand = zeile.contains("<train name=");
        if (zustand) {
            Matcher lm = Pattern.compile("<train name=\"[^\"]*\" length=\"([\\d.]+)\"").matcher(zeile);
            if (lm.find()) {
                zugLaenge = zahl(lm.group(1));
            }
        }
        Matcher m = TEIL.matcher(zeile);
        boolean geaendert = false;
        while (m.find() && stand != Stand.FERTIG) {
            if (m.group(1) != null) {
                if (!zustand) {
                    blockMeldung(m.group(1), t);
                    geaendert = true;
                }
            } else if (m.group(2) != null) {
                String a = attr(m.group(2), "actual");
                String d = attr(m.group(2), "desired");
                if (a == null && d == null) {
                    continue;   // <speed restricted max/> im Block
                }
                if (d != null) {
                    soll = zahl(d);
                }
                if (a != null) {
                    ist = zahl(a);
                    if (stand == Stand.AUFZEICHNEN) {
                        geschwindigkeit(t);
                    }
                }
                geaendert = true;
            } else if (m.group(3) != null) {
                if (stand == Stand.AUFZEICHNEN) {
                    position(zahl(m.group(3)));
                } else {
                    pos = zahl(m.group(3));
                }
                tPos = t;
                geaendert = true;
            } else if (m.group(4) != null && stand == Stand.AUFZEICHNEN) {
                abbrechen(Tr.t("iTrain meldet: ", "iTrain reports: ") + entities(m.group(4)));
                geaendert = true;
            }
        }
        if (stand == Stand.AUFZEICHNEN && ist <= 0.05 && soll <= 0.05 && !messung.punkte.isEmpty()) {
            messung.halt = pos;
            stand = Stand.FERTIG;
            meldung = Tr.t("Der Zug hat angehalten.", "The train has stopped.");
            geaendert = true;
        }
        if (geaendert) {
            aufAenderung.accept(this);
        }
    }

    private void blockMeldung(String a, long t) {
        String name = attr(a, "name");
        if (stand == Stand.WARTEN) {
            if (name == null || !entities(name).equals(block)) {
                return;
            }
            boolean next = "next".equals(attr(a, "direction"));
            if (next != nachNext) {
                meldung = Tr.t("Der Zug fährt in der anderen Richtung in ", "The train enters ") + block
                        + Tr.t(" ein. Warte auf die nächste Einfahrt in der gewählten Richtung.",
                        " in the other direction. Waiting for the next entry in the chosen direction.");
                return;
            }
            Double stopp = null;
            String sp = attr(a, "stop");
            if (sp != null) {
                double v = zahl(sp);
                stopp = v == 0 ? laenge : v > 0 ? v : laenge + v;
            }
            messung = new Bremsmessung(zug, block, nachNext, laenge, stopp);
            messung.einfahrt = ist;
            messung.zugLaenge = zugLaenge;
            messung.bahnsteig = bahnsteig;
            t0 = t;
            // iTrain schickt die erste Position im neuen Block kurz vor der Blockmeldung
            if (pos == null || t - tPos > 100) {
                pos = 0.0;
            }
            schritte.clear();
            stand = Stand.AUFZEICHNEN;
            meldung = Tr.t("Einfahrt in ", "Entering ") + block + Tr.t(" mit ", " at ") + Bremsmessung.z(ist)
                    + " km/h";
            messung.punkte.add(new Bremsmessung.Punkt(0, pos, ist, soll));
        } else if (stand == Stand.AUFZEICHNEN) {
            abbrechen(name == null ? Tr.t("iTrain hat den Zug keinem Block mehr zugeordnet (verloren?).",
                    "iTrain no longer assigns the train to a block (lost?).")
                    : Tr.t("Der Zug hat den Block verlassen, ohne zu halten. Für die Messung muss er in ",
                    "The train left the block without stopping. For the measurement it must stop in ") + block
                    + Tr.t(" halten (Route oder Ziel so wählen).", " (choose route or destination accordingly)."));
        }
    }

    private void geschwindigkeit(long t) {
        double p = pos == null ? 0 : pos;
        messung.punkte.add(new Bremsmessung.Punkt(t - t0, p, ist, soll));
        meldung = Bremsmessung.z(ist) + " km/h " + Tr.t("bei ", "at ") + Bremsmessung.z(p) + " cm";
    }

    private void position(double neu) {
        if (pos != null) {
            double d = neu - pos;
            // Typischer Schritt der letzten Meldungen; ein Vielfaches davon (mind. 2 cm) ist eine Korrektur
            double typ = 0;
            for (double s : schritte) {
                typ += s;
            }
            typ = schritte.isEmpty() ? 1.5 : typ / schritte.size();
            if (Math.abs(d) >= Math.max(2.0, 4 * typ)) {
                messung.korrekturen.add(new Bremsmessung.Korrektur(0, pos, neu));
            } else if (d > 0) {
                schritte.add(d);
                if (schritte.size() > 6) {
                    schritte.remove(0);
                }
            }
        }
        pos = neu;
        if (neu > laenge + 15) {
            abbrechen(Tr.t("Die von iTrain gerechnete Position (", "The position calculated by iTrain (")
                    + Bremsmessung.z(neu) + Tr.t(" cm) liegt weit hinter dem Blockende. iTrain hat den Zug "
                    + "vermutlich verloren (kein Melder ausgelöst).", " cm) lies far beyond the block end. iTrain has "
                    + "probably lost the train (no feedback triggered)."));
        }
    }

    private void abbrechen(String grund) {
        if (messung != null) {
            messung.abbruch = grund;
        }
        meldung = grund;
        stand = Stand.FERTIG;
    }

    private static String attr(String s, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"([^\"]*)\"").matcher(s);
        return m.find() ? m.group(1) : null;
    }

    private static double zahl(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    static String entities(String s) {
        Matcher m = Pattern.compile("&#(\\d+);").matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(m.group(1)))));
        }
        m.appendTail(sb);
        return sb.toString().replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
                .replace("&amp;", "&");
    }

    private static String escape(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                default -> {
                    if (c > 127) {
                        sb.append("&#").append((int) c).append(';');
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
