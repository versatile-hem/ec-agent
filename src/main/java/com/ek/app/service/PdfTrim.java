package com.ek.app.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

/**
 * Cuts every page of a PDF down to the area that actually has something on it (plus a small margin), without changing
 * the content. Meesho sends its labels on a full A4 page; scaled onto a 100 x 150 mm label that would print at under
 * half size, so the page is trimmed to the label first and the printer then enlarges that.
 */
public final class PdfTrim {

    /** Resolution used only to find where the content is. */
    private static final int SCAN_DPI = 40;
    /** A pixel lighter than this counts as blank paper. */
    private static final int BLANK_ABOVE = 245;

    private PdfTrim() {
    }

    /** @param marginPoints white space kept around the content (72 points = 1 inch); keeps barcode quiet zones intact */
    public static byte[] trimToContent(byte[] pdf, float marginPoints) throws IOException {
        try (PDDocument document = PDDocument.load(pdf)) {
            PDFRenderer renderer = new PDFRenderer(document);
            for (int i = 0; i < document.getNumberOfPages(); i++) {
                PDPage page = document.getPage(i);
                if (page.getRotation() != 0) {
                    continue;
                }
                PDRectangle box = page.getCropBox();
                BufferedImage image = renderer.renderImageWithDPI(i, SCAN_DPI, ImageType.GRAY);
                int w = image.getWidth();
                int h = image.getHeight();
                int minX = w;
                int minY = h;
                int maxX = -1;
                int maxY = -1;
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        if (image.getRaster().getSample(x, y, 0) < BLANK_ABOVE) {
                            minX = Math.min(minX, x);
                            maxX = Math.max(maxX, x);
                            minY = Math.min(minY, y);
                            maxY = Math.max(maxY, y);
                        }
                    }
                }
                if (maxX < 0) {
                    continue; // a blank page stays as it is
                }
                float scaleX = box.getWidth() / w;
                float scaleY = box.getHeight() / h;
                float left = Math.max(box.getLowerLeftX(), box.getLowerLeftX() + minX * scaleX - marginPoints);
                float right = Math.min(box.getUpperRightX(), box.getLowerLeftX() + (maxX + 1) * scaleX + marginPoints);
                float top = Math.min(box.getUpperRightY(), box.getUpperRightY() - minY * scaleY + marginPoints);
                float bottom = Math.max(box.getLowerLeftY(), box.getUpperRightY() - (maxY + 1) * scaleY - marginPoints);
                page.setCropBox(new PDRectangle(left, bottom, right - left, top - bottom));
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }
}
