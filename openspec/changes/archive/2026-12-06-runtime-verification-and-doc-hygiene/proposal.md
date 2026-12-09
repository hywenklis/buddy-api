# Proposal: Verificação em Runtime, Feature Map e Higiene Documental

## Contexto e Motivação

A Fase 1 dos guardrails estabeleceu barreiras determinísticas estáticas e de build (`ArchUnit`, `OpenApiContractIntegrationTest` + `oasdiff`, `checkTestComments` via AST e `openspec validate --specs --strict` no CI). Contudo, testes com `MockMvc` não exercitam a aplicação subindo de fato contra PostgreSQL, Redis e WireMock reais nem verificam na prática cookies `HttpOnly`, headers CORS, blocklist ativa no Redis, entregas assíncronas `AFTER_COMMIT` no WireMock ou rotas com dados do `./gradlew seedLocal`.

Além disso, os arquivos legados `architecture.md` (referenciando Spring Boot `3.5.7` e SpringDoc `2.8.9`) e `best_practices.md` na raiz do repositório duplicam em prosa desatualizada regras já cobertas por `openspec/`, pela Wiki e por `./gradlew build`.

## Objetivo

1. Versionar um **Feature Map** enxuto e acionável sob `docs/verification/` cobrindo as jornadas críticas da API (`authentication`, `account-lifecycle`, `pets-v2`, `terms-and-lgpd`), com comandos exatos de `Launch`, `Doctor`, `Drive`, `Evidence` e `Cleanup`.
2. Disponibilizar um driver CLI determinístico zero-dependência em Java 21 (`scripts/verify/VerifyRuntime.java`) para validar em runtime a aplicação rodando contra `compose.yml` + `./gradlew seedLocal`, gerando evidências medidas em `build/verification/evidence.md`.
3. Remover `architecture.md` e `best_practices.md` da raiz, concentrando contexto técnico vivo em `openspec/` e no [AGENTS.md](../../../AGENTS.md).

## Camadas e Bounded Contexts Impactados

- Documentação viva de verificação: `docs/verification/README.md` e `docs/verification/features/*.md`
- Driver de verificação em runtime: `scripts/verify/VerifyRuntime.java`
- Higiene e direcionamento de engenharia: `architecture.md`, `best_practices.md`, `AGENTS.md`, `openspec/config.yaml`
- Especificações: `openspec/specs/engineering/runtime-verification/spec.md` e `openspec/specs/engineering/quality-gates-and-hygiene/spec.md`

## Fora de Escopo

- Alterações em código de produção (`src/main/java`), contratos HTTP ou migrações Flyway.
- Alterações no repositório separado `buddy-client`, em workflows de CI/CD ou criação de specs em TLA+/Lean 4.
- Adoção de orquestradores multi-worktree (`noodle`/`brainmaxxing`) ou automação de PRs por bots adicionais.
