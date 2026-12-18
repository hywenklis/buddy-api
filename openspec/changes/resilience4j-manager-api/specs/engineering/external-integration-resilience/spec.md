# External Integration Resilience Specification

## Purpose

Definir tolerância segura a falhas transitórias em integrações HTTP externas, começando pela Manager API, usando Resilience4j sem repetir erros definitivos, sem duplicar e-mails após timeout ambíguo e sem registrar dados sensíveis.

## ADDED Requirements

### Requirement: Retry somente em falha transitória segura

O sistema SHALL repetir chamadas a uma integração externa no máximo 3 vezes, com backoff exponencial, somente quando a falha for transitória e a repetição for segura para a operação.

#### Scenario: Login recebe falhas transitórias e depois sucesso

- **WHEN** o login na Manager API responde `503` duas vezes e depois `200`
- **THEN** o sistema SHALL realizar exatamente 3 chamadas HTTP
- **AND** SHALL retornar o token da resposta de sucesso.

#### Scenario: Erro definitivo não é repetido

- **WHEN** a Manager API responde `400`, `401`, `403` ou `404`
- **THEN** o sistema SHALL realizar somente 1 chamada HTTP
- **AND** SHALL propagar `ExternalIntegrationException` com o status original.

#### Scenario: Timeout ambíguo de e-mail não duplica envio

- **WHEN** o envio de e-mail excede o timeout de leitura ou recebe `502` ou `504`
- **THEN** o sistema SHALL NOT repetir o envio automaticamente
- **AND** SHALL registrar a falha como transitória para o Circuit Breaker.

#### Scenario: Falha explícita de indisponibilidade de e-mail pode repetir

- **WHEN** o envio de e-mail recebe `503` explícito ou falha de conexão anterior ao processamento
- **THEN** o sistema SHALL repetir dentro do limite configurado.

### Requirement: Circuit Breaker protege a Manager API

O sistema SHALL abrir o Circuit Breaker `managerApi` do gateway quando a taxa de falhas transitórias do gateway atingir o limiar configurado e SHALL rejeitar novas chamadas ao gateway durante o período aberto sem chamar o cliente Feign. O login SHALL usar a instância separada `managerApiLogin`, herdando a mesma política, para que falhas só de login não recusem um envio com token válido em cache.

#### Scenario: Circuito aberto usa fallback sem chamar o cliente

- **WHEN** o Circuit Breaker está aberto e uma nova operação é solicitada
- **THEN** o sistema SHALL NOT chamar o `ManagerClient`
- **AND** SHALL propagar falha `503` sem simular sucesso.

#### Scenario: Circuito de login aberto não bloqueia token em cache

- **WHEN** o Circuit Breaker `managerApiLogin` está aberto e existe token válido em cache
- **THEN** o sistema SHALL enviar pelo gateway usando o token em cache
- **AND** SHALL NOT chamar o login.

#### Scenario: Erro do cliente não abre o circuito

- **WHEN** a Manager API responde erro `4xx`
- **THEN** o Circuit Breaker SHALL NOT registrar a chamada como falha do provedor.

### Requirement: Fallback e logs sem dados sensíveis

O fallback SHALL registrar operação, tipo de exceção e status quando disponível, sem destinatários, corpo de e-mail, token ou credenciais, e SHALL propagar a falha ao chamador. O decoder de erro do Feign SHALL NOT registrar o corpo bruto da resposta de erro.

#### Scenario: Falha de envio não registra sucesso

- **WHEN** o gateway de e-mail falha após as tentativas permitidas
- **THEN** o fluxo SHALL registrar a falha
- **AND** SHALL NOT registrar que o e-mail foi enviado com sucesso.

### Requirement: Política reutilizável por novas integrações

O sistema SHALL oferecer classificação de falhas, exceções, fallback e configuração Resilience4j compartilhada para integrações externas. Uma nova integração SHALL reutilizar a política pela segurança da operação e por uma instância própria herdando `externalIntegration`, sem duplicar a lógica de classificação.

#### Scenario: Nova integração reutiliza a política comum

- **WHEN** uma nova integração externa declara uma operação idempotente e uma instância com `base-config: externalIntegration`
- **THEN** falhas transitórias seguras SHALL ser classificadas como repetíveis
- **AND** o fallback SHALL propagar falha sem simular sucesso.

### Requirement: Controle único de tentativas

O Feign SHALL NOT repetir chamadas por conta própria. O Resilience4j SHALL ser o único mecanismo de Retry da integração com a Manager API.

#### Scenario: Falha repetível é controlada somente pelo Resilience4j

- **WHEN** uma operação elegível recebe falha transitória repetível
- **THEN** o número de chamadas HTTP SHALL ser limitado pela instância `managerApi` do Resilience4j
- **AND** o Feign SHALL NOT acrescentar tentativas próprias.
