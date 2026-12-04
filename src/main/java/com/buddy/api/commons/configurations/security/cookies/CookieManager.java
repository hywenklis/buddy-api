package com.buddy.api.commons.configurations.security.cookies;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class CookieManager {

    private static final String PENDING_COOKIES_ATTRIBUTE =
        CookieManager.class.getName() + ".PENDING_COOKIES";

    private final CookieFactory cookieFactory;

    public void handleCookies(
        final HttpServletRequest request,
        final HttpServletResponse response,
        final String accessToken,
        final String refreshToken
    ) {
        log.info("Adding authentication cookies for client response");
        cookieFactory.addAuthCookies(response, accessToken, refreshToken);
    }

    public void deferCookies(
        final HttpServletRequest request,
        final String accessToken,
        final String refreshToken
    ) {
        request.setAttribute(PENDING_COOKIES_ATTRIBUTE, new CookieData(accessToken, refreshToken));
    }

    public void writeDeferredCookies(
        final HttpServletRequest request,
        final HttpServletResponse response
    ) {
        if (request.getAttribute(PENDING_COOKIES_ATTRIBUTE) instanceof CookieData cookies) {
            request.removeAttribute(PENDING_COOKIES_ATTRIBUTE);
            handleCookies(request, response, cookies.accessToken(), cookies.refreshToken());
        }
    }

    public void clearCookies(final HttpServletResponse response) {
        log.info("Clearing authentication cookies");
        cookieFactory.invalidateAuthCookies(response);
    }
}

