package com.example.itrain_analyse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * PDF-Berichte der Visuellen Blockprüfung (Anwender 12.12.2026):
 * <ul>
 *   <li>„Ergebnisse per PDF“ in der Verkehrsleitung: die schriftliche Berechnung der Blockparameter für alle Blöcke,
 *       aufgebaut wie der Entwurf für Ludwig (PM 10.12.2026).</li>
 *   <li>„Änderungen anzeigen (PDF)“ im Fenster „Was wäre wenn“: was in iTrain einzutragen ist, zum Ausdrucken.</li>
 * </ul>
 */
final class BlockBericht {

    private BlockBericht() {
    }

    static Path ordner() throws IOException {
        return Files.createDirectories(Einstellungen.arbeitsordner().resolve("Blockpruefung"));
    }

    private static String basis(String layout) {
        return layout.replaceFirst("(?i)\\.tcdz?$", "").replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private static String datum() {
        return DateTimeFormatter.ofPattern(Tr.deutsch() ? "dd.MM.yyyy" : "yyyy-MM-dd").format(LocalDate.now());
    }

    static String cm(double v) {
        return String.format(Locale.GERMANY, "%.1f cm", v);
    }

    static String z1(double v) {
        return String.format(Locale.GERMANY, "%.1f", v);
    }

    static String kmh(double v) {
        return String.format(Locale.GERMANY, "%.0f km/h", v);
    }

    static String richtung(boolean nachNext) {
        return nachNext ? Tr.t("Nächste", "Next") : Tr.t("Vorherige", "Previous");
    }

    static String bremsposition(Bremsweg.Eingabe e) {
        if (e.bremse() == null) {
            return Tr.t("0 nicht aktiviert (dynamisches Bremsen)", "0 not activated (dynamic braking)");
        }
        if (e.bremse() == 0) {
            return Tr.t("0 (empfohlen)", "0 (recommended)");
        }
        return cm(e.bremse()) + Tr.t(" (nicht empfohlen)", " (not recommended)");
    }

    /** Tipp wie in der Kurzprüfung (Vorpruefung.pruefungBremswege). */
    static String tipp(String block, Bremsweg.Fall f) {
        String rutsch = f.stoppVomAnfang() ? Tr.t("Stopp-Position auf -" + String.format(java.util.Locale.GERMANY,
                "%.1f", f.stoppEingetragen()) + " cm (Vorzeichen)", "stop position at -" + String.format(java.util.Locale.GERMANY,
                "%.1f", f.stoppEingetragen()) + " cm (sign)")
                : f.durchrutschGefahr() || f.ueberDasEnde() ? Tr.t("Stopp-Position auf -" + f.vorschlagStopp() + " cm",
                "stop position at -" + f.vorschlagStopp() + " cm") : "";
        String rest = tippOhne(block, f);
        return rutsch.isEmpty() ? rest : rest.isEmpty() ? rutsch : rutsch + "; " + rest;
    }

    private static String tippOhne(String block, Bremsweg.Fall f) {
        if (f.art() == null) {
            return "";
        }
        if (f.verschoben() && f.bedarfStopp() <= f.platz0()
                && (f.grund() == Bremsweg.Grund.STOPP || f.bedarf() * (1 - Bremsweg.varianz()) <= f.platz0())) {
            return Tr.t("Bremsposition auf 0 zurücksetzen (Platz dann " + cm(f.platz0()) + ")",
                    "reset the brake position to 0 (space then " + cm(f.platz0()) + ")");
        }
        if (f.grund() == Bremsweg.Grund.STOPP) {
            return f.vorschlagBremse() == null || f.vorschlagBremse() == 0
                    ? Tr.t("Stopp-Position oder Block verlängern", "move the stop position or lengthen the block")
                    : Tr.t("Bremsgeschwindigkeit von " + block + " auf höchstens " + f.vorschlagBremse() + " km/h",
                    "brake speed of " + block + " at most " + f.vorschlagBremse() + " km/h");
        }
        return f.e().vorblock() == null || f.vorschlag() == null || f.vorschlag() == 0
                ? Tr.t("Trägheit der Lok prüfen", "check the inertia of the locomotive")
                : Tr.t("„Halt erwarten“ in " + f.e().vorblock() + " auf höchstens " + f.vorschlag() + " km/h",
                "“Expect stop” in " + f.e().vorblock() + " at most " + f.vorschlag() + " km/h");
    }

    static String ergebnis(Bremsweg.Fall f) {
        String rutsch = f.stoppVomAnfang() ? Tr.t("Fehler: Stopp-Position zählt ab Blockanfang (Vorzeichen?)",
                "error: stop position counts from the block start (sign?)")
                : f.durchrutschGefahr() ? Tr.t("Hinweis: Stopp 0, Durchrutschgefahr (±" + cm(f.durchrutsch())
                + ")", "warning: stop 0, risk of overrunning (±" + cm(f.durchrutsch()) + ")")
                : f.ueberDasEnde() ? Tr.t("Anmerkung: Durchrutschweg " + cm(f.ueberEnde()) + " über das Ende",
                "note: overrun " + cm(f.ueberEnde()) + " beyond the end") : "";
        if (f.art() == null) {
            return rutsch.isEmpty() ? Tr.t("passt", "fits") : rutsch;
        }
        if (!rutsch.isEmpty()) {
            return rutsch + "; " + ergebnisOhne(f);
        }
        return ergebnisOhne(f);
    }

    private static String ergebnisOhne(Bremsweg.Fall f) {
        String art = Vorpruefung.art(f.art(), Tr.deutsch());
        return art + ": " + (f.grund() == Bremsweg.Grund.STOPP
                ? (f.art() == Vorpruefung.Art.HINWEIS ? Tr.t("Halt zu kurz", "stop too short")
                : Tr.t("Halt knapp (Toleranz)", "stop tight (tolerance)"))
                : Tr.t("Trägheit reicht nicht, iTrain bremst stärker (kann ruckeln)",
                "inertia not sufficient, iTrain brakes harder (may jerk)"));
    }

    /** Erklärung der Rechnung (für beide Berichte), Halt in zwei Abschnitten (Handbuch S. 122). */
    static String erklaerung(double massstab) {
        String m = String.format(Locale.GERMANY, "%.0f", massstab);
        return Tr.t("So rechnet die Blockprüfung (Maßstab 1:" + m + "). Jeder Halt im Block läuft in zwei Abschnitten "
                        + "ab: Der Zug kommt aus dem Vorblock mit „Halt erwarten“ (die Geschwindigkeit, mit der er einen "
                        + "Block verlässt, wenn im nächsten Block ein Halt zu erwarten ist). Im Block bremst er zuerst auf "
                        + "die Geschwindigkeit „Bremse“ herunter und hält dann an der Stopp-Position.\n"
                        + "1. Halt aus der Bremsgeschwindigkeit: der letzte Abschnitt bis zum Stillstand. Passt er nicht "
                        + "in den Block, hält der Zug zu spät: Hinweis (innerhalb der Varianz von " + Einstellungen.varianzProzent()
                        + " % nur Anmerkung).\n"
                        + "2. Einfahrt nur mit Trägheit: der ganze Halt ab „Halt erwarten“ mit der eingestellten "
                        + "Bremsverzögerung der Lok. Reicht der Platz nicht, muss iTrain stärker bremsen. Der Zug hält "
                        + "rechtzeitig, es kann aber ruckeln: Anmerkung.\n"
                        + "Bremsweg = Summe über alle Bremsschritte (Modellgeschwindigkeit der Fahrstufe × "
                        + "Bremsverzögerung); Modellgeschwindigkeit = Vorbildgeschwindigkeit ÷ 3,6 × 100 ÷ Maßstab in "
                        + "cm/s. Reaktion = Modellgeschwindigkeit × Reaktionsverzögerung. Dazu kommt der Offset der "
                        + "Rückmeldung. Platz = Bremsbeginn bis Stopp-Position (Bremsposition 0 oder nicht aktiviert: ab "
                        + "dem Melder bei der Einfahrt). Gerechnet wird je Block und Richtung mit dem ungünstigsten Zug.",
                "How the block check calculates (scale 1:" + m + "). Every stop in a block runs in two sections: the "
                        + "train comes from the previous block at “Expect stop” (the speed at which it leaves a block "
                        + "when a stop is expected in the next block). In the block it first brakes down to the "
                        + "“Brake” speed and then stops at the stop position.\n"
                        + "1. Stop from the brake speed: the last section to standstill. If it does not fit into the "
                        + "block, the train stops too late: warning (within the variance of " + Einstellungen.varianzProzent()
                        + " % only a note).\n"
                        + "2. Entry with inertia only: the whole stop from “Expect stop” with the set deceleration of "
                        + "the loco. If the space is not sufficient, iTrain has to brake harder. The train stops in "
                        + "time, but it may jerk: note.\n"
                        + "Braking distance = sum over all braking steps (model speed of the speed step × "
                        + "deceleration); model speed = prototype speed ÷ 3.6 × 100 ÷ scale in cm/s. Reaction = model "
                        + "speed × reaction delay. The feedback offset is added. Space = brake start to stop position "
                        + "(brake position 0 or not activated: from the feedback at the entry). Calculated per block "
                        + "and direction with the least favourable train.");
    }

    /** Blassrosa für Zeilen, die außerhalb dieses Blocks einzustellen sind. */
    static final float[] ROSA = {0.99f, 0.88f, 0.90f};
    /** Kräftig: Einstellung an anderer Stelle (Vorblock, Weiche) bzw. für alle Blöcke (Lok, Einstellungen). */
    static final float[] GELB_KRAEFTIG = {1.0f, 0.86f, 0.36f};
    static final float[] ROT_HELL = {0.97f, 0.66f, 0.66f};

    /** Farben des Felds Ergebnis (Anwender 12.12.2026): passt grün, Anmerkung gelb, dazwischen orange, Hinweis rot. */
    static float[] farbe(Bremsweg.Fall f) {
        return switch (BlockpruefungFenster.schwere(f)) {
            case 0 -> new float[]{0.84f, 0.94f, 0.78f};
            case 1 -> new float[]{1.00f, 0.96f, 0.72f};
            case 2 -> new float[]{0.98f, 0.85f, 0.68f};
            default -> new float[]{0.96f, 0.78f, 0.78f};
        };
    }

    /** „Ergebnisse per PDF“: schriftliche Berechnung aller Blöcke. */
    static Path ergebnisse(Bremsweg.Ergebnis erg, Set<String> defekt, String layout) throws IOException {
        Path ziel = ordner().resolve(Tr.t("Blockpruefung_", "Block_check_") + basis(layout) + ".pdf");
        try (PdfSchreiber p = new PdfSchreiber(true)) {
            p.titel(Tr.t("Blockprüfung – Berechnung der Blockparameter",
                    "Block check – calculation of the block parameters"));
            p.klein(Tr.t("Layout-Datei: ", "Layout file: ") + layout + " · " + Tr.t("Maßstab 1:", "scale 1:")
                    + String.format(Locale.GERMANY, "%.0f", erg.massstab()) + " · " + datum() + " · iTrain-Analyse "
                    + AppVersion.text());
            p.kasten(erklaerung(erg.massstab()));
            int stopp = 0;
            int traeg = 0;
            int gerechnet = 0;
            List<List<String>> zeilen = new ArrayList<>();
            List<float[]> farben = new ArrayList<>();
            for (var en : erg.bloecke().entrySet()) {
                for (Bremsweg.Richtung r : en.getValue()) {
                    Bremsweg.Fall f = r.schlechtester();
                    if (f == null) {
                        continue;
                    }
                    gerechnet++;
                    if (f.grund() == Bremsweg.Grund.STOPP && f.art() != null) {
                        stopp++;
                    } else if (f.art() != null) {
                        traeg++;
                    }
                    Bremsweg.Eingabe e = f.e();
                    double vb = Math.min(e.vb(), e.v());
                    farben.add(farbe(f));
                    zeilen.add(List.of(
                            r.block() + (defekt.contains(r.block()) ? Tr.t(" [rot]", " [red]") : "") + "\n" + richtung(r.nachNext())
                                    + (e.vorblock() == null ? "" : "\n(" + e.vorblock() + ")"),
                            bremsposition(e) + "\n" + Tr.t("Stopp ", "stop ") + cm(e.laenge() - f.stopp())
                                    + Tr.t(" vor dem Ende", " before the end"),
                            z1(f.platz()),
                            e.zug().name() + "\n" + Tr.t("Lok ", "loco ") + e.zug().lok().name(),
                            kmh(e.v()) + "\n" + e.vQuelle(),
                            kmh(vb) + ": " + z1(f.wegVb()) + " + " + z1(f.reaktionVb()) + " + " + z1(e.offset())
                                    + " = " + z1(f.bedarfStopp()),
                            kmh(e.v()) + ": " + z1(f.weg()) + " + " + z1(f.reaktion()) + " + " + z1(e.offset())
                                    + " = " + z1(f.bedarf()),
                            ergebnis(f),
                            tipp(r.block(), f)));
                }
            }
            p.absatz(Tr.t(gerechnet + " Blockrichtungen gerechnet, davon " + stopp + " mit zu kurzem Halt und " + traeg
                            + " nur mit zu wenig Trägheit. Rot umrandet in der Verkehrsleitung ([rot]): " + defekt.size()
                            + " Blöcke.",
                    gerechnet + " block directions calculated, " + stopp + " with a stop that is too short and " + traeg
                            + " with insufficient inertia only. Red border in the traffic control ([red]): "
                            + defekt.size() + " blocks."));
            p.klein(Tr.t("Farben im Feld Ergebnis: grün = passt, gelb = Anmerkung (Trägheit, kann ruckeln), orange = "
                    + "Anmerkung (Halt knapp innerhalb der Toleranz oder Durchrutschweg über das Ende), rot = Hinweis "
                    + "(Halt zu kurz oder Stopp 0).",
                    "Colours in the result field: green = fits, yellow = note (inertia, may jerk), orange = note (stop "
                    + "tight within tolerance), red = warning (stop too short)."));
            p.tabelle(List.of(Tr.t("Block / Richtung (Vorblock)", "Block / direction (previous block)"),
                            Tr.t("Brems- und Stopp-Position", "brake and stop position"),
                            Tr.t("Platz (cm)", "space (cm)"), Tr.t("Zug", "train"),
                            Tr.t("Einfahrt mit „Halt erwarten“", "entry at “Expect stop”"),
                            Tr.t("1. Halt aus Bremsgeschw.: Bremsweg + Reaktion + Offset (cm)",
                                    "1. stop from brake speed: braking + reaction + offset (cm)"),
                            Tr.t("2. Einfahrt nur mit Trägheit: Bremsweg + Reaktion + Offset (cm)",
                                    "2. entry with inertia only: braking + reaction + offset (cm)"),
                            Tr.t("Ergebnis", "result"), Tr.t("Tipp", "tip")),
                    zeilen, new float[]{9, 11, 5, 10, 11, 14, 14, 10, 13}, 7.5f,
                    (z, sp) -> sp == 7 ? farben.get(z) : null);
            List<String> ohne = new ArrayList<>();
            for (Blockplan.Block b : erg.plan().bloecke().values()) {
                if (erg.richtungen(b.name).isEmpty() && !"turnout".equals(b.typ) && !"turntable".equals(b.typ)) {
                    ohne.add(b.name);
                }
            }
            if (!ohne.isEmpty()) {
                p.ueberschrift(Tr.t("Nicht gerechnet", "Not calculated"));
                p.absatz(Tr.t("Keine Länge, kein Nachbarblock an der Einfahrt oder kein Zug mit Geschwindigkeitsprofil: ",
                        "no length, no neighbouring block at the entry or no train with speed profile: ")
                        + String.join(", ", ohne));
            }
            if (!erg.ohneProfil().isEmpty()) {
                p.absatz(Tr.t("Loks ohne Geschwindigkeitsprofil oder ohne Bremsverzögerung (nicht gerechnet): ",
                        "locos without speed profile or deceleration (not calculated): ")
                        + String.join(", ", erg.ohneProfil()));
            }
            p.speichern(ziel, layout);
        }
        return ziel;
    }

    /** „Änderungen anzeigen (PDF)“: Einträge für iTrain und die Rechnung vorher/nachher. */
    static Path aenderungen(String layout, String block, String aenderungen, Bremsweg.Fall vorher,
                            Bremsweg.Fall nachher, String vorblock, double vorHeAlt, double vorHeNeu,
                            List<List<String>> weichen) throws IOException {
        Path ziel = ordner().resolve(Tr.t("Aenderungen_", "Changes_") + basis(layout) + "_"
                + block.replaceAll("[\\\\/:*?\"<>|]", "_") + ".pdf");
        try (PdfSchreiber p = new PdfSchreiber(false)) {
            p.titel(Tr.t("Änderungen für iTrain – Block ", "Changes for iTrain – block ") + block);
            p.klein(Tr.t("Layout-Datei: ", "Layout file: ") + layout + " · " + Tr.t("Fahrt nach „", "travel to “")
                    + richtung(nachher.e().nachNext()) + Tr.t("“", "”") + " · " + Tr.t("Zug ", "train ")
                    + nachher.e().zug().name() + " · " + datum());
            p.ueberschrift(Tr.t("In iTrain eintragen", "Enter in iTrain"));
            // Als Tabelle Ort | Einstellung; was nicht in diesem Block einzustellen ist (Vorblock, Weiche,
            // Einstellungen), ist über die ganze Zeile blassrosa hinterlegt (Anwender 12.12.2026)
            List<List<String>> ae = new ArrayList<>();
            List<float[]> fremd = new ArrayList<>();
            String ort = "";
            for (String zeile : aenderungen.split("\n")) {
                if (zeile.isBlank()) {
                    continue;
                }
                if (zeile.startsWith("   ")) {
                    ae.add(List.of(ort, zeile.strip()));
                } else if (zeile.endsWith(":")) {
                    ort = zeile.substring(0, zeile.length() - 1);
                    continue;
                } else {
                    int k = zeile.indexOf(": ");
                    ae.add(k < 0 ? List.of("", zeile) : List.of(zeile.substring(0, k), zeile.substring(k + 2)));
                }
                String o = ae.get(ae.size() - 1).get(0);
                // Anwender 15.12.2026: deutlicher – gelb = an anderer Stelle (Vorblock, Weiche), rot = wirkt auf alle
                // Blöcke (Lok, Einstellungen des Programms)
                fremd.add(o.startsWith("Im Vorblock") || o.startsWith("In the previous block")
                        || o.startsWith("Bei der Weiche") || o.startsWith("For the turnout") ? GELB_KRAEFTIG
                        : o.startsWith("In den Einstellungen") || o.startsWith("In the program settings")
                        || o.startsWith("Bei der Lok") || o.startsWith("For the loco") ? ROT_HELL : null);
            }
            if (ae.isEmpty()) {
                p.kasten(aenderungen);
            } else {
                boolean gelb = fremd.contains(GELB_KRAEFTIG);
                boolean rot = fremd.contains(ROT_HELL);
                if (gelb || rot) {
                    p.kasten(Tr.t("Achtung: Nicht alle Änderungen gehören in den Block " + block + ". "
                            + (gelb ? "Gelb hinterlegte Zeilen stellen Sie im Vorblock oder an der Weiche ein. " : "")
                            + (rot ? "Rot hinterlegte Zeilen gelten für die Lok bzw. das ganze Programm und wirken "
                            + "damit in allen Blöcken. " : "") + "Ohne diese Änderungen hält der Zug nicht wie gerechnet.",
                            "Attention: not all changes belong to block " + block + ". "
                            + (gelb ? "Rows with a yellow background are set in the previous block or at the "
                            + "turnout. " : "") + (rot ? "Rows with a red background apply to the loco or the whole "
                            + "program and therefore act in all blocks. " : "") + "Without these changes the train "
                            + "does not stop as calculated."));
                }
                p.tabelle(List.of(Tr.t("Wo in iTrain", "Where in iTrain"), Tr.t("Einstellung", "Setting")), ae,
                        new float[]{9, 16}, 9.5f, (zz, sp) -> fremd.get(zz));
            }
            p.ueberschrift(Tr.t("Rechnung", "Calculation"));
            List<List<String>> z = new ArrayList<>();
            z.add(List.of(Tr.t("Bremsposition", "brake position"), bremsposition(vorher.e()), bremsposition(nachher.e())));
            z.add(List.of(Tr.t("Stopp vor dem Ende", "stop before the end"), cm(vorher.e().laenge() - vorher.stopp()),
                    cm(nachher.e().laenge() - nachher.stopp())));
            z.add(List.of(Tr.t("Platz", "space"), cm(vorher.platz()), cm(nachher.platz())));
            z.add(List.of(Tr.t("„Halt erwarten“ im Vorblock ", "“Expect stop” in previous block ")
                    + (vorblock == null ? "" : vorblock), kmh(vorHeAlt), kmh(vorHeNeu)));
            int vorZeile = z.size() - 1;
            boolean vorGeaendert = Math.abs(vorHeAlt - vorHeNeu) > 0.5;
            int weichenVon = z.size();
            z.addAll(weichen);
            int weichenBis = z.size();
            z.add(List.of(Tr.t("Einfahrt (begrenzt durch den Zug)", "entry (limited by the train)"), kmh(vorher.e().v()),
                    kmh(nachher.e().v())));
            z.add(List.of(Tr.t("Bremsgeschwindigkeit", "brake speed"), kmh(Math.min(vorher.e().vb(), vorher.e().v())),
                    kmh(Math.min(nachher.e().vb(), nachher.e().v()))));
            int lokVon = z.size();
            z.add(List.of(Tr.t("Bremsverzögerung", "deceleration"), String.format(Locale.GERMANY, "%.0f ms",
                    vorher.e().verzMs()), String.format(Locale.GERMANY, "%.0f ms", nachher.e().verzMs())));
            z.add(List.of(Tr.t("Reaktionsverzögerung", "reaction delay"), String.format(Locale.GERMANY, "%.0f ms",
                    vorher.e().reaktionMs()), String.format(Locale.GERMANY, "%.0f ms", nachher.e().reaktionMs())));
            z.add(List.of(Tr.t("Offset", "offset"), cm(vorher.e().offset()), cm(nachher.e().offset())));
            int lokBis = z.size();
            z.add(List.of(Tr.t("1. Halt aus Bremsgeschwindigkeit", "1. stop from brake speed"), cm(vorher.bedarfStopp()),
                    cm(nachher.bedarfStopp())));
            z.add(List.of(Tr.t("2. Einfahrt nur mit Trägheit", "2. entry with inertia only"), cm(vorher.bedarf()),
                    cm(nachher.bedarf())));
            z.add(List.of(Tr.t("Ergebnis", "result"), ergebnis(vorher), ergebnis(nachher)));
            int letzte = z.size() - 1;
            p.tabelle(List.of("", Tr.t("Datei", "file"), Tr.t("Nach der Änderung", "after the change")), z,
                    new float[]{10, 9, 9}, 9, (zz, sp) -> zz == letzte && sp > 0 ? farbe(sp == 1 ? vorher : nachher)
                            : zz == vorZeile && vorGeaendert || zz >= weichenVon && zz < weichenBis ? GELB_KRAEFTIG
                            : zz >= lokVon && zz < lokBis && !z.get(zz).get(1).equals(z.get(zz).get(2)) ? ROT_HELL
                            : null);
            p.klein(erklaerung(nachher.e().massstab()));
            p.speichern(ziel, layout + " · " + block);
        }
        return ziel;
    }
}
