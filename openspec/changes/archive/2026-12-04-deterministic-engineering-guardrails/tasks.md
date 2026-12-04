# Tasks

## 1. Guardrails Arquiteturais (ArchUnit) e Desacoplamento de `CreatePetImpl`

- [x] 1.1 Adicionar a dependência `com.tngtech.archunit:archunit-junit5` em `testImplementation` no `build.gradle`.
- [x] 1.2 Expor `ShelterEntity findById(UUID shelterId)` na interface `src/main/java/com/buddy/api/domains/shelter/services/FindShelter.java` e implementá-lo em `src/main/java/com/buddy/api/domains/shelter/services/impl/FindShelterImpl.java` encapsulando a regra de `NotFoundException("shelterId", "Shelter not found")`.
- [x] 1.3 Refatorar `src/main/java/com/buddy/api/domains/pet/services/impl/CreatePetImpl.java` substituindo a injeção direta de `ShelterRepository` por `FindShelter` (delegando a validação/exceção de não encontrado para `FindShelterImpl`).
- [x] 1.4 Atualizar os testes unitários em `src/test/java/com/buddy/api/units/domains/services/impl/CreatePetTest.java` para mockar `FindShelter` e adicionar cobertura de `findById` em `src/test/java/com/buddy/api/units/domains/services/impl/FindShelterTest.java` (`units/`).
- [x] 1.5 Criar a suíte ArchUnit em `src/test/java/com/buddy/api/architecture/DddBoundariesArchTest.java`, `WebLayerArchTest.java` e `DtoDesignArchTest.java` impondo isolamento de repositories por bounded context, isolamento da camada `web` e disciplina de `record` em `dtos`/`requests`/`responses` (com exceções documentadas `AuthenticatedUser` e `PasswordPolicy`), incluindo mensagens `.because(...)` orientando a correção.

## 2. Contrato OpenAPI Determinístico e Detecção de Breaking Changes

- [x] 2.1 Criar `src/test/java/com/buddy/api/integrations/contracts/OpenApiContractIntegrationTest.java` estendendo `IntegrationTestAbstract` (`integrations/`) para consultar `GET /v3/api-docs`, normalizar `info.version` e `info.description` (removendo `Build Time` dinâmico de `SwaggerApiConfig`), ordenar chaves JSON deterministicamente via Jackson e validar contra `docs/openapi/openapi.json` (suportando `-Dopenapi.update=true` para regeneração explícita).
- [x] 2.2 Gerar e versionar o snapshot inicial determinístico executando `./gradlew test --tests "*OpenApiContractIntegrationTest" -Dopenapi.update=true` e confirmar que uma segunda execução sem `-Dopenapi.update=true` passa com zero alterações em `docs/openapi/openapi.json`.
- [x] 2.3 Adicionar no job `validate_pr` de `.github/workflows/cicd-pipeline.yml` o step de comparação de `docs/openapi/openapi.json` contra `origin/${GITHUB_BASE_REF}:docs/openapi/openapi.json` utilizando `oasdiff` (com action/binário pinado por commit SHA oficial e fallback informativo apenas quando o snapshot ainda não existir na branch base).

## 3. Proibição Determinística de Comentários em Testes

- [x] 3.1 Criar `config/checkstyle/checkstyle-test-comments.xml` proibindo linhas com comentários (`//` ou `/*`) em arquivos `.java` de teste e configurar a task `checkTestComments` em `build.gradle` ligada ao ciclo de `check`.
- [x] 3.2 Remover os comentários legados nos 7 arquivos existentes: `src/test/java/com/buddy/api/integrations/web/account/controller/AccountBlockReasonEntityTest.java`, `src/test/java/com/buddy/api/integrations/web/shelter/controller/ShelterMemberEntityTest.java`, `src/test/java/com/buddy/api/units/domains/annotations/validators/UniqueValidatorTest.java`, `src/test/java/com/buddy/api/units/domains/image/ImageEntityTest.java`, `src/test/java/com/buddy/api/units/domains/services/impl/CreatePetTest.java`, `src/test/java/com/buddy/api/units/domains/services/impl/CreateProfileTest.java` e `src/test/java/com/buddy/api/units/domains/services/impl/FindShelterTest.java`.

## 4. Gate de Validação OpenSpec no CI

- [x] 4.1 Adicionar no job `validate_pr` de `.github/workflows/cicd-pipeline.yml` a instalação do CLI `@fission-ai/openspec` (via `actions/setup-node` pinado por commit SHA) e a execução obrigatória de `openspec validate --specs --strict`.

## 5. Higiene do Repositório e Poda de Prosa

- [x] 5.1 Remover os arquivos órfãos `scratch.java` e `WIKI_SUMMARY.md` do repositório (`git rm scratch.java WIKI_SUMMARY.md`).
- [x] 5.2 Podar de `AGENTS.md` e `openspec/config.yaml` as regras já enforçadas deterministicamente pelo build (isolamento de repositories DDD, isolamento de `web`, DTOs `record` e proibição de comentários em testes), mantendo regras semânticas/LGPD/transacionais e adicionando em `AGENTS.md` o protocolo de retroalimentação contínua para converter falhas recorrentes em regras executáveis.

## 6. Verificação Final Obrigatória

- [x] 6.1 Executar `./gradlew build` garantindo aprovação completa de compilação, testes unitários (`units/`), testes de integração (`integrations/` incluindo `OpenApiContractIntegrationTest`), suíte ArchUnit (`architecture/`), `checkstyleMain`, `checkstyleTest`, `checkTestComments` (0 warnings), `SpotBugs` e `PMD`.
- [x] 6.2 Executar `openspec validate --specs --strict` e `openspec validate "deterministic-engineering-guardrails" --strict` confirmando zero erros antes da revisão do PR.
