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
                "Stopp-Position {0} vor dem Ende", "Stop position {0} before the end",
                "Dreieck zeigt den eingestellten Bremsweg {0}", "Triangle shows the set braking distance {0}",
                "Dreieck zeigt den berechneten Bremsweg (dynamisch) {0}",
                "Triangle shows the calculated braking distance (dynamic) {0}",
                "Dreieck: dynamisches Bremsen (Lage nur angedeutet)", "Triangle: dynamic braking (position only indicated)",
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
                "Reserve im Block {0}", "reserve in the block {0}",
                "Vorherige", "Previous",
                "Nächste", "Next",
                "Fahrt nach „Nächste“ →", "Travel to “Next” →",
                "← Fahrt nach „Vorherige“", "← Travel to “Previous”",
                "Bremsposition 0 nicht aktiviert, dynamisches Bremsen: iTrain bremst später, aber stärker.",
                "Brake position 0 not activated, dynamic braking: iTrain brakes later but harder.",
                "Bremsposition ist 0 (empfohlen): Bremsen ab dem Melder bei der Einfahrt.",
                "Brake position is 0 (recommended): braking from the feedback at the entry.",
                "Bremsposition {0} (nicht empfohlen)", "Brake position {0} (not recommended)",
                "Grün: Anhalteweg aus der Bremsgeschwindigkeit {0} km/h bis zum Stopp = {1} (Bremsweg {2} + Reaktion {3} + Offset {4})",
                "Green: stopping distance from the brake speed {0} km/h to the stop = {1} (braking {2} + reaction {3} + offset {4})",
                "Blau: Bremsweg aus „Halt erwarten“ {0} km/h nur mit der Trägheit der Lok = {1} (Bremsweg {2} + Reaktion {3} + Offset {4})",
                "Blue: braking distance from “Expect stop” {0} km/h with the loco inertia only = {1} (braking {2} + reaction {3} + offset {4})",
                "Rot: Es fehlen {0}. Der Zug hält aus der Bremsgeschwindigkeit nicht rechtzeitig (Hinweis).",
                "Red: {0} missing. The train does not stop in time from the brake speed (warning).",
                "Orange: Es fehlen {0}, das liegt innerhalb der Varianz von {1} % (nur Anmerkung).",
                "Orange: {0} missing, within the variance of {1} % (note only).",
                "Orange: Mit der Trägheit der Lok allein fehlen {0}. iTrain bremst deshalb stärker als eingestellt, der Zug hält trotzdem (nur Anmerkung).",
                "Orange: with the loco inertia alone {0} is missing. iTrain therefore brakes harder than set, the train still stops (note only).",
                "Orange: Mit der Trägheit der Lok allein fehlen {0}, das liegt innerhalb der Varianz von {1} % (kein Befund).",
                "Orange: with the loco inertia alone {0} is missing, within the variance of {1} % (no finding).",
                "Grün, 1. Halt aus der Bremsgeschwindigkeit: letzter Abschnitt von {0} km/h bis zum Stillstand = {1} (Bremsweg {2} + Reaktion {3} + Offset {4}), muss in den Block passen",
                "Green, 1. stop from the brake speed: last section from {0} km/h to standstill = {1} (braking {2} + reaction {3} + offset {4}), must fit into the block",
                "Blau, 2. Einfahrt mit „Halt erwarten“ {0} km/h: ganzer Halt nur mit der Trägheit der Lok = {1} (Bremsweg {2} + Reaktion {3} + Offset {4})",
                "Blue, 2. entry at “Expect stop” {0} km/h: whole stop with the loco inertia only = {1} (braking {2} + reaction {3} + offset {4})",
                "Orange: Mit der Trägheit der Lok allein fehlen {0}. iTrain muss stärker bremsen; der Zug hält rechtzeitig, kann dabei aber ruckeln (nur Anmerkung).",
                "Orange: with the loco inertia alone {0} is missing. iTrain has to brake harder; the train stops in time but may jerk (note only).",
                "Rot: Es fehlen {0}. Der letzte Abschnitt bis zum Stillstand passt nicht, der Zug hält zu spät (Hinweis).",
                "Red: {0} missing. The last section to standstill does not fit, the train stops too late (warning).",
                "Weiche {0}, {1}: {2}", "turnout {0}, {1}: {2}",
                "Lage unbekannt", "position unknown",
                "gerade", "straight",
                "Abzweig", "branch",
                "Freie Fahrt", "free",
                "Ermäßigt", "restricted",
                "Gelb = berechneter Weg mit Varianz ±{0} ({2} % von {1} seit dem Rückmelder)",
                "Yellow = calculated distance with variance ±{0} ({2} % of {1} since the feedback)",
                "(Anmerkung)", "(note)",
                "Stopp-Position genau am Blockende.", "Stop position exactly at the block end.",
                "max. Zuglänge Fahrt nach „{0}“: {1}", "max. train length travel to “{0}”: {1}",
                "Fahrt nach „Nächste“", "Travel to “Next”",
                "Fahrt nach „Vorherige“", "Travel to “Previous”",
                "← Fahrt nach „Nächste“", "← Travel to “Next”",
                "Fahrt nach „Vorherige“ →", "Travel to “Previous” →",
                "Nur Ausfahrt (Stumpfgleis): Bremsweg ohne Bedeutung; Stopp-Position und Grenzzeichen gelten (z. B. Halt vor rotem Signal).",
                "Exit only (dead end): braking distance not relevant; stop position and clearance apply (e.g. stop at a red signal).",
                "Halt am Bahnsteig {0} vor dem Ende (Stopp-Position {1})",
                "Stop at the platform {0} before the end (stop position {1})",
                "Bahnsteig", "Platform",
                "Halt aus der Bremsgeschwindigkeit", "Stop from the brake speed",
                "Einfahrt mit „Halt erwarten“", "Entry with “expect stop”",
                "Halt aus der Bremsgeschwindigkeit: letzter Abschnitt von {0} km/h bis zum Stillstand = {1} (Bremsweg {2} + Reaktion {3} + Offset {4}), muss in den Block passen",
                "Stop from the brake speed: last section from {0} km/h to standstill = {1} (braking distance {2} + reaction {3} + offset {4}), must fit into the block",
                "Einfahrt mit „Halt erwarten“ {0} km/h: ganzer Halt nur mit der Trägheit der Lok = {1} (Bremsweg {2} + Reaktion {3} + Offset {4})",
                "Entry with “expect stop” {0} km/h: whole stop with the loco inertia only = {1} (braking distance {2} + reaction {3} + offset {4})",
                "Zug {0}, Lok {1}", "Train {0}, loco {1}",
                "Einfahrt {0} km/h ({1})", "Entry {0} km/h ({1})",
                "Platz vom Bremsbeginn bis zum Halt: {0}", "Space from brake start to stop: {0}",
                "Bedarf: {0}", "Needed: {0}",
                "Es fehlen {0}.", "{0} missing.",
                "Änderungen für Schreiben übernommen", "Changes taken over for writing",
                "Stopp-Position {0} nach dem Anfang!", "Stop position {0} after the start!",
                "Stopp-Position {0} nach dem Anfang – kein Platz zum Bremsen, vermutlich −{0} gemeint",
                "Stop position {0} after the start – no room to brake, presumably −{0} meant",
                "Bremse wäre bis {0} km/h möglich", "brake would be possible up to {0} km/h",
                "Bremse bis zur Höchstgeschwindigkeit der Lok ({0} km/h) möglich",
                "brake possible up to the top speed of the loco ({0} km/h)",
                "Einfahrt bis zur Höchstgeschwindigkeit der Lok ({0} km/h) möglich",
                "entry possible up to the top speed of the loco ({0} km/h)",
                "Zug {0}: Einfahrt {1} km/h ({2})  ·  Bremse {3} km/h  ·  Lok höchstens {4} km/h",
                "Train {0}: entry {1} km/h ({2})  ·  brake {3} km/h  ·  loco at most {4} km/h",
                "Zug höchstens {0} km/h", "train at most {0} km/h",
                "Einfahrt wäre bis {0} km/h möglich", "entry would be possible up to {0} km/h",
                "← Balken länger = schlechter", "← longer bar = worse",
                "← Balken kürzer = besser", "← shorter bar = better",
                "Balken kürzer = besser →", "shorter bar = better →",
                "Balken länger = schlechter →", "longer bar = worse →",
                "Grenzzeichen – Halt liegt davor", "Clearance – stop lies before it",
                "könnte {0} über das Blockende hinausrutschen", "could slide {0} beyond the block end",
                "Orange: eingestellter Bremsweg {0}", "Orange: set braking distance {0}",
                "Stopp 0 ist immer zu knapp", "stop 0 is always too tight",
                "Ende „Vorherige“", "end “Previous”",
                "Ende „Nächste“", "end “Next”",
                " (gekürzt gezeichnet)", " (drawn shortened)",
                "im Block, Richtung „{0}“", "in the block, direction “{0}”",
                "im Block", "in the block",
                "im Programm (Einstellungen)", "in the program (settings)",
                "Vorgabe des Programms", "program default",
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
