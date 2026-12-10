# Jornada: Termos de Uso e LGPD

## Sub-features Cobertas

1. **Proteção administrativa na criação de versões (`POST /api/v1/terms`)**:
   - Requisição sem autenticação com payload `CreateTermsVersionRequest` válido é rejeitada (`401` ou `403`).
2. **Provisionamento idempotente e consulta de termos ativos (`GET /api/v1/terms/active`)**:
   - Se `GET /api/v1/terms/active` retornar `404` em um banco local recém-subido, o fluxo autentica com `test_admin_user@example.com` (`ADMIN`), cria uma versão ativa em `POST /api/v1/terms` (`201`) e revalida `GET /api/v1/terms/active` (`200`).
   - Encerra a sessão administrativa via `POST /api/v1/auth/logout`.

## Como Exercitar

```bash
java scripts/verify/VerifyRuntime.java terms
```

## Gotchas Conhecidos

- As migrações Flyway criam a tabela `terms_version` vazia; a primeira consulta local em `GET /api/v1/terms/active` retorna `404` até existir uma versão ativa publicada por um usuário `ADMIN`.
- Registros em `terms_acceptance` representam recibo legal imutável (LGPD) com IP criptografado e não devem ser reaproveitados para eventos genéricos.
