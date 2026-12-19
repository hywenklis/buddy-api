package com.buddy.api.integrations.clients.configs.executor;

import com.buddy.api.commons.exceptions.ExternalIntegrationException;
import com.buddy.api.integrations.clients.configs.exceptions.ClientBadRequestException;
import com.buddy.api.integrations.clients.configs.exceptions.ClientUnauthorizedException;
import com.buddy.api.integrations.clients.configs.exceptions.GenericClientException;
import com.buddy.api.integrations.clients.configs.resilience.ExternalFailureClassifier;
import com.buddy.api.integrations.clients.configs.resilience.OperationSafety;
import feign.FeignException;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ApiClientExecutor {

    private final ExternalFailureClassifier failureClassifier;

    public <T> T execute(final String integrationName,
                         final OperationSafety safety,
                         final Supplier<T> action) {
        try {
            return action.get();
        } catch (final ClientUnauthorizedException e) {
            throw definitive(integrationName, e.getStatus(),
                "Authentication failed for external service: ", "integration.credentials", e);
        } catch (final ClientBadRequestException e) {
            throw definitive(integrationName, e.getStatus(),
                "Invalid request for external service: ", "integration.request", e);
        } catch (final GenericClientException e) {
            throw failureClassifier.classify(integrationName, safety, e.getStatus(), e);
        } catch (final FeignException e) {
            throw failureClassifier.classify(integrationName, safety, e);
        }
    }

    private ExternalIntegrationException definitive(final String integrationName,
                                                    final int status,
                                                    final String messagePrefix,
                                                    final String field,
                                                    final Throwable cause) {
        log.warn("Definitive external service failure in [{}] status={}",
            integrationName, status);
        return new ExternalIntegrationException(
            messagePrefix + integrationName, field, HttpStatus.valueOf(status), cause);
    }
}
