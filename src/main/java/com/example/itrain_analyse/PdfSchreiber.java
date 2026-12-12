package com.example.itrain_analyse;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Einfacher PDF-Schreiber für die Berichte der Visuellen Blockprüfung (A4 hochkant oder quer, Ränder 2 cm,
 * Helvetica, Fußzeile mit Seitenzahl). Umbruch und Zeichenersatz wie im {@link Pruefbericht}.
 */
final class PdfSchreiber implements AutoCloseable {

    private static final float RAND = 56.7f;

    private final PDDocument doc = new PDDocument();
    private final PDRectangle format;
    private final float breite;
    final PDFont normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    final PDFont fett = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private PDPageContentStream cs;
    private float y;

    PdfSchreiber(boolean quer) throws IOException {
        format = quer ? new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth()) : PDRectangle.A4;
        breite = format.getWidth() - 2 * RAND;
        neueSeite();
    }

    void neueSeite() throws IOException {
        if (cs != null) {
            cs.close();
        }
        PDPage p = new PDPage(format);
        doc.addPage(p);
        cs = new PDPageContentStream(doc, p);
        y = format.getHeight() - RAND;
    }

    private void platz(float hoehe) throws IOException {
        if (y - hoehe < RAND + 20) {
            neueSeite();
        }
    }

    void titel(String text) throws IOException {
        absatz(text, fett, 17, 6);
    }

    void ueberschrift(String text) throws IOException {
        platz(60);
        y -= 8;
        absatz(text, fett, 12.5f, 4);
    }

    void absatz(String text) throws IOException {
        absatz(text, normal, 9.5f, 4);
    }

    void klein(String text) throws IOException {
        absatz(text, normal, 8.5f, 3);
    }

    void absatz(String text, PDFont f, float groesse, float danach) throws IOException {
        for (String zeile : Pruefbericht.umbrechen(Pruefbericht.sicher(text, f), f, groesse, breite)) {
            platz(groesse * 1.3f);
            schreib(zeile, f, groesse, RAND, y - groesse);
            y -= groesse * 1.3f;
        }
        y -= danach;
    }

    void kasten(String text) throws IOException {
        List<String> z = Pruefbericht.umbrechen(Pruefbericht.sicher(text, normal), normal, 9.5f, breite - 12);
        float h = z.size() * 9.5f * 1.3f + 10;
        platz(h);
        cs.setNonStrokingColor(0.94f, 0.96f, 0.99f);
        cs.addRect(RAND, y - h, breite, h);
        cs.fill();
        cs.setStrokingColor(0.6f, 0.7f, 0.85f);
        cs.addRect(RAND, y - h, breite, h);
        cs.stroke();
        cs.setNonStrokingColor(0f, 0f, 0f);
        float yy = y - 5;
        for (String s : z) {
            schreib(s, normal, 9.5f, RAND + 6, yy - 9.5f);
            yy -= 9.5f * 1.3f;
        }
        y -= h + 8;
    }

    /** Tabelle mit festen Spaltenanteilen (Summe beliebig); der Kopf wiederholt sich auf jeder neuen Seite. */
    void tabelle(List<String> kopf, List<List<String>> zeilen, float[] anteile, float groesse) throws IOException {
        tabelle(kopf, zeilen, anteile, groesse, null);
    }

    /** Wie oben; {@code farben} liefert je Zeile und Spalte eine Hintergrundfarbe (RGB 0..1) oder null. */
    void tabelle(List<String> kopf, List<List<String>> zeilen, float[] anteile, float groesse,
                 java.util.function.BiFunction<Integer, Integer, float[]> farben) throws IOException {
        float summe = 0;
        for (float a : anteile) {
            summe += a;
        }
        float[] w = new float[anteile.length];
        for (int i = 0; i < w.length; i++) {
            w[i] = anteile[i] * breite / summe;
        }
        zeile(kopf, w, fett, groesse, true, null, -1);
        for (int i = 0; i < zeilen.size(); i++) {
            List<String> z = zeilen.get(i);
            if (zeile(z, w, normal, groesse, false, farben, i)) {
                zeile(kopf, w, fett, groesse, true, null, -1);
                zeile(z, w, normal, groesse, false, farben, i);
            }
        }
        y -= 6;
    }

    private boolean zeile(List<String> zellen, float[] w, PDFont f, float groesse, boolean kopf,
                          java.util.function.BiFunction<Integer, Integer, float[]> farben, int nr) throws IOException {
        List<List<String>> teile = new ArrayList<>();
        int n = 1;
        for (int i = 0; i < w.length; i++) {
            String s = i < zellen.size() ? zellen.get(i) : "";
            List<String> u = Pruefbericht.umbrechen(Pruefbericht.sicher(s, f), f, groesse, w[i] - 6);
            teile.add(u);
            n = Math.max(n, u.size());
        }
        float h = n * groesse * 1.25f + 4;
        if (y - h < RAND + 20) {
            neueSeite();
            if (!kopf) {
                return true;
            }
        }
        float x = RAND;
        if (kopf) {
            cs.setNonStrokingColor(0.9f, 0.9f, 0.9f);
            cs.addRect(RAND, y - h, breite, h);
            cs.fill();
            cs.setNonStrokingColor(0f, 0f, 0f);
        }
        cs.setStrokingColor(0.55f, 0.55f, 0.55f);
        cs.setLineWidth(0.5f);
        for (int i = 0; i < w.length; i++) {
            float[] c = farben == null ? null : farben.apply(nr, i);
            if (c != null) {
                cs.setNonStrokingColor(c[0], c[1], c[2]);
                cs.addRect(x, y - h, w[i], h);
                cs.fill();
                cs.setNonStrokingColor(0f, 0f, 0f);
            }
            cs.addRect(x, y - h, w[i], h);
            cs.stroke();
            float yy = y - 2;
            for (String s : teile.get(i)) {
                schreib(s, f, groesse, x + 3, yy - groesse);
                yy -= groesse * 1.25f;
            }
            x += w[i];
        }
        y -= h;
        return false;
    }

    private void schreib(String s, PDFont f, float groesse, float x, float yy) throws IOException {
        cs.beginText();
        cs.setFont(f, groesse);
        cs.newLineAtOffset(x, yy);
        cs.showText(s);
        cs.endText();
    }

    /** Fußzeilen setzen und speichern. */
    void speichern(Path ziel, String fuss) throws IOException {
        if (cs != null) {
            cs.close();
            cs = null;
        }
        int n = doc.getNumberOfPages();
        boolean de = Tr.deutsch();
        for (int i = 0; i < n; i++) {
            try (PDPageContentStream c = new PDPageContentStream(doc, doc.getPage(i),
                    PDPageContentStream.AppendMode.APPEND, true)) {
                c.beginText();
                c.setFont(normal, 8);
                c.newLineAtOffset(RAND, RAND - 20);
                c.showText(Pruefbericht.sicher((de ? "Seite " : "Page ") + (i + 1) + (de ? " von " : " of ") + n
                        + " · " + fuss, normal));
                c.endText();
            }
        }
        doc.save(ziel.toFile());
    }

    @Override
    public void close() throws IOException {
        doc.close();
    }
}
