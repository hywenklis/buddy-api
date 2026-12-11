# Jornada: Autenticação e Segurança de Sessão

## Sub-features Cobertas

1. **CORS para o `buddy-client` local**:
   - `GET /api/v2/pets` com `Origin: http://localhost:3000` → `200` e header `Access-Control-Allow-Origin: http://localhost:3000`.
2. **Proteção de `/v1/auth/me` sem sessão**:
   - `GET /api/v1/auth/me` sem cookie/header → `401` com `access-token` em `errors[].field` do `ErrorResponse`.
3. **Login cookie-only + consulta da sessão atual**:
   - `POST /api/v1/auth/login` com `test_user@example.com` / `Buddy@123` → `200`.
   - Corpo JSON contém `profiles` e **não** contém `accessToken` nem `refreshToken`.
   - Headers `Set-Cookie` definem `access_token` e `refresh_token` com `HttpOnly`.
   - `GET /api/v1/auth/me` com `Cookie: access_token=<token>` → `200` validando `accountId` (`5eed0000-0000-4000-8000-000000000003`), `email` (`test_user@example.com`), `isVerified: true` e o array `profiles`.
4. **Refresh com rotação real de cookies (`204 No Content`)**:
   - `POST /api/v1/auth/refresh` enviando `Cookie: refresh_token=<token>` → `204` com corpo vazio e novos headers `Set-Cookie` (`access_token` e `refresh_token` com `HttpOnly`, e novo `refresh_token` distinto do anterior).
5. **Logout e revogação na blocklist Redis**:
   - `POST /api/v1/auth/logout` com os cookies rotacionados → `204` e `Set-Cookie` expirando os cookies (`Max-Age=0` ou `Expires` em `1970` via `Rfc6265CookieProcessor` do Tomcat).
   - Reuso do `refresh_token` rotacionado em `POST /api/v1/auth/refresh` → `401`.

## Como Exercitar

```bash
java scripts/verify/VerifyRuntime.java auth
```

## Gotchas Conhecidos

- `CookieFactory` configura `Secure` nos cookies `access_token` e `refresh_token`. Clientes HTTP que seguem RFC restrita (como `java.net.CookieManager` ou navegadores fora de origem segura customizada) não reenviam cookies `Secure` em `http://localhost:8080`; em scripts locais, extraia o valor do `Set-Cookie` e envie o header `Cookie` explicitamente.
- **Consumo de rate limit por execuções válidas**: `RateLimitAspect` consome tokens antes da execução dos métodos. Como o perfil `local` configura `max-attempts: 5` em janelas de `1` minuto, cada execução de `auth` consome `1` token de login e `2` tokens de refresh; executar `auth` 3 vezes em menos de 1 minuto pode acionar `429 Too Many Requests` na checagem final de revogação em vez de `401`. Aguarde 1 minuto entre repetições rápidas ou remova apenas as chaves com prefixo `buddy-api:rate-limit:count:*` no Redis local (nunca limpe todo o Redis para preservar a blocklist de JWTs revogados).
