# Proposal

## Why

A integração com a Manager API, responsável pela autenticação externa e pelo disparo de e-mails, ainda não possui Retry nem Circuit Breaker nas chamadas HTTP. Uma falha transitória encerra a operação na primeira tentativa e, no fluxo de e-mail, a combinação de `@Async` no `ManagerService` com o retorno ignorado pelo `EmailSenderImpl` pode registrar sucesso sem confirmação do gateway. A issue #184 pede tolerância a falhas transitórias sem repetir erros definitivos nem duplicar e-mails.

## What Changes

- Configurar uma política Resilience4j compartilhada `externalIntegration` e a instância `managerApi` herdando dela. Novas integrações criam apenas a própria instância com `base-config: externalIntegration`, sem duplicar a política.
- Classificar falhas de qualquer integração externa pela segurança da operação, idempotente ou não idempotente, distinguindo falha transitória repetível, falha transitória não repetível e erro definitivo, com exceções e fallback genéricos reutilizáveis.
- Aplicar `@Retry` e `@CircuitBreaker` nos métodos públicos do `ManagerService`, mantendo a interface Feign sem anotações de resiliência.
- Restringir a repetição do envio de e-mail a `503` explícito e a falha de conexão anterior ao processamento, evitando duplicidade após timeout ambíguo.
- Remover o `@Async` redundante do `ManagerService.sendEmailNotification`, manter o async no `EmailSenderImpl` e registrar sucesso somente após a chamada síncrona ao gateway concluir.
- Desativar o `Retryer` interno do Feign para que apenas o Resilience4j controle as tentativas.
- Adicionar testes de integração com WireMock e testes unitários de classificação, fallback e fluxo de e-mail.

## Capabilities

### New Capabilities

- `engineering/external-integration-resilience`: Define Retry, Circuit Breaker, classificação de falhas, fallback e observabilidade segura para integrações HTTP externas, começando pela Manager API.

### Modified Capabilities

Nenhuma capability funcional existente muda de contrato HTTP.

## Impact

- **Bounded contexts / camadas impactados:** `com.buddy.api.integrations.clients.manager`, `com.buddy.api.integrations.clients.configs`, `com.buddy.api.commons.exceptions` e `com.buddy.api.domains.account.email.services.impl`.
- **Configuração:** política comum em `application.yml`, herdada pelo perfil `local`; `application-local.yml` guarda somente o que é do ambiente local. O perfil de teste sobrescreve janela e esperas para testes determinísticos.
- **Testes:** `units/` para classificação e fluxo de e-mail; `integrations/clients/` com WireMock para Retry, Circuit Breaker e fallback.
- **Contrato HTTP:** sem alteração de rotas, payloads ou snapshot OpenAPI.

## Out of Scope (Fora de Escopo)

- Fila, outbox ou garantia de entrega de e-mail.
- Chave de idempotência no gateway da Manager API.
- Mudanças no `buddy-client` ou em endpoints públicos.
- Publicação, push ou abertura de PR sem revisão do mantenedor.
