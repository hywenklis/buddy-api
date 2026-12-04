# Design

## Context

O `buddy-api` já conta com uma base forte de qualidade estática (`Checkstyle 13.3.0` com `maxWarnings = 0`, `SpotBugs` com `Effort.MAX` + `FindSecBugs`, `PMD 7.22.0`), testes com `Testcontainers` + `WireMock` (`IntegrationTestAbstract`) e pipeline CI/CD completo em `.github/workflows/cicd-pipeline.yml`. Contudo, as invariantes arquiteturais DDD, o padrão de `record` para DTOs/requests/responses, a proibição de comentários em testes, a validação do OpenSpec e a proteção do contrato HTTP para o repositório separado `buddy-client` ainda dependem de disciplina manual guiada por ~28 KB de prosa.

## Goals / Non-Goals

**Goals:**
- Tornar verificáveis no `./gradlew build` as fronteiras DDD entre bounded contexts, o isolamento da camada `web` e a disciplina de `record` via **ArchUnit**.
- Eliminar a violação inter-domínio existente em `CreatePetImpl` (`domains.pet` → `ShelterRepository`) passando pelo serviço `FindShelter` (`domains.shelter`).
- Versionar um snapshot determinístico do OpenAPI em `docs/openapi/openapi.json` e detectar drift no build local e breaking changes em PRs contra o `buddy-client`.
- Impor deterministicamente a proibição de comentários em `src/test/java` sem duplicar os 357 lines de `config/checkstyle/checkstyle.xml`.
- Rodar `openspec validate --specs --strict` no job `validate_pr` do CI.
- Remover `scratch.java` e `WIKI_SUMMARY.md` e podar prosa redundante em `AGENTS.md` e `openspec/config.yaml`.

**Non-Goals:**
- Implantar verificação em runtime contra `compose.yml` / Feature Map (etapa futura).
- Introduzir verificação formal (TLA+, Lean 4) ou orquestração externa (`noodle`).
- Modificar o repositório `buddy-client` ou alterar endpoints/payloads públicos existentes.

## Decisions

### 1. Arquitetura Executável com ArchUnit (`com.tngtech.archunit:archunit-junit5`)

- **Decisão:** Adicionar `com.tngtech.archunit:archunit-junit5` em `testImplementation` no `build.gradle` e criar a suíte `src/test/java/com/buddy/api/architecture/` com 3 classes focadas (usando `@AnalyzeClasses(packages = "com.buddy.api", importOptions = ImportOption.DoNotIncludeTests.class)`):
  1. `DddBoundariesArchTest`: para cada bounded context `ctx` em `com.buddy.api.domains.<ctx>..`, proibir dependência direta de qualquer outro `domains.<other>..` (ou `web`/`integrations`) sobre `domains.<ctx>.repositories..` (permitindo acesso apenas ao próprio contexto). A mensagem `.because(...)` orienta explicitamente a criação ou uso de interface em `domains.<ctx>.services`.
  2. `WebLayerArchTest`: proibir que `com.buddy.api.web..` acesse `..domains..repositories..`, `..domains..entities..` ou `..integrations.clients..`, direcionando para interfaces de `domains.*.services` e mappers em `web.*.mappers`.
  3. `DtoDesignArchTest`: exigir que classes em `..dtos..`, `..requests..` e `..responses..` sejam Java `record`s (`.should().beRecords()`), permitindo apenas as 2 exceções legítimas já presentes no código:
     - `com.buddy.api.domains.authentication.dtos.AuthenticatedUser` (implementa `UserDetails` do Spring Security);
     - `com.buddy.api.web.accounts.requests.PasswordPolicy` (classe `final` utilitária de constantes de Bean Validation).
- **Alternativa considerada:** Regras customizadas de Checkstyle/PMD. **Rejeitada** porque ArchUnit analisa bytecode compilado, resolve tipos genéricos e pacotes inteiros com poucas linhas e executa em menos de 2 segundos dentro de `./gradlew test`.

### 2. Correção Cirúrgica de `CreatePetImpl`

- **Situação atual:** `com.buddy.api.domains.pet.services.impl.CreatePetImpl` injeta `com.buddy.api.domains.shelter.repositories.ShelterRepository` diretamente para buscar `ShelterEntity` via `findById(petDto.shelterId())` e associar em `PetEntity.setShelter(shelter)`.
- **Decisão:** Seguir exatamente a convenção de `FindAccount` / `FindAccountImpl` (onde a própria implementação do serviço encapsula suas regras e exceções de domínio, sem delegar `orElseThrow` para o chamador):
  - Adicionar `ShelterEntity findById(UUID shelterId)` em `com.buddy.api.domains.shelter.services.FindShelter` e implementá-lo em `FindShelterImpl` lançando `NotFoundException("shelterId", "Shelter not found")` quando `shelterId` for nulo ou não encontrado em `shelterRepository.findById(shelterId)`.
  - Substituir `ShelterRepository` por `FindShelter` em `CreatePetImpl`, consumindo diretamente `final var shelter = findShelter.findById(petDto.shelterId());`.
  - Atualizar `src/test/java/com/buddy/api/units/domains/services/impl/CreatePetTest.java` e cobrir o novo método (incluindo os cenários de `NotFoundException`) em `src/test/java/com/buddy/api/units/domains/services/impl/FindShelterTest.java`.
- **Risco/Trade-off:** Retorna `ShelterEntity` no contrato de serviço interno (como `FindProfile.findById`), preservando mapeamento JPA `@ManyToOne` de `PetEntity` sem alteração de schema ou impacto em `pets-v1`.

### 3. OpenAPI Contract Guard (`docs/openapi/openapi.json` + Breaking-Change Check)

- **Armadilha descoberta no código:** `SwaggerApiConfig` (`com.buddy.api.commons.configurations.swagger.SwaggerApiConfig`) concatena `buildProperties.getVersion()` e `buildProperties.getTime().atZone(ZoneId.systemDefault())` dentro de `OpenAPI.info.description` e `OpenAPI.info.version`. Sem normalização, cada build geraria um `/v3/api-docs` diferente.
- **Decisão em 2 níveis (sem alterar o runtime do Swagger em produção):**
  1. **Drift check no build (`OpenApiContractIntegrationTest`):** Teste em `src/test/java/com/buddy/api/integrations/contracts/OpenApiContractIntegrationTest.java` estendendo `IntegrationTestAbstract`. Faz `mockMvc.perform(get("/v3/api-docs"))`, parseia o JSON via Jackson `ObjectMapper` com `SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS` e `INDENT_OUTPUT`, normaliza `info.version` para `"contract-snapshot"` e remove o trecho dinâmico `| Build Time: ...` (ou normaliza `info.description` preservando o prefixo estático), garantindo saída determinística byte a byte.
     - Em modo padrão (`./gradlew build`), compara a string normalizada contra `docs/openapi/openapi.json` e falha com diff claro + instrução para rodar `./gradlew test --tests "*OpenApiContractIntegrationTest" -Dopenapi.update=true`.
     - Quando `-Dopenapi.update=true` é passado explicitamente, grava `docs/openapi/openapi.json` formatado com UTF-8 e newline final.
  2. **Breaking-change check no CI (`validate_pr`):** No `.github/workflows/cicd-pipeline.yml` (que já usa `fetch-depth: 0`), verificar se `origin/${GITHUB_BASE_REF}:docs/openapi/openapi.json` existe; quando existir, comparar contra o `docs/openapi/openapi.json` do PR usando `oasdiff breaking` (via release/action oficial **pinada por commit SHA** no momento da aplicação). Na primeira PR que introduzir `docs/openapi/openapi.json`, o arquivo ainda não existirá na base e o step registra aviso informativo sem falhar.
- **Alternativa considerada:** Remover `Build Time` de `SwaggerApiConfig`. **Rejeitada** para não alterar metadados visíveis no Swagger UI em runtime sem necessidade.

### 4. Proibição Determinística de Comentários em `src/test/java`

- **Decisão:** Criar um arquivo enxuto `config/checkstyle/checkstyle-test-comments.xml` (~15 linhas) usando o módulo `RegexpSingleline` do Checkstyle 13.3.0 para proibir linhas iniciando com `//` ou `/*` (`^\s*(//|/\*)`) em arquivos `.java`, com mensagem orientando o uso de `@DisplayName` ou extração de método auxiliar.
- **Integração no Gradle:** Registrar uma task dedicada `checkTestComments` (tipo `Checkstyle`) apontando para `sourceSets.test.java`, com `configFile = file("${rootProject.projectDir}/config/checkstyle/checkstyle-test-comments.xml")` e `maxWarnings = 0`, vinculada a `tasks.named('check').configure { dependsOn('checkTestComments') }`.
- **Por que não duplicar `checkstyle.xml`?** Evita manter duas cópias das 357 linhas de Google Java Style e mantém `checkstyleMain` e `checkstyleTest` com o mesmo estilo base.
- **Limpeza imediata:** Remover os comentários dos 7 arquivos já detectados:
  - `src/test/java/com/buddy/api/integrations/web/account/controller/AccountBlockReasonEntityTest.java`
  - `src/test/java/com/buddy/api/integrations/web/shelter/controller/ShelterMemberEntityTest.java`
  - `src/test/java/com/buddy/api/units/domains/annotations/validators/UniqueValidatorTest.java`
  - `src/test/java/com/buddy/api/units/domains/image/ImageEntityTest.java`
  - `src/test/java/com/buddy/api/units/domains/services/impl/CreatePetTest.java`
  - `src/test/java/com/buddy/api/units/domains/services/impl/CreateProfileTest.java`
  - `src/test/java/com/buddy/api/units/domains/services/impl/FindShelterTest.java`

### 5. Validação OpenSpec no CI e Higiene de Prosa

- **OpenSpec no CI:** Adicionar step no job `validate_pr` de `.github/workflows/cicd-pipeline.yml` instalando a CLI `@fission-ai/openspec` (com `actions/setup-node` pinado por commit SHA) e executando `openspec validate --specs --strict`.
- **Higiene do repositório:** Remover `scratch.java` (`git rm scratch.java`) e `WIKI_SUMMARY.md` (`git rm WIKI_SUMMARY.md`).
- **Poda de prosa:**
  - Em `AGENTS.md` e `openspec/config.yaml`, remover ou sintetizar lembretes que agora falham automaticamente no build (isolamento DDD de repositories, `web` sem repository/entidade, DTOs `record`, zero comentários em teste) mantendo apenas o que depende de semântica ou não é verificável por ferramenta: fluxo OpenSpec, invariantes LGPD (`TermsAcceptanceEntity` imutável, `SecurityAuditEventEntity` + `IpAddressEncryptor`), transações (`AFTER_COMMIT`), estratégia de cache/rate limiting (`TokenBlocklistService`, `@RateLimited`), Gitflow e convenções de teste/mocking.
  - Adicionar seção explícita de **retroalimentação contínua** em `AGENTS.md`: todo erro recorrente de agente ou revisão de PR deve virar regra em ArchUnit, Checkstyle, PMD ou teste automatizado antes de virar linha nova em Markdown.

## Risks / Trade-offs

- **Tempo do `OpenApiContractIntegrationTest`:** Ao estender `IntegrationTestAbstract`, o teste reutiliza o contexto Spring + Testcontainers já inicializado na suíte de integração, adicionando overhead mínimo por reutilização de contexto do Spring TestContext Framework.
- **Falso negativo/positivo de `RegexpSingleline` em comentários de teste:** A regex `^\s*(//|/\*)` não captura comentários inline após código (ex.: `foo(); // bar`), mas evita falsos positivos em URLs dentro de strings JSON/HTTP nos testes. Caso comentários inline surjam no futuro, a regra pode evoluir para um detector baseado em lexer Java.
- **Pinagem de SHA no GitHub Actions:** O `validate_pr` exige commit SHA exato para `actions/setup-node` e para a action/ferramenta `oasdiff`; os SHAs devem ser consultados na origem oficial no momento da implementação (sem reutilizar SHAs antigos ou não verificados).
