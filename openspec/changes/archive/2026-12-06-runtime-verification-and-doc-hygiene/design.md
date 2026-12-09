# Design: Runtime Verification Harness, Feature Map & Doc Hygiene

## Decisões de Arquitetura e Implementação

### 1. Escolha de Driver Único em Java 21 (`scripts/verify/VerifyRuntime.java`)
- **Zero dependências extras:** O projeto já exige JDK 21 (`Temurin-21`). Usar `java.net.http.HttpClient` via execução source-file (`java scripts/verify/VerifyRuntime.java all`) evita dependência de `curl`/`jq`/Node/Python específicos no Windows ou Linux e não altera o `build.gradle` nem o grafo de produção.
- **Gestão manual de cookies (`Set-Cookie` → `Cookie`):** `CookieFactory` marca os cookies `access_token` e `refresh_token` com a flag `Secure`. Clientes com `CookieManager` padrão omitem cookies `Secure` em URLs `http://localhost:8080`. Por isso, `VerifyRuntime.java` extrai os tokens diretamente dos headers `Set-Cookie`, valida a presença do atributo `HttpOnly` e injeta o header `Cookie` explicitamente nas chamadas autenticadas subsequentes (`POST /api/v1/auth/refresh`, `POST /api/v1/auth/logout`, `POST /api/v2/pets/register`, `POST /api/v1/terms`).
- **Isolamento de dados sintéticos:**
  - Cadastro de verificação (`accounts`) usa e-mails únicos com timestamp (`verify+<epoch>@example.com`), evitando colisão em reexecuções e mantendo chamadas abaixo do rate limit (`5 req/min`).
  - Asserção de envio assíncrono (`AFTER_COMMIT` → Feign → WireMock) limpa o log do WireMock via `DELETE http://localhost:8089/__admin/requests` antes do `POST /api/v1/accounts/register` e faz polling em `GET http://localhost:8089/__admin/requests` por até 5 segundos procurando `POST /v1/gateway`.
  - Na checagem de termos (`terms`), `GET /api/v1/terms/active` pode retornar `404` num banco recém-criado sem versão ativa cadastrada; se retornar `404`, o driver autentica com `test_admin_user@example.com` (`ADMIN`), cria e ativa uma versão de termos via `POST /api/v1/terms`, valida `GET /api/v1/terms/active` (`200`) e faz logout ao final.

### 2. Estrutura do Feature Map (`docs/verification/`)
- Organizado por jornada do ponto de vista de quem consome a API (padrão `Launch → Doctor → Drive → Evidence → Cleanup`):
  - `docs/verification/README.md`
  - `docs/verification/features/authentication.md`
  - `docs/verification/features/account-lifecycle.md`
  - `docs/verification/features/pets-v2.md`
  - `docs/verification/features/terms-and-lgpd.md`
- Evidências de execução gravadas em `build/verification/evidence.md` (pasta já ignorada no `.gitignore`), sem poluir commits futuros.

### 3. Poda Documental (`no-prose`)
- `architecture.md` citava versões obsoletas (`Spring Boot 3.5.7`, `SpringDoc 2.8.9`) e duplicava a arquitetura DDD já versionada em `openspec/config.yaml` e protegida por `DddBoundariesArchTest` / `WebLayerArchTest`.
- `best_practices.md` listava padrões pontuais em prosa já incorporados no `openspec/config.yaml`, `DtoDesignArchTest` e `AGENTS.md`.
- Ambos serão removidos via `git rm`, mantendo apenas fontes vivas com dono claro.
