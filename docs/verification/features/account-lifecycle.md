# Jornada: Ciclo de Conta e Notificações

## Sub-features Cobertas

1. **Recusa de cadastro sem aceite dos termos de uso**:
   - `POST /api/v1/accounts/register` com `termsOfUserConsent: false` → `400`.
2. **Cadastro válido com disparo pós-commit (`AFTER_COMMIT`) via Feign → WireMock**:
   - Limpeza prévia do journal do WireMock (`DELETE http://localhost:8089/__admin/requests` → `200`).
   - `POST /api/v1/accounts/register` com e-mail sintético único (`verify+<timestamp>@example.com`), `phoneNumber` numérico, senha válida e `termsOfUserConsent: true` → `201`.
   - Polling em `GET http://localhost:8089/__admin/requests` confirma recebimento de `POST /v1/gateway` (notificação de verificação de e-mail enfileirada pelo cliente externo mockado).

## Como Exercitar

```bash
java scripts/verify/VerifyRuntime.java accounts
```

## Gotchas Conhecidos

- Sempre use um e-mail sintético único por execução para não colidir com contas pré-existentes no Postgres local (`buddy-pgdata`).
- Limpe o journal de requisições do WireMock (`DELETE /__admin/requests`) antes do `POST` para provar que a chamada `/v1/gateway` pertence à execução atual.
