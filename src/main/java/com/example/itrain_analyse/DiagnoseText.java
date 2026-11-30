package com.example.itrain_analyse;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Liest den aus der iTrain-Diagnose kopierten Text (Anwender 28.11.2026). Aufbau je Zeile:
 * {@code <Kürzel>:<Kategorie> TAB <Meldung> [TAB '<Objekt>', '<Objekt>' …]}.
 *
 * <p>Kürzel und Texte sind übersetzt: Fehler F (de, nl) oder E (en, fr), Warnung W (de, en, nl) oder A (fr),
 * Information I. Die Kategorie kann selbst einen Doppelpunkt enthalten ("Canton: Positions"). Die Reihenfolge der
 * Zeilen ist rein alphabetisch und hat keine Bedeutung. Dieselbe Meldungsart kann mit verschiedenen Schweregraden
 * vorkommen (aktive und inaktive Loks); der Schweregrad wird deshalb immer aus der Zeile übernommen.
 *
 * <p>Die Muster stammen aus Diagnosen derselben Anlagen in Deutsch, Englisch, Niederländisch und Französisch.
 * Muster, die nur in einer Sprache belegt sind, sind im Kommentar markiert.
 */
public final class DiagnoseText {

    public enum Stufe { FEHLER, WARNUNG, INFO }

    /** Meldungsarten; die erste passende gilt, deshalb stehen genauere Muster vor allgemeineren. */
    public enum Art {
        MELDER_BLOCK_UND_WEICHE(List.of(), List.of("in weichen verwendet", "and in turnouts", "in wissels gebruikt",
                "à des aiguillages")),
        SIGNAL_MEHRERE_BLOECKE(List.of("signa", "sein"), List.of("mehreren blöcken", "multiple blocks",
                "meerdere blokken", "plusieurs cantons")),
        MELDER_MEHRERE_BLOECKE(List.of("melder", "feedback", "contact"), List.of("mehreren blöcken",
                "multiple blocks", "meerdere blokken", "plusieurs cantons")),
        SIGNAL_OHNE_ZUORDNUNG(List.of("signa", "sein"), List.of("gehört zu nichts", "does not belong",
                "hoort nergens", "n'est pas affecté")),
        MELDER_OHNE_ZUORDNUNG(List.of("melder", "feedback", "contact"), List.of("gehört nicht zu etwas",
                "does not belong", "hoort nergens", "n'est pas affectée")),
        // en/nl nicht belegt
        MELDER_ADRESSE_DOPPELT(List.of(), List.of("für mehrere rückmelder", "plusieurs rétrosignalisations",
                "multiple feedbacks", "meerdere melders", "meerdere terugmelders")),
        // en/nl nicht belegt
        ZUBEHOER_ADRESSE_DOPPELT(List.of(), List.of("zubehör-adresse", "plusieurs accessoires",
                "multiple accessories", "meerdere toebehoren")),
        // de/fr belegt
        BLOCK_OHNE_MELDER(List.of(), List.of("hat keinen rückmelder", "n'a pas de rétrosignalisation",
                "has no feedback", "heeft geen melder", "heeft geen terugmelder")),
        // Anwender 30.11.2026, Testkreis 8 (de): "Stopp-Position im Block 'Gleis2' nach dem Grenzzeichen."
        STOPP_HINTER_GRENZZEICHEN(List.of(), List.of("nach dem grenzzeichen", "after the clearance",
                "beyond the clearance", "na het vrijloop", "après la limite", "après le repère")),
        // Testkreis 1 (de): "Schnittstellenverwendung: Schnittstelle fehlt bei 'BR80'."
        SCHNITTSTELLE_FEHLT(List.of(), List.of("schnittstelle fehlt", "interface missing", "no interface",
                "interface ontbreekt", "interface manquante")),
        MELDER_UEBERLAPPT(List.of(), List.of("überlappt", "à cheval", "overlaps", "overlapt")),
        STOPP_FEHLT(List.of(), List.of("stopp-position nicht", "l'arrêt n'est pas défini", "stop position not",
                "stoppositie niet")),
        MELDER_AUSSERHALB(List.of(), List.of("außerhalb vom block", "hors canton", "outside the block",
                "outside block", "buiten het blok")),
        BAHNSTEIGSEITE_FEHLT(List.of(), List.of("bahnsteigseite", "le quai n'est pas", "platform side",
                "perronzijde")),
        LOK_NICHT_DETEKTIERT(List.of(), List.of("nicht detektiert", "ne peut pas être détectée",
                "cannot be detected", "kan niet gedetecteerd")),
        LOK_NICHT_EINGEMESSEN(List.of(), List.of("nicht eingemessen", "no speed measurements",
                "geen snelheidsmetingen", "aucune mesure de vitesse")),
        ZUG_NICHT_DETEKTIERT(List.of(), List.of("als ganzes undetektiert", "ensemble non détecté",
                "as a whole", "als geheel")),
        ZUG_LEER(List.of("zug", "train", "trein"), List.of("ist leer", "est vide", "is empty", "is leeg")),
        AKTION_KEIN_ZUG(List.of(), List.of("kann nicht immer einen zug", "cannot always deliver",
                "niet altijd een trein", "ne peut pas toujours fournir")),
        ROUTE_WARTEN_ENDE(List.of(), List.of("warten im letzten", "dernier item", "last item", "last element",
                "laatste element")),
        ROUTE_WARTEN_ANFANG(List.of(), List.of("nicht warten im ersten", "premier item", "first item",
                "first element", "eerste element")),
        BOOSTER_UNBENUTZT(List.of("booster"), List.of("nicht verwendet", "not being used", "niet gebruikt",
                "n'est pas utilisé")),
        // Testkreis 4 (de): "Block-Positionen: Block 'Gleis1' hat keine Länge." – vor MELDER_OHNE_LAENGE prüfen
        BLOCK_OHNE_LAENGE(List.of("position", "positie"), List.of("block '", "blok '", "canton '")) {
            @Override
            boolean passt(String kategorie, String text) {
                String t = text.toLowerCase(Locale.ROOT);
                return super.passt(kategorie, text) && LAENGE.texte.stream().anyMatch(t::contains);
            }
        },
        MELDER_OHNE_LAENGE(List.of("position", "positie"), LAENGE.texte),
        LOK_OHNE_LAENGE(List.of("lokomotive", "locomotive", "locomotief"), LAENGE.texte),
        ZUG_OHNE_LAENGE(List.of("zug", "train", "trein"), LAENGE.texte),
        WEICHE_OHNE_LAENGE(List.of("weiche", "turnout", "wissel", "aiguillage"), LAENGE.texte),
        SONSTIGE(List.of(), List.of());

        final List<String> kategorien;
        final List<String> texte;

        Art(List<String> kategorien, List<String> texte) {
            this.kategorien = kategorien;
            this.texte = texte;
        }

        boolean passt(String kategorie, String text) {
            if (texte.isEmpty()) {
                return false;
            }
            String k = kategorie.toLowerCase(Locale.ROOT);
            String t = text.toLowerCase(Locale.ROOT);
            boolean katOk = kategorien.isEmpty() || kategorien.stream().anyMatch(k::contains);
            return katOk && texte.stream().anyMatch(t::contains);
        }

        /** Schlüssel der Erklärung in translations.properties. */
        String schluessel() {
            return "diag." + name().toLowerCase(Locale.ROOT);
        }
    }

    /** Hilfskonstante: "hat keine Länge" in allen Sprachen (Enum-Konstanten dürfen sich nicht selbst nennen). */
    private enum LAENGE {
        ;
        static final List<String> texte = List.of("keine länge", "no length", "geen lengte",
                "longueur non renseignée");
    }

    /** Eine Zeile der Diagnose. {@code objekt}: das in der Meldung genannte Objekt (oder die Adresse). */
    public record Meldung(Stufe stufe, String kategorie, String text, String objekt, List<String> objekte, Art art) {
    }

    /** Gleiche Meldungsart und gleicher Schweregrad zusammengefasst; doppelte Zeilen zählen einmal. */
    public record Gruppe(Art art, Stufe stufe, String kategorie, List<Meldung> meldungen) {

        /** Betroffene Objekte ohne Wiederholung, in der Reihenfolge der Diagnose. */
        public List<String> objekte() {
            Set<String> s = new LinkedHashSet<>();
            for (Meldung m : meldungen) {
                if (m.objekt() != null) {
                    s.add(m.objekt());
                }
            }
            return new ArrayList<>(s);
        }

        /** Zeilen mit zusätzlicher Objektliste (z. B. die Blöcke eines mehrfach verwendeten Signals). */
        public List<String> einzelheiten() {
            Set<String> s = new LinkedHashSet<>();
            for (Meldung m : meldungen) {
                s.add(m.objekte().isEmpty() ? m.text() : m.text() + "  →  " + String.join(", ", m.objekte()));
            }
            return new ArrayList<>(s);
        }
    }

    /** Erstes Objekt in einfachen Anführungszeichen; ein Apostroph mitten im Wort (L'adresse, n'est) zählt nicht. */
    private static final Pattern OBJEKT = Pattern.compile("(?:^|[\\s(«])'(.+?)'(?=[\\s.,:;»)]|$)");
    private static final Pattern LISTE = Pattern.compile("'(.*?)'(?=\\s*,\\s*'|\\s*$)");
    /** Adresse ohne Anführungszeichen (deutsch: "Adresse 1.1 für …", "Zubehör-Adresse 17 mehrfach …"). */
    private static final Pattern ADRESSE = Pattern.compile("(?i)adresse\\s+([0-9][0-9.]*)");

    private DiagnoseText() {
    }

    public static Stufe stufe(char kuerzel) {
        return switch (Character.toUpperCase(kuerzel)) {
            case 'F', 'E' -> Stufe.FEHLER;
            case 'W', 'A' -> Stufe.WARNUNG;
            case 'I' -> Stufe.INFO;
            default -> null;
        };
    }

    /** Liest alle erkennbaren Zeilen; andere (leere, Überschriften) werden übergangen. */
    public static List<Meldung> lies(String text) {
        List<Meldung> liste = new ArrayList<>();
        if (text == null) {
            return liste;
        }
        for (String zeile : text.split("\\R")) {
            Meldung m = zeile(zeile);
            if (m != null) {
                liste.add(m);
            }
        }
        return liste;
    }

    static Meldung zeile(String zeile) {
        String z = zeile.strip();
        if (z.length() < 3 || z.charAt(1) != ':') {
            return null;
        }
        Stufe stufe = stufe(z.charAt(0));
        String[] teile = z.substring(2).split("\t");
        if (stufe == null || teile.length < 2) {
            return null;
        }
        String kategorie = teile[0].strip();
        String meldung = teile[1].strip();
        List<String> objekte = new ArrayList<>();
        if (teile.length > 2) {
            Matcher l = LISTE.matcher(teile[2].strip());
            while (l.find()) {
                objekte.add(l.group(1));
            }
        }
        Art art = Art.SONSTIGE;
        for (Art a : Art.values()) {
            if (a.passt(kategorie, meldung)) {
                art = a;
                break;
            }
        }
        String objekt = null;
        Matcher o = OBJEKT.matcher(meldung);
        if (o.find()) {
            objekt = o.group(1);
        } else {
            Matcher ad = ADRESSE.matcher(meldung);
            if (ad.find()) {
                objekt = ad.group(1);
            }
        }
        return new Meldung(stufe, kategorie, meldung, objekt, objekte, art);
    }

    /**
     * Fasst die Meldungen nach Art und Schweregrad zusammen. Unbekannte Meldungen werden nach Kategorie und
     * Schweregrad gruppiert. Reihenfolge: Fehler, Warnungen, Informationen; innerhalb in der Reihenfolge der Arten.
     */
    public static List<Gruppe> gruppiere(List<Meldung> meldungen) {
        Map<String, List<Meldung>> m = new LinkedHashMap<>();
        for (Meldung x : meldungen) {
            String k = x.stufe() + "|" + x.art() + (x.art() == Art.SONSTIGE ? "|" + x.kategorie() : "");
            m.computeIfAbsent(k, y -> new ArrayList<>()).add(x);
        }
        List<Gruppe> g = new ArrayList<>();
        for (List<Meldung> l : m.values()) {
            Meldung erste = l.get(0);
            g.add(new Gruppe(erste.art(), erste.stufe(), erste.kategorie(), l));
        }
        g.sort((a, b) -> a.stufe() != b.stufe() ? a.stufe().compareTo(b.stufe())
                : a.art().compareTo(b.art()));
        return g;
    }

    /** Anzahl der Zeilen je Schweregrad (doppelte Zeilen mitgezählt, wie in iTrain). */
    public static long anzahl(List<Meldung> meldungen, Stufe s) {
        return meldungen.stream().filter(m -> m.stufe() == s).count();
    }
}
