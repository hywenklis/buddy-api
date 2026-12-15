# Account Registration Specification

## Purpose

Definir o fluxo público de cadastro de conta (`POST /v1/accounts/register`) do `buddy-api`: validação do `AccountRequest` na borda, recusa de e-mail já cadastrado, gravação da senha codificada e disparo pós-commit do e-mail de verificação.

## Requirements

### Requirement: Successful Account Registration

O sistema SHALL criar uma conta quando `POST /v1/accounts/register` recebe um `AccountRequest` válido, codificando a senha com `PasswordEncoder` antes de persistir e respondendo `201 Created` com o corpo `CreatedSuccessResponse` (`{"message": "successfully created"}`).

#### Scenario: Cadastro bem-sucedido

- **WHEN** um cliente anônimo envia `POST /v1/accounts/register` com `email` válido e ainda não cadastrado, `password` entre 6 e 16 caracteres, `termsOfUserConsent` igual a `true` e, opcionalmente, `phoneNumber` válido
- **THEN** o sistema SHALL persistir a conta via `CreateAccountImpl.create` com a senha codificada e retornar `201 Created`
- **AND** após o commit o sistema SHALL disparar o e-mail de verificação conforme a spec `account/email-verification`.

### Requirement: Mandatory Acceptance of the Terms of Use

O sistema SHALL exigir que `termsOfUserConsent` seja informado e igual a `true`, validando na borda com `@NotNull` e `@AssertTrue` em `AccountRequest`, sem persistir a conta quando a validação falha.

#### Scenario: Consentimento ausente

- **WHEN** `termsOfUserConsent` é nulo ou não é enviado
- **THEN** o sistema SHALL retornar `400 Bad Request` no campo `termsOfUserConsent` com a mensagem `"Account terms of user consent information is mandatory"`.

#### Scenario: Consentimento recusado

- **WHEN** `termsOfUserConsent` é `false`
- **THEN** o sistema SHALL retornar `400 Bad Request` no campo `termsOfUserConsent` com a mensagem `"Account terms of user consent must be accepted"`
- **AND** nenhuma conta SHALL ser persistida para o `email` enviado.

### Requirement: Registration Input Validation

O sistema SHALL validar `email`, `password` e `phoneNumber` de `AccountRequest` com Bean Validation antes de acionar a camada de domínio.

#### Scenario: E-mail ausente ou inválido

- **WHEN** `email` está em branco ou fora do formato de e-mail
- **THEN** o sistema SHALL retornar `400 Bad Request` no campo `email` com a mensagem `"Account email is mandatory"` ou `"Account email must be a valid email address"`.

#### Scenario: Senha ausente ou fora do tamanho

- **WHEN** `password` está em branco ou fora de 6 a 16 caracteres
- **THEN** o sistema SHALL retornar `400 Bad Request` no campo `password` com a mensagem `"Account password is mandatory"` ou `"Account password must have between 6 and 16 characters"`.

#### Scenario: Telefone inválido

- **WHEN** `phoneNumber` é enviado com caracteres que não são dígitos ou fora de 4 a 20 dígitos
- **THEN** o sistema SHALL retornar `400 Bad Request` no campo `phoneNumber` com a mensagem `"Account phone number must contain only digits"` ou `"Account phone number must have between 4 and 20 digits"`.

### Requirement: Unique Account Email

O sistema SHALL recusar o cadastro quando já existe uma conta com o mesmo e-mail, comparando o e-mail normalizado por `EmailAddress` (sem diferença entre maiúsculas e minúsculas).

#### Scenario: E-mail já cadastrado

- **WHEN** `email` corresponde, ignorando maiúsculas e minúsculas, ao e-mail de uma conta existente
- **THEN** `CreateAccountImpl` SHALL lançar `EmailAlreadyRegisteredException` retornando `400 Bad Request` no campo `email` com a mensagem `"Account email already registered"`
- **AND** nenhuma conta nova SHALL ser persistida nem e-mail de verificação disparado.

### Requirement: Disposable Email Domain Blocking

O sistema SHALL recusar o cadastro na borda quando `email` em `AccountRequest` pertence a um domínio de e-mail descartável/temporário (ou subdomínio de domínio bloqueado), validando com `@NotDisposableEmail` contra a lista sincronizada em memória via `RestClient` e `@Scheduled` a partir de `buddy.security.disposable-email.blocklist-url` (padrão: lista oficial `disposable-email-domains`, sem arquivo estático versionado no repositório).

#### Scenario: E-mail com domínio descartável

- **WHEN** `email` utiliza um domínio descartável presente na blocklist sincronizada (ou um subdomínio dele), ignorando maiúsculas e minúsculas
- **THEN** o sistema SHALL retornar `400 Bad Request` no campo `email` com a mensagem `"Account email cannot use a disposable domain"`
- **AND** nenhuma conta SHALL ser persistida para o `email` enviado.

#### Scenario: Falha ou timeout ao sincronizar blocklist remota (fail-open)

- **WHEN** a consulta HTTP para `buddy.security.disposable-email.blocklist-url` falha, retorna erro HTTP ou excede o timeout configurado
- **THEN** `DisposableEmailBlocklistService` SHALL registrar aviso em log, preservar o conjunto já carregado em memória quando existente e manter o cadastro operacional em modo fail-open sem lançar exceção.

### Requirement: Registration Rate Limiting

O sistema SHALL proteger `POST /v1/accounts/register` com `@RateLimited` na operação `registration`.

#### Scenario: Excesso de tentativas de cadastro

- **WHEN** o limite de requisições da operação `registration` é excedido
- **THEN** o sistema SHALL rejeitar a chamada com `429 Too Many Requests` e a mensagem `"Too many registration attempts. Please wait a minute before trying again."`.
