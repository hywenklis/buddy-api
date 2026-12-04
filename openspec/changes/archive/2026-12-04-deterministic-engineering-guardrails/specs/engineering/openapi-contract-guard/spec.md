# OpenAPI Contract Guard Specification

## Purpose

Manter um snapshot determinístico e versionado da especificação OpenAPI do `buddy-api` e detectar automaticamente drift de contrato ou breaking changes incompatíveis antes do merge, protegendo o repositório separado `buddy-client`.

## ADDED Requirements

### Requirement: Deterministic Versioned OpenAPI Snapshot

O sistema SHALL manter um snapshot canônico da especificação OpenAPI em `docs/openapi/openapi.json` cujo conteúdo gerado a partir da aplicação seja determinístico e independente de metadados voláteis de build, como timestamp de compilação ou versão dinâmica de snapshot Git.

#### Scenario: Geração determinística entre execuções consecutivas

- **WHEN** o contrato OpenAPI é extraído e normalizado em execuções distintas sem alterações em endpoints, parâmetros, schemas ou códigos de status
- **THEN** a representação JSON normalizada e ordenada SHALL ser idêntica byte a byte ao snapshot versionado em `docs/openapi/openapi.json`.

#### Scenario: Contrato da aplicação corresponde ao snapshot versionado

- **WHEN** o build executa a verificação de contrato OpenAPI sem alterações pendentes nas rotas ou modelos HTTP
- **THEN** a verificação SHALL comparar o documento normalizado contra `docs/openapi/openapi.json` e aprovar o build sem modificações em disco.

### Requirement: Contract Drift Detection and Controlled Regeneration

O build do sistema SHALL falhar sempre que endpoints, parâmetros, payloads, headers ou respostas HTTP diferirem do snapshot `docs/openapi/openapi.json` versionado, exigindo regeneração explícita quando a alteração de contrato for intencional.

#### Scenario: Alteração em rota ou schema sem atualização do snapshot

- **WHEN** uma mudança adiciona, remove ou modifica qualquer endpoint, parâmetro ou schema exposto na API sem atualizar `docs/openapi/openapi.json`
- **THEN** o teste de contrato OpenAPI SHALL falhar o build informando o drift encontrado e o comando explícito para regenerar o snapshot.

#### Scenario: Regeneração explícita autorizada

- **WHEN** o mantenedor executa o comando de atualização explícita do snapshot OpenAPI durante o desenvolvimento
- **THEN** o arquivo `docs/openapi/openapi.json` SHALL ser regravado em formato determinístico para revisão em diff no Pull Request.

### Requirement: Breaking Change Detection in Pull Requests

O pipeline de integração contínua SHALL comparar `docs/openapi/openapi.json` da branch de Pull Request contra o snapshot da branch base de destino para identificar alterações incompatíveis de contrato com o `buddy-client`.

#### Scenario: Mudança retrocompatível no contrato HTTP

- **WHEN** um Pull Request adiciona apenas novos endpoints opcionais ou novos campos opcionais em respostas preservando rotas, parâmetros obrigatórios e campos existentes
- **THEN** a verificação de compatibilidade no CI SHALL passar sem acusar breaking change.

#### Scenario: Alteração incompatível no contrato HTTP sem aprovação explícita

- **WHEN** um Pull Request remove ou renomeia endpoint existente, remove ou altera tipo de campo em resposta, torna obrigatório um campo de entrada antes opcional ou altera códigos de status esperados
- **THEN** a verificação de compatibilidade SHALL falhar o check no CI listando as quebras detectadas para revisão explícita antes do merge.
