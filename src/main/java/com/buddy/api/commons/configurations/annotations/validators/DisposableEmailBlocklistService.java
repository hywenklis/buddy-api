package com.buddy.api.commons.configurations.annotations.validators;

import com.buddy.api.commons.configurations.properties.DisposableEmailProperties;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Slf4j
@Service
public class DisposableEmailBlocklistService {

    private static final String COMMENT_PREFIX = "#";

    private final DisposableEmailProperties properties;
    private final RestClient restClient;
    private final AtomicReference<Set<String>> blockedDomains = new AtomicReference<>(Set.of());

    public DisposableEmailBlocklistService(final DisposableEmailProperties properties) {
        this.properties = properties;
        final var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(properties.connectTimeoutMs()));
        requestFactory.setReadTimeout(Duration.ofMillis(properties.readTimeoutMs()));
        this.restClient = RestClient.builder()
            .requestFactory(requestFactory)
            .build();
    }

    @Scheduled(
        initialDelay = 0L,
        fixedDelayString = "${buddy.security.disposable-email.refresh-interval-ms:86400000}"
    )
    public void scheduledRefresh() {
        Optional.ofNullable(properties.syncEnabled())
            .filter(Boolean::booleanValue)
            .ifPresent(ignored -> refresh());
    }

    public void refresh() {
        try {
            final String responseBody = restClient.get()
                .uri(properties.blocklistUrl())
                .retrieve()
                .body(String.class);
            Optional.ofNullable(responseBody)
                .map(DisposableEmailBlocklistService::parseDomains)
                .filter(Predicate.not(Set::isEmpty))
                .ifPresent(domains -> {
                    blockedDomains.set(domains);
                    log.info(
                        "Loaded {} disposable email domains from {}",
                        domains.size(),
                        properties.blocklistUrl()
                    );
                });
        } catch (final RestClientException | IllegalArgumentException exception) {
            log.warn(
                "Failed to refresh disposable email blocklist from {}: {}",
                properties.blocklistUrl(),
                exception.getMessage()
            );
        }
    }

    public boolean isBlocked(final String normalizedDomain) {
        return blockedDomains.get().contains(normalizedDomain);
    }

    public void clear() {
        blockedDomains.set(Set.of());
    }

    public int size() {
        return blockedDomains.get().size();
    }

    private static Set<String> parseDomains(final String content) {
        return content.lines()
            .map(String::trim)
            .filter(Predicate.not(String::isEmpty))
            .filter(line -> !line.startsWith(COMMENT_PREFIX))
            .map(line -> line.toLowerCase(Locale.ROOT))
            .collect(Collectors.toUnmodifiableSet());
    }
}
