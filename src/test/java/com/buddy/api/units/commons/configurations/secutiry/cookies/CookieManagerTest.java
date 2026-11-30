package com.buddy.api.units.commons.configurations.secutiry.cookies;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.buddy.api.commons.configurations.security.cookies.CookieFactory;
import com.buddy.api.commons.configurations.security.cookies.CookieManager;
import com.buddy.api.units.UnitTestAbstract;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.springframework.mock.web.MockHttpServletRequest;

class CookieManagerTest extends UnitTestAbstract {

    @Mock
    private CookieFactory cookieFactory;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @InjectMocks
    private CookieManager cookieManager;

    @Test
    @DisplayName("Should add authentication cookies on handleCookies")
    void handleCookies_addsAuthCookies() {
        cookieManager.handleCookies(request, response, ACCESS_TOKEN, REFRESH_TOKEN);

        verify(cookieFactory).addAuthCookies(response, ACCESS_TOKEN, REFRESH_TOKEN);
        verifyNoMoreInteractions(cookieFactory);
    }

    @Test
    @DisplayName("Should write deferred cookies only once, when they are flushed")
    void deferCookies_writesOnlyWhenFlushed() {
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();

        cookieManager.deferCookies(servletRequest, ACCESS_TOKEN, REFRESH_TOKEN);
        verify(cookieFactory, never()).addAuthCookies(any(), any(), any());

        cookieManager.writeDeferredCookies(servletRequest, response);
        cookieManager.writeDeferredCookies(servletRequest, response);

        verify(cookieFactory).addAuthCookies(response, ACCESS_TOKEN, REFRESH_TOKEN);
        verifyNoMoreInteractions(cookieFactory);
        assertThat(servletRequest.getAttributeNames().hasMoreElements()).isFalse();
    }

    @Test
    @DisplayName("Should write no cookies when none were deferred")
    void writeDeferredCookies_withoutPending_writesNothing() {
        cookieManager.writeDeferredCookies(new MockHttpServletRequest(), response);

        verifyNoInteractions(cookieFactory);
    }

    @Test
    @DisplayName("Should clear authentication cookies on clearCookies")
    void clearCookies_invalidatesAuthCookies() {
        cookieManager.clearCookies(response);

        verify(cookieFactory).invalidateAuthCookies(response);
        verifyNoMoreInteractions(cookieFactory);
    }
}

