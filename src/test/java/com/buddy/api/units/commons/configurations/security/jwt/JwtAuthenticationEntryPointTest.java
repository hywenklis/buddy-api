package com.buddy.api.units.commons.configurations.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.buddy.api.commons.configurations.security.jwt.JwtAuthenticationEntryPoint;
import com.buddy.api.commons.exceptions.AuthenticationException;
import com.buddy.api.units.UnitTestAbstract;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.web.servlet.HandlerExceptionResolver;

class JwtAuthenticationEntryPointTest extends UnitTestAbstract {

    @Mock
    private HandlerExceptionResolver handlerExceptionResolver;

    @InjectMocks
    private JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

    @Captor
    private ArgumentCaptor<Exception> exceptionCaptor;

    @Test
    @DisplayName("Should send the Bearer challenge and resolve a 401 access token exception")
    void should_send_bearer_challenge_and_resolve_access_token_exception() {
        final var request = new MockHttpServletRequest();
        final var response = new MockHttpServletResponse();

        jwtAuthenticationEntryPoint.commence(
            request,
            response,
            new InsufficientAuthenticationException("Full authentication is required")
        );

        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Bearer");
        verify(handlerExceptionResolver).resolveException(
            same(request),
            same(response),
            eq(null),
            exceptionCaptor.capture()
        );
        verifyNoMoreInteractions(handlerExceptionResolver);
        assertThat(exceptionCaptor.getValue())
            .isExactlyInstanceOf(AuthenticationException.class)
            .hasMessage("Access token is missing, invalid or expired")
            .hasFieldOrPropertyWithValue("fieldName", "access-token")
            .hasFieldOrPropertyWithValue("httpStatus", HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("Should preset the JSON content type before resolving the exception")
    void should_preset_json_content_type() {
        final var response = new MockHttpServletResponse();

        jwtAuthenticationEntryPoint.commence(
            new MockHttpServletRequest(),
            response,
            new InsufficientAuthenticationException("Full authentication is required")
        );

        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
    }

    @Test
    @DisplayName("Should keep the 401 status when the exception resolver does not handle it")
    void should_keep_unauthorized_status_when_resolver_does_not_handle_it() {
        final var request = new MockHttpServletRequest();
        final var response = new MockHttpServletResponse();

        jwtAuthenticationEntryPoint.commence(
            request,
            response,
            new InsufficientAuthenticationException("Full authentication is required")
        );

        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }
}
