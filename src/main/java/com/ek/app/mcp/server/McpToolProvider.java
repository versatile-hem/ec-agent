package com.ek.app.mcp.server;

import java.util.List;

/** Any Spring bean implementing this contributes tools to the MCP server. */
public interface McpToolProvider {
    List<McpTool> tools();
}
