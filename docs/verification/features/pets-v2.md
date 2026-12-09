# Jornada: Catálogo e Gestão de Pets V2

## Sub-features Cobertas

1. **Listagem paginada pública (`GET /api/v2/pets`)**:
   - Retorna `200` com conteúdo populado pelos 24 pets carregados via `./gradlew seedLocal`.
2. **Consulta por identificador (`GET /api/v2/pets/{id}`)**:
   - Extrai um UUID real retornado pela listagem e valida retorno `200` com o mesmo `id`.
3. **Barreira de autorização RBAC (`POST /api/v2/pets/register`)**:
   - Conta `test_user@example.com` (`USER`, sem papel `SHELTER`) tentando cadastrar pet V2 com payload válido recebe `403`.

## Como Exercitar

```bash
java scripts/verify/VerifyRuntime.java pets
```

## Gotchas Conhecidos

- Em um banco local recém-criado, o endpoint `GET /api/v2/pets` retorna lista vazia até a execução de `./gradlew seedLocal` (que exige a API já inicializada ao menos uma vez para rodar o Flyway).
- Ao encerrar testes autenticados com `test_user@example.com`, execute `POST /api/v1/auth/logout` para não deixar tokens ativos desnecessariamente.
