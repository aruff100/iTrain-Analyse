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
                   List<String> bewertung, String phase, String stufe, List<String> stufen) {
    }

    static final int PORT_VORGABE = 8095;

    private static HttpServer server;
    private static volatile Supplier<Zustand> zustand = () -> null;
    private static volatile Consumer<Double> gemessen = v -> { };
    private static volatile Supplier<byte[]> bild = () -> null;

    private MessWeb() {
    }

    static synchronized void verbinden(Supplier<Zustand> z, Consumer<Double> g, Supplier<byte[]> b) {
        zustand = z;
        gemessen = g;
        bild = b == null ? () -> null : b;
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
            if (pfad.equals("/bild.png")) {
                byte[] b = bild.get();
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
                .append(",\"phase\":").append(q(z.phase())).append(",\"stufe\":").append(q(z.stufe()))
                .append(",\"quer\":").append(q(Tr.t("Bitte das Handy quer halten", "Please hold the phone in landscape")))
                .append(",\"querText\":").append(q(Tr.t("Die Anzeige zeigt den Block wie im Programm und braucht die "
                        + "ganze Breite.", "The display shows the block as in the program and needs the full width.")))
                .append(",\"vollbild\":").append(q(Tr.t("Vollbild", "Full screen")))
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

    private static final String SEITE = """
            <!DOCTYPE html><html lang="de"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
            <title>%TITEL%</title>
            <style>
            html,body{margin:0;height:100%;background:#fbfbfb;font-family:system-ui,sans-serif;color:#1a1a1a;overflow:hidden}
            #quer{position:fixed;inset:0;background:#1f2933;color:#fff;display:none;flex-direction:column;
              align-items:center;justify-content:center;text-align:center;padding:24px;z-index:9}
            #quer .s{font-size:64px;animation:dreh 2s infinite}
            @keyframes dreh{0%,30%{transform:rotate(0)}60%,100%{transform:rotate(-90deg)}}
            #quer h2{margin:16px 0 8px} #quer p{opacity:.8;max-width:320px}
            @media (orientation:portrait){#quer{display:flex}}
            #buehne{position:relative;width:100vw;height:100vh;display:flex;align-items:center;justify-content:center}
            #bild{max-width:100vw;max-height:100vh;display:block}
            #info{position:absolute;top:6px;left:6px;right:6px;background:rgba(20,26,34,.82);color:#fff;border-radius:10px;
              padding:8px 12px}
            #phase{font-size:15px;font-weight:600}
            #stufe{font-size:30px;font-weight:800;color:#ffb27a;white-space:nowrap}
            #stufen{font:11px ui-monospace,monospace;line-height:1.3;opacity:.9;white-space:pre}
            #mess{display:none;margin-top:6px;border-top:1px solid #fff4;padding-top:6px;font-size:14px}
            #mess input{font-size:18px;width:90px;padding:4px} #mess button{font-size:16px;padding:6px 14px;border:0;
              border-radius:8px;background:#d6efc7;color:#1a1a1a} #bew{font-size:12px;margin-top:4px;opacity:.9}
            #voll{position:absolute;right:8px;bottom:8px;font-size:13px;padding:6px 10px;border:0;border-radius:8px;
              background:#cfe2f7}
            </style></head><body>
            <div id="quer"><div class="s">📱</div><h2 id="querT"></h2><p id="querP"></p></div>
            <div id="buehne"><img id="bild" alt="">
              <div id="info">
                <div style="display:flex;gap:14px;align-items:flex-start">
                  <div style="flex:1"><div id="phase"></div><div id="stufen"></div></div><div id="stufe"></div>
                </div>
                <div id="mess"><div id="soll"></div>
                  <label id="eingabe" for="wert"></label> <input id="wert" inputmode="decimal">
                  <button id="knopf" onclick="senden()"></button><div id="bew"></div></div>
              </div>
              <button id="voll" onclick="vollbild()"></button>
            </div>
            <script>
            function el(i){return document.getElementById(i)}
            let n=0,laed=false;
            function bild(){ if(laed)return; laed=true; const i=new Image();
              i.onload=()=>{el('bild').src=i.src;laed=false}; i.onerror=()=>{laed=false}; i.src='/bild.png?n='+(n++); }
            async function holen(){
              try{
                const z=await (await fetch('/zustand',{cache:'no-store'})).json();
                el('querT').textContent=z.quer||''; el('querP').textContent=z.querText||'';
                el('voll').textContent=z.vollbild||'';
                el('phase').textContent=(z.titel?z.titel+' – ':'')+(z.phase||z.meldung||'');
                el('stufe').textContent=z.stufe||z.tempo||'';
                const st=z.stufen||[]; el('stufen').textContent=st.slice(z.fertig?-2:-5).join('\\n');
                el('soll').textContent=z.soll||''; el('eingabe').textContent=z.eingabe||''; el('knopf').textContent=z.knopf||'';
                el('mess').style.display=z.fertig?'block':'none';
                el('bew').textContent=(z.bewertung||[]).join(' ');
              }catch(e){}
              bild();
            }
            async function vollbild(){ try{ await document.documentElement.requestFullscreen();
              await screen.orientation.lock('landscape'); }catch(e){} }
            async function senden(){ const w=el('wert').value; if(!w)return;
              await fetch('/gemessen?wert='+encodeURIComponent(w),{cache:'no-store'}); holen(); }
            setInterval(holen,700); holen();
            </script></body></html>
            """;
}
