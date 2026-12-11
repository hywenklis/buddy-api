# Authentication Current Account Specification

## Purpose

Definir a rota `GET /v1/auth/me`, que devolve a conta da sessão atual para o front-end usar como fonte da sessão, sem depender de dados guardados no navegador.

## Requirements

### Requirement: Current Account From the Session

O sistema SHALL responder `GET /v1/auth/me` com a conta identificada pelo access token da requisição (cookie `access_token` ou, na ausência dele, header `Authorization: Bearer`), usando o `AuthenticatedUser` carregado pelo `JwtAuthenticationFilter` e nunca dados enviados em parâmetros da requisição.

#### Scenario: Sessão válida

- **WHEN** um cliente envia `GET /v1/auth/me` com um access token válido no cookie `access_token` ou no header `Authorization: Bearer`
- **THEN** o sistema SHALL retornar `200 OK` com `accountId`, `email`, `isVerified` e `profiles`
- **AND** `profiles` SHALL seguir o mesmo filtro do login, omitindo perfis apagados e perfis `ADMIN`.

#### Scenario: Conta ainda não verificada

- **WHEN** a conta da sessão ainda não confirmou o e-mail
- **THEN** o sistema SHALL retornar `200 OK` com `isVerified` igual a `false`, derivado da ausência da autoridade `SCOPE_VERIFIED`.

#### Scenario: Parâmetros que apontam outra conta

- **WHEN** a requisição traz parâmetros que indicam outra conta
- **THEN** o sistema SHALL ignorá-los e retornar somente a conta da sessão.

### Requirement: Session Validation for the Current Account

`GET /v1/auth/me` SHALL exigir sessão no `SecurityConfig` (`authenticated()` antes do `permitAll` de `/v1/auth/**`). `CurrentAccountService` SHALL validar o estado da conta a partir do `AuthenticatedUser`, sem nova consulta da conta ao banco.

#### Scenario: Sem sessão válida

- **WHEN** o access token está ausente, é inválido, expirou, foi revogado por logout ou troca de senha, ou é de uma conta removida do banco (sem a linha em `account`)
- **THEN** o sistema SHALL responder conforme o requisito "Unauthenticated Requests Answer 401 With CORS" da spec `authentication/session-security`: `401 Unauthorized` no campo `access-token` com a mensagem `"Access token is missing, invalid or expired"`, com o header `WWW-Authenticate: Bearer` e os headers CORS da origem permitida.

#### Scenario: Service chamado sem principal

- **WHEN** `CurrentAccountService` recebe um `AuthenticatedUser` nulo (por exemplo, um chamador fora da rota protegida)
- **THEN** o service SHALL lançar `AuthenticationException` no campo `access-token` com a mensagem `"Access token is missing, invalid or expired"`, sem `NullPointerException`
- **AND** o `CurrentAccountService` SHALL NOT consultar os perfis da conta.

#### Scenario: Conta bloqueada ou com exclusão lógica

- **WHEN** a conta da sessão está bloqueada ou marcada como excluída (`isDeleted`), mas ainda existe no banco
- **THEN** o sistema SHALL lançar `AccountUnavailableException` retornando `403 Forbidden` no campo `credentials` com a mensagem `"Account is not available"`
- **AND** o `CurrentAccountService` SHALL NOT consultar os perfis da conta.
