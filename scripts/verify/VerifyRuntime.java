import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class VerifyRuntime {

    private static final Pattern UUID_FIELD_PATTERN = Pattern.compile(
        "\"id\"\\s*:\\s*\"([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\""
    );
    private static final Pattern WIREMOCK_POSITIVE_COUNT = Pattern.compile("\"count\"\\s*:\\s*[1-9]\\d*");
    private static final Pattern ACCESS_TOKEN_ERROR_FIELD_PATTERN = Pattern.compile(
        "\"errors\"\\s*:\\s*\\[[^\\]]*\"field\"\\s*:\\s*\"access-token\""
    );
    private static final String SEED_TEST_USER_ACCOUNT_ID = "5eed0000-0000-4000-8000-000000000003";
    private static final Pattern TEST_USER_ACCOUNT_ID_PATTERN = Pattern.compile(
        "\"accountId\"\\s*:\\s*\"" + Pattern.quote(SEED_TEST_USER_ACCOUNT_ID) + "\"",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern TEST_USER_EMAIL_PATTERN = Pattern.compile(
        "\"email\"\\s*:\\s*\"test_user@example\\.com\""
    );
    private static final Pattern IS_VERIFIED_TRUE_PATTERN = Pattern.compile(
        "\"isVerified\"\\s*:\\s*true\\b"
    );
    private static final Pattern PROFILES_ARRAY_PATTERN = Pattern.compile(
        "\"profiles\"\\s*:\\s*\\["
    );
    private static final String DEFAULT_BASE_URL = "http://localhost:8080/api";
    private static final String DEFAULT_WIREMOCK_URL = "http://localhost:8089";
    private static final Path DEFAULT_EVIDENCE_PATH = Path.of("build", "verification", "evidence.md");
    private static final String ALLOWED_ORIGIN = "http://localhost:3000";
    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    private final HttpClient client;
    private final String baseUrl;
    private final String wiremockUrl;
    private final List<CheckResult> results = new ArrayList<>();

    private VerifyRuntime(final String baseUrl, final String wiremockUrl) {
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.wiremockUrl = trimTrailingSlash(wiremockUrl);
        this.client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    }

    public static void main(final String[] args) throws Exception {
        String command = "all";
        String baseUrl = DEFAULT_BASE_URL;
        String wiremockUrl = DEFAULT_WIREMOCK_URL;
        Path evidencePath = DEFAULT_EVIDENCE_PATH;

        for (int i = 0; i < args.length; i++) {
            final String arg = args[i];
            switch (arg) {
                case "--base-url" -> baseUrl = requireValue(args, ++i, "--base-url");
                case "--wiremock-url" -> wiremockUrl = requireValue(args, ++i, "--wiremock-url");
                case "--evidence" -> evidencePath = Path.of(requireValue(args, ++i, "--evidence"));
                default -> {
                    if (arg.startsWith("-")) {
                        throw new IllegalArgumentException("Flag desconhecida: " + arg);
                    }
                    command = arg.toLowerCase(Locale.ROOT);
                }
            }
        }

        final VerifyRuntime runner = new VerifyRuntime(baseUrl, wiremockUrl);
        runner.execute(command);
        runner.writeEvidence(command, evidencePath);
        runner.printSummary(evidencePath);

        final boolean anyFailed = runner.results.stream().anyMatch(result -> !result.passed());
        System.exit(anyFailed ? 1 : 0);
    }

    private static String requireValue(final String[] args, final int index, final String flag) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Valor ausente para " + flag);
        }
        return args[index];
    }

    private static String trimTrailingSlash(final String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private void execute(final String command) {
        switch (command) {
            case "doctor" -> runDoctor();
            case "auth" -> runAuth();
            case "accounts" -> runAccounts();
            case "pets" -> runPets();
            case "terms" -> runTerms();
            case "all" -> {
                runDoctor();
                runAuth();
                runAccounts();
                runPets();
                runTerms();
            }
            default -> throw new IllegalArgumentException(
                "Comando invalido: '" + command + "'. Use: doctor | auth | accounts | pets | terms | all"
            );
        }
    }

    private void runDoctor() {
        check("doctor:actuator-health", "GET", baseUrl + "/actuator/health", "200 + UP", () -> {
            final ResponseBox res = send("GET", baseUrl + "/actuator/health", null, Map.of());
            final boolean ok = res.status == 200 && res.body.contains("\"UP\"");
            return CheckOutcome.of(ok, res.status, "body contains UP=" + res.body.contains("\"UP\""));
        });

        check("doctor:openapi-cookieAuth", "GET", baseUrl + "/v3/api-docs", "200 + cookieAuth", () -> {
            final ResponseBox res = send("GET", baseUrl + "/v3/api-docs", null, Map.of());
            final boolean ok = res.status == 200 && res.body.contains("\"cookieAuth\"");
            return CheckOutcome.of(ok, res.status, "contains cookieAuth=" + res.body.contains("\"cookieAuth\""));
        });

        check("doctor:wiremock-mappings", "GET", wiremockUrl + "/__admin/mappings", "200 + /v1/gateway", () -> {
            final ResponseBox res = send("GET", wiremockUrl + "/__admin/mappings", null, Map.of());
            final boolean ok = res.status == 200 && res.body.contains("/v1/gateway");
            return CheckOutcome.of(ok, res.status, "contains /v1/gateway=" + res.body.contains("/v1/gateway"));
        });

        check("doctor:seeded-pets", "GET", baseUrl + "/v2/pets", "200 + >=1 pet UUID", () -> {
            final ResponseBox res = send("GET", baseUrl + "/v2/pets", null, Map.of());
            final Optional<String> firstId = extractFirstUuid(res.body);
            final boolean ok = res.status == 200 && firstId.isPresent();
            return CheckOutcome.of(ok, res.status, "firstPetId=" + firstId.orElse("none"));
        });
    }

    private void runAuth() {
        check("auth:cors-allowed-origin", "GET", baseUrl + "/v2/pets", "200 + ACAO=" + ALLOWED_ORIGIN, () -> {
            final ResponseBox res = send("GET", baseUrl + "/v2/pets", null, Map.of("Origin", ALLOWED_ORIGIN));
            final String acao = res.firstHeader("access-control-allow-origin").orElse("");
            final boolean ok = res.status == 200 && ALLOWED_ORIGIN.equals(acao);
            return CheckOutcome.of(ok, res.status, "ACAO=" + (acao.isEmpty() ? "<absent>" : acao));
        });

        check("auth:me-unauthenticated", "GET", baseUrl + "/v1/auth/me", "401 + errors[].field=access-token", () -> {
            final ResponseBox res = send("GET", baseUrl + "/v1/auth/me", null, Map.of());
            final boolean hasErrorField = ACCESS_TOKEN_ERROR_FIELD_PATTERN.matcher(res.body).find();
            final boolean ok = res.status == 401 && hasErrorField;
            return CheckOutcome.of(ok, res.status, "hasAccessTokenErrorField=" + hasErrorField);
        });

        final CookieSession session = new CookieSession();

        check("auth:login-cookie-only", "POST", baseUrl + "/v1/auth/login", "200 + HttpOnly cookies, no body tokens", () -> {
            final String payload = "{\"email\":\"test_user@example.com\",\"password\":\"Buddy@123\"}";
            final ResponseBox res = postJson(baseUrl + "/v1/auth/login", payload, null);
            final boolean hasProfiles = res.body.contains("\"profiles\"");
            final boolean leaksTokens = res.body.contains("accessToken") || res.body.contains("refreshToken");
            final List<String> setCookies = res.headers("set-cookie");
            session.capture(setCookies);
            final boolean hasHttpOnly = hasCookieWithAttribute(setCookies, "access_token", "httponly")
                && hasCookieWithAttribute(setCookies, "refresh_token", "httponly");
            final boolean ok = res.status == 200 && hasProfiles && !leaksTokens
                && session.has("access_token") && session.has("refresh_token") && hasHttpOnly;
            return CheckOutcome.of(
                ok,
                res.status,
                "profiles=" + hasProfiles + ", leaksBodyTokens=" + leaksTokens + ", httpOnlyCookies=" + hasHttpOnly
            );
        });

        check("auth:me-authenticated", "GET", baseUrl + "/v1/auth/me", "200 + seeded accountId/email/isVerified=true/profiles", () -> {
            final String cookieHeader = "access_token=" + session.get("access_token");
            final ResponseBox res = send("GET", baseUrl + "/v1/auth/me", null, Map.of("Cookie", cookieHeader));
            final boolean hasSeededAccountId = TEST_USER_ACCOUNT_ID_PATTERN.matcher(res.body).find();
            final boolean hasEmail = TEST_USER_EMAIL_PATTERN.matcher(res.body).find();
            final boolean hasIsVerifiedTrue = IS_VERIFIED_TRUE_PATTERN.matcher(res.body).find();
            final boolean hasProfilesArray = PROFILES_ARRAY_PATTERN.matcher(res.body).find();
            final boolean ok = res.status == 200
                && hasSeededAccountId
                && hasEmail
                && hasIsVerifiedTrue
                && hasProfilesArray;
            return CheckOutcome.of(
                ok,
                res.status,
                "accountIdMatched=" + hasSeededAccountId
                    + ", emailMatched=" + hasEmail
                    + ", isVerifiedTrue=" + hasIsVerifiedTrue
                    + ", hasProfilesArray=" + hasProfilesArray
            );
        });

        final String[] revokedTokenHolder = new String[1];

        check("auth:refresh-204-rotates-cookies", "POST", baseUrl + "/v1/auth/refresh", "204 + empty body + rotated cookies", () -> {
            final String previousRefresh = session.get("refresh_token");
            final String cookieHeader = "refresh_token=" + previousRefresh;
            final ResponseBox res = postJson(baseUrl + "/v1/auth/refresh", "", cookieHeader);
            final List<String> setCookies = res.headers("set-cookie");
            final CookieSession refreshedCookies = new CookieSession();
            refreshedCookies.capture(setCookies);
            final boolean hasHttpOnly = hasCookieWithAttribute(setCookies, "access_token", "httponly")
                && hasCookieWithAttribute(setCookies, "refresh_token", "httponly");
            final boolean hasNewPair = refreshedCookies.has("access_token")
                && refreshedCookies.has("refresh_token");
            final String nextRefresh = refreshedCookies.get("refresh_token");
            final boolean rotated = hasNewPair
                && hasHttpOnly
                && !nextRefresh.equals(previousRefresh);
            if (hasNewPair) {
                session.capture(setCookies);
            }
            revokedTokenHolder[0] = nextRefresh;
            final boolean emptyBody = res.body.isBlank();
            final boolean ok = res.status == 204 && emptyBody && rotated;
            return CheckOutcome.of(ok, res.status, "emptyBody=" + emptyBody + ", rotatedCookies=" + rotated);
        });

        check("auth:logout-clears-cookies", "POST", baseUrl + "/v1/auth/logout", "204 + expired cookies", () -> {
            final ResponseBox res = postJson(baseUrl + "/v1/auth/logout", "", session.toCookieHeader());
            final List<String> setCookies = res.headers("set-cookie");
            final boolean expired = hasExpiredCookie(setCookies, "access_token")
                && hasExpiredCookie(setCookies, "refresh_token");
            final boolean ok = res.status == 204 && expired;
            return CheckOutcome.of(
                ok,
                res.status,
                "expiredCookies=" + expired
                    + (expired ? "" : ", setCookies=" + sanitizeSetCookies(setCookies))
            );
        });

        final String rotatedRefreshBeforeLogout = revokedTokenHolder[0];
        check("auth:revoked-refresh-rejected", "POST", baseUrl + "/v1/auth/refresh", "401 via Redis blocklist", () -> {
            final String cookieHeader = rotatedRefreshBeforeLogout == null || rotatedRefreshBeforeLogout.isBlank()
                ? ""
                : "refresh_token=" + rotatedRefreshBeforeLogout;
            final ResponseBox res = postJson(baseUrl + "/v1/auth/refresh", "", cookieHeader);
            final boolean ok = res.status == 401;
            return CheckOutcome.of(ok, res.status, "redisBlocklistRejected=" + ok);
        });
    }

    private void runAccounts() {
        final long ts = Instant.now().toEpochMilli();

        check("accounts:reject-without-terms-consent", "POST", baseUrl + "/v1/accounts/register", "400", () -> {
            final String payload = String.format(
                "{\"email\":\"verify-no-terms+%d@example.com\",\"password\":\"Buddy@123\",\"phoneNumber\":\"82999990000\",\"termsOfUserConsent\":false}",
                ts
            );
            final ResponseBox res = postJson(baseUrl + "/v1/accounts/register", payload, null);
            return CheckOutcome.of(res.status == 400, res.status, "rejectedWithoutConsent=" + (res.status == 400));
        });

        check("accounts:register-and-wiremock-email", "POST", baseUrl + "/v1/accounts/register", "201 + WireMock /v1/gateway", () -> {
            final ResponseBox reset = send("DELETE", wiremockUrl + "/__admin/requests", null, Map.of());
            if (reset.status != 200) {
                return CheckOutcome.of(false, reset.status, "falha ao limpar journal WireMock");
            }
            final String email = String.format("verify+%d@example.com", ts);
            final String payload = String.format(
                "{\"email\":\"%s\",\"password\":\"Buddy@123\",\"phoneNumber\":\"82999990000\",\"termsOfUserConsent\":true}",
                email
            );
            final ResponseBox register = postJson(baseUrl + "/v1/accounts/register", payload, null);
            if (register.status != 201) {
                return CheckOutcome.of(false, register.status, "registro falhou para " + email);
            }
            final boolean delivered = waitForWireMockGateway(email);
            return CheckOutcome.of(delivered, register.status, "email=" + email + ", wiremockGatewayCaptured=" + delivered);
        });
    }

    private void runPets() {
        final String[] firstPetId = new String[1];

        check("pets:v2-public-list", "GET", baseUrl + "/v2/pets", "200 + UUID present", () -> {
            final ResponseBox res = send("GET", baseUrl + "/v2/pets", null, Map.of());
            final Optional<String> id = extractFirstUuid(res.body);
            firstPetId[0] = id.orElse("");
            return CheckOutcome.of(res.status == 200 && id.isPresent(), res.status, "petId=" + firstPetId[0]);
        });

        check("pets:v2-get-by-id", "GET", baseUrl + "/v2/pets/{id}", "200 + matching UUID", () -> {
            if (firstPetId[0].isEmpty()) {
                return CheckOutcome.of(false, 0, "nenhum petId encontrado na listagem");
            }
            final ResponseBox res = send("GET", baseUrl + "/v2/pets/" + firstPetId[0], null, Map.of());
            final boolean matches = res.status == 200 && res.body.contains(firstPetId[0]);
            return CheckOutcome.of(matches, res.status, "matchedId=" + matches);
        });

        final CookieSession[] sessionHolder = new CookieSession[1];
        check("pets:v2-create-forbidden-for-user-role", "POST", baseUrl + "/v2/pets/register", "403", () -> {
            final CookieSession session = loginAs("test_user@example.com", "Buddy@123");
            if (!session.has("access_token")) {
                return CheckOutcome.of(false, 401, "falha ao autenticar test_user");
            }
            sessionHolder[0] = session;
            final String payload = "{\"name\":\"ThorRuntime\",\"species\":\"DOG\",\"gender\":\"MALE\"}";
            final ResponseBox res = postJson(baseUrl + "/v2/pets/register", payload, session.toCookieHeader());
            return CheckOutcome.of(res.status == 403, res.status, "rbacEnforced=" + (res.status == 403));
        });
        if (sessionHolder[0] != null) {
            verifyLogout("pets:logout-cleanup", sessionHolder[0]);
        }
    }

    private void runTerms() {
        check("terms:create-requires-admin-auth", "POST", baseUrl + "/v1/terms", "401 or 403", () -> {
            final String payload = "{\"versionTag\":\"unauth-test\",\"content\":\"Test\",\"isActive\":false}";
            final ResponseBox res = postJson(baseUrl + "/v1/terms", payload, null);
            final boolean ok = res.status == 401 || res.status == 403;
            return CheckOutcome.of(ok, res.status, "unauthenticatedBlocked=" + ok);
        });

        final CookieSession[] adminSessionHolder = new CookieSession[1];
        check("terms:active-lookup-or-admin-provision", "GET", baseUrl + "/v1/terms/active", "200", () -> {
            final ResponseBox initial = send("GET", baseUrl + "/v1/terms/active", null, Map.of());
            if (initial.status == 200 && initial.body.contains("\"versionTag\"")) {
                return CheckOutcome.of(true, initial.status, "alreadyActive=true");
            }
            if (initial.status != 404) {
                return CheckOutcome.of(false, initial.status, "unexpectedInitialStatus=" + initial.status);
            }
            final CookieSession adminSession = loginAs("test_admin_user@example.com", "Buddy@123");
            if (!adminSession.has("access_token")) {
                return CheckOutcome.of(false, 401, "falha ao autenticar test_admin_user");
            }
            adminSessionHolder[0] = adminSession;
            final String tag = "v-verify-" + Instant.now().toEpochMilli();
            final String payload = String.format(
                "{\"versionTag\":\"%s\",\"content\":\"Termos locais de verificacao em runtime.\",\"isActive\":true}",
                tag
            );
            final ResponseBox created = postJson(baseUrl + "/v1/terms", payload, adminSession.toCookieHeader());
            if (created.status != 201) {
                return CheckOutcome.of(false, created.status, "admin create terms failed");
            }
            final ResponseBox active = send("GET", baseUrl + "/v1/terms/active", null, Map.of());
            final boolean ok = active.status == 200 && active.body.contains(tag);
            return CheckOutcome.of(ok, active.status, "provisionedTag=" + tag);
        });
        if (adminSessionHolder[0] != null) {
            verifyLogout("terms:admin-logout-cleanup", adminSessionHolder[0]);
        }
    }

    private CookieSession loginAs(final String email, final String password) throws IOException, InterruptedException {
        final String payload = String.format("{\"email\":\"%s\",\"password\":\"%s\"}", email, password);
        final ResponseBox res = postJson(baseUrl + "/v1/auth/login", payload, null);
        final CookieSession session = new CookieSession();
        if (res.status == 200) {
            session.capture(res.headers("set-cookie"));
        }
        return session;
    }

    private void verifyLogout(final String checkName, final CookieSession session) {
        check(checkName, "POST", baseUrl + "/v1/auth/logout", "204 + expired cookies", () -> {
            final ResponseBox res = postJson(baseUrl + "/v1/auth/logout", "", session.toCookieHeader());
            final List<String> setCookies = res.headers("set-cookie");
            final boolean expired = hasExpiredCookie(setCookies, "access_token")
                && hasExpiredCookie(setCookies, "refresh_token");
            final boolean ok = res.status == 204 && expired;
            return CheckOutcome.of(
                ok,
                res.status,
                "expiredCookies=" + expired
                    + (expired ? "" : ", setCookies=" + sanitizeSetCookies(setCookies))
            );
        });
    }

    private boolean waitForWireMockGateway(final String expectedEmail) throws IOException, InterruptedException {
        final String escapedEmail = expectedEmail.replace("\\", "\\\\").replace("'", "\\'").replace("\"", "\\\"");
        final String queryPayload = String.format(
            "{\"method\":\"POST\",\"urlPath\":\"/v1/gateway\",\"bodyPatterns\":[{\"matchesJsonPath\":\"$.content.recipients[?(@ == '%s')]\"}]}",
            escapedEmail
        );
        for (int attempt = 0; attempt < 12; attempt++) {
            final ResponseBox res = postJson(wiremockUrl + "/__admin/requests/count", queryPayload, null);
            if (res.status == 200 && WIREMOCK_POSITIVE_COUNT.matcher(res.body).find()) {
                return true;
            }
            Thread.sleep(500);
        }
        return false;
    }

    private void check(
        final String name,
        final String method,
        final String endpoint,
        final String expected,
        final CheckAction action
    ) {
        final long start = System.nanoTime();
        try {
            final CheckOutcome outcome = action.run();
            final long elapsedMs = Duration.ofNanos(System.nanoTime() - start).toMillis();
            results.add(new CheckResult(
                name,
                method,
                endpoint,
                expected,
                String.valueOf(outcome.actualStatus()),
                elapsedMs,
                outcome.passed(),
                outcome.detail()
            ));
        } catch (final Exception ex) {
            final long elapsedMs = Duration.ofNanos(System.nanoTime() - start).toMillis();
            results.add(new CheckResult(
                name,
                method,
                endpoint,
                expected,
                "ERROR",
                elapsedMs,
                false,
                ex.getClass().getSimpleName() + ": " + ex.getMessage()
            ));
        }
    }

    private ResponseBox postJson(
        final String url,
        final String jsonBody,
        final String cookieHeader
    ) throws IOException, InterruptedException {
        final Map<String, String> headers = new HashMap<>();
        headers.put("Content-Type", "application/json");
        if (cookieHeader != null && !cookieHeader.isBlank()) {
            headers.put("Cookie", cookieHeader);
        }
        return send("POST", url, jsonBody, headers);
    }

    private ResponseBox send(
        final String method,
        final String url,
        final String body,
        final Map<String, String> headers
    ) throws IOException, InterruptedException {
        final HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .timeout(TIMEOUT);
        for (final Map.Entry<String, String> entry : headers.entrySet()) {
            builder.header(entry.getKey(), entry.getValue());
        }
        final HttpRequest.BodyPublisher publisher = body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8);
        builder.method(method, publisher);

        final HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new ResponseBox(response.statusCode(), response.body(), response.headers().map());
    }

    private static Optional<String> extractFirstUuid(final String body) {
        final Matcher matcher = UUID_FIELD_PATTERN.matcher(body);
        return matcher.find() ? Optional.of(matcher.group(1)) : Optional.empty();
    }

    private static List<String> sanitizeSetCookies(final List<String> setCookieHeaders) {
        final List<String> sanitized = new ArrayList<>(setCookieHeaders.size());
        for (final String header : setCookieHeaders) {
            final int semicolon = header.indexOf(';');
            final String nameValue = semicolon >= 0 ? header.substring(0, semicolon) : header;
            final String attributes = semicolon >= 0 ? header.substring(semicolon) : "";
            final int equals = nameValue.indexOf('=');
            if (equals > 0) {
                final String name = nameValue.substring(0, equals).trim();
                final String value = nameValue.substring(equals + 1).trim();
                final String masked = value.isEmpty() ? "<empty>" : "<redacted>";
                sanitized.add(name + "=" + masked + attributes);
            } else {
                sanitized.add("<redacted-cookie>");
            }
        }
        return sanitized;
    }

    private static boolean hasExpiredCookie(
        final List<String> setCookieHeaders,
        final String cookieName
    ) {
        final String prefix = cookieName.toLowerCase(Locale.ROOT) + "=";
        for (final String header : setCookieHeaders) {
            final String lower = header.toLowerCase(Locale.ROOT);
            if (lower.startsWith(prefix) && (lower.contains("max-age=0") || lower.contains("1970"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasCookieWithAttribute(
        final List<String> setCookieHeaders,
        final String cookieName,
        final String attributeLower
    ) {
        for (final String header : setCookieHeaders) {
            final String lower = header.toLowerCase(Locale.ROOT);
            if (lower.startsWith(cookieName.toLowerCase(Locale.ROOT) + "=") && lower.contains(attributeLower)) {
                return true;
            }
        }
        return false;
    }

    private void writeEvidence(final String command, final Path evidencePath) throws IOException {
        final Path parent = evidencePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        final long passed = results.stream().filter(CheckResult::passed).count();
        final long failed = results.size() - passed;

        final StringBuilder md = new StringBuilder();
        md.append("# Runtime Verification Evidence\n\n");
        md.append("- **Timestamp (UTC)**: `").append(Instant.now()).append("`\n");
        md.append("- **Command**: `").append(command).append("`\n");
        md.append("- **API Base URL**: `").append(baseUrl).append("`\n");
        md.append("- **WireMock URL**: `").append(wiremockUrl).append("`\n");
        md.append("- **Summary**: `").append(passed).append(" passed, ").append(failed).append(" failed`\n\n");
        md.append("| Check | Method | Endpoint | Expected | Actual | Latency (ms) | Result | Detail |\n");
        md.append("|---|---|---|---|---|---:|---|---|\n");
        for (final CheckResult result : results) {
            md.append("| `").append(result.name()).append("` | `")
                .append(result.method()).append("` | `")
                .append(result.endpoint()).append("` | ")
                .append(result.expected()).append(" | ")
                .append(result.actual()).append(" | ")
                .append(result.latencyMs()).append(" | ")
                .append(result.passed() ? "PASS" : "FAIL").append(" | ")
                .append(result.detail().replace("|", "\\|")).append(" |\n");
        }
        Files.writeString(evidencePath, md.toString(), StandardCharsets.UTF_8);
    }

    private void printSummary(final Path evidencePath) {
        final long passed = results.stream().filter(CheckResult::passed).count();
        final long failed = results.size() - passed;
        for (final CheckResult result : results) {
            System.out.printf(
                "[%s] %-42s status=%s (%dms) %s%n",
                result.passed() ? "PASS" : "FAIL",
                result.name(),
                result.actual(),
                result.latencyMs(),
                result.detail()
            );
        }
        System.out.printf("Totals: %d passed, %d failed. Evidence saved to %s%n", passed, failed, evidencePath);
    }

    @FunctionalInterface
    private interface CheckAction {
        CheckOutcome run() throws Exception;
    }

    private record CheckOutcome(boolean passed, int actualStatus, String detail) {
        private static CheckOutcome of(final boolean passed, final int status, final String detail) {
            return new CheckOutcome(passed, status, detail);
        }
    }

    private record CheckResult(
        String name,
        String method,
        String endpoint,
        String expected,
        String actual,
        long latencyMs,
        boolean passed,
        String detail
    ) {
    }

    private record ResponseBox(int status, String body, Map<String, List<String>> headerMap) {
        private List<String> headers(final String name) {
            for (final Map.Entry<String, List<String>> entry : headerMap.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                    return entry.getValue();
                }
            }
            return List.of();
        }

        private Optional<String> firstHeader(final String name) {
            final List<String> values = headers(name);
            return values.isEmpty() ? Optional.empty() : Optional.of(values.getFirst());
        }
    }

    private static final class CookieSession {
        private final Map<String, String> cookies = new HashMap<>();

        private void capture(final List<String> setCookieHeaders) {
            for (final String header : setCookieHeaders) {
                final int semicolon = header.indexOf(';');
                final String nameValue = semicolon >= 0 ? header.substring(0, semicolon) : header;
                final int equals = nameValue.indexOf('=');
                if (equals > 0) {
                    final String name = nameValue.substring(0, equals).trim();
                    final String value = nameValue.substring(equals + 1).trim();
                    if (!value.isEmpty()) {
                        cookies.put(name, value);
                    }
                }
            }
        }

        private boolean has(final String name) {
            return cookies.containsKey(name) && !cookies.get(name).isBlank();
        }

        private String get(final String name) {
            return cookies.getOrDefault(name, "");
        }

        private String toCookieHeader() {
            final List<String> pairs = new ArrayList<>();
            for (final Map.Entry<String, String> entry : cookies.entrySet()) {
                pairs.add(entry.getKey() + "=" + entry.getValue());
            }
            return String.join("; ", pairs);
        }
    }
}
