package com.ek.app.mcp.server;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ek.app.flipkart.FlipkartApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

/**
 * Minimal MCP server (Streamable HTTP transport, JSON responses) at POST /mcp.
 * Implements: initialize, notifications/*, ping, tools/list, tools/call.
 * No extra libraries needed - plain Spring MVC + Jackson.
 *
 * Every request must carry header  X-MCP-Key: <mcp.server.api-key>.
 * If no key is configured the server refuses all calls (fail closed).
 */
@RestController
@RequestMapping("/mcp")
@Slf4j
public class McpServerController {

    private static final Set<String> SUPPORTED_VERSIONS = Set.of("2025-06-18", "2025-03-26", "2024-11-05");
    private static final String DEFAULT_VERSION = "2025-06-18";

    private final ObjectMapper mapper;
    private final Map<String, McpTool> tools = new LinkedHashMap<>();
    private final String apiKey;

    public McpServerController(ObjectMapper mapper,
            List<McpToolProvider> providers,
            @Value("${mcp.server.api-key:}") String apiKey) {
        this.mapper = mapper;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        for (McpToolProvider p : providers) {
            for (McpTool t : p.tools()) {
                if (tools.putIfAbsent(t.name(), t) != null) {
                    throw new IllegalStateException("Duplicate MCP tool name: " + t.name());
                }
            }
        }
        log.info("MCP server ready with tools: {}", tools.keySet());
    }

    /** This server does not open server-to-client SSE streams. */
    @GetMapping
    public ResponseEntity<Void> noStream() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).build();
    }

    @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Object> handle(
            @RequestHeader(value = "X-MCP-Key", required = false) String key,
            @RequestBody JsonNode message) {

        if (!authorised(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(error(null, -32001, "Unauthorised: missing or wrong X-MCP-Key"));
        }
        if (message == null || !message.isObject()) {
            return ResponseEntity.badRequest().body(error(null, -32600, "Expected a single JSON-RPC object"));
        }

        JsonNode id = message.get("id");
        String method = message.path("method").asText("");
        JsonNode params = message.path("params");

        // Notifications (no id) and client responses get 202 with no body.
        if (id == null || id.isNull()) {
            return ResponseEntity.accepted().build();
        }

        try {
            Object result = switch (method) {
                case "initialize" -> initialize(params);
                case "ping" -> Map.of();
                case "tools/list" -> Map.of("tools", listTools());
                case "tools/call" -> callTool(params);
                default -> null;
            };
            if (result == null) {
                return ResponseEntity.ok(error(id, -32601, "Method not found: " + method));
            }
            return ResponseEntity.ok(success(id, result));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.ok(error(id, -32602, e.getMessage()));
        } catch (Exception e) {
            log.error("MCP {} failed", method, e);
            return ResponseEntity.ok(error(id, -32603, "Internal error: " + e.getMessage()));
        }
    }

    // ------------------------------------------------------------------

    private Map<String, Object> initialize(JsonNode params) {
        String requested = params.path("protocolVersion").asText(DEFAULT_VERSION);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocolVersion", SUPPORTED_VERSIONS.contains(requested) ? requested : DEFAULT_VERSION);
        result.put("capabilities", Map.of("tools", Map.of("listChanged", false)));
        result.put("serverInfo", Map.of("name", "ec-agent-flipkart", "version", "0.1.0"));
        result.put("instructions",
                "Flipkart seller tools for Earendel. Read tools are safe. To create a listing, always call "
                        + "flipkart_prepare_new_listing first, show the payload to the user, and call "
                        + "flipkart_confirm_new_listing only after they approve.");
        return result;
    }

    private List<Map<String, Object>> listTools() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (McpTool t : tools.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", t.name());
            m.put("description", t.description());
            m.put("inputSchema", t.inputSchema());
            out.add(m);
        }
        return out;
    }

    private Map<String, Object> callTool(JsonNode params) throws Exception {
        String name = params.path("name").asText("");
        McpTool tool = tools.get(name);
        if (tool == null) {
            throw new IllegalArgumentException("Unknown tool: " + name);
        }
        JsonNode args = params.path("arguments");
        if (args.isMissingNode() || args.isNull()) {
            args = mapper.createObjectNode();
        }

        // Tool failures go back to the AI as isError results so it can explain or retry.
        try {
            Object value = tool.handler().call(args);
            return toolResult(mapper.writerWithDefaultPrettyPrinter().writeValueAsString(value), false);
        } catch (FlipkartApiException e) {
            return toolResult("Flipkart API error (HTTP " + e.getHttpStatus() + "): " + e.getResponseBody(), true);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return toolResult(e.getMessage(), true);
        } catch (Exception e) {
            log.error("Tool {} failed", name, e);
            return toolResult("Tool failed: " + e.getMessage(), true);
        }
    }

    private static Map<String, Object> toolResult(String text, boolean isError) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("content", List.of(Map.of("type", "text", "text", String.valueOf(text))));
        r.put("isError", isError);
        return r;
    }

    private static Map<String, Object> success(JsonNode id, Object result) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("jsonrpc", "2.0");
        r.put("id", id);
        r.put("result", result);
        return r;
    }

    private static Map<String, Object> error(JsonNode id, int code, String message) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("jsonrpc", "2.0");
        r.put("id", id);
        r.put("error", Map.of("code", code, "message", String.valueOf(message)));
        return r;
    }

    private boolean authorised(String key) {
        if (apiKey.isEmpty() || key == null) {
            return false;
        }
        return MessageDigest.isEqual(apiKey.getBytes(StandardCharsets.UTF_8),
                key.trim().getBytes(StandardCharsets.UTF_8));
    }
}
