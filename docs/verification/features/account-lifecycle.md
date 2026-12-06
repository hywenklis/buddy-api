# Jornada: Ciclo de Conta e Notificações

## Sub-features Cobertas

1. **Recusa de cadastro sem aceite dos termos de uso**:
   - `POST /api/v1/accounts/register` com `termsOfUserConsent: false` → `400`.
2. **Cadastro válido com disparo pós-commit (`AFTER_COMMIT`) via Feign → WireMock**:
   - Limpeza prévia do journal do WireMock (`DELETE http://localhost:8089/__admin/requests` → `200`).
   - `POST /api/v1/accounts/register` com e-mail sintético único (`verify+<timestamp>@example.com`), `phoneNumber` numérico, senha válida e `termsOfUserConsent: true` → `201`.
   - Polling em `GET http://localhost:8089/__admin/requests` confirma recebimento de `POST /v1/gateway` contendo o e-mail sintético exato desta execução (`verify+<timestamp>@example.com`) em `recipients`.

## Como Exercitar

```bash
java scripts/verify/VerifyRuntime.java accounts
```

## Gotchas Conhecidos

- Sempre use um e-mail sintético único por execução para não colidir com contas pré-existentes no Postgres local (`buddy-pgdata`). Execuções repetidas acumulam contas sintéticas `verify+<timestamp>@example.com` no volume `buddy-pgdata` (limpável via `docker compose down -v` quando necessário).
- Limpar o journal (`DELETE /__admin/requests`) ajuda a manter o log limpo, mas **não basta por si só** caso uma entrega assíncrona atrasada de execução anterior chegue durante o polling; por isso, `VerifyRuntime.java` exige correlação pelo e-mail único da execução atual.
