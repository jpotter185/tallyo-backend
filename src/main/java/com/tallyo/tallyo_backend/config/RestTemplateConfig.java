package com.tallyo.tallyo_backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.List;

@Configuration
public class RestTemplateConfig {
    // ESPN's edge (Akamai) 403s the default Java HTTP client User-Agent (and a
    // spoofed browser one, and Wget's, and Postman's) but consistently lets
    // curl's own UA through, verified directly against the live endpoint.
    private static final String ESPN_USER_AGENT = "curl/8.7.1";

    @Bean
    @Primary
    public RestTemplate restTemplate() {
        return espnRestTemplate(Duration.ofSeconds(5), Duration.ofSeconds(10));
    }

    // The live scores wait for the odds, so give up on them sooner.
    @Bean
    public RestTemplate liveOddsRestTemplate() {
        return espnRestTemplate(Duration.ofSeconds(2), Duration.ofSeconds(4));
    }

    private static RestTemplate espnRestTemplate(Duration connectTimeout, Duration readTimeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(connectTimeout);
        requestFactory.setReadTimeout(readTimeout);
        RestTemplate restTemplate = new RestTemplate(requestFactory);
        restTemplate.setInterceptors(List.of((request, body, execution) -> {
            request.getHeaders().set("User-Agent", ESPN_USER_AGENT);
            return execution.execute(request, body);
        }, new GzipInterceptor()));
        return restTemplate;
    }
}
