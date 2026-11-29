DO $$
BEGIN
    IF to_regclass('public.pet_v2') IS NULL THEN
        RAISE EXCEPTION 'Tables not found. Start the API once (./gradlew bootRun) and run again.';
    END IF;
END $$;

-- Hash of the documented local test password Buddy@123.
\set test_password_hash '$2a$10$zeq4IntXXpGSL8cA19pMM..WDYwvtbPBByOazl0.9kMyeSx/oT3AC'

INSERT INTO account (account_id, email, password, terms_of_user_consent, is_verified)
VALUES
    ('5eed0000-0000-4000-8000-000000000001', 'test_admin_user@example.com',
     :'test_password_hash', TRUE, TRUE),
    ('5eed0000-0000-4000-8000-000000000002', 'test_shelter_user@example.com',
     :'test_password_hash', TRUE, TRUE),
    ('5eed0000-0000-4000-8000-000000000003', 'test_user@example.com',
     :'test_password_hash', TRUE, TRUE)
ON CONFLICT DO NOTHING;

INSERT INTO profile (profile_id, account_id, name, profile_type)
SELECT seed.profile_id::UUID, a.account_id, seed.name, seed.profile_type
FROM (VALUES
    ('5eed0000-0000-4000-8000-000000000011', 'test_admin_user@example.com',
     'Test Admin', 'ADMIN'),
    ('5eed0000-0000-4000-8000-000000000012', 'test_shelter_user@example.com',
     'Abrigo Teste', 'SHELTER'),
    ('5eed0000-0000-4000-8000-000000000013', 'test_user@example.com',
     'Test User', 'USER')
) AS seed (profile_id, email, name, profile_type)
JOIN account a ON a.email = seed.email
WHERE NOT EXISTS (
    SELECT 1 FROM profile p
    WHERE p.account_id = a.account_id AND p.profile_type = seed.profile_type
)
ON CONFLICT DO NOTHING;

-- The v1 shelter email must match the SHELTER account so that
-- V20260827_4__backfill_pet_to_pet_v2.sql links the pets to its profile.
INSERT INTO shelter (id, name_shelter, name_responsible, cpf_responsible, address, email)
VALUES (
    '5eed0000-0000-4000-8000-000000000021',
    'Abrigo Teste',
    'Responsável Teste',
    '000.000.001-91',
    'Maceió, AL',
    'test_shelter_user@example.com'
)
ON CONFLICT DO NOTHING;

INSERT INTO pet (
    id, name, specie, gender, birth_date, location, weight, description, avatar,
    shelter_id, create_date, update_date
)
SELECT
    (p.value ->> 'id')::UUID,
    p.value ->> 'name',
    p.value ->> 'specie',
    p.value ->> 'gender',
    (p.value ->> 'birthDate')::DATE,
    p.value ->> 'location',
    (p.value ->> 'weight')::NUMERIC,
    p.value ->> 'description',
    p.value ->> 'avatar',
    s.id,
    TIMESTAMP '2024-01-01 00:00:00' + p.ordinality * INTERVAL '1 minute',
    TIMESTAMP '2024-01-01 00:00:00' + p.ordinality * INTERVAL '1 minute'
FROM json_array_elements((SELECT data FROM seed_pets)) WITH ORDINALITY AS p (value, ordinality)
JOIN shelter s ON s.email = 'test_shelter_user@example.com'
ON CONFLICT DO NOTHING;

INSERT INTO pet_image (id, image_url, pet_id)
SELECT
    md5((p.value ->> 'id') || i.url)::UUID,
    i.url,
    (p.value ->> 'id')::UUID
FROM json_array_elements((SELECT data FROM seed_pets)) AS p (value)
CROSS JOIN LATERAL json_array_elements_text(p.value -> 'images') AS i (url)
JOIN pet ON pet.id = (p.value ->> 'id')::UUID
ON CONFLICT DO NOTHING;
