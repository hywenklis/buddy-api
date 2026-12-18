# Tasks

## 1. OpenSpec e classificação de falhas

- [x] 1.1 Criar proposal, design, tasks e delta spec `engineering/external-integration-resilience`.
- [x] 1.2 Criar exceções de falha transitória repetível e não repetível em `commons/exceptions`.
- [x] 1.3 Atualizar `ApiClientExecutor` para classificar por operação e status ou causa de transporte, com testes em `units/clients/configs/executor/`.

## 2. Resilience4j na Manager API

- [x] 2.1 Configurar Retry e Circuit Breaker `managerApi` em `application.yml`, `application-local.yml` e `application-test.yml`.
- [x] 2.2 Aplicar `@Retry` e `@CircuitBreaker` com fallback seguro em `ManagerService`.
- [x] 2.3 Registrar `Retryer.NEVER_RETRY` em `FeignConfig` e cobrir a fiação em testes `units/`.
- [x] 2.4 Remover `@Async` redundante de `ManagerService.sendEmailNotification`, ajustar `EmailSenderImpl` e atualizar testes `units/`.

## 3. Testes de comportamento

- [x] 3.1 Criar teste de integração WireMock em `integrations/clients/` provando `503`, `503`, `200` com exatamente 3 chamadas.
- [x] 3.2 Provar que `400` gera 1 chamada, não repete e não registra falha no Circuit Breaker.
- [x] 3.3 Provar abertura do Circuit Breaker, fallback sem nova chamada ao cliente e comportamento de cada tentativa na janela.
- [x] 3.4 Provar que timeout ambíguo de e-mail não é repetido.

## 4. Verificação final obrigatória

- [ ] 4.1 Executar os testes novos e `./gradlew build` completo.
- [ ] 4.2 Executar `openspec validate --specs --strict` quando o CLI estiver disponível e registrar o resultado real.
- [ ] 4.3 Arquivar a change sincronizando a spec canônica, sem push e sem abrir PR.
