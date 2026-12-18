package com.buddy.api.integrations.clients.configs.executor;

import com.buddy.api.commons.exceptions.ManagerApiException;
import com.buddy.api.commons.exceptions.RetryableManagerApiException;
import com.buddy.api.commons.exceptions.TransientManagerApiException;
import com.buddy.api.integrations.clients.configs.exceptions.ClientBadRequestException;
import com.buddy.api.integrations.clients.configs.exceptions.ClientUnauthorizedException;
import com.buddy.api.integrations.clients.configs.exceptions.GenericClientException;
import feign.FeignException;
import feign.RetryableException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class ApiClientExecutor {

    public <T> T execute(final String integrationName,
                         final ManagerApiOperation operation,
                         final Supplier<T> action) {
        try {
            return action.get();
        } catch (final ClientUnauthorizedException e) {
            log.warn("Authentication failure in [{}] operation={} status={}",
                integrationName, operation, e.getStatus());
            throw new ManagerApiException(
                "Authentication failed for external service: " + integrationName,
                "integration.credentials",
                HttpStatus.valueOf(e.getStatus()), e
            );
        } catch (final ClientBadRequestException e) {
            log.warn("Invalid request to [{}] operation={} status={}",
                integrationName, operation, e.getStatus());
            throw new ManagerApiException(
                "Invalid request for external service: " + integrationName,
                "integration.request",
                HttpStatus.valueOf(e.getStatus()), e
            );
        } catch (final GenericClientException e) {
            throw classifyHttpFailure(integrationName, operation, e);
        } catch (final FeignException e) {
            throw classifyTransportFailure(integrationName, operation, e);
        }
    }

    private ManagerApiException classifyHttpFailure(final String integrationName,
                                                    final ManagerApiOperation operation,
                                                    final GenericClientException cause) {
        final HttpStatus status = HttpStatus.valueOf(cause.getStatus());
        log.warn("External service failure in [{}] operation={} status={}",
            integrationName, operation, cause.getStatus());
        if (isRetryableStatus(operation, status)) {
            return new RetryableManagerApiException(
                "Transient failure in external service: " + integrationName,
                "integration.transient",
                status,
                cause
            );
        }
        if (status.is5xxServerError()) {
            return new TransientManagerApiException(
                "Transient failure in external service: " + integrationName,
                "integration.transient",
                status,
                cause
            );
        }
        return new ManagerApiException(
            "Error in external service: " + integrationName,
            "integration.error",
            status,
            cause
        );
    }

    private ManagerApiException classifyTransportFailure(final String integrationName,
                                                         final ManagerApiOperation operation,
                                                         final FeignException cause) {
        if (cause.status() > 0) {
            return classifyHttpFailure(
                integrationName,
                operation,
                new GenericClientException(cause.getMessage(), "", cause.status())
            );
        }
        final boolean connectionFailure = hasCause(cause, ConnectException.class)
            || hasCause(cause, UnknownHostException.class)
            || hasCause(cause, NoRouteToHostException.class);
        final boolean timeoutFailure = hasCause(cause, SocketTimeoutException.class);
        final HttpStatus status = timeoutFailure
            ? HttpStatus.GATEWAY_TIMEOUT
            : HttpStatus.SERVICE_UNAVAILABLE;
        log.warn("Transport failure in [{}] operation={} status={} exceptionType={}",
            integrationName, operation, status.value(), cause.getClass().getSimpleName());
        if (connectionFailure
            || operation == ManagerApiOperation.LOGIN
                && (timeoutFailure || cause instanceof RetryableException)) {
            return new RetryableManagerApiException(
                "Transient failure in external service: " + integrationName,
                "integration.transient",
                status,
                cause
            );
        }
        if (timeoutFailure || cause instanceof RetryableException) {
            return new TransientManagerApiException(
                "Transient failure in external service: " + integrationName,
                "integration.transient",
                status,
                cause
            );
        }
        return new TransientManagerApiException(
            "Unexpected error while communicating with external service: " + integrationName,
            "integration.unexpected",
            HttpStatus.INTERNAL_SERVER_ERROR,
            cause
        );
    }

    private boolean isRetryableStatus(final ManagerApiOperation operation,
                                      final HttpStatus status) {
        if (status == HttpStatus.SERVICE_UNAVAILABLE) {
            return true;
        }
        return operation == ManagerApiOperation.LOGIN
            && (status == HttpStatus.BAD_GATEWAY || status == HttpStatus.GATEWAY_TIMEOUT);
    }

    private boolean hasCause(final Throwable throwable,
                             final Class<? extends Throwable> causeType) {
        Throwable current = throwable;
        while (current != null) {
            if (causeType.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
