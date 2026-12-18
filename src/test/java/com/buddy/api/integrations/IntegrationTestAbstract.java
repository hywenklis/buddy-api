package com.buddy.api.integrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.buddy.api.commons.configurations.security.jwt.JwtUtil;
import com.buddy.api.components.AccountComponent;
import com.buddy.api.components.PetComponent;
import com.buddy.api.components.ProfileComponent;
import com.buddy.api.components.ShelterComponent;
import com.buddy.api.components.TermsComponent;
import com.buddy.api.domains.account.repositories.AccountRepository;
import com.buddy.api.domains.adoption.repositories.AdoptionRequestRepository;
import com.buddy.api.domains.audit.repositories.SecurityAuditEventRepository;
import com.buddy.api.domains.pet.repositories.PetImageRepository;
import com.buddy.api.domains.pet.repositories.PetRepository;
import com.buddy.api.domains.profile.repositories.ProfileRepository;
import com.buddy.api.domains.shelter.entities.ShelterEntity;
import com.buddy.api.domains.terms.repositories.TermsAcceptanceRepository;
import com.buddy.api.domains.terms.repositories.TermsVersionRepository;
import com.buddy.api.integrations.configs.TestContainersConfig;
import com.github.tomakehurst.wiremock.WireMockServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import com.github.tomakehurst.wiremock.http.RequestMethod;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.AutoConfigureJson;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.InjectWireMock;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@AutoConfigureJson
@EnableWireMock({@ConfigureWireMock(port = 0, filesUnderClasspath = "")})
@Import(TestContainersConfig.class)
@TestPropertySource(properties = {
    "buddy.security.cors.allowed-origins=http://localhost:3000,https://buddyclient.vercel.app,"
        + "550e8400-e29b-41d4-a716-446655440000"
})
@Isolated
public abstract class IntegrationTestAbstract {

    @Autowired
    protected CacheManager cacheManager;

    @Autowired(required = false)
    protected CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired(required = false)
    protected Flyway flyway;

    @Autowired
    protected MockMvc mockMvc;

    @InjectWireMock
    protected WireMockServer wireMockServer;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected AccountComponent accountComponent;

    @Autowired
    protected ShelterComponent shelterComponent;

    @Autowired
    protected PetComponent petComponent;

    @Autowired
    protected ProfileComponent profileComponent;

    @Autowired
    protected ProfileRepository profileRepository;

    @Autowired
    protected AccountRepository accountRepository;

    @Autowired
    protected PetRepository petRepository;

    @Autowired
    protected com.buddy.api.domains.pet.repositories.PetV2Repository petV2Repository;

    @Autowired
    protected PetImageRepository petImageRepository;

    @Autowired
    protected AdoptionRequestRepository adoptionRequestRepository;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @Autowired
    protected JwtUtil jwtUtil;

    @Autowired
    protected RedisTemplate<String, String> redisTemplate;

    @Autowired
    protected TermsVersionRepository termsVersionRepository;

    @Autowired
    protected TermsAcceptanceRepository termsAcceptanceRepository;

    @Autowired
    protected TermsComponent termsComponent;

    @Autowired
    protected SecurityAuditEventRepository securityAuditEventRepository;

    protected static final String TERMS_BASE_URL = "/v1/terms";
    protected static final String PET_BASE_URL = "/v1/pets";
    protected static final String EMBEDDED_PET_RESPONSES = "$._embedded.pets";
    protected static final String AUTH_URL = "/v1/auth/login";
    protected static final String REFRESH_URL = "/v1/auth/refresh";
    protected static final String ACCESS_TOKEN_NAME = "access_token";
    protected static final String REFRESH_TOKEN_NAME = "refresh_token";
    protected static final String ORIGIN = "Origin";
    protected static final String CREDENTIALS_NAME = "credentials";
    protected static final String VERIFICATION_URL = "/v1/accounts/verifications";
    protected static final String MANAGER_NOTIFICATION_API_URL = "/manager/v1/gateway";
    protected static final String MANAGER_API_URL = "/manager/v1/auth/login";
    protected static final String PATH_EMAIL_VERIFICATION_REQUEST = "/request";
    protected static final String PATH_EMAIL_VERIFICATION_CONFIRM = "/confirm";
    protected static final String BEARER = "Bearer ";
    protected static final String EMAIL = "email";
    protected static final String AUTHORIZATION = "Authorization";

    private static final long WIREMOCK_TIMEOUT_SECONDS = 5L;
    private static final long WIREMOCK_POLL_INTERVAL_MS = 100L;

    protected ShelterEntity shelter;

    protected void clearRepositories() {
        securityAuditEventRepository.deleteAll();
        termsAcceptanceRepository.deleteAll();
        termsVersionRepository.deleteAll();
        petImageRepository.deleteAll();
        adoptionRequestRepository.deleteAll();
        petRepository.deleteAll();
    }

    @BeforeEach
    void init() {
        clearRepositories();

        redisTemplate.execute((RedisConnection connection) -> {
            connection.serverCommands().flushDb();
            return "OK";
        });

        if (wireMockServer != null) {
            wireMockServer.resetAll();
        }

        if (circuitBreakerRegistry != null) {
            circuitBreakerRegistry.circuitBreaker("managerApi").reset();
        }
    }

    protected void waitUntilNotificationEmailSucceeds(final int expectedCount) {
        waitUntilNotificationEmailMatchesWithStatus(expectedCount, HttpStatus.OK.value());
    }

    protected void waitUntilNotificationEmailMatchesWithStatus(
        final int expectedCount,
        final int expectedStatus
    ) {
        await()
            .atMost(WIREMOCK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .pollInterval(WIREMOCK_POLL_INTERVAL_MS, TimeUnit.MILLISECONDS)
            .untilAsserted(() -> {
                final List<ServeEvent> events = wireMockServer.getServeEvents().getRequests()
                    .stream()
                    .filter(event ->
                        MANAGER_NOTIFICATION_API_URL.equals(event.getRequest().getUrl())
                            && RequestMethod.POST.equals(event.getRequest().getMethod())
                    )
                    .toList();
                assertThat(events)
                    .hasSize(expectedCount)
                    .allSatisfy(event -> {
                        assertThat(event.getWasMatched()).isTrue();
                        assertThat(event.getResponse().getStatus()).isEqualTo(expectedStatus);
                    });
            });
    }
}
