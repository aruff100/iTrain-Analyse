package com.example.itrain_analyse;

import java.nio.file.Path;
import java.util.prefs.Preferences;

/** Dauerhafte Einstellungen über die Java-Preferences-API (unter Windows in der Registry des Anwenders). */
public final class Einstellungen {

    public static final String PROMPT_QUELLE = "promptQuelle";
    public static final String PROMPT_ADRESSE = "promptAdresse";
    public static final String PROMPT_ORDNER = "quellordner";
    public static final String LAYOUT_ORDNER = "layoutOrdner";
    public static final String LETZTES_LAYOUT = "projektdatei";
    public static final String DOCS_ORDNER = "docsOrdner";
    public static final String ARBEITSORDNER = "arbeitsordner";
    public static final String HANDBUCH_ADRESSE = "handbuchAdresse";
    public static final String HANDBUCH_SPRACHE = "handbuchSprache";
    /** Nur die benötigten Handbuchseiten in den Chat geben (Anwender 18.11.2026); Vorgabe ja. */
    public static final String HANDBUCH_AUSZUG = "handbuchAuszug";
    /** Prüfbericht des Programms als PDF ohne KI (Variante B, Anwender 18.11.2026). */
    public static final String PRUEFBERICHT = "pruefbericht";
    public static final String FARBEN = "farben";
    public static final String MODUS = "modus";
    public static final String UI_SPRACHE = "uiSprache";
    public static final String FORUM_URL = "forumUrl";
    /** Hinweis „Zum Anzeigen der Parameter auf einen Block drücken“ in der Verkehrsleitung (Anwender 15.12.2026). */
    public static final String VL_HINWEIS = "verkehrsleitungHinweis";
    /** Anmerkung beim ersten Öffnen der Blockberechnung (Anwender 23.12.2026, Vorgabe an). */
    public static final String BLOCK_HINWEIS = "blockberechnungHinweis";
    /** Im Blockfenster eingeblendet: „alle“, „next“ oder „prev“ (Anwender 23.12.2026). */
    public static final String BLOCK_ANSICHT = "blockAnsicht";
    /** Textfeld „Beschreibung“ im Blockfenster eingeblendet (Vorgabe aus). */
    public static final String BLOCK_BESCHREIBUNG = "blockBeschreibung";
    /** „Einmessen ermöglichen“: Knopf „Auf der Anlage nachmessen“ freigeben (Anwender 19.12.2026, Vorgabe aus). */
    public static final String EINMESSEN = "einmessenErmoeglichen";
    /** Hinweis „Datei speichern und neu laden“ vor dem ersten Einmessen zeigen (Vorgabe an). */
    public static final String EINMESS_HINWEIS = "einmessenHinweis";
    /** Varianz von Halteposition und Bremsweg in Prozent (Anwender 15.12. und 22.12.2026), siehe Bremsweg.varianz(). */
    public static final String VARIANZ_HALT = "varianzHalt";
    /** Ordner für Bremsmessungen auf der Anlage (Anwender 17.12.2026: in den iTrain-Benutzerdaten „Blocks Analyze“). */
    public static final String MESS_ORDNER = "messOrdner";

    /** Varianz von Halteposition und Bremsweg in Prozent; Vorgabe 10 %. */
    public static int varianzProzent() {
        String w = get(VARIANZ_HALT, "10");
        for (int p : VARIANZ_STUFEN) {
            if (String.valueOf(p).equals(w)) {
                return p;
            }
        }
        return 10;
    }

    /** Wählbare Varianzen in Prozent (Anwender 19.12.2026: 2, 3, 4 und 8 % dazu). */
    public static final int[] VARIANZ_STUFEN = {2, 3, 4, 5, 8, 10, 20};

    /** Prompt-Quelle: Webserver (Vorgabe) oder lokaler Ordner. */
    public static final String QUELLE_SERVER = "server";
    public static final String QUELLE_ORDNER = "ordner";

    /** Ordner mit Prompts und manifest.properties auf itrainplus.de (Anwender 03.11.2026). */
    public static final String STANDARD_PROMPT_ADRESSE = "https://itrainplus.de/analyse-daten/";

    /** Download-Seite des aktuellen Handbuchs (Anwender 02.11.2026). */
    public static final String STANDARD_HANDBUCH_ADRESSE = "https://berros.eu/download/6-0/";

    private static final Preferences P = Preferences.userNodeForPackage(Einstellungen.class);

    private Einstellungen() {
    }

    public static String get(String schluessel, String vorgabe) {
        return P.get(schluessel, vorgabe);
    }

    public static void set(String schluessel, String wert) {
        P.put(schluessel, wert == null ? "" : wert);
    }

    public static boolean getBool(String schluessel, boolean vorgabe) {
        return P.getBoolean(schluessel, vorgabe);
    }

    public static void setBool(String schluessel, boolean wert) {
        P.putBoolean(schluessel, wert);
    }

    /** Vorgabe für den Arbeitsordner: Benutzerordner/iTrain-Analyse. */
    public static String standardArbeitsordner() {
        return Path.of(System.getProperty("user.home"), "iTrain-Analyse").toString();
    }

    /** Vorgabe für die Layout-Dateien: Benutzerordner/iTrain/layouts (unter Windows C:\Users\<Name>\iTrain\layouts). */
    public static String standardLayoutOrdner() {
        return Path.of(System.getProperty("user.home"), "iTrain", "layouts").toString();
    }

    public static String standardMessOrdner() {
        return Path.of(System.getProperty("user.home"), "iTrain", "Blocks Analyze").toString();
    }

    public static Path messOrdner() {
        Path p = pfad(MESS_ORDNER, standardMessOrdner());
        return p == null ? Path.of(standardMessOrdner()) : p;
    }

    public static Path pfad(String schluessel, String vorgabe) {
        String t = get(schluessel, vorgabe).trim();
        return t.isEmpty() ? null : Path.of(t);
    }

    public static Path arbeitsordner() {
        Path p = pfad(ARBEITSORDNER, standardArbeitsordner());
        return p == null ? Path.of(standardArbeitsordner()) : p;
    }

    public static Path cache() {
        return arbeitsordner().resolve(".cache");
    }

    public static Path layoutOrdner() {
        return pfad(LAYOUT_ORDNER, standardLayoutOrdner());
    }

    /** iTrain-docs-Ordner aus den Einstellungen, sonst automatisch gesucht. */
    public static Path docsOrdner() {
        Path p = pfad(DOCS_ORDNER, "");
        return p != null ? p : ReleaseNotes.findeDocsOrdner();
    }

    public static boolean promptVomServer() {
        return !QUELLE_ORDNER.equals(get(PROMPT_QUELLE, QUELLE_SERVER));
    }

    public static String promptAdresse() {
        String a = get(PROMPT_ADRESSE, STANDARD_PROMPT_ADRESSE).trim();
        return a.isEmpty() ? STANDARD_PROMPT_ADRESSE : a;
    }

    public static String handbuchAdresse() {
        String a = get(HANDBUCH_ADRESSE, STANDARD_HANDBUCH_ADRESSE).trim();
        return a.isEmpty() ? STANDARD_HANDBUCH_ADRESSE : a;
    }

    public static boolean dunkel() {
        return "dunkel".equals(get(FARBEN, "hell"));
    }
}
