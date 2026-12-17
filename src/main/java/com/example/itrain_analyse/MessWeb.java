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
                   List<String> bewertung, String phase, String stufe, List<String> stufen, String stoppNeu) {
    }

    static final int PORT_VORGABE = 8095;

    private static HttpServer server;
    private static volatile Supplier<Zustand> zustand = () -> null;
    private static volatile Consumer<Double> gemessen = v -> { };
    private static volatile Supplier<byte[]> bild = () -> null;
    private static volatile Supplier<byte[]> zoom = () -> null;
    private static volatile Runnable stopp = () -> { };

    private MessWeb() {
    }

    static synchronized void verbinden(Supplier<Zustand> z, Consumer<Double> g, Supplier<byte[]> b,
                                       Supplier<byte[]> zm, Runnable st) {
        zustand = z;
        gemessen = g;
        bild = b == null ? () -> null : b;
        zoom = zm == null ? () -> null : zm;
        stopp = st == null ? () -> { } : st;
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
            if (pfad.equals("/stopp")) {
                javafx.application.Platform.runLater(stopp);
                senden(ex, 200, "text/plain", "ok");
            } else if (pfad.equals("/bild.png") || pfad.equals("/zoom.png")) {
                byte[] b = pfad.equals("/zoom.png") ? zoom.get() : bild.get();
                if (b == null) {
                    senden(ex, 404, "text/plain", "");
                } else {
                    ex.getResponseHeaders().set("Content-Type", "image/png");
                    ex.getResponseHeaders().set("Cache-Control", "no-store");
                    ex.sendResponseHeaders(200, b.length);
                    try (OutputStream o = ex.getResponseBody()) {
                        o.write(b);
                    }
                }
            } else if (pfad.equals("/zustand")) {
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
                .append(",\"stoppNeu\":").append(q(z.stoppNeu()))
                .append(",\"endeT\":").append(q(Tr.t("Messung gespeichert. Du kannst diese Seite jetzt schließen.",
                        "Measurement saved. You can close this page now.")))
                .append(",\"endeK\":").append(q(Tr.t("Seite schließen", "Close page")))
                .append(",\"endeH\":").append(q(Tr.t("Der Browser lässt das Schließen nicht zu – bitte den Tab von "
                        + "Hand schließen.", "The browser does not allow closing – please close the tab by hand.")))
                .append(",\"phase\":").append(q(z.phase())).append(",\"stufe\":").append(q(z.stufe()))
                .append(",\"hz\":").append(q(Tr.t("Bremsen vergrößert – mit zwei Fingern zoomen",
                        "Braking enlarged – pinch to zoom")))
                .append(",\"hb\":").append(q(Tr.t("Fahrtrichtung wie im Blockfenster", "Direction as in the block window")))
                .append(",\"stufen\":[");
        for (int i = 0; i < z.stufen().size(); i++) {
            sb.append(i > 0 ? "," : "").append(q(z.stufen().get(i)));
        }
        sb.append("],\"bewertung\":[");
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

    /**
     * Handy-Seite hochkant (Anwender 17.12.2026: läuft so in jedem Browser, auch mit großen Adress- und Bedienleisten):
     * oben Phase und Stufen, darunter das vergrößerte Bremsen, dann die Fahrtrichtung wie im Blockfenster und das
     * Nachmessen. Die Seite lässt sich scrollen und mit zwei Fingern zoomen.
     */
    private static final String SEITE = """
            <!DOCTYPE html><html lang="de"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>%TITEL%</title>
            <style>
            body{margin:0;background:#fbfbfb;font-family:system-ui,sans-serif;color:#1a1a1a}
            #kopf{position:sticky;top:0;z-index:2;background:#1f2933;color:#fff;padding:8px 12px}
            #phase{font-size:15px;font-weight:600}
            #stufe{font-size:28px;font-weight:800;color:#ffb27a}
            #stufen{font:11px ui-monospace,monospace;line-height:1.3;opacity:.9;white-space:pre;overflow-x:auto}
            img{width:100%;display:block}
            .k{background:#fff;margin:8px;border-radius:10px;padding:10px;box-shadow:0 1px 3px #0002}
            #mess{display:none} input{font-size:20px;width:110px;padding:6px}
            button{font-size:17px;padding:8px 14px;border:0;border-radius:8px;background:#d6efc7;color:#1a1a1a;margin:4px 0}
            #stoppK{background:#fbe8a6;display:none}
            #bew{font-size:13px} #bew li{margin:4px 0}
            .h{font-size:12px;color:#5f6670;margin:8px 10px 2px}
            </style></head><body>
            <div id="kopf"><div id="phase"></div><div id="stufe"></div><div id="stufen"></div></div>
            <div class="k" id="ende" style="display:none;background:#e3f4dc"><b id="endeT"></b><br>
              <button onclick="schliessen()" id="endeK"></button><div id="endeH" style="font-size:12px;display:none"></div></div>
            <div class="k" id="mess"><div id="soll"></div>
              <label id="eingabe" for="wert"></label><br><input id="wert" inputmode="decimal">
              <button id="knopf" onclick="senden()"></button><br><button id="stoppK" onclick="stopp()"></button></div>
            <div class="h" id="hz"></div><img id="zoom" alt="">
            <div class="h" id="hb"></div><img id="bild" alt="">
            <div class="k" id="bewK" style="display:none"><ul id="bew"></ul></div>
            <script>
            function el(i){return document.getElementById(i)}
            let n=0;const laedt={};
            function lade(id,url){ if(laedt[id])return; laedt[id]=1; const i=new Image();
              i.onload=()=>{el(id).src=i.src;laedt[id]=0}; i.onerror=()=>{laedt[id]=0}; i.src=url+'?n='+(n++); }
            async function holen(){
              try{
                const z=await (await fetch('/zustand',{cache:'no-store'})).json();
                el('phase').textContent=(z.titel?z.titel+' – ':'')+(z.phase||z.meldung||'');
                el('stufe').textContent=z.stufe||'';
                el('stufen').textContent=(z.stufen||[]).slice(-5).join('\\n');
                el('soll').textContent=z.soll||''; el('eingabe').textContent=z.eingabe||''; el('knopf').textContent=z.knopf||'';
                el('mess').style.display=z.fertig&&(!z.gemessen||z.stoppNeu)?'block':'none';
                el('ende').style.display=z.gemessen?'block':'none';
                el('endeT').textContent=z.endeT||''; el('endeK').textContent=z.endeK||''; el('endeH').textContent=z.endeH||'';
                el('stoppK').textContent=z.stoppNeu||''; el('stoppK').style.display=z.stoppNeu?'inline-block':'none';
                el('hz').textContent=z.hz||''; el('hb').textContent=z.hb||'';
                const l=el('bew'); l.innerHTML='';
                (z.bewertung||[]).forEach(t=>{const li=document.createElement('li');li.textContent=t;l.appendChild(li)});
                el('bewK').style.display=(z.bewertung||[]).length?'block':'none';
              }catch(e){}
              lade('zoom','/zoom.png'); lade('bild','/bild.png');
            }
            async function senden(){ const w=el('wert').value; if(!w)return;
              await fetch('/gemessen?wert='+encodeURIComponent(w),{cache:'no-store'}); holen(); }
            function schliessen(){ window.close(); setTimeout(()=>{el('endeH').style.display='block'},300); }
            async function stopp(){ await fetch('/stopp',{cache:'no-store'}); holen(); }
            setInterval(holen,700); holen();
            </script></body></html>
            """;
}
