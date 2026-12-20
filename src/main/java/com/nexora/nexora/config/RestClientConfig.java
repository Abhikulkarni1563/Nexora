
package com.nexora.nexora.config;

import com.nexora.nexora.security.DestinationValidator;
import com.nexora.nexora.security.ValidatingDnsResolver;

import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.SSLConnectionSocketFactory;
import org.apache.hc.client5.http.ssl.SSLConnectionSocketFactoryBuilder;
import org.apache.hc.core5.util.Timeout;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import javax.net.ssl.SSLContext;
import java.time.Duration;

@Configuration
public class RestClientConfig {

    @Bean
    public RestClient restClient(
            ValidatingDnsResolver dnsResolver,
            DestinationValidator destinationValidator,
            @Value("${nexora.http.connect-timeout:3s}") Duration connectTimeout,
            @Value("${nexora.http.response-timeout:10s}") Duration responseTimeout
    ) {
        return createRestClient(
                dnsResolver,
                destinationValidator,
                connectTimeout,
                responseTimeout,
                null
        );
    }

    // Package-visible for transport integration tests.
    public RestClient createRestClient(
            ValidatingDnsResolver dnsResolver,
            DestinationValidator destinationValidator,
            Duration connectTimeout,
            Duration responseTimeout,
            SSLContext sslContext
    ) {

        ConnectionConfig connectionConfig = ConnectionConfig.custom()
                .setConnectTimeout(
                        Timeout.ofMilliseconds(connectTimeout.toMillis())
                )
                .build();

        PoolingHttpClientConnectionManagerBuilder managerBuilder =
                PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(dnsResolver)
                        .setDefaultConnectionConfig(connectionConfig)
                        .setMaxConnTotal(100)
                        .setMaxConnPerRoute(20);

        // Only override TLS context when one is explicitly provided.
        // The default production configuration remains unchanged.
        if (sslContext != null) {

            SSLConnectionSocketFactory sslSocketFactory =
                    SSLConnectionSocketFactoryBuilder.create()
                            .setSslContext(sslContext)
                            .build();

            managerBuilder.setSSLSocketFactory(sslSocketFactory);
        }

        PoolingHttpClientConnectionManager connectionManager =
                managerBuilder.build();

        CloseableHttpClient httpClient = HttpClients.custom()
                .setConnectionManager(connectionManager)
                .disableRedirectHandling()
                .build();

        HttpComponentsClientHttpRequestFactory requestFactory =
                new HttpComponentsClientHttpRequestFactory(httpClient);

        requestFactory.setReadTimeout(responseTimeout);

        return RestClient.builder()
                .requestFactory(requestFactory)
                .requestInterceptor((request, body, execution) -> {
                    destinationValidator.validate(
                            request.getURI().toString()
                    );
                    return execution.execute(request, body);
                })
                .build();
    }
}
