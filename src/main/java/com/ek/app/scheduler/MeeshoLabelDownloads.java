package com.ek.app.scheduler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.ek.app.meesho.order.domain.MeeshoOrderService;
import com.ek.app.meesho.order.dto.LabelRequest;
import com.ek.app.service.PdfTrim;

import lombok.extern.slf4j.Slf4j;

/**
 * Keeps track of the label requests this agent made, saves each finished one as a PDF
 * ({@code <dir>/<date>/<request id>.pdf}) and prints it (trimmed to the label) when a printer is given. Only our own requests are downloaded, never old ones from the history.
 * What is still waiting is kept in {@code <dir>/.pending-requests}, so a restart loses nothing.
 */
@Slf4j
class MeeshoLabelDownloads {

    /** A request that has not finished after this long is reported and dropped. */
    static final Duration GIVE_UP_AFTER = Duration.ofHours(48);

    /** Hands a label PDF to the printer. @return true when the printer accepted the job. */
    @FunctionalInterface
    interface LabelPrinter {
        boolean print(byte[] pdf);
    }

    /** @param saved new files written; @param printed print jobs the printer accepted; @param problems things worth telling the admin about */
    record Result(int saved, int printed, List<String> problems) {
        Result(int saved, List<String> problems) {
            this(saved, 0, problems);
        }
    }

    /** White space kept around the label when a page is trimmed for printing (about 3.5 mm). */
    private static final float TRIM_MARGIN_POINTS = 10f;

    private final MeeshoOrderService orders;
    private final Path dir;
    private final Path stateFile;
    private final Clock clock;
    private final LabelPrinter printer;

    MeeshoLabelDownloads(MeeshoOrderService orders, Path dir, LabelPrinter printer) {
        this(orders, dir, Clock.systemDefaultZone(), printer);
    }

    /** Saves the PDFs only, without printing them. */
    MeeshoLabelDownloads(MeeshoOrderService orders, Path dir, Clock clock) {
        this(orders, dir, clock, null);
    }

    MeeshoLabelDownloads(MeeshoOrderService orders, Path dir, Clock clock, LabelPrinter printer) {
        this.orders = orders;
        this.dir = dir;
        this.stateFile = dir.resolve(".pending-requests");
        this.clock = clock;
        this.printer = printer;
    }

    /** The ids Meesho already has in its history; take this before asking for labels. */
    Set<String> knownRequestIds() {
        return orders.getLabelRequests().stream().map(LabelRequest::requestId).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** After asking for labels: everything new in the history is ours, plus the id Meesho answered with, if any. */
    synchronized int rememberNewSince(Set<String> before, String idFromAnswer) {
        Set<String> mine = knownRequestIds();
        mine.removeAll(before);
        if (idFromAnswer != null && !idFromAnswer.isBlank()) {
            mine.add(idFromAnswer);
        }
        Map<String, Long> tracked = load();
        long now = clock.instant().getEpochSecond();
        mine.forEach(id -> tracked.putIfAbsent(id, now));
        store(tracked);
        return mine.size();
    }

    /** Downloads every finished request we are waiting for. Never throws for one bad request. */
    synchronized Result collect() {
        Map<String, Long> tracked = load();
        if (tracked.isEmpty()) {
            return new Result(0, List.of());
        }
        List<LabelRequest> history = orders.getLabelRequests();
        long now = clock.instant().getEpochSecond();
        int saved = 0;
        int printed = 0;
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, Long> e : new ArrayList<>(tracked.entrySet())) {
            String id = e.getKey();
            boolean tooOld = now - e.getValue() > GIVE_UP_AFTER.getSeconds();
            LabelRequest r = history.stream().filter(h -> id.equals(h.requestId())).findFirst().orElse(null);
            if (r != null && r.isReady()) {
                try {
                    byte[] pdf = orders.downloadLabelPdf(r.labelUrl());
                    boolean isNew = !Files.exists(fileFor(id));
                    Path file = save(id, pdf);
                    if (isNew) {
                        log.info("Saved Meesho labels ({} order(s)) to {}", r.successCount(), file);
                        saved++;
                    }
                    if (printer != null) {
                        if (!printer.print(trimmedForPrinting(pdf))) {
                            problems.add("Meesho labels for request " + id + " were saved to " + file
                                    + " but the printer did not accept them; trying again next run");
                            if (tooOld) {
                                tracked.remove(id);
                            }
                            continue;
                        }
                        printed++;
                        log.info("Printed Meesho labels of request {}", id);
                    }
                    tracked.remove(id);
                } catch (Exception ex) {
                    problems.add("Meesho label request " + id + " is ready but the download failed: " + ex.getMessage());
                    if (tooOld) {
                        tracked.remove(id);
                    }
                }
            } else if (r != null && r.isFailed()) {
                problems.add("Meesho could not prepare label request " + id + ": " + r.statusMessage());
                tracked.remove(id);
            } else if (tooOld) {
                problems.add("Meesho label request " + id + " was not ready after " + GIVE_UP_AFTER.toHours() + " hours; download it from the panel");
                tracked.remove(id);
            }
        }
        store(tracked);
        return new Result(saved, printed, problems);
    }

    /** The page is cut down to the label itself; if that fails the original is printed. */
    private static byte[] trimmedForPrinting(byte[] pdf) {
        try {
            return PdfTrim.trimToContent(pdf, TRIM_MARGIN_POINTS);
        } catch (Exception e) {
            log.warn("Could not trim the label page, printing it as it is: {}", e.getMessage());
            return pdf;
        }
    }

    private Path fileFor(String requestId) {
        return dir.resolve(LocalDate.now(clock).toString()).resolve(requestId.replaceAll("[^A-Za-z0-9._-]", "_") + ".pdf");
    }

    private Path save(String requestId, byte[] pdf) throws IOException {
        Path file = fileFor(requestId);
        Path day = file.getParent();
        Files.createDirectories(day);
        Path tmp = day.resolve(file.getFileName() + ".part");
        Files.write(tmp, pdf);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        return file;
    }

    private Map<String, Long> load() {
        Map<String, Long> tracked = new LinkedHashMap<>();
        try {
            if (Files.exists(stateFile)) {
                for (String line : Files.readAllLines(stateFile)) {
                    String[] parts = line.split("\t");
                    if (parts.length == 2) {
                        tracked.put(parts[0], Long.parseLong(parts[1]));
                    }
                }
            }
        } catch (IOException | NumberFormatException e) {
            log.warn("Could not read {}: {}", stateFile, e.getMessage());
        }
        return tracked;
    }

    private void store(Map<String, Long> tracked) {
        try {
            Files.createDirectories(dir);
            Files.write(stateFile, tracked.entrySet().stream().map(e -> e.getKey() + "\t" + e.getValue()).toList());
        } catch (IOException e) {
            log.error("Could not save {}: {}", stateFile, e.getMessage());
        }
    }
}
