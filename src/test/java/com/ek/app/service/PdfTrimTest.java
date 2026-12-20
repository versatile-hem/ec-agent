package com.ek.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

public class PdfTrimTest {

    /** An A4 PDF (like Meesho's) with one filled block per page: {x, y, width, height} in points. */
    public static byte[] a4WithBlocks(float[]... blocks) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (float[] b : blocks) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                if (b != null) {
                    try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                        cs.setNonStrokingColor(0f);
                        cs.addRect(b[0], b[1], b[2], b[3]);
                        cs.fill();
                    }
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static PDRectangle crop(byte[] pdf, int page) throws IOException {
        try (PDDocument doc = PDDocument.load(pdf)) {
            return doc.getPage(page).getCropBox();
        }
    }

    @Test
    void anA4PageWithOneLabelAtTheTopIsCutDownToTheLabelPlusAMargin() throws Exception {
        byte[] a4 = a4WithBlocks(new float[] { 40, 520, 280, 300 }); // a label-sized block near the top left

        PDRectangle box = crop(PdfTrim.trimToContent(a4, 10f), 0);

        assertEquals(300, box.getWidth(), 5, "block width + 10 pt margin each side");
        assertEquals(320, box.getHeight(), 5);
        assertEquals(30, box.getLowerLeftX(), 5);
        assertEquals(510, box.getLowerLeftY(), 5);
        assertTrue(box.getWidth() < PDRectangle.A4.getWidth() && box.getHeight() < PDRectangle.A4.getHeight());
    }

    @Test
    void theContentIsNotChangedOnlyTheVisibleArea() throws Exception {
        byte[] a4 = a4WithBlocks(new float[] { 40, 520, 280, 300 });
        try (PDDocument doc = PDDocument.load(PdfTrim.trimToContent(a4, 10f))) {
            assertEquals(PDRectangle.A4.getWidth(), doc.getPage(0).getMediaBox().getWidth(), 0.01);
        }
    }

    @Test
    void everyPageIsTrimmedOnItsOwn() throws Exception {
        byte[] two = a4WithBlocks(new float[] { 40, 520, 280, 300 }, new float[] { 300, 100, 200, 150 });
        byte[] out = PdfTrim.trimToContent(two, 10f);
        assertEquals(300, crop(out, 0).getWidth(), 5);
        assertEquals(220, crop(out, 1).getWidth(), 5);
        assertEquals(170, crop(out, 1).getHeight(), 5);
    }

    @Test
    void aBlankPageIsLeftAsItIs() throws Exception {
        PDRectangle box = crop(PdfTrim.trimToContent(a4WithBlocks((float[]) null), 10f), 0);
        assertEquals(PDRectangle.A4.getWidth(), box.getWidth(), 0.01);
        assertEquals(PDRectangle.A4.getHeight(), box.getHeight(), 0.01);
    }

    @Test
    void contentThatFillsThePageNeverGrowsPastIt() throws Exception {
        byte[] full = a4WithBlocks(new float[] { 0, 0, 595, 842 });
        PDRectangle box = crop(PdfTrim.trimToContent(full, 10f), 0);
        assertEquals(PDRectangle.A4.getWidth(), box.getWidth(), 0.5);
        assertEquals(PDRectangle.A4.getHeight(), box.getHeight(), 0.5);
    }
}
