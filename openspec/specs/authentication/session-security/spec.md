# Authentication Session Security Specification

## Purpose

Definir os requisitos de segurança de sessão JWT, emissão única de cookies de autenticação e inicialização automática de migrações Flyway no Spring Boot 4 para o `buddy-api`.

## Requirements

### Requirement: Millisecond Precision on Global Token Revocation

O sistema SHALL registrar e comparar a data de emissão de access e refresh tokens com precisão de milissegundos (`iatMs`) na verificação de revogação global por usuário, mantendo fallback para a claim `iat` padrão quando `iatMs` estiver ausente.

#### Scenario: Novo login no mesmo segundo após revogação global é aceito

- **WHEN** um usuário tem todas as sessões revogadas via `TokenBlocklistService.revokeAllUserTokens` e realiza novo login ou refresh dentro do mesmo segundo civil
- **THEN** o token recém-emitido com `iatMs` posterior ao timestamp de revogação SHALL ser aceito normalmente nas requisições autenticadas e no fluxo de refresh.

#### Scenario: Token emitido antes da revogação no mesmo segundo é rejeitado

- **WHEN** um token foi emitido com `iatMs` anterior ao timestamp registrado em `buddy-api:jwt:revoke_all:<email>` dentro do mesmo segundo civil
- **THEN** `JwtAuthenticationFilter` e `AuthServiceImpl.refreshToken` SHALL considerar o token revogado e rejeitar o seu uso.

#### Scenario: Token legado sem claim `iatMs` usa fallback de `iat`

- **WHEN** um token válido não possui a claim `iatMs`
- **THEN** o sistema SHALL utilizar `claims.getIssuedAt().toInstant().toEpochMilli()` para validar revogação global sem lançar exceção.

### Requirement: Single Strict Set-Cookie Header per Auth Cookie

O sistema SHALL emitir exatamente um header `Set-Cookie` para `access_token` e um header `Set-Cookie` para `refresh_token`, com os atributos `Path=/`, `HttpOnly`, `Secure` e `SameSite=Strict`, tanto na emissão quanto na invalidação.

#### Scenario: Emissão de cookies no login sem cabeçalhos duplicados

- **WHEN** `CookieFactory.addAuthCookies` grava os cookies de autenticação na resposta HTTP
- **THEN** a resposta SHALL conter exatamente 2 headers `Set-Cookie` (um para `access_token` e um para `refresh_token`), ambos com `Path=/`, `HttpOnly`, `Secure`, `SameSite=Strict` e seus respectivos valores de `Max-Age`.

#### Scenario: Invalidação de cookies no logout ou alteração de senha

- **WHEN** `CookieFactory.invalidateAuthCookies` limpa os cookies de autenticação na resposta HTTP
- **THEN** a resposta SHALL conter exatamente 2 headers `Set-Cookie` com valor vazio, `Max-Age=0`, `Path=/`, `HttpOnly`, `Secure` e `SameSite=Strict`.

### Requirement: Session Tokens Delivered Only in HttpOnly Cookies

O sistema SHALL entregar o access token e o refresh token ao cliente somente nos cookies `access_token` e `refresh_token`, nunca no corpo da resposta. Os cookies de login SHALL ser gravados somente depois que a negociação de conteúdo aceitar o formato da resposta, para que nenhuma resposta de erro carregue cookies de sessão.

#### Scenario: Login bem-sucedido entrega os tokens só nos cookies

- **WHEN** um cliente envia credenciais válidas para `POST /v1/auth/login`
- **THEN** a resposta SHALL ter status `200` e um corpo `AuthResponse` contendo somente `profiles`
- **AND** a resposta SHALL gravar os cookies `access_token` e `refresh_token` conforme o requisito "Single Strict Set-Cookie Header per Auth Cookie"
- **AND** o corpo SHALL NOT conter os campos `accessToken` ou `refreshToken`.

#### Scenario: Refresh bem-sucedido responde 204 sem corpo

- **WHEN** um cliente envia um refresh token válido para `POST /v1/auth/refresh`
- **THEN** a resposta SHALL ter status `204 No Content`, sem corpo
- **AND** a resposta SHALL gravar novos cookies `access_token` e `refresh_token`, que autenticam as rotas protegidas.

#### Scenario: Login com credenciais inválidas não grava cookies

- **WHEN** `POST /v1/auth/login` recebe e-mail ou senha incorretos
- **THEN** a resposta SHALL ter status `401`
- **AND** a resposta SHALL NOT conter os cookies `access_token` e `refresh_token`.

#### Scenario: Refresh com token inválido não grava cookies

- **WHEN** `POST /v1/auth/refresh` recebe um refresh token inválido, expirado ou ausente
- **THEN** a resposta SHALL ter status `401`
- **AND** a resposta SHALL NOT conter os cookies `access_token` e `refresh_token`.

#### Scenario: Login com formato de resposta não atendido não grava cookies

- **WHEN** `POST /v1/auth/login` recebe credenciais válidas com um header `Accept` que a API não consegue atender
- **THEN** a resposta SHALL ter status `406`
- **AND** a resposta SHALL NOT conter header `Set-Cookie`, porque `CookieInterceptorAdvice` só grava os cookies em `beforeBodyWrite`, depois da negociação de conteúdo.

#### Scenario: Tokens enviados por header continuam aceitos

- **WHEN** um cliente sem cookies (por exemplo CLI, Postman ou um cliente mobile) envia o access token em `Authorization: Bearer` ou o refresh token em `X-Refresh-Token` ou `Refresh-Token`
- **THEN** o sistema SHALL aceitar esses headers como alternativa aos cookies na requisição
- **AND** os tokens novos emitidos pelo login e pelo refresh SHALL continuar sendo entregues somente nos headers `Set-Cookie`, de onde esse cliente deve lê-los.

### Requirement: Unauthenticated Requests Answer 401 With CORS

O sistema SHALL responder `401 Unauthorized` a toda requisição sem sessão válida a uma rota protegida, conforme a RFC 9110 (seção 15.5.2), com o corpo `ErrorResponse` no campo `access-token`, a mensagem `"Access token is missing, invalid or expired"`, o header `WWW-Authenticate: Bearer` e os headers CORS da origem permitida. O CORS SHALL rodar dentro da cadeia do Spring Security, antes da checagem de autenticação. O `403 Forbidden` SHALL ficar só para quem está autenticado e não tem permissão.

#### Scenario: Rota protegida sem sessão válida

- **WHEN** um cliente de origem permitida chama uma rota protegida sem access token, ou com access token inválido, expirado, revogado ou de uma conta removida do banco (sem a linha em `account`), no cookie `access_token` ou no header `Authorization: Bearer`, com qualquer header `Accept`
- **THEN** a resposta SHALL ter status `401` e corpo `ErrorResponse` no campo `access-token` com a mensagem `"Access token is missing, invalid or expired"`
- **AND** a resposta SHALL conter o header `WWW-Authenticate: Bearer`
- **AND** a resposta SHALL conter `Access-Control-Allow-Origin` com a origem da requisição e `Access-Control-Allow-Credentials: true`.

#### Scenario: Rota pública com token de conta removida do banco

- **WHEN** uma rota pública recebe um access token válido de uma conta removida do banco
- **THEN** `JwtAuthenticationFilter` SHALL tratar a requisição como anônima, sem deixar a exceção escapar do filtro
- **AND** a rota pública SHALL responder normalmente.

#### Scenario: Erro desviado para a página de erro

- **WHEN** o servidor desvia uma requisição para `/error` por um erro (por exemplo, `400` do `StrictHttpFirewall`)
- **THEN** a resposta SHALL manter o status do erro original, com ou sem sessão, porque o despacho `ERROR` não exige autenticação
- **AND** uma chamada direta a `/error` sem sessão SHALL continuar respondendo `401`.

#### Scenario: Um único filtro de CORS

- **WHEN** a aplicação sobe
- **THEN** o `GlobalCorsConfig` SHALL expor só o bean `CorsConfigurationSource` (`corsConfigurationSource`), e o Spring Security SHALL criar a partir dele o único `CorsFilter`, dentro da `SecurityFilterChain`
- **AND** nenhum bean `CorsFilter` SHALL existir no contexto, porque o Spring Boot registra todo bean `Filter` também no container Servlet.

#### Scenario: Preflight de rota protegida

- **WHEN** um navegador envia o preflight CORS (`OPTIONS` com `Access-Control-Request-Method`) para uma rota protegida, vindo de uma origem permitida
- **THEN** a resposta SHALL ter status `200` com `Access-Control-Allow-Origin`, `Access-Control-Allow-Methods` e `Access-Control-Allow-Credentials: true`, sem exigir sessão.

#### Scenario: Origem não permitida

- **WHEN** uma rota protegida recebe uma requisição de uma origem fora de `buddy.security.cors.allowed-origins`
- **THEN** a resposta SHALL ter status `403` e SHALL NOT conter `Access-Control-Allow-Origin`.

#### Scenario: Autenticado sem permissão

- **WHEN** um cliente com sessão válida chama uma rota cuja regra de `@PreAuthorize` ele não cumpre
- **THEN** a resposta SHALL continuar com status `403` e corpo `ErrorResponse` no campo `authorization`.

### Requirement: Automatic Flyway Migration Bootstrap on Spring Boot 4

O projeto `buddy-api` SHALL incluir o starter oficial do Flyway para Spring Boot 4 para garantir que as migrações SQL sejam executadas automaticamente na inicialização da aplicação.

#### Scenario: Inicialização da aplicação contra banco PostgreSQL vazio

- **WHEN** a aplicação sobe com Spring Boot `4.1.1` conectada a um banco PostgreSQL 15 sem tabelas criadas
- **THEN** o Flyway SHALL executar automaticamente todas as migrações versionadas antes do processamento de requisições HTTP.

### Requirement: Refresh Rate Limiting per User

O sistema SHALL limitar `POST /v1/auth/refresh` pela operação `refreshToken` de `@RateLimited(userKey = REFRESH_TOKEN)`, com a chave escolhida conforme `engineering/rate-limiting`: o `sub` do refresh token quando a assinatura e a validade forem confirmadas e o token não estiver revogado, e o IP de quem chama nos demais casos, mesmo com um token de acesso válido.

#### Scenario: Usuário que excede o limite de refresh não afeta outro usuário

- **WHEN** um usuário com refresh token válido excede o limite da operação `refreshToken`
- **THEN** o sistema SHALL responder `429 Too Many Requests` com a mensagem `Too many refresh attempts. Please wait a minute before trying again.` no campo `rateLimit`
- **AND** outro usuário com refresh token válido SHALL continuar recebendo `204 No Content`.

#### Scenario: Chamadas sem refresh token válido não consomem o limite de usuários

- **WHEN** um cliente sem refresh token válido excede o limite da operação `refreshToken` pelo seu IP
- **THEN** o sistema SHALL responder `429 Too Many Requests` a esse cliente
- **AND** um usuário com refresh token válido SHALL continuar recebendo `204 No Content`.

### Requirement: Canonical Lowercase Email Subject in Session Tokens

O sistema SHALL emitir o access token e o refresh token com o e-mail canônico normalizado em minúsculas (`EmailAddress.value()`) na claim `sub`, tanto no login (`POST /v1/auth/login`) quanto na renovação de sessão (`POST /v1/auth/refresh`), e SHALL aceitar e recuperar refresh tokens legados emitidos com `sub` em maiúsculas ou caixa mista.

#### Scenario: Login com e-mail em maiúsculas emite sessão autenticável

- **WHEN** um cliente envia credenciais válidas para `POST /v1/auth/login` com o e-mail em maiúsculas ou caixa mista (por exemplo `FULANO@EXAMPLE.COM`)
- **THEN** o sistema SHALL autenticar a conta usando o e-mail normalizado em `UserDetails.getUsername()`
- **AND** o `access_token` e o `refresh_token` emitidos SHALL conter o e-mail normalizado em minúsculas (`fulano@example.com`) na claim `sub`
- **AND** o `access_token` emitido SHALL autenticar requisições protegidas como `GET /v1/auth/me`.

#### Scenario: Refresh com token legado contendo subject em maiúsculas normaliza a nova sessão

- **WHEN** um cliente envia para `POST /v1/auth/refresh` um refresh token válido e não revogado cuja claim `sub` contém letras maiúsculas
- **THEN** o sistema SHALL normalizar o e-mail extraído via `EmailAddress` para carregar o usuário e verificar a revogação global em `TokenBlocklistService`
- **AND** o sistema SHALL validar o refresh token recebido contra o `sub` original do token antes de rotacioná-lo
- **AND** o sistema SHALL responder `204 No Content` emitindo novos `access_token` e `refresh_token` com `sub` em minúsculas (`UserDetails.getUsername()`), aceitos em `GET /v1/auth/me`.

#### Scenario: Refresh com subject nulo ou em branco falha fechado

- **WHEN** `POST /v1/auth/refresh` recebe um refresh token cuja claim `sub` está ausente ou em branco
- **THEN** o sistema SHALL rejeitar a requisição com `401 Unauthorized` sem emitir cookies de sessão.
