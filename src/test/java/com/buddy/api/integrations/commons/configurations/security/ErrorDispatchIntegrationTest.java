package com.buddy.api.integrations.commons.configurations.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.WWW_AUTHENTICATE;

import com.buddy.api.integrations.IntegrationTestAbstract;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;

@DisplayName("Container error dispatch over real HTTP")
class ErrorDispatchIntegrationTest extends IntegrationTestAbstract {

    private static final String CONTEXT_PATH = "/api";
    private static final String FIREWALL_REJECTED_PATH = "/v1/pets/%2e%2e/x";
    private static final String ERROR_PATH = "/error";

    @LocalServerPort
    private int port;

    @Test
    @DisplayName("Should keep the 400 of a firewall rejected path instead of answering 401")
    void should_keep_bad_request_of_firewall_rejected_path() throws Exception {
        final var response = send(FIREWALL_REJECTED_PATH);

        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    @DisplayName("Should return 401 for a direct request to the error path without a token")
    void should_return_unauthorized_for_direct_error_request() throws Exception {
        final var response = send(ERROR_PATH);

        assertThat(response.statusCode()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(response.headers().firstValue(WWW_AUTHENTICATE)).hasValue("Bearer");
    }

    private HttpResponse<String> send(final String path)
        throws IOException, InterruptedException {
        final var request = HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + CONTEXT_PATH + path))
            .GET()
            .build();
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }
}
