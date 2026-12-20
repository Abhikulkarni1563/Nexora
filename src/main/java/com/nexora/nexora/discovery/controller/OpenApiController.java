
package com.nexora.nexora.discovery.controller;

import com.nexora.nexora.discovery.dto.ApiEndpoint;
import com.nexora.nexora.discovery.dto.ImportResult;
import com.nexora.nexora.discovery.service.OpenApiImporterService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.util.List;

@RestController
@RequestMapping("/controller")
@RequiredArgsConstructor
public class OpenApiController {

    private final OpenApiImporterService openApiImporterService;

    @GetMapping("/import")
    public ResponseEntity<List<ApiEndpoint>> importOpenApiSpec(
            @RequestParam String url
    ) {
        return ResponseEntity.ok(
                openApiImporterService.importOpenApiSpec(url)
        );
    }

    @GetMapping("/resolve-schema")
    public ResponseEntity<JsonNode> resolveSchema(
            @RequestParam String url,
            @RequestParam(defaultValue = "Question") String name
    ) {
        return ResponseEntity.ok(
                openApiImporterService.resolveSchemaFromService(url, name)
        );
    }

    @GetMapping("/resolve-request-body")
    public ResponseEntity<JsonNode> resolveRequestBody(
            @RequestParam String url,
            @RequestParam String path,
            @RequestParam(defaultValue = "post") String method,
            @RequestParam(defaultValue = "application/json") String contentType
    ) {
        return ResponseEntity.ok(
                openApiImporterService.resolveRequestBodySchema(
                        url, path, method, contentType
                )
        );
    }

    @PostMapping("/import-and-save")
    public ResponseEntity<ImportResult> importAndSave(
            @RequestParam String url
    ) {
        return ResponseEntity.ok(
                openApiImporterService.importAndSave(url)
        );
    }
}
