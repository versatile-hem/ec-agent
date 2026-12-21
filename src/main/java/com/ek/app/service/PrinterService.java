package com.ek.app.service;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.awt.print.PrinterJob;
import java.io.IOException;

import javax.print.PrintService;
import javax.print.PrintServiceLookup;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;

/**
 * Prints Flipkart label PDFs on a local label printer (TSC TTP-244 Pro) through its OS driver.
 * <p>
 * The PDF is rendered to a bitmap at the printer's resolution and scaled to fit the configured
 * label size, because label printers do not take raw PDF. The matching label size must also be
 * set in the printer driver preferences.
 */
@Service
@Slf4j
public class PrinterService {

    private static final double POINTS_PER_MM = 72.0 / 25.4;

    @Value("${printer.name:TSC}")
    private String printerName;

    @Value("${printer.label-width-mm:100}")
    private double labelWidthMm;

    @Value("${printer.label-height-mm:150}")
    private double labelHeightMm;

    @Value("${printer.dpi:203}")
    private int dpi;

    /** A print job that is not handed to the driver within this time is given up (a paused or offline printer can block forever). */
    @Value("${printer.timeout-seconds:120}")
    private long timeoutSeconds = 120;

    /** A printer service built by hand, for the print app that runs outside Spring. */
    public static PrinterService standalone(String printerName, double widthMm, double heightMm, int dpi, long timeoutSeconds) {
        PrinterService p = new PrinterService();
        p.printerName = printerName == null || printerName.isBlank() ? "TSC" : printerName;
        p.labelWidthMm = widthMm;
        p.labelHeightMm = heightMm;
        p.dpi = dpi;
        p.timeoutSeconds = timeoutSeconds;
        return p;
    }

    /** The names of the printers this computer knows about. */
    public static java.util.List<String> installedPrinters() {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (PrintService s : PrintServiceLookup.lookupPrintServices(null, null)) {
            names.add(s.getName());
        }
        return names;
    }

    /** @return true when the job was handed to the printer */
    public boolean printPdf(byte[] pdfBytes) {
        return printPdfs(java.util.List.of(pdfBytes));
    }

    /**
     * Prints several label PDFs as ONE print job (one page per label). @return true when the job was handed to the
     * printer. Gives up after {@code printer.timeout-seconds} so a stuck printer cannot freeze the agent: the
     * shipments then stay PACKED and the next run tries again.
     */
    public boolean printPdfs(java.util.List<byte[]> pdfs) {
        return runWithTimeout(() -> doPrint(pdfs), java.time.Duration.ofSeconds(timeoutSeconds));
    }

    /** Runs the task on its own daemon thread; false on timeout, interruption or failure. */
    static boolean runWithTimeout(java.util.concurrent.Callable<Boolean> task, java.time.Duration timeout) {
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "label-print");
            t.setDaemon(true);
            return t;
        });
        java.util.concurrent.Future<Boolean> future = executor.submit(task);
        try {
            return future.get(timeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            future.cancel(true);
            log.error("Printing did not finish within {} seconds - the printer may be offline, paused or out of paper. "
                    + "Check the print queue; the labels will be tried again on the next run", timeout.toSeconds());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.util.concurrent.ExecutionException e) {
            log.error("Printing failed", e.getCause());
            return false;
        } finally {
            executor.shutdownNow();
        }
    }

    private boolean doPrint(java.util.List<byte[]> pdfs) {
        try (PDDocument document = merge(pdfs)) {
            PrintService service = findPrintService(printerName);
            if (service == null) {
                log.error("Printer not found: {}", printerName);
                return false;
            }
            PrinterJob job = PrinterJob.getPrinterJob();
            job.setPrintService(service);
            job.setJobName("Flipkart labels");
            job.setPrintable(new PdfLabelPrintable(document, dpi), pageFormat(job));
            job.print();
            return true;
        } catch (Exception e) {
            log.error("Printing failed", e);
            return false;
        }
    }

    private static PDDocument merge(java.util.List<byte[]> pdfs) throws IOException {
        PDDocument merged = new PDDocument();
        org.apache.pdfbox.multipdf.PDFMergerUtility merger = new org.apache.pdfbox.multipdf.PDFMergerUtility();
        try {
            for (byte[] pdf : pdfs) {
                try (PDDocument d = PDDocument.load(pdf)) {
                    merger.appendDocument(merged, d);
                }
            }
            return merged;
        } catch (IOException | RuntimeException e) {
            merged.close();
            throw e;
        }
    }

    private PageFormat pageFormat(PrinterJob job) {
        double w = labelWidthMm * POINTS_PER_MM;
        double h = labelHeightMm * POINTS_PER_MM;
        Paper paper = new Paper();
        paper.setSize(w, h);
        paper.setImageableArea(0, 0, w, h);
        PageFormat format = job.defaultPage();
        format.setOrientation(PageFormat.PORTRAIT);
        format.setPaper(paper);
        return format;
    }

    private PrintService findPrintService(String name) {
        for (PrintService s : PrintServiceLookup.lookupPrintServices(null, null)) {
            if (s.getName().toLowerCase().contains(name.toLowerCase())) {
                return s;
            }
        }
        return null;
    }

    /** Renders each PDF page to a bitmap and draws it centred and scaled to fit the label. */
    static final class PdfLabelPrintable implements Printable {

        private final PDDocument document;
        private final PDFRenderer renderer;
        private final int dpi;

        PdfLabelPrintable(PDDocument document, int dpi) {
            this.document = document;
            this.renderer = new PDFRenderer(document);
            this.dpi = dpi;
        }

        @Override
        public int print(Graphics graphics, PageFormat format, int pageIndex) throws java.awt.print.PrinterException {
            if (pageIndex >= document.getNumberOfPages()) {
                return NO_SUCH_PAGE;
            }
            try {
                BufferedImage image = renderer.renderImageWithDPI(pageIndex, dpi, ImageType.GRAY);
                Graphics2D g = (Graphics2D) graphics;
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                double areaW = format.getImageableWidth();
                double areaH = format.getImageableHeight();
                double scale = Math.min(areaW / image.getWidth(), areaH / image.getHeight());
                double drawW = image.getWidth() * scale;
                double drawH = image.getHeight() * scale;
                double x = format.getImageableX() + (areaW - drawW) / 2;
                double y = format.getImageableY() + (areaH - drawH) / 2;
                g.drawImage(image, (int) Math.round(x), (int) Math.round(y),
                        (int) Math.round(drawW), (int) Math.round(drawH), null);
                return PAGE_EXISTS;
            } catch (IOException e) {
                throw new java.awt.print.PrinterException("Could not render label page: " + e.getMessage());
            }
        }
    }
}
