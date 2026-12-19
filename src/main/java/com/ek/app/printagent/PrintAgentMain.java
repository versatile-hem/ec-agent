package com.ek.app.printagent;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;
import java.util.Properties;

import com.ek.app.service.PrinterService;

/**
 * The Tamqor print app. Run it on the computer the label printer is plugged into:
 * <pre>
 *   java -Dloader.main=com.ek.app.printagent.PrintAgentMain -cp tamqor.jar org.springframework.boot.loader.launch.PropertiesLauncher
 * </pre>
 * Settings come from tamqor-printer.properties next to it (server, client.id, client.secret) or the same names in the
 * environment (TAMQOR_SERVER, TAMQOR_CLIENT_ID, TAMQOR_CLIENT_SECRET). Printer, label size and speed are set on tamqor.com.
 * With print.mode=FOLDER the labels are saved as PDF files instead of printed (useful to try it without a printer).
 */
public final class PrintAgentMain {

    static final String VERSION = "1.0";

    private PrintAgentMain() {
    }

    public static void main(String[] args) throws Exception {
        Properties p = load();
        if (args.length > 0 && args[0].equals("--list-printers")) {
            PrinterService.installedPrinters().forEach(System.out::println);
            return;
        }
        String server = get(p, "server", "TAMQOR_SERVER", "https://tamqor.com");
        String id = get(p, "client.id", "TAMQOR_CLIENT_ID", null);
        String secret = get(p, "client.secret", "TAMQOR_CLIENT_SECRET", null);
        if (id == null || secret == null) {
            System.err.println("Missing client id or secret. Create them in Tamqor under Operations > Dispatch & labels > Set up, then put them in tamqor-printer.properties.");
            System.exit(2);
        }
        Path folder = "FOLDER".equalsIgnoreCase(get(p, "print.mode", "TAMQOR_PRINT_MODE", "PRINTER")) ? Path.of(get(p, "print.folder", "TAMQOR_PRINT_FOLDER", "labels-out")) : null;
        PrintAgent.Printer printer = folder == null ? new SystemPrinter() : new FolderPrinter(folder);
        String host = hostname();
        PrintAgent agent = new PrintAgent(new HttpAgentApi(server, id, secret), printer, host, VERSION, m -> System.out.println(LocalTime.now().withNano(0) + "  " + m));
        System.out.println("Tamqor print app " + VERSION + " on " + host + (folder == null ? "" : " (saving PDFs to " + folder.toAbsolutePath() + ")"));

        long backoff = 5;
        boolean once = args.length > 0 && args[0].equals("--once");
        while (true) {
            try {
                agent.runOnce();
                backoff = 5;
                if (once) return;
                Thread.sleep(agent.pollSeconds() * 1000L);
            } catch (AgentApi.Unauthorized e) {
                System.err.println(LocalTime.now().withNano(0) + "  Tamqor refused the sign-in: " + e.getMessage() + ". Check the client id and secret.");
                if (once) System.exit(3);
                Thread.sleep(60_000); // a removed app keeps waiting; fix the file and it recovers by itself
            } catch (RuntimeException e) {
                System.err.println(LocalTime.now().withNano(0) + "  " + e.getMessage() + " - trying again in " + backoff + "s");
                if (once) System.exit(1);
                Thread.sleep(backoff * 1000L);
                backoff = Math.min(backoff * 2, 60);
            }
        }
    }

    /** Prints with the computer's own printer driver, using the printer name and label size from tamqor.com. */
    static final class SystemPrinter implements PrintAgent.Printer {
        @Override
        public boolean print(byte[] pdf, AgentApi.Config c, AgentApi.Label l) {
            return PrinterService.standalone(c.printerName(), c.labelWidthMm(), c.labelHeightMm(), 203, 120).printPdfs(List.of(pdf));
        }

        @Override
        public List<String> installed() {
            return PrinterService.installedPrinters();
        }
    }

    /** Saves each label as a PDF file instead of printing. */
    static final class FolderPrinter implements PrintAgent.Printer {
        private final Path dir;

        FolderPrinter(Path dir) {
            this.dir = dir;
        }

        @Override
        public boolean print(byte[] pdf, AgentApi.Config c, AgentApi.Label l) {
            try {
                Files.createDirectories(dir);
                String name = ("TEST".equals(l.kind()) ? "test-label-" + l.id() : l.shipmentId() == null ? "label-" + l.id() : l.shipmentId().replaceAll("[^A-Za-z0-9_-]", "_")) + ".pdf";
                Files.write(dir.resolve(name), pdf);
                return true;
            } catch (IOException e) {
                throw new IllegalStateException("could not save the label: " + e.getMessage(), e);
            }
        }

        @Override
        public List<String> installed() {
            return List.of("Save to folder " + dir);
        }
    }

    private static Properties load() throws IOException {
        Properties p = new Properties();
        Path f = Path.of(System.getProperty("tamqor.config", "tamqor-printer.properties"));
        if (Files.exists(f)) {
            try (InputStream in = Files.newInputStream(f)) {
                p.load(in);
            }
        }
        return p;
    }

    private static String get(Properties p, String key, String env, String def) {
        String v = System.getenv(env);
        if (v == null || v.isBlank()) v = p.getProperty(key);
        return v == null || v.isBlank() ? def : v.trim();
    }

    private static String hostname() {
        try {
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (IOException e) {
            return "this-computer";
        }
    }
}
