package com.example.itrain_analyse;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.util.Properties;

/**
 * Prüft, ob es eine neuere Programmversion gibt.
 *
 * <p>Quelle ist die Datei {@code programm.properties} auf itrainplus.de im Ordner {@code analyse-daten} (im Repository
 * itrainplus-web) mit dem Schlüssel {@code version}, z. B. {@code version=2.0.1}. Sie wird bei jedem Release zusammen
 * mit der Download-Seite angepasst, wie die {@code manifest.json} von iTrain-Import-Export (Update-Richtlinie
 * 02.12.2026: Updates nur über itrainplus.de, nicht über GitHub). Bis Version 2.0 fragte das Programm die Seite
 * {@code github.com/aruff100/iTrain-Analyse/releases/latest} ab; installierte ältere Versionen tun das weiter, das
 * GitHub-Release muss deshalb weiter veröffentlicht werden.
 */
public final class ProgrammUpdate {

    static final URI QUELLE = URI.create(Einstellungen.STANDARD_PROMPT_ADRESSE + "programm.properties");
    static final URI WEBSEITE = URI.create("https://itrainplus.de/analyse.html");

    /** Ergebnis der Prüfung. {@code neu} ist {@code null}, wenn die installierte Version aktuell ist. */
    public record Stand(Version installiert, Version neu) {
    }

    private ProgrammUpdate() {
    }

    /** Fragt die Versionsdatei auf itrainplus.de ab und vergleicht sie mit der installierten Version. */
    public static Stand pruefe() throws IOException {
        Version installiert = Version.aus(AppVersion.text());
        Version online = ausText(Http.text(QUELLE));
        if (online == null) {
            throw new IOException("keine Version in " + QUELLE);
        }
        boolean neuer = installiert == null || online.compareTo(installiert) > 0;
        return new Stand(installiert, neuer ? online : null);
    }

    /** Liest den Schlüssel {@code version} aus dem Inhalt von {@code programm.properties}; sonst {@code null}. */
    static Version ausText(String text) throws IOException {
        if (text == null) {
            return null;
        }
        Properties p = new Properties();
        p.load(new StringReader(text));
        String v = p.getProperty("version");
        return v == null || v.isBlank() ? null : Version.aus(v.trim());
    }
}
