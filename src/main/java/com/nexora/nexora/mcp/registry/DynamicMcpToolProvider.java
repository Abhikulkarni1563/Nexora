package com.nexora.nexora.mcp.registry;

import com.nexora.nexora.discovery.entity.EndpointEntity;
import com.nexora.nexora.discovery.repository.EndpointRepository;
import com.nexora.nexora.mcp.executor.DynamicMcpToolExecutor;
import com.nexora.nexora.mcp.generator.McpToolGenerator;

import lombok.RequiredArgsConstructor;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
@RequiredArgsConstructor
public class DynamicMcpToolProvider implements ToolCallbackProvider {

    private final EndpointRepository endpointRepository;
    private final McpToolGenerator mcpToolGenerator;
    private final DynamicMcpToolExecutor dynamicMcpToolExecutor;

    @Override
    @Transactional(readOnly = true)
    public ToolCallback[] getToolCallbacks() {

        System.out.println("=== DYNAMIC MCP PROVIDER INVOKED ===");

        List<EndpointEntity> endpoints = endpointRepository.findAll();

        System.out.println("Endpoints found: " + endpoints.size());

        ToolCallback[] callbacks = endpoints.stream()
                .map(endpoint -> {
                    System.out.println(
                            "Generating tool for endpoint: "
                                    + endpoint.getId()
                                    + " | "
                                    + endpoint.getOperationId()
                    );

                    return mcpToolGenerator.generate(
                            endpoint,
                            dynamicMcpToolExecutor::execute
                    );
                })
                .toArray(ToolCallback[]::new);

        System.out.println("Generated callbacks: " + callbacks.length);

        return callbacks;
    }
}