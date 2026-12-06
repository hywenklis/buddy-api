# Jornada: Autenticação e Segurança de Sessão

## Sub-features Cobertas

1. **CORS para o `buddy-client` local**:
   - `GET /api/v2/pets` com `Origin: http://localhost:3000` → `200` e header `Access-Control-Allow-Origin: http://localhost:3000`.
2. **Login cookie-only**:
   - `POST /api/v1/auth/login` com `test_user@example.com` / `Buddy@123` → `200`.
   - Corpo JSON contém `profiles` e **não** contém `accessToken` nem `refreshToken`.
   - Headers `Set-Cookie` definem `access_token` e `refresh_token` com `HttpOnly`.
3. **Refresh com rotação de cookies (`204 No Content`)**:
   - `POST /api/v1/auth/refresh` enviando `Cookie: refresh_token=<token>` → `204` com corpo vazio e novos headers `Set-Cookie`.
4. **Logout e revogação na blocklist Redis**:
   - `POST /api/v1/auth/logout` com os cookies rotacionados → `204` e `Set-Cookie` expirando os cookies (`Max-Age=0` ou `Expires` em `1970` via `Rfc6265CookieProcessor` do Tomcat).
   - Reuso do `refresh_token` anterior em `POST /api/v1/auth/refresh` → `401`.

## Como Exercitar

```bash
java scripts/verify/VerifyRuntime.java auth
```

## Gotchas Conhecidos

- `CookieFactory` configura `Secure` nos cookies `access_token` e `refresh_token`. Clientes HTTP que seguem RFC restrita (como `java.net.CookieManager` ou navegadores fora de origem segura customizada) não reenviam cookies `Secure` em `http://localhost:8080`; em scripts locais, extraia o valor do `Set-Cookie` e envie o header `Cookie` explicitamente.
- Existe rate limiting por e-mail/IP (5 tentativas por minuto). Evite disparar loops repetidos de login inválido com o mesmo usuário.
