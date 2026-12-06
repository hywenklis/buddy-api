# Feature Map e Verificação em Runtime (`buddy-api`)

Catálogo vivo de jornadas de usuário e procedimento padrão para validar o `buddy-api` rodando de verdade contra **PostgreSQL**, **Redis** e **WireMock** (`compose.yml`), complementando `./gradlew build`.

## Ciclo Padrão (`Launch → Doctor → Drive → Evidence → Cleanup`)

| Etapa | Comando / Ação | O que valida |
|---|---|---|
| **1. Launch** | `docker compose up -d --wait postgres redis wiremock` → `./gradlew bootRun` → *(em outro terminal, após `BuddyApplication` inicializar)* `./gradlew seedLocal` | Sobe dependências locais, aplica migrações Flyway e carrega massa de teste (3 contas + 24 pets). |
| **2. Doctor** | `java scripts/verify/VerifyRuntime.java doctor` | Confirma `/api/actuator/health` (`UP`), `/api/v3/api-docs` (`cookieAuth`), WireMock (`/v1/gateway`) e pets seeded. |
| **3. Drive** | `java scripts/verify/VerifyRuntime.java all` *(ou `auth`, `accounts`, `pets`, `terms`)* | Exercita contratos HTTP reais, cookies `HttpOnly`, Redis blocklist, envio `AFTER_COMMIT` no WireMock e RBAC. |
| **4. Evidence** | Ler `build/verification/evidence.md` | Confere tabela de status esperado vs. medido, latências e saída com exit code `0`. |
| **5. Cleanup** | Encerrar `bootRun` (`Ctrl+C`) → `docker compose stop postgres redis wiremock` | Libera porta `8080` e containers locais sem alterar estado versionado. |

> **Observação:** `bootRun` ativa por padrão o perfil `local` (`server.servlet.context-path: /api`, porta `8080`, WireMock em `http://localhost:8089`).

## Contas de Teste Locais (`./gradlew seedLocal`)

Todas usam senha **`Buddy@123`** e possuem e-mail verificado (`is_verified = true`):

| E-mail | Perfil (`Role`) | Uso típico |
|---|---|---|
| `test_admin_user@example.com` | `ADMIN` | Gestão/ativação de versões de termos (`POST /api/v1/terms`) |
| `test_shelter_user@example.com` | `SHELTER` | Cadastro e gestão de `pets-v2` do abrigo `Abrigo Teste` |
| `test_user@example.com` | `USER` | Fluxos de adotante, login/refresh/logout e validação `403` em rotas restritas |

## Jornadas Documentadas

- [Autenticação e Segurança de Sessão](features/authentication.md)
- [Ciclo de Conta e Notificações](features/account-lifecycle.md)
- [Catálogo e Gestão de Pets V2](features/pets-v2.md)
- [Termos de Uso e LGPD](features/terms-and-lgpd.md)
