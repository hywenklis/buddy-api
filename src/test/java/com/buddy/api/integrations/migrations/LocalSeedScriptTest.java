package com.buddy.api.integrations.migrations;

import static org.assertj.core.api.Assertions.assertThat;

import com.buddy.api.domains.image.repositories.ImageRepository;
import com.buddy.api.integrations.IntegrationTestAbstract;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

@DisplayName("Local Seed Script (Integration Test)")
class LocalSeedScriptTest extends IntegrationTestAbstract {

    private static final String SEED_DIR = "config/seed";
    private static final String MIGRATION_PATH =
        "db/migration/V20260827_4__backfill_pet_to_pet_v2.sql";
    private static final String TEST_PASSWORD = "Buddy@123";
    private static final String SHELTER_EMAIL = "test_shelter_user@example.com";
    private static final String SEED_EMAILS = "('test_admin_user@example.com', '"
        + SHELTER_EMAIL + "', 'test_user@example.com')";
    private static final String SEED_ACCOUNT_IDS =
        "SELECT account_id FROM account WHERE email IN " + SEED_EMAILS;
    private static final long SEED_ACCOUNT_COUNT = 3;
    private static final long SEED_PET_COUNT = 24;
    private static final long SEED_LEGACY_IMAGE_COUNT = 3;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ImageRepository imageRepository;

    @BeforeEach
    void cleanBeforeSeed() {
        deleteSeedData();
    }

    @AfterEach
    void cleanAfterSeed() {
        deleteSeedData();
    }

    @Test
    @DisplayName("Should execute seed script twice idempotently without duplicating data")
    void should_seed_accounts_and_pets_once_when_script_runs_twice() throws IOException {
        final var seedScript = buildSeedScript();
        jdbcTemplate.execute(seedScript);
        jdbcTemplate.execute(seedScript);

        assertThat(count("SELECT COUNT(*) FROM account WHERE email IN " + SEED_EMAILS))
            .isEqualTo(SEED_ACCOUNT_COUNT);
        assertThat(count("SELECT COUNT(*) FROM profile WHERE account_id IN ("
            + SEED_ACCOUNT_IDS + ")"))
            .isEqualTo(SEED_ACCOUNT_COUNT);
        assertThat(count("SELECT COUNT(*) FROM pet")).isEqualTo(SEED_PET_COUNT);
        assertThat(count("SELECT COUNT(*) FROM pet_image")).isEqualTo(SEED_LEGACY_IMAGE_COUNT);
        assertThat(petV2Repository.count()).isEqualTo(SEED_PET_COUNT);
        assertThat(count("SELECT COUNT(*) FROM pet_v2 pv "
            + "JOIN profile p ON p.profile_id = pv.profile_id "
            + "JOIN account a ON a.account_id = p.account_id "
            + "WHERE a.email = '" + SHELTER_EMAIL + "' AND p.profile_type = 'SHELTER'"))
            .isEqualTo(SEED_PET_COUNT);
        assertThat(imageRepository.count()).isEqualTo(SEED_PET_COUNT);
    }

    @Test
    @DisplayName("Should store a hash that matches the documented test password on every account")
    void should_store_test_password_hash_for_every_seed_account() throws IOException {
        jdbcTemplate.execute(buildSeedScript());

        final var hashes = jdbcTemplate.queryForList(
            "SELECT password FROM account WHERE email IN " + SEED_EMAILS, String.class
        );

        assertThat(hashes)
            .hasSize((int) SEED_ACCOUNT_COUNT)
            .allSatisfy(hash -> assertThat(passwordEncoder.matches(TEST_PASSWORD, hash)).isTrue());
    }

    @Test
    @DisplayName("Should seed pet_v2 weights that are either null or positive")
    void should_seed_only_null_or_positive_pet_v2_weights() throws IOException {
        jdbcTemplate.execute(buildSeedScript());

        final var petsWithInvalidWeight = jdbcTemplate.queryForList(
            "SELECT name FROM pet_v2 WHERE weight <= 0", String.class
        );

        assertThat(petV2Repository.count()).isEqualTo(SEED_PET_COUNT);
        assertThat(petsWithInvalidWeight).isEmpty();
    }

    private String buildSeedScript() throws IOException {
        final var petsJson = Files.readString(
            Path.of(SEED_DIR, "pets.json"), StandardCharsets.UTF_8
        );
        final var seedSql = Files.readString(
            Path.of(SEED_DIR, "seed.sql"), StandardCharsets.UTF_8
        );
        final var backfillSql = new ClassPathResource(MIGRATION_PATH)
            .getContentAsString(StandardCharsets.UTF_8);
        return "CREATE TEMP TABLE seed_pets ON COMMIT DROP AS SELECT $seed_pets$"
            + petsJson + "$seed_pets$::JSON AS data;\n" + seedSql + "\n" + backfillSql;
    }

    private Long count(final String sql) {
        return jdbcTemplate.queryForObject(sql, Long.class);
    }

    private void deleteSeedData() {
        imageRepository.deleteAll();
        petV2Repository.deleteAll();
        jdbcTemplate.execute("DELETE FROM pet_image");
        jdbcTemplate.execute("DELETE FROM pet");
        jdbcTemplate.execute("DELETE FROM shelter");
        jdbcTemplate.execute("DELETE FROM profile WHERE account_id IN (" + SEED_ACCOUNT_IDS + ")");
        jdbcTemplate.execute("DELETE FROM account WHERE email IN " + SEED_EMAILS);
    }
}
