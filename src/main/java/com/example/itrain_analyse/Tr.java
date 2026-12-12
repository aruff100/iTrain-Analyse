package com.example.itrain_analyse;

import java.util.HashMap;
import java.util.Map;

/**
 * Feste Texte der aus iTrain-Automatik übernommenen Klassen (Blockplan, Blockanzeiger) und der Visuellen
 * Blockprüfung: im Code deutsch, für Englisch, Französisch, Spanisch und Italienisch englisch; Niederländisch
 * deutsch wie der Prüfbericht. Platzhalter {0}, {1} …
 */
final class Tr {

    private static final Map<String, String> EN = new HashMap<>();

    static {
        String[] p = {
                "Blockanzeiger", "Block viewer",
                "Für diesen Block ist keine Länge eingetragen.", "No length is entered for this block.",
                "Gesamtlänge", "Total length",
                "Grenzzeichen", "Clearance",
                "Keine Rückmelder im Block.", "No feedbacks in the block.",
                "Fahrt nach „next“ →", "Travel to “next” →",
                "← Fahrt nach „prev“", "← Travel to “prev”",
                "Bremsposition nicht aktiviert: iTrain bremst später, aber stärker.",
                "Brake position not activated: iTrain brakes later but harder.",
                "Bremsposition 0: Bremsen ab dem Melder bei der Einfahrt.",
                "Brake position 0: braking from the feedback at the entry.",
                "Bremsposition {0}", "Brake position {0}",
                "Stopp-Position nicht gesetzt (Zug hält am Blockende).", "Stop position not set (train stops at the block end).",
                "Melder", "Feedback",
                "Bremsweg {0}", "Braking distance {0}",
                "Stopp am Blockende", "Stop at the block end",
                "Stopp {0} vor dem Ende", "Stop {0} before the end",
                "im Melder {0}", "in feedback {0}",
                "Blöcke ohne Gleisbild:", "Blocks without switchboard:",
                "Rückmelder:", "Feedback:",
                "Position:", "Position:",
                "Länge:", "Length:",
                "Seite:", "Side:",
                "Typ:", "Type:",
                "Melder:", "Feedbacks:",
                "Fahrtrichtung:", "Direction:",
                "Rangierabstand:", "Shunting distance:",
                "Einrichtungsverkehr", "one direction",
                "bevorzugte Richtung", "preferred direction",
                "beide Richtungen", "both directions",
                "links", "left", "Mitte", "centre", "rechts", "right",
                "Einstellungen", "settings",
                "„Halt erwarten“ in {0}", "“Expect stop” in {0}",
                "Höchstgeschwindigkeit des Zuges", "maximum speed of the train",
                "Halt aus {0} km/h: {1}", "Stop from {0} km/h: {1}",
                "Einfahrt mit {0} km/h, Trägheit der Lok: {1}", "Entry at {0} km/h, inertia of the loco: {1}",
                "fehlen {0}", "missing {0}",
                "knapp, fehlen {0} (innerhalb der Toleranz)", "tight, missing {0} (within tolerance)",
                "Reserve {0}", "reserve {0}",
        };
        for (int i = 0; i + 1 < p.length; i += 2) {
            EN.put(p[i], p[i + 1]);
        }
    }

    private Tr() {
    }

    static boolean deutsch() {
        return java.util.List.of("de", "nl").contains(I18n.sprache());
    }

    static String tr(String de, Object... args) {
        String s = deutsch() ? de : EN.getOrDefault(de, de);
        for (int i = 0; i < args.length; i++) {
            s = s.replace("{" + i + "}", String.valueOf(args[i]));
        }
        return s;
    }

    /** Deutsch oder Englisch direkt. */
    static String t(String de, String en) {
        return deutsch() ? de : en;
    }
}
