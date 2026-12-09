package com.scaler.productcatalogservice.clients;

import com.scaler.productcatalogservice.dtos.AuthUserDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

@Component
public class AuthClient {
    private final RestClient restClient;

    public AuthClient(RestClient.Builder builder, @Value("${auth.service.url}") String authServiceUrl) {
        this.restClient = builder.baseUrl(authServiceUrl).build();
    }
    @Retryable(includes = HttpServerErrorException.class, maxRetries = 5l, delay = 200, multiplier = 2, jitter = 100)
    public AuthUserDto getAuthUserDto(String authorizationHeader) {
        return this.restClient.get()
                .uri("/auth/validate")
                .header("Authorization", authorizationHeader)
                .retrieve()
                .body(AuthUserDto.class);
    }
}

// 1st retry after 200, 2nd retry is after delay*multiplier (400), 3rd retry after 800 seconds

// 0.7 -> 0.7 * 0.7 * 0.7 * 0.7 -> 0.24

// Break till 10:32  PM