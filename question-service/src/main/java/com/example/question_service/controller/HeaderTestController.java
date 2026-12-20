package com.example.question_service.controller; // Replace with your actual package

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class HeaderTestController {

    @GetMapping("/debug/headers")
    public Map<String, String> getHeaders(HttpServletRequest request) {

        return Map.of(
                "X-Nexora-Test",
                String.valueOf(request.getHeader("X-Nexora-Test")),
                "X-Client-Name",
                String.valueOf(request.getHeader("X-Client-Name"))
        );
    }
}