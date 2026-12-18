# Design

## Contexto

O projeto usa Java 21, Spring Boot 4.2.0, Spring Cloud 2026.0.0, OpenFeign e Resilience4j 2.4.0. O único cliente Feign é `ManagerClient`, chamado pelo `ManagerService` através de `ApiClientExecutor`. Os timeouts de conexão e leitura já são centralizados em `FeignConfig`.

## Decisões

### Anotações no service

`@Retry` e `@CircuitBreaker` ficam nos métodos públicos de `ManagerResilientOperations`, um bean Spring comum interceptado por AOP. `ManagerService` orquestra cache de token e montagem do pedido fora das anotações. O login usa a instância `managerApiLogin` e o gateway usa `managerApi`, as duas herdando `externalIntegration`, para falha só de login não recusar envio com token em cache e falha de gateway não contar como falha de login. A interface Feign permanece apenas como contrato HTTP, sem fallback e sem depender da ordem de criação do proxy do OpenFeign.

A ordem padrão do Resilience4j é Retry por fora e Circuit Breaker por dentro. Portanto, cada tentativa é registrada pelo Circuit Breaker. `CallNotPermittedException` é ignorada pelo Retry para não repetir chamada rejeitada por circuito aberto.

### Classificação de falhas genérica

A camada `integrations/clients/configs/resilience` concentra a política reutilizável por qualquer integração externa. `OperationSafety` declara, em tabelas de status e de falhas de transporte, o que pode repetir em operação idempotente e em operação não idempotente. `ExternalFailureClassifier` traduz a falha para exceções genéricas de `commons/exceptions`:

- `RetryableExternalIntegrationException`: falha transitória que pode ser repetida com segurança.
- `TransientExternalIntegrationException`: falha transitória registrada pelo Circuit Breaker, mas não repetida.
- `ExternalIntegrationException`: erro definitivo, sem Retry e sem registro de falha do Circuit Breaker. `ManagerApiException` permanece como especialização compatível.

Em operação idempotente, como o login, timeout, falha de conexão e `502`, `503` e `504` são repetíveis. Em operação não idempotente, como o envio de e-mail, somente `503` explícito e falha de conexão comprovadamente anterior ao processamento são repetíveis. Timeout de leitura, `502` e `504` no envio são transitórios não repetíveis, porque o gateway pode ter processado o e-mail antes da resposta se perder. Erros `4xx` nunca são repetidos nem contam como falha do provedor. Uma nova integração informa o nome e a segurança de cada operação ao `ApiClientExecutor` e reutiliza classificação, exceções e `ExternalIntegrationFallback`, sem copiar cadeias de decisão.

### Configuração

A política compartilhada `externalIntegration` fica em `application.yml`, que vale para todos os perfis: 3 tentativas, espera inicial de 500 ms, backoff exponencial com multiplicador 2, Circuit Breaker com janela `COUNT_BASED` de 20 chamadas, mínimo de 10, limiar de 50 por cento, espera de 60 segundos em estado aberto, 3 chamadas em half-open e transição automática. As instâncias `managerApi` e `managerApiLogin` só declaram `base-config: externalIntegration`. Uma futura integração faz o mesmo com o próprio nome e sobrescreve apenas o que for diferente. `application-local.yml` é o perfil de desenvolvimento local, com banco, Redis, CORS e credenciais locais, e herda o `application.yml`, por isso não repete a política de resiliência. Em produção, o perfil `prod` recebe o restante do Config Server e também herda a política comum. O perfil de teste usa janela e esperas menores para testes determinísticos.

### Fallback e logs

O fallback do Circuit Breaker registra operação, tipo da exceção e status quando disponível, sem destinatários, corpo do e-mail, token ou credenciais. Ele nunca simula sucesso: relança a falha original ou traduz circuito aberto para `ExternalIntegrationException` com status `503`.

### Async

`EmailSenderImpl` continua `@Async`. `ManagerService.sendEmailNotification` passa a ser síncrono e retorna `void`, de modo que Retry, Circuit Breaker e exceção acontecem na thread async do chamador e o log de sucesso só ocorre após o gateway responder.

### Retryer do Feign

`FeignConfig` registra `Retryer.NEVER_RETRY`. Assim, o número de chamadas HTTP é controlado somente pelo Resilience4j e pode ser provado contando requisições no WireMock.

## Riscos

- Sem chave de idempotência no gateway, timeout ambíguo de e-mail não pode ser repetido com segurança.
- Cada tentativa conta no Circuit Breaker pela ordem padrão dos aspectos. Os testes registram esse comportamento de forma explícita.
- Garantia de entrega continua fora de escopo e exigiria outbox ou fila.
