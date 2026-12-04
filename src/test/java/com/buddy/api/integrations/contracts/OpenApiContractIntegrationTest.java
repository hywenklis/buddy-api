package com.buddy.api.integrations.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.buddy.api.integrations.IntegrationTestAbstract;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("OpenAPI Contract — Deterministic Snapshot Verification")
class OpenApiContractIntegrationTest extends IntegrationTestAbstract {

    private static final Path SNAPSHOT_PATH = Path.of("docs", "openapi", "openapi.json");
    private static final String UPDATE_PROPERTY = "openapi.update";
    private static final String NORMALIZED_DESCRIPTION =
        "API for managing adoptions, pets, and shelters.";
    private static final String NORMALIZED_VERSION = "contract-snapshot";

    @Test
    @DisplayName("Should match versioned deterministic OpenAPI contract snapshot")
    void should_match_versioned_openapi_contract_snapshot() throws Exception {
        final var result = mockMvc.perform(get("/v3/api-docs"))
            .andExpect(status().isOk())
            .andReturn();

        final var rawJson = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        final var parsed = objectMapper.readTree(rawJson);
        final var normalized = sortJsonKeys(normalizeSpec(parsed));

        final var printer = new DefaultPrettyPrinter()
            .withArrayIndenter(new DefaultIndenter("  ", "\n"))
            .withObjectIndenter(new DefaultIndenter("  ", "\n"));
        final var rendered = objectMapper.writer(printer)
            .writeValueAsString(normalized)
            .replace("\r\n", "\n")
            + "\n";

        if (Boolean.getBoolean(UPDATE_PROPERTY)) {
            final var parent = SNAPSHOT_PATH.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(SNAPSHOT_PATH, rendered, StandardCharsets.UTF_8);
            return;
        }

        assertThat(SNAPSHOT_PATH)
            .as("Snapshot OpenAPI ausente em %s. Execute './gradlew test --tests "
                + "\"*OpenApiContractIntegrationTest\" -Dopenapi.update=true' para gerar.",
                SNAPSHOT_PATH)
            .exists();

        final var expected = Files.readString(SNAPSHOT_PATH, StandardCharsets.UTF_8)
            .replace("\r\n", "\n");

        assertThat(rendered)
            .as("Drift detectado no contrato OpenAPI em relacao a %s. "
                + "Se a mudanca de contrato HTTP for intencional, regenere com "
                + "'./gradlew test --tests \"*OpenApiContractIntegrationTest\" "
                + "-Dopenapi.update=true' e revise o diff no PR.",
                SNAPSHOT_PATH)
            .isEqualTo(expected);
    }

    private JsonNode normalizeSpec(final JsonNode root) {
        if (!(root instanceof ObjectNode rootObject)) {
            return root;
        }
        final var copy = rootObject.deepCopy();
        final var infoNode = copy.get("info");
        if (infoNode instanceof ObjectNode info) {
            info.put("version", NORMALIZED_VERSION);
            info.put("description", NORMALIZED_DESCRIPTION);
        }
        final var serversNode = copy.get("servers");
        if (serversNode instanceof ArrayNode servers) {
            for (final JsonNode server : servers) {
                if (server instanceof ObjectNode serverObject && serverObject.has("url")) {
                    final var normalizedUrl = serverObject.get("url")
                        .asText()
                        .replaceFirst("^http://localhost:\\d+", "http://localhost");
                    serverObject.put("url", normalizedUrl);
                }
            }
        }
        return copy;
    }

    private JsonNode sortJsonKeys(final JsonNode node) {
        if (node instanceof ObjectNode objectNode) {
            final var sorted = objectMapper.createObjectNode();
            final List<String> fieldNames = new ArrayList<>();
            objectNode.fieldNames().forEachRemaining(fieldNames::add);
            Collections.sort(fieldNames);
            for (final String fieldName : fieldNames) {
                sorted.set(fieldName, sortJsonKeys(objectNode.get(fieldName)));
            }
            return sorted;
        }
        if (node instanceof ArrayNode arrayNode) {
            final var sortedArray = objectMapper.createArrayNode();
            for (final JsonNode item : arrayNode) {
                sortedArray.add(sortJsonKeys(item));
            }
            return sortedArray;
        }
        return node;
    }
}
