package com.example.itrain_analyse;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Kleine Webseite für das Handy beim Nachmessen auf der Anlage (Anwender 17.12.2026, wie die Anzeiger in
 * iTrain-Logistik): Der Dialog zeigt einen QR-Code mit der Adresse; die Seite zeigt Schritt und Stand der Messung
 * und nimmt den gemessenen Abstand der Zugspitze vom Blockende entgegen. Nur im Heimnetz gedacht, ohne Anmeldung.
 */
final class MessWeb {

    /** Zustand für die Seite: Überschrift, Meldung, Tempo, Position, Sollwert, Bewertung; fertig = gehalten. */
    record Zustand(String titel, String meldung, String tempo, String soll, boolean fertig, boolean gemessen,
                   List<String> bewertung) {
    }

    static final int PORT_VORGABE = 8095;

    private static HttpServer server;
    private static volatile Supplier<Zustand> zustand = () -> null;
    private static volatile Consumer<Double> gemessen = v -> { };

    private MessWeb() {
    }

    static synchronized void verbinden(Supplier<Zustand> z, Consumer<Double> g) {
        zustand = z;
        gemessen = g;
    }

    /** Startet den Server (Vorgabeport, sonst ein freier); liefert die Adresse für den QR-Code. */
    static synchronized String starte() throws IOException {
        if (server == null) {
            HttpServer s;
            try {
                s = HttpServer.create(new InetSocketAddress(PORT_VORGABE), 0);
            } catch (IOException ex) {
                s = HttpServer.create(new InetSocketAddress(0), 0);
            }
            s.createContext("/", MessWeb::anfrage);
            s.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            s.start();
            server = s;
        }
        return "http://" + eigeneAdresse() + ":" + server.getAddress().getPort() + "/";
    }

    static synchronized void stoppe() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    /** Erste IPv4-Adresse im Heimnetz (wie iTrain-Logistik), sonst localhost. */
    static String eigeneAdresse() {
        try {
            for (java.net.NetworkInterface n : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isVirtual()) {
                    continue;
                }
                for (java.net.InetAddress ad : java.util.Collections.list(n.getInetAddresses())) {
                    if (ad instanceof java.net.Inet4Address && ad.isSiteLocalAddress()) {
                        return ad.getHostAddress();
                    }
                }
            }
        } catch (java.net.SocketException ex) {
            // localhost
        }
        return "localhost";
    }

    private static void anfrage(HttpExchange ex) throws IOException {
        String pfad = ex.getRequestURI().getPath();
        try {
            if (pfad.equals("/zustand")) {
                senden(ex, 200, "application/json", json(zustand.get()));
            } else if (pfad.equals("/gemessen")) {
                String q = ex.getRequestURI().getRawQuery();
                String w = q != null && q.startsWith("wert=") ? java.net.URLDecoder.decode(q.substring(5),
                        StandardCharsets.UTF_8) : "";
                Double v = zahl(w);
                if (v != null) {
                    javafx.application.Platform.runLater(() -> gemessen.accept(v));
                }
                senden(ex, v == null ? 400 : 200, "text/plain", v == null ? "?" : "ok");
            } else {
                senden(ex, 200, "text/html", SEITE.replace("%TITEL%", Tr.t("Bremsweg nachmessen", "Measure braking")));
            }
        } finally {
            ex.close();
        }
    }

    static Double zahl(String s) {
        try {
            return Double.parseDouble(s.trim().replace(',', '.'));
        } catch (NumberFormatException | NullPointerException e) {
            return null;
        }
    }

    private static void senden(HttpExchange ex, int code, String typ, String text) throws IOException {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", typ + "; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream o = ex.getResponseBody()) {
            o.write(b);
        }
    }

    private static String json(Zustand z) {
        if (z == null) {
            return "{}";
        }
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"titel\":").append(q(z.titel())).append(",\"meldung\":").append(q(z.meldung()))
                .append(",\"tempo\":").append(q(z.tempo())).append(",\"soll\":").append(q(z.soll()))
                .append(",\"fertig\":").append(z.fertig()).append(",\"gemessen\":").append(z.gemessen())
                .append(",\"eingabe\":").append(q(Tr.t("Abstand Zugspitze – Blockende (cm)",
                        "Distance train front – block end (cm)")))
                .append(",\"knopf\":").append(q(Tr.t("Übernehmen", "Apply")))
                .append(",\"bewertung\":[");
        for (int i = 0; i < z.bewertung().size(); i++) {
            sb.append(i > 0 ? "," : "").append(q(z.bewertung().get(i)));
        }
        return sb.append("]}").toString();
    }

    private static String q(String s) {
        if (s == null) {
            return "\"\"";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                default -> {
                    if (c < 0x20) {
                        sb.append(' ');
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }

    private static final String SEITE = """
            <!DOCTYPE html><html lang="de"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>%TITEL%</title>
            <style>
            body{font-family:system-ui,sans-serif;margin:0;padding:16px;background:#f4f5f7;color:#1f1f1f}
            h1{font-size:20px;margin:0 0 10px}
            .k{background:#fff;border-radius:10px;padding:14px;margin-bottom:12px;box-shadow:0 1px 3px #0002}
            #tempo{font-size:34px;font-weight:700;color:#a33f00}
            #soll{font-size:18px;font-weight:600;color:#1f5fbf}
            input{font-size:22px;width:100%;box-sizing:border-box;padding:8px;margin:8px 0}
            button{font-size:20px;width:100%;padding:12px;border:0;border-radius:8px;background:#d6efc7;color:#1f1f1f}
            li{margin:4px 0}
            </style></head><body>
            <h1 id="titel"></h1>
            <div class="k"><div id="meldung"></div><div id="tempo"></div></div>
            <div class="k" id="mess" style="display:none"><div id="soll"></div>
            <label id="eingabe" for="wert"></label><input id="wert" inputmode="decimal">
            <button id="knopf" onclick="senden()"></button></div>
            <div class="k" id="bew" style="display:none"><ul id="liste"></ul></div>
            <script>
            function el(i){return document.getElementById(i)}
            async function holen(){
              try{
                const z=await (await fetch('/zustand',{cache:'no-store'})).json();
                el('titel').textContent=z.titel||'';el('meldung').textContent=z.meldung||'';
                el('tempo').textContent=z.tempo||'';el('soll').textContent=z.soll||'';
                el('eingabe').textContent=z.eingabe||'';el('knopf').textContent=z.knopf||'';
                el('mess').style.display=z.fertig?'block':'none';
                const l=el('liste');l.innerHTML='';
                (z.bewertung||[]).forEach(t=>{const li=document.createElement('li');li.textContent=t;l.appendChild(li)});
                el('bew').style.display=(z.bewertung||[]).length?'block':'none';
              }catch(e){}
            }
            async function senden(){
              const w=el('wert').value;if(!w)return;
              await fetch('/gemessen?wert='+encodeURIComponent(w),{cache:'no-store'});holen();
            }
            setInterval(holen,500);holen();
            </script></body></html>
            """;
}
