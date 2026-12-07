package com.ek.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

class PdfLabelPrintableTest {

    @Test
    void rendersFlipkartSizedPageScaledIntoTheLabelAndStopsAfterLastPage() throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(new PDRectangle(218, 360)); // size of a real Flipkart label
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.addRect(0, 0, 218, 360);
                cs.fill();
            }
            double w = 100 * 72 / 25.4;
            double h = 150 * 72 / 25.4;
            Paper paper = new Paper();
            paper.setSize(w, h);
            paper.setImageableArea(0, 0, w, h);
            PageFormat format = new PageFormat();
            format.setPaper(paper);

            BufferedImage canvas = new BufferedImage((int) w, (int) h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = canvas.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());

            PrinterService.PdfLabelPrintable printable = new PrinterService.PdfLabelPrintable(doc, 203);

            assertEquals(Printable.PAGE_EXISTS, printable.print(g, format, 0));
            assertEquals(Printable.NO_SUCH_PAGE, printable.print(g, format, 1));
            // black page drawn in the middle of the white canvas
            assertNotEquals(Color.WHITE.getRGB(), canvas.getRGB(canvas.getWidth() / 2, canvas.getHeight() / 2));
        }
    }
}
