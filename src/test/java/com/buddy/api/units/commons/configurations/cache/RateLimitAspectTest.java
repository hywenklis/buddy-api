package com.buddy.api.units.commons.configurations.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.buddy.api.commons.configurations.cache.RateLimitUserResolver;
import com.buddy.api.commons.configurations.cache.annotations.RateLimited;
import com.buddy.api.commons.configurations.cache.aspects.RateLimitAspect;
import com.buddy.api.commons.configurations.properties.RateLimitProperties;
import com.buddy.api.commons.exceptions.TooManyRequestsException;
import com.buddy.api.units.UnitTestAbstract;
import com.buddy.api.utils.RandomEmailUtils;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.distributed.proxy.RemoteBucketBuilder;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class RateLimitAspectTest extends UnitTestAbstract {

    private static final int MAX_ATTEMPTS = 5;
    private static final int WINDOW_MINUTES = 1;
    private static final BucketConfiguration EXPECTED_CONFIGURATION = BucketConfiguration.builder()
        .addLimit(Bandwidth.builder()
            .capacity(MAX_ATTEMPTS)
            .refillIntervally(MAX_ATTEMPTS, Duration.ofMinutes(WINDOW_MINUTES))
            .build())
        .build();

    @Mock
    private ProxyManager<byte[]> proxyManager;

    @Mock
    private RemoteBucketBuilder<byte[]> bucketBuilder;

    @Mock
    private BucketProxy bucket;

    @Mock
    private RateLimitProperties rateLimitProperties;

    @Mock
    private RateLimitUserResolver rateLimitUserResolver;

    @InjectMocks
    private RateLimitAspect aspect;

    @Test
    @DisplayName("Should throw when annotated operation exceeds its limit")
    void should_throw_when_limit_exceeded() throws Exception {
        when(proxyManager.builder()).thenReturn(bucketBuilder);
        when(bucketBuilder.build(any(byte[].class), any(Supplier.class))).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(false);

        JoinPoint joinPoint = joinPoint("test@example.com");
        RateLimited annotation = method().getAnnotation(RateLimited.class);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "10.0.0.1, 10.0.0.2");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        assertThatThrownBy(() -> aspect.checkRateLimit(joinPoint, annotation))
            .isInstanceOf(TooManyRequestsException.class);
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("Should accept requests with an invalid email expression")
    void should_accept_invalid_email_expression() throws Exception {
        when(proxyManager.builder()).thenReturn(bucketBuilder);
        when(bucketBuilder.build(any(byte[].class), any(Supplier.class))).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(true);

        RateLimited annotation = methodWithInvalidExpression().getAnnotation(RateLimited.class);
        aspect.checkRateLimit(joinPoint("email@example.com"), annotation);
    }

    @Test
    @DisplayName("Should create bucket configuration from rate limit properties")
    void should_create_bucket_configuration() throws Exception {
        when(proxyManager.builder()).thenReturn(bucketBuilder);
        when(bucketBuilder.build(any(byte[].class), any(Supplier.class))).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(true);
        when(rateLimitProperties.maxAttempts()).thenReturn(4);
        when(rateLimitProperties.windowMinutes()).thenReturn(2);

        aspect.checkRateLimit(joinPoint("email@example.com"),
            method().getAnnotation(RateLimited.class));
        var captor = org.mockito.ArgumentCaptor.forClass(Supplier.class);
        org.mockito.Mockito.verify(bucketBuilder, times(2))
            .build(any(byte[].class), captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(configuration ->
            assertThat((io.github.bucket4j.BucketConfiguration) configuration.get()).isNotNull());
    }

    @Test
    @DisplayName("Should create independent email and IP buckets")
    void should_create_independent_buckets() throws Exception {
        final String email = RandomEmailUtils.generateValidEmail();
        when(proxyManager.builder()).thenReturn(bucketBuilder);
        when(bucketBuilder.build(any(byte[].class), any(Supplier.class))).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(true);

        aspect.checkRateLimit(joinPoint(email),
            method().getAnnotation(RateLimited.class));

        var keyCaptor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(bucketBuilder, times(2)).build(keyCaptor.capture(), any(Supplier.class));

        assertThat(keyCaptor.getAllValues())
            .extracting(key -> new String(key, StandardCharsets.UTF_8))
            .containsExactlyInAnyOrder(
                "buddy-api:rate-limit:count:test:email:" + email,
                "buddy-api:rate-limit:count:test:ip:0.0.0.0"
            );
    }

    @Test
    @DisplayName("Should preserve email-only rate limiting when IP limiting is disabled")
    void should_skip_ip_bucket_when_disabled() throws Exception {
        when(proxyManager.builder()).thenReturn(bucketBuilder);
        when(bucketBuilder.build(any(byte[].class), any(Supplier.class))).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(true);

        aspect.checkRateLimit(joinPoint("email@example.com"),
            methodWithIpDisabled().getAnnotation(RateLimited.class));

        verify(bucketBuilder, times(1)).build(any(byte[].class), any(Supplier.class));
    }

    @Test
    @DisplayName("Should reject requests when the IP bucket is exhausted")
    void should_reject_when_ip_bucket_is_exhausted() throws Exception {
        when(proxyManager.builder()).thenReturn(bucketBuilder);
        when(bucketBuilder.build(any(byte[].class), any(Supplier.class))).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(true, false);

        assertThatThrownBy(() -> aspect.checkRateLimit(joinPoint("email@example.com"),
            method().getAnnotation(RateLimited.class)))
            .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    @DisplayName("Should accept requests when emailSpel is blank without logging errors")
    void should_accept_requests_when_email_spel_is_blank() throws Exception {
        final byte[] ipKey = key("buddy-api:rate-limit:count:test:ip:0.0.0.0");
        allowBuckets(ipKey);

        aspect.checkRateLimit(mock(JoinPoint.class),
            methodWithBlankEmailSpel().getAnnotation(RateLimited.class));

        assertOnlyBucket(ipKey);
    }

    @Test
    @DisplayName("Should key routes without email by the resolved user instead of the IP")
    void should_key_by_resolved_user() throws Exception {
        final String email = RandomEmailUtils.generateValidEmail();
        final byte[] userKey = key("buddy-api:rate-limit:count:test:user:" + email);
        when(rateLimitUserResolver.resolve(RateLimited.UserKey.AUTHENTICATED_USER))
            .thenReturn(Optional.of(email));
        allowBuckets(userKey);

        aspect.checkRateLimit(mock(JoinPoint.class),
            methodWithAuthenticatedUserKey().getAnnotation(RateLimited.class));

        assertOnlyBucket(userKey);
    }

    @Test
    @DisplayName("Should resolve the user from the source declared on the route")
    void should_resolve_user_from_declared_source() throws Exception {
        final String email = RandomEmailUtils.generateValidEmail();
        final byte[] userKey = key("buddy-api:rate-limit:count:test:user:" + email);
        when(rateLimitUserResolver.resolve(RateLimited.UserKey.REFRESH_TOKEN))
            .thenReturn(Optional.of(email));
        allowBuckets(userKey);

        aspect.checkRateLimit(mock(JoinPoint.class),
            methodWithRefreshTokenKey().getAnnotation(RateLimited.class));

        assertOnlyBucket(userKey);
    }

    @Test
    @DisplayName("Should fall back to the IP bucket when no user is resolved")
    void should_key_by_ip_when_no_user_is_resolved() throws Exception {
        final byte[] ipKey = key("buddy-api:rate-limit:count:test:ip:0.0.0.0");
        when(rateLimitUserResolver.resolve(RateLimited.UserKey.AUTHENTICATED_USER))
            .thenReturn(Optional.empty());
        allowBuckets(ipKey);

        aspect.checkRateLimit(mock(JoinPoint.class),
            methodWithAuthenticatedUserKey().getAnnotation(RateLimited.class));

        assertOnlyBucket(ipKey);
    }

    @Test
    @DisplayName("Should use the IP bucket when no other key exists and IP limiting is disabled")
    void should_key_by_ip_when_no_other_key_exists_and_ip_is_disabled() throws Exception {
        final byte[] ipKey = key("buddy-api:rate-limit:count:test:ip:0.0.0.0");
        allowBuckets(ipKey);

        aspect.checkRateLimit(joinPoint(RandomEmailUtils.generateValidEmail()),
            methodWithInvalidExpression().getAnnotation(RateLimited.class));

        assertOnlyBucket(ipKey);
    }

    @Test
    @DisplayName("Should keep email and IP buckets without resolving a user for email routes")
    void should_keep_email_and_ip_buckets_when_email_resolves() throws Exception {
        final String email = RandomEmailUtils.generateValidEmail();
        final byte[] emailKey = key("buddy-api:rate-limit:count:test:email:" + email);
        final byte[] ipKey = key("buddy-api:rate-limit:count:test:ip:0.0.0.0");
        allowBuckets(emailKey, ipKey);

        aspect.checkRateLimit(joinPoint(email),
            methodWithUserKeyAndEmail().getAnnotation(RateLimited.class));

        verify(bucketBuilder).build(eq(emailKey), expectedConfiguration());
        verify(bucketBuilder).build(eq(ipKey), expectedConfiguration());
        verifyNoMoreInteractions(bucketBuilder);
        verifyNoInteractions(rateLimitUserResolver);
    }

    @Test
    @DisplayName("Should reject requests when the user bucket is exhausted")
    void should_reject_when_user_bucket_is_exhausted() throws Exception {
        final String email = RandomEmailUtils.generateValidEmail();
        final byte[] userKey = key("buddy-api:rate-limit:count:test:user:" + email);
        when(rateLimitUserResolver.resolve(RateLimited.UserKey.AUTHENTICATED_USER))
            .thenReturn(Optional.of(email));
        stubRateLimitProperties();
        when(proxyManager.builder()).thenReturn(bucketBuilder);
        when(bucketBuilder.build(eq(userKey), expectedConfiguration())).thenReturn(bucket);
        when(bucket.tryConsume(1)).thenReturn(false);

        assertThatThrownBy(() -> aspect.checkRateLimit(mock(JoinPoint.class),
            methodWithAuthenticatedUserKey().getAnnotation(RateLimited.class)))
            .isInstanceOf(TooManyRequestsException.class);
    }

    private void allowBuckets(final byte[]... keys) {
        stubRateLimitProperties();
        when(proxyManager.builder()).thenReturn(bucketBuilder);
        for (byte[] bucketKey : keys) {
            when(bucketBuilder.build(eq(bucketKey), expectedConfiguration())).thenReturn(bucket);
        }
        when(bucket.tryConsume(1)).thenReturn(true);
    }

    private void stubRateLimitProperties() {
        when(rateLimitProperties.maxAttempts()).thenReturn(MAX_ATTEMPTS);
        when(rateLimitProperties.windowMinutes()).thenReturn(WINDOW_MINUTES);
    }

    private void assertOnlyBucket(final byte[] bucketKey) {
        verify(bucketBuilder).build(eq(bucketKey), expectedConfiguration());
        verifyNoMoreInteractions(bucketBuilder);
    }

    private Supplier<BucketConfiguration> expectedConfiguration() {
        return argThat(configuration -> EXPECTED_CONFIGURATION.equals(configuration.get()));
    }

    private byte[] key(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private JoinPoint joinPoint(final String email) throws Exception {
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getParameterNames()).thenReturn(new String[] {"email"});
        JoinPoint joinPoint = mock(JoinPoint.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getArgs()).thenReturn(new Object[] {email});
        return joinPoint;
    }

    private Method method() throws Exception {
        return Fixture.class.getDeclaredMethod("limited", String.class);
    }

    private Method methodWithInvalidExpression() throws Exception {
        return Fixture.class.getDeclaredMethod("invalid", String.class);
    }

    private Method methodWithIpDisabled() throws Exception {
        return Fixture.class.getDeclaredMethod("emailOnly", String.class);
    }

    private Method methodWithBlankEmailSpel() throws Exception {
        return Fixture.class.getDeclaredMethod("ipOnly", String.class);
    }

    private Method methodWithAuthenticatedUserKey() throws Exception {
        return Fixture.class.getDeclaredMethod("authenticatedUser", String.class);
    }

    private Method methodWithRefreshTokenKey() throws Exception {
        return Fixture.class.getDeclaredMethod("refreshToken", String.class);
    }

    private Method methodWithUserKeyAndEmail() throws Exception {
        return Fixture.class.getDeclaredMethod("authenticatedUserWithEmail", String.class);
    }

    static class Fixture {
        @RateLimited(operation = "test", emailSpel = "#email", useIp = true)
        void limited(final String email) {
        }

        @RateLimited(operation = "test", emailSpel = "#[", useIp = false)
        void invalid(final String email) {
        }

        @RateLimited(operation = "test", emailSpel = "#email", useIp = false)
        void emailOnly(final String email) {
        }

        @RateLimited(operation = "test", emailSpel = "", useIp = true)
        void ipOnly(final String email) {
        }

        @RateLimited(operation = "test", userKey = RateLimited.UserKey.AUTHENTICATED_USER)
        void authenticatedUser(final String email) {
        }

        @RateLimited(operation = "test", userKey = RateLimited.UserKey.REFRESH_TOKEN)
        void refreshToken(final String email) {
        }

        @RateLimited(operation = "test", emailSpel = "#email",
            userKey = RateLimited.UserKey.AUTHENTICATED_USER)
        void authenticatedUserWithEmail(final String email) {
        }
    }
}
