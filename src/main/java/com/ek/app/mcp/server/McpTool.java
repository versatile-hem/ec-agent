package com.ek.app.mcp.server;

import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * One tool exposed over MCP.
 *
 * @param name        tool name the AI calls
 * @param description what the tool does (the AI reads this to decide when to use it)
 * @param inputSchema JSON Schema of the arguments
 * @param handler     runs the tool; returns any object that Jackson can serialise
 */
public record McpTool(String name, String description, Map<String, Object> inputSchema, Handler handler) {

    @FunctionalInterface
    public interface Handler {
        Object call(JsonNode arguments) throws Exception;
    }
}
