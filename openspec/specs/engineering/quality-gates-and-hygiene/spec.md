# Quality Gates and Repository Hygiene Specification

## Purpose

Integrar a validação estrita das especificações OpenSpec no CI, proibir deterministicamente comentários explicativos em código de produção e comentários em código de teste e eliminar artefatos órfãos e instruções duplicadas em prosa já garantidas por ferramenta.

## Requirements

### Requirement: Deterministic Prohibition of Explanatory Comments in Production Code

O build do sistema SHALL proibir deterministicamente comentários de bloco/Javadoc (`/* ... */`, `/** ... */`) e comentários de linha explicativos (`// ...`) em arquivos Java sob `src/main/java`, permitindo apenas comentários `// TODO` rastreáveis e diretivas de supressão `// CHECKSTYLE.OFF`, `// CHECKSTYLE.ON` e `// CHECKSTYLE.SUPPRESS`.

#### Scenario: Código de produção sem comentários explicativos ou com TODO rastreável

- **WHEN** os arquivos Java em `src/main/java` não contêm comentários de bloco/Javadoc e possuem apenas código autodescritivo, comentários `// TODO` rastreáveis ou diretivas `// CHECKSTYLE.(OFF|ON|SUPPRESS)`
- **THEN** a tarefa `checkMainComments` no build SHALL passar com zero violações e zero warnings.

#### Scenario: Adição de comentário explicativo ou de bloco em código de produção

- **WHEN** um desenvolvedor ou agente insere um comentário explicativo (`// ...` que não seja `TODO` nem diretiva `CHECKSTYLE.*`) ou qualquer comentário de bloco/Javadoc (`/* ... */`, `/** ... */`) em `src/main/java`
- **THEN** a tarefa `checkMainComments` SHALL falhar o build indicando o arquivo, a linha e a instrução de que comentários explicativos são proibidos em `src/main/java`, sendo permitido apenas `// TODO` rastreável.

### Requirement: Deterministic Prohibition of Comments in Test Code

O build do sistema SHALL proibir deterministicamente comentários de linha ou de bloco em arquivos de código de teste sob `src/test/java`, mantendo a suíte de testes autodescritiva por meio de `@DisplayName` e nomes de métodos claros.

#### Scenario: Código de teste sem comentários

- **WHEN** todos os arquivos Java em `src/test/java` contêm apenas código executável, anotações e asserções sem `//` ou `/* ... */`
- **THEN** a verificação estática de testes no build SHALL passar com zero violações e zero warnings.

#### Scenario: Adição de comentário em arquivo de teste

- **WHEN** um desenvolvedor ou agente insere um comentário (`//` ou `/*`) em qualquer arquivo sob `src/test/java`
- **THEN** a tarefa de análise estática de testes SHALL falhar o build indicando o arquivo, a linha e a instrução para remover o comentário e usar `@DisplayName` ou extração de método auxiliar.

### Requirement: OpenSpec Strict Validation Gate in CI

O pipeline de Pull Request SHALL executar a validação estrita das especificações OpenSpec (`openspec validate --specs --strict`) e bloquear o merge em caso de inconsistência estrutural ou violação de schema.

#### Scenario: Specs válidas em Pull Request

- **WHEN** um Pull Request é aberto ou atualizado com especificações conformes sob `openspec/specs/`
- **THEN** o job de validação de PR SHALL executar `openspec validate --specs --strict` e concluir com código de saída zero.

#### Scenario: Spec malformada ou inválida em Pull Request

- **WHEN** uma alteração introduz especificação inválida segundo `openspec validate --specs --strict`
- **THEN** o job de validação de PR SHALL falhar o workflow antes do merge exibindo os erros reportados pela CLI.

### Requirement: Repository Hygiene and Non-Redundant Documentation

O repositório SHALL permanecer livre de arquivos de rascunho ou resumos gerados órfãos na raiz e concentrar em documentação em prosa apenas restrições não verificáveis por compilador, linter ou teste automatizado, mantendo um ciclo explícito para converter erros recorrentes em checagens determinísticas.

#### Scenario: Remoção de artefatos órfãos e poda de prosa redundante

- **WHEN** a higiene do repositório é aplicada
- **THEN** `scratch.java` e `WIKI_SUMMARY.md` SHALL ser removidos da raiz do repositório
- **AND** `AGENTS.md` e `openspec/config.yaml` SHALL evitar duplicar regras arquiteturais já aplicadas automaticamente pelo build, documentando o processo de promoção de falhas recorrentes de agentes para regras determinísticas.

### Requirement: Elimination of Stale Root Shadow Documentation

O repositório SHALL remover documentos legados duplicados ou defasados na raiz cujas decisões arquiteturais, diagramas e padrões vivos estejam preservados em fontes versionadas do repositório (`openspec/`, `docs/`) ou nos guardrails determinísticos de build.

#### Scenario: Remoção de guias legados defasados na raiz

- **WHEN** a higiene documental da Fase 2 é aplicada
- **THEN** `architecture.md` e `best_practices.md` SHALL ser removidos da raiz do repositório
- **AND** os três diagramas Mermaid C4 do antigo `architecture.md` (Context, Container e Component) SHALL ser preservados e atualizados em `docs/architecture/c4-diagrams.md`
- **AND** `AGENTS.md` e `openspec/config.yaml` SHALL referenciar apenas fontes vivas versionadas do repositório (como `openspec/`, `docs/openapi/openapi.json`, `docs/architecture/` e `docs/verification/`).
