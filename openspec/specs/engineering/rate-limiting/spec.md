# Rate Limiting Specification

## Purpose

Definir como o `RateLimitAspect` escolhe a chave de cada balde das rotas anotadas com `@RateLimited`, com o usuário resolvido pelo `RateLimitUserResolver`, para que o limite de um cliente nunca seja dividido com outros clientes.

A escolha segue o padrão de mercado e se apoia em cinco pontos:

- **Usuário quando identificado, IP só quando não.** É o modelo da API REST do GitHub, que conta pedidos autenticados por usuário e anônimos por IP ([rate limits da API REST](https://docs.github.com/en/rest/using-the-rest-api/rate-limits-for-the-rest-api)); do Okta, que limita o refresh em `/oauth2/v1/token` por usuário ([limites adicionais](https://developer.okta.com/docs/reference/rl-additional-limits/)); e do exemplo do `bucket4j-spring-boot-starter`, que usa o nome do usuário e, sem ele, o IP ([README](https://github.com/MarcGiffing/bucket4j-spring-boot-starter)). O OWASP API Security Top 10 2023 (API4) também fala em limitar cada cliente ou usuário ([API4:2023](https://api-security.owasp.org/editions/2023/en/0xa4-unrestricted-resource-consumption)).
- **O IP sozinho é uma chave fraca para usuários reais.** Muitos clientes dividem o mesmo endereço: NAT, CGNAT de operadoras móveis, redes de empresas e universidades, CDNs e proxies. Neste sistema, os pedidos do front passam pelo proxy `/backend` do `buddy-client` e por uma CDN antes de chegar à API, então muitos usuários podem chegar com o mesmo IP. O RFC 6269, seção 13.1, registra que bloqueios por IP com endereço compartilhado atingem usuários legítimos ([RFC 6269](https://datatracker.ietf.org/doc/html/rfc6269#section-13.1)). Por isso, nas rotas limitadas por usuário, quem está identificado não usa o balde por IP.
- **Limite por usuário só onde a rota pede, com a fonte declarada.** O limite por usuário vale apenas nas rotas com `@RateLimited(userKey = ...)`, e cada rota diz de onde vem o usuário: `AUTHENTICATED_USER` (o usuário logado) no cadastro e na edição de pets e no cadastro de abrigo, e `REFRESH_TOKEN` (o dono do refresh token) no refresh. No refresh, a chave vem só do refresh token, que é a sessão que o refresh renova; um token de acesso de outra conta no mesmo pedido não muda a chave. Rotas anônimas por natureza, como o reset de senha e a confirmação de e-mail, continuam limitadas pelo IP. Nelas a identidade de quem chama não tem relação com a ação, e aceitar uma sessão como chave daria um balde novo para cada conta de quem chama.
- **Identidade só depois de validar a assinatura.** Uma claim lida de um token sem validação pode ter qualquer valor, como avisa a documentação do descritor de JWT do Envoy ([jwt_claim](https://www.envoyproxy.io/docs/envoy/latest/api-v3/extensions/rate_limit_descriptors/jwt_claim/v3/jwt_claim.proto)). O `sub` do refresh token só vira chave depois que o `JwtUtil` confirma a assinatura e a validade e, só então, o `TokenBlocklistService` confirma que o token não está bloqueado e não foi emitido antes de uma revogação global do usuário.
- **Nenhuma chave a partir de valor vazio.** O `RequestRateLimiter` do Spring Cloud Gateway recusa pedidos com chave vazia por padrão (`deny-empty-key`) ([RequestRateLimiter](https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway-server-webflux/gatewayfilter-factories/requestratelimiter-factory.html)). Aqui, sem e-mail e sem usuário, o IP é a chave.

## Requirements

### Requirement: Email Routes Keep Email and IP Buckets

Quando `emailSpel` resolve para um e-mail, o `RateLimitAspect` SHALL consumir o balde `buddy-api:rate-limit:count:<operation>:email:<e-mail>` e, com `useIp = true`, também o balde `buddy-api:rate-limit:count:<operation>:ip:<ip>`.

#### Scenario: Rota com e-mail mantém os baldes por e-mail e por IP

- **WHEN** um cliente chama uma rota cujo `emailSpel` resolve para um e-mail, seja do corpo (`POST /v1/auth/login`, `POST /v1/accounts/register`, `POST /v1/accounts/password/forgot`, `POST /v1/accounts/verifications/request`) ou do usuário autenticado (`PATCH /v1/accounts/password`)
- **THEN** o sistema SHALL consumir o balde do e-mail e, com `useIp = true`, o balde do IP
- **AND** SHALL fazer isso mesmo quando a chamada também tem um usuário autenticado.

### Requirement: User Key Routes Use the Verified User

Nas rotas com `userKey` diferente de `NONE` cujo `emailSpel` não resolve para um e-mail, quando a fonte declarada em `userKey` traz um usuário verificado, o `RateLimitAspect` SHALL consumir somente o balde `buddy-api:rate-limit:count:<operation>:user:<usuário>`, sem balde por IP.

#### Scenario: Rota autenticada usa o usuário logado

- **WHEN** um usuário autenticado chama `POST /v1/pets/register`, `POST /v2/pets/register`, `PUT /v2/pets/{id}` ou `POST /v1/shelters/register`, todas com `userKey = AUTHENTICATED_USER`
- **THEN** o sistema SHALL consumir somente o balde desse usuário para a operação
- **AND** quando esse usuário excede o limite, SHALL responder `429 Too Many Requests` somente para ele, enquanto outro usuário continua sendo atendido na mesma operação.

#### Scenario: Refresh usa o dono do refresh token

- **WHEN** um cliente chama `POST /v1/auth/refresh` (`userKey = REFRESH_TOKEN`) com um refresh token verificado conforme o requisito "Verified Refresh Token as Verified Identity"
- **THEN** o sistema SHALL consumir somente o balde do `sub` desse token para a operação `refreshToken`, mesmo que o pedido traga um token de acesso de outra conta
- **AND** quando esse usuário excede o limite, SHALL responder `429 Too Many Requests` somente para ele, enquanto outro usuário continua renovando a sessão.

### Requirement: Other Calls Use the IP Bucket

Quando `emailSpel` não resolve para um e-mail e a rota tem `userKey = NONE`, ou a fonte declarada em `userKey` não traz um usuário verificado, o `RateLimitAspect` SHALL consumir somente o balde `buddy-api:rate-limit:count:<operation>:ip:<ip>`, mesmo com `useIp = false`.

#### Scenario: Rota anônima usa o IP mesmo com sessão

- **WHEN** um cliente chama `POST /v1/accounts/password/reset` ou `POST /v1/accounts/verifications/confirm`, com ou sem sessão
- **THEN** o sistema SHALL consumir somente o balde do IP de quem chama
- **AND** SHALL NOT usar a sessão de quem chama como chave.

#### Scenario: Refresh sem refresh token válido usa o IP

- **WHEN** um cliente chama `POST /v1/auth/refresh` sem refresh token ou com um refresh token que não passa no requisito "Verified Refresh Token as Verified Identity", com ou sem token de acesso válido
- **THEN** o sistema SHALL consumir somente o balde do IP de quem chama
- **AND** essas chamadas SHALL NOT consumir o balde de nenhum usuário.

#### Scenario: Expressão de e-mail inválida não deixa a chamada sem limite

- **WHEN** a expressão `emailSpel` de uma rota falha ao ser avaliada e não há usuário verificado
- **THEN** o sistema SHALL consumir o balde do IP de quem chama, mesmo com `useIp = false`.

### Requirement: No Bucket From an Empty Key

O `RateLimitAspect` SHALL NOT montar a chave de um balde a partir de um valor vazio.

#### Scenario: Rota sem e-mail não usa balde de e-mail

- **WHEN** uma rota não define `emailSpel` ou a expressão resolve para um valor vazio
- **THEN** o sistema SHALL NOT consumir balde por e-mail nessa chamada.

### Requirement: Exhausted Bucket Rejects the Call

Quando qualquer balde consumido pela chamada estiver esgotado, o sistema SHALL responder `429 Too Many Requests` com a mensagem `limitMessage` da anotação `@RateLimited` no campo `rateLimit`. A capacidade e a janela de cada balde vêm de `RateLimitProperties`.

#### Scenario: Balde esgotado devolve 429

- **WHEN** o balde da chamada já foi consumido `max-attempts` vezes dentro de `window-minutes`
- **THEN** o sistema SHALL responder `429 Too Many Requests` sem executar o método anotado.

### Requirement: Authenticated User as Verified Identity

Nas rotas com `userKey = AUTHENTICATED_USER`, o `RateLimitUserResolver` SHALL considerar verificado somente o usuário de uma `Authentication` autenticada no `SecurityContextHolder`, gravada pelo `JwtAuthenticationFilter` depois de validar o access token, usando `Authentication.getName()`, e SHALL NOT ler o refresh token.

#### Scenario: Rota de usuário autenticado ignora o refresh token

- **WHEN** uma rota com `userKey = AUTHENTICATED_USER` recebe um pedido sem `Authentication` autenticada e com um refresh token
- **THEN** o sistema SHALL usar o balde do IP, sem ler o refresh token.

#### Scenario: Autenticação anônima ou não autenticada não identifica o cliente

- **WHEN** o `SecurityContextHolder` contém um `AnonymousAuthenticationToken` ou uma `Authentication` não autenticada
- **THEN** o sistema SHALL ignorar essa `Authentication` na escolha da chave.

### Requirement: Verified Refresh Token as Verified Identity

Nas rotas com `userKey = REFRESH_TOKEN`, o `RateLimitUserResolver` SHALL ignorar a `Authentication` do pedido e SHALL considerar verificado o `sub` do refresh token lido por `JwtUtil.extractRefreshToken` somente quando `JwtUtil.getEmailFromToken` confirma a assinatura e a validade e, depois disso, `TokenBlocklistService.isBlocked` é falso para o token e `TokenBlocklistService.isUserTokensRevoked` é falso para o `sub` normalizado e a data de emissão do token.

#### Scenario: Refresh token inválido, vencido ou revogado não identifica o cliente

- **WHEN** o refresh token tem assinatura inválida, está vencido, não tem `sub`, está na lista de bloqueio ou foi emitido antes de uma revogação global do usuário
- **THEN** o sistema SHALL tratar o cliente como não identificado e usar o balde do IP.

### Requirement: Normalized User Key

O `RateLimitUserResolver` SHALL devolver o usuário verificado sem espaços nas pontas e em letras minúsculas (`Locale.ROOT`), e o `RateLimitAspect` SHALL usar esse valor na chave `user:`.

#### Scenario: Variações de maiúsculas do mesmo usuário usam o mesmo balde

- **WHEN** dois refresh tokens verificados têm `sub` que diferem só em maiúsculas ou espaços nas pontas
- **THEN** o sistema SHALL consumir o mesmo balde `user:` para os dois.
