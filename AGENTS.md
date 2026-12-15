# AGENTS.md — Buddy API

## Padrão SDD Oficial: OpenSpec

Este repositório adota exclusivamente o **OpenSpec (`openspec/`)** como fluxo padrão de Spec-Driven Development (SDD) para desenvolvimento assistido por IA.

- **Fonte única de regras e contexto**: [openspec/config.yaml](openspec/config.yaml)
- **Specs canônicas do sistema**: `openspec/specs/<dominio>/<capacidade>/spec.md`
- **Changes ativas e arquivadas**: `openspec/changes/`
- **Proibido criar SDDs paralelos**: não crie nem utilize `.specs/`, `.planning/`, `.sentinel/` ou arquivos avulsos `task-*.md` na raiz do repositório.

## Fluxo Padrão de Trabalho

1. **Explorar** (`openspec explore`): investigar o código, dúvidas de domínio e decisões arquiteturais antes de propor mudanças.
2. **Propor** (`openspec propose`): criar `proposal.md`, delta `specs/`, `design.md` e `tasks.md` sob `openspec/changes/<nome-kebab-case>/` (sem editar código de produção nesta etapa).
3. **Revisar**: validar o plano com o mantenedor antes de implementar.
4. **Implementar** (`openspec apply`): executar as tasks em ordem, mantendo os checkboxes atualizados.
5. **Validar Quality Gate**: rodar `./gradlew build` (ArchUnit, `OpenApiContractIntegrationTest`, testes unitários/integração, Checkstyle, `checkMainComments`, `checkTestComments`, SpotBugs e PMD devem passar com 0 falhas/warnings). Se uma mudança de contrato HTTP for intencional, regenerar `docs/openapi/openapi.json` com `./gradlew test --tests "*OpenApiContractIntegrationTest" -Dopenapi.update=true` e revisar o diff no PR. Para mudanças em rotas HTTP, autenticação/cookies, Redis, CORS, migrações ou integrações, executar também a verificação em runtime descrita em [docs/verification/README.md](docs/verification/README.md) (`java scripts/verify/VerifyRuntime.java all`).
6. **Arquivar** (`openspec archive`): sincronizar delta specs para `openspec/specs/`, rodar `openspec validate --specs --strict` e mover a change para `openspec/changes/archive/`.

## Setup Local para Contribuidores

As skills de IA por ferramenta/IDE ficam fora do Git (conforme `.gitignore`). Para habilitar o OpenSpec no seu ambiente local:

```bash
openspec init --scope global --tools <sua-ferramenta>
# ou para atualizar skills já instaladas:
openspec update
```

## Regras Semânticas e de Negócio (Não Cobertas por Linter)

- **Quality Gates Determinísticos**: fronteiras DDD (isolamento de repositories por contexto), isolamento da camada `web`, disciplina de Java `record` em `dtos`/`requests`/`responses`, proibição de comentários explicativos em `src/main/java` (`checkMainComments`), proibição de comentários em `src/test/java` (`checkTestComments`) e snapshot OpenAPI são verificados automaticamente por `./gradlew build`; `openspec validate --specs --strict` e `oasdiff` rodam no CI.
- **Responsabilidade de Serviços de Domínio**: implementações em `domains.<context>.services.impl` encapsulam suas próprias validações e exceções de domínio (ex.: `NotFoundException` dentro de `FindAccountImpl` e `FindShelterImpl`), nunca delegando essa checagem aos chamadores.
- **Contratos & Validação**: controllers em `com.buddy.api.web.<resource>` mantêm lógica de negócio fora da camada HTTP; conversões Request/DTO/Entity ficam em mappers MapStruct; enums usam parsing defensivo (`Locale.ROOT` + fallback `UNKNOWN`).
- **Segurança & Transações**: `TermsAcceptanceEntity` é recibo legal imutável (LGPD); eventos de segurança vão para `SecurityAuditEventEntity` com `IpAddressEncryptor`; efeitos colaterais pós-transação (Redis/auditoria/e-mail) usam `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`.
- **Testes & Gitflow**: usar AssertJ e `@DisplayName` em `units/` e `integrations/` (estendendo `IntegrationTestAbstract`); branches `feature/*` ou `fix/*` partem de `develop`, com 1 concern coeso por PR e Conventional Commits.

## Ciclo de Retroalimentação Determinística

Sempre que um agente ou revisão de PR expor um erro recorrente (2 ou mais ocorrências), **não adicione apenas mais prosa neste arquivo**. Converta a correção na camada determinística de maior alavanca:

1. Desenho de API / fronteira estrutural no código;
2. Regra de **ArchUnit**, **Checkstyle**, **PMD** ou check de contrato **OpenAPI** com mensagem de erro orientando o fix da causa raiz;
3. Teste comportamental em `units/` ou `integrations/`;
4. Apenas em último caso, regra concisa de prosa para critérios puramente semânticos.
