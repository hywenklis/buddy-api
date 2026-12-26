# Tasks

## 1. OpenSpec e classificação de falhas

- [x] 1.1 Criar proposal, design, tasks e delta spec `engineering/external-integration-resilience`.
- [x] 1.2 Criar exceções genéricas de integração externa em `commons/exceptions` e política reutilizável em `integrations/clients/configs/resilience`.
- [x] 1.3 Atualizar `ApiClientExecutor` para classificar pela segurança da operação, sem cadeias de decisão específicas do Manager, com testes genéricos e específicos.

## 2. Resilience4j na Manager API

- [x] 2.1 Configurar a política compartilhada `externalIntegration` em `application.yml`, instância `managerApi` herdando dela, perfil local herdando sem duplicar e perfil de teste com janela e esperas menores.
- [x] 2.2 Aplicar `@Retry` e `@CircuitBreaker` com fallback seguro em `ManagerResilientOperations`, com instâncias separadas para login e gateway.
- [x] 2.3 Registrar `Retryer.NEVER_RETRY` em `FeignConfig` e cobrir a fiação em testes `units/`.
- [x] 2.4 Remover `@Async` redundante de `ManagerService.sendEmailNotification`, ajustar `EmailSenderImpl` e atualizar testes `units/`.

## 3. Testes de comportamento

- [x] 3.1 Criar teste de integração WireMock em `integrations/clients/` provando `503`, `503`, `200` com exatamente 3 chamadas.
- [x] 3.2 Provar que `400` gera 1 chamada, não repete e não registra falha no Circuit Breaker.
- [x] 3.3 Provar abertura do Circuit Breaker, fallback sem nova chamada ao cliente e comportamento de cada tentativa na janela.
- [x] 3.4 Provar que timeout ambíguo de e-mail não é repetido.

## 4. Verificação final obrigatória

- [ ] 4.1 Executar os testes novos e `./gradlew build` completo.
- [x] 4.2 Executar `openspec validate --specs --strict` quando o CLI estiver disponível e registrar o resultado real.
- [ ] 4.3 Arquivar a change sincronizando a spec canônica, sem push e sem abrir PR.
