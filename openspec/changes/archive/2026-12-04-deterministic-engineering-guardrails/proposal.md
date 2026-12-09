# Proposal

## Why

As regras arquiteturais DDD, a disciplina de DTOs em `record`, a proibição de comentários em testes e a validação de specs do OpenSpec existem hoje apenas em prosa distribuída por ~28 KB (`AGENTS.md`, `openspec/config.yaml`, `architecture.md`, `best_practices.md` e `WIKI_SUMMARY.md`), sem checagem determinística no build. A auditoria atual identificou desvios ativos — `CreatePetImpl` importa `ShelterRepository` diretamente entre bounded contexts, 7 arquivos em `src/test/java` contêm comentários, `scratch.java` e `WIKI_SUMMARY.md` permanecem rastreados na raiz, e o `buddy-api` não possui proteção determinística de contrato OpenAPI contra quebras silenciosas para o repositório separado `buddy-client`.

## What Changes

- Introduzir suíte executável **ArchUnit** no `./gradlew build` para impor fronteiras DDD entre bounded contexts, isolamento da camada `web` (`controllers` sem acesso direto a repositories/entities de domínio ou `integrations.clients`) e disciplina de `record` em DTOs/requests/responses, com mensagens de falha que orientam a correção da causa raiz.
- Corrigir cirurgicamente `CreatePetImpl` (domínio `pet`) para consultar o shelter via interface de service do domínio `shelter` (`FindShelter`), eliminando o acoplamento direto a `ShelterRepository`.
- Versionar snapshot determinístico do contrato OpenAPI em `docs/openapi/openapi.json` (imune a campos voláteis de `BuildProperties` como `Build Time` e versão dinâmica em `SwaggerApiConfig`) e adicionar teste de integração de contrato + verificação determinística de drift e breaking changes para proteger a integração com o `buddy-client`.
- Adicionar regra determinística de Checkstyle específica para testes (`checkstyleTest`) proibindo comentários dentro de `src/test/java` e limpar os 7 arquivos de teste legados que violam o padrão.
- Integrar `openspec validate --specs --strict` como gate obrigatório no job `validate_pr` de `.github/workflows/cicd-pipeline.yml`.
- Remover os artefatos órfãos `scratch.java` e `WIKI_SUMMARY.md` da raiz do repositório e podar prosa redundante em `AGENTS.md` e `openspec/config.yaml` já garantida por ferramenta, registrando o ciclo de retroalimentação de erros recorrentes em verificações determinísticas.

## Capabilities

### New Capabilities

- `engineering/architecture-guardrails`: Garante via testes arquiteturais determinísticos no build as fronteiras DDD entre bounded contexts, o isolamento da camada `web` e o padrão de `record` para DTOs, requests e responses.
- `engineering/openapi-contract-guard`: Mantém snapshot OpenAPI determinístico versionado no repositório e detecta drift e breaking changes no contrato HTTP antes do merge para proteger o `buddy-client`.
- `engineering/quality-gates-and-hygiene`: Impoe validação estrita das specs OpenSpec no CI, proíbe deterministicamente comentários em código de teste e mantém documentação e raiz do repositório livres de redundância e arquivos órfãos.

### Modified Capabilities

<!-- Nenhuma capability funcional de domínio sofre alteração de comportamento externo nesta change. -->

## Impact

- **Bounded contexts / camadas impactados:**
  - `com.buddy.api.domains.pet.services.impl.CreatePetImpl` e testes unitários em `src/test/java/com/buddy/api/units/domains/services/impl/CreatePetTest.java`.
  - `com.buddy.api.domains.shelter.services.FindShelter` e `FindShelterImpl` (exposição de consulta por ID para consumo inter-domínio).
  - `src/test/java/com/buddy/api/architecture/` (nova suíte ArchUnit) e `src/test/java/com/buddy/api/integrations/contracts/` (novo teste de contrato OpenAPI).
  - `build.gradle`, `config/checkstyle/`, `docs/openapi/openapi.json` e `.github/workflows/cicd-pipeline.yml`.
  - Limpeza de comentários nos 7 arquivos de teste existentes e remoção de `scratch.java` e `WIKI_SUMMARY.md`.
  - Enxugamento de `AGENTS.md` e `openspec/config.yaml`.

## Out of Scope (Fora de Escopo)

- Criação de skill de verificação em runtime (`verify-buddy-api` + Feature Map contra `compose.yml`), planejada para etapa posterior.
- Verificação formal (TLA+, Lean 4, Bombadil) e orquestração multi-agente (`noodle`, `brainmaxxing`).
- Alterações no repositório separado `buddy-client`.
- Alterações em endpoints públicos, payloads HTTP de runtime, regras de segurança LGPD ou migrações Flyway.
