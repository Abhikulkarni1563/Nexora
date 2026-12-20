
package com.nexora.nexora.config;

import com.nexora.nexora.discovery.dto.ApiErrorResponse;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.OncePerRequestFilter;

import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.time.Instant;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestSizeLimitFilter extends OncePerRequestFilter {

    private final ObjectMapper objectMapper;
    private final long maxRequestBytes;

    public RequestSizeLimitFilter(
            ObjectMapper objectMapper,
            @Value("${nexora.http.max-inbound-request-size:2MB}")
            DataSize maxRequestSize
    ) {
        this.objectMapper = objectMapper;
        this.maxRequestBytes = maxRequestSize.toBytes();

        if (maxRequestBytes <= 0 || maxRequestBytes >= Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "Inbound request size must be between 1 byte and Integer.MAX_VALUE - 1 bytes."
            );
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !("POST".equalsIgnoreCase(request.getMethod())
                && "/registry/execute".equals(request.getServletPath()));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        long contentLength = request.getContentLengthLong();

        // Reject immediately when Content-Length already exceeds the limit.
        if (contentLength > maxRequestBytes) {
            writePayloadTooLarge(response, request);
            return;
        }

        // Also enforce the limit for chunked requests without Content-Length.
        byte[] body = request.getInputStream()
                .readNBytes((int) maxRequestBytes + 1);

        if (body.length > maxRequestBytes) {
            writePayloadTooLarge(response, request);
            return;
        }

        filterChain.doFilter(
                new CachedBodyRequestWrapper(request, body),
                response
        );
    }

    private void writePayloadTooLarge(
            HttpServletResponse response,
            HttpServletRequest request
    ) throws IOException {

        response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        ApiErrorResponse error = new ApiErrorResponse(
                Instant.now(),
                HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE,
                "Payload Too Large",
                "Request body exceeds the configured maximum of "
                        + maxRequestBytes + " bytes.",
                request.getRequestURI()
        );

        objectMapper.writeValue(response.getOutputStream(), error);
    }

    private static class CachedBodyRequestWrapper
            extends HttpServletRequestWrapper {

        private final byte[] body;

        CachedBodyRequestWrapper(
                HttpServletRequest request,
                byte[] body
        ) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {

            ByteArrayInputStream inputStream =
                    new ByteArrayInputStream(body);

            return new ServletInputStream() {

                @Override
                public int read() {
                    return inputStream.read();
                }

                @Override
                public boolean isFinished() {
                    return inputStream.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException(
                            "Asynchronous request reading is not supported by this wrapper."
                    );
                }
            };
        }

        @Override
        public BufferedReader getReader() {

            String encoding = getCharacterEncoding();

            if (encoding == null) {
                encoding = "UTF-8";
            }

            try {
                return new BufferedReader(
                        new InputStreamReader(
                                getInputStream(),
                                encoding
                        )
                );
            } catch (java.io.UnsupportedEncodingException ex) {
                throw new IllegalStateException(
                        "Unsupported request encoding.", ex
                );
            }
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }
}
