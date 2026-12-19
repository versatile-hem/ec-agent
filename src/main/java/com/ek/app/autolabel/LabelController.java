package com.ek.app.autolabel;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.ek.app.account.CurrentAccount;

import lombok.RequiredArgsConstructor;

/** The seller's side of auto-labels, used by the Tamqor web app. Every call is scoped to the signed-in seller. */
@RestController
@RequestMapping("/api/autolabel")
@RequiredArgsConstructor
public class LabelController {

    private final LabelService service;
    private final CurrentAccount current;

    @GetMapping("/settings")
    public Map<String, Object> settings() {
        return service.view(current.id());
    }

    @PutMapping("/settings")
    public Map<String, Object> update(@RequestBody Map<String, Object> body) {
        return service.update(current.id(), body);
    }

    @PostMapping("/connect")
    public Map<String, Object> connect(@RequestBody Map<String, String> body) {
        return service.connect(current.id(), body.get("appId"), body.get("appSecret"));
    }

    @DeleteMapping("/connect")
    public Map<String, Object> disconnect() {
        service.disconnect(current.id());
        return service.view(current.id());
    }

    @GetMapping("/products")
    public List<Map<String, Object>> products() {
        return service.products(current.id());
    }

    @PutMapping("/products")
    public Map<String, Object> saveProduct(@RequestBody Map<String, Object> body) {
        return service.saveProduct(current.id(), body);
    }

    @DeleteMapping("/products")
    public void deleteProduct(@RequestParam String sku) {
        service.deleteProduct(current.id(), sku);
    }

    @PostMapping(value = "/products/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> importCsv(@RequestPart("file") MultipartFile file) throws java.io.IOException {
        if (file.getSize() > 1_000_000) throw LabelService.bad("That file is too large");
        return service.importCsv(current.id(), new String(file.getBytes(), StandardCharsets.UTF_8));
    }

    @GetMapping("/products/template")
    public ResponseEntity<byte[]> template() {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"tamqor-box-sizes.csv\"")
                .contentType(MediaType.parseMediaType("text/csv")).body(LabelService.csvTemplate().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/agents")
    public List<Map<String, Object>> agents() {
        return service.agents(current.id());
    }

    @PostMapping("/agents")
    public Map<String, Object> createAgent(@RequestBody(required = false) Map<String, String> body) {
        return service.createAgent(current.id(), body == null ? null : body.get("name"));
    }

    @DeleteMapping("/agents/{id}")
    public void revokeAgent(@PathVariable Long id) {
        service.revokeAgent(current.id(), id);
    }

    @PostMapping("/test-label")
    public Map<String, Object> testLabel() {
        return service.testLabel(current.id());
    }

    @GetMapping("/test-label/{id}")
    public Map<String, Object> testLabelStatus(@PathVariable Long id) {
        return service.testLabelStatus(current.id(), id);
    }

    @PostMapping("/test-label/confirm")
    public Map<String, Object> confirm(@RequestBody Map<String, Object> body) {
        service.confirmTestPrint(current.id(), Boolean.TRUE.equals(body.get("ok")));
        return service.view(current.id());
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        return service.dashboard(current.id());
    }

    @PostMapping("/check-now")
    public LabelEngine.Run checkNow() {
        return service.checkNow(current.id());
    }

    @PostMapping("/print-all")
    public Map<String, Object> printAll() {
        return Map.of("queued", service.printAll(current.id()));
    }

    @PostMapping("/jobs/{id}/reprint")
    public void reprint(@PathVariable Long id) {
        service.reprint(current.id(), id);
    }

    @PostMapping("/jobs/{id}/mark-ready")
    public Map<String, Object> markReady(@PathVariable Long id) {
        return Map.of("ok", service.markReady(current.id(), id));
    }

    @GetMapping("/jobs/{id}/label")
    public ResponseEntity<byte[]> label(@PathVariable Long id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"label-" + id + ".pdf\"").body(service.labelPdf(current.id(), id));
    }
}
