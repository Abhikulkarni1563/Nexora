
package com.nexora.nexora.mcp.tools;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;


public class BasicMcpTools {

    @McpTool(
            name = "nexora_greeting",
            description = "Generate a greeting for a given name"
    )
    public String greet(
            @McpToolParam(
                    description = "Name of the person to greet",
                    required = true
            )
            String name
    ) {
        return "Hello, " + name + "! Welcome to Nexora MCP.";
    }
}
