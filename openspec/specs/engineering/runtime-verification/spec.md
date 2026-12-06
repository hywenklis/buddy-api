# Runtime Verification Specification

## Purpose

Fornecer um Feature Map versionado junto ao código e um driver executável determinístico em Java 21 para verificar o comportamento real em runtime do `buddy-api` contra PostgreSQL, Redis e WireMock antes do merge, produzindo evidências auditáveis sem dependências externas extras.

## Requirements

### Requirement: Versioned Feature Map Under docs/verification

O repositório SHALL manter um catálogo estruturado por jornada de usuário em `docs/verification/` documentando o ciclo completo de verificação local (`Launch`, `Doctor`, `Drive`, `Evidence`, `Cleanup`) e as pré-condições de seed e cookies para as jornadas críticas da API.

#### Scenario: Consulta ao ciclo de inicialização e contas de teste

- **WHEN** um desenvolvedor ou agente precisa subir o ambiente local e exercitar fluxos protegidos da API
- **THEN** `docs/verification/README.md` SHALL listar os comandos exatos de `compose.yml`, `./gradlew bootRun`, `./gradlew seedLocal` e as credenciais de teste disponíveis
- **AND** SHALL indexar os guias específicos sob `docs/verification/features/` (`authentication.md`, `account-lifecycle.md`, `pets-v2.md`, `terms-and-lgpd.md`).

#### Scenario: Documentação acionável por jornada e armadilhas conhecidas

- **WHEN** uma mudança impacta autenticação, ciclo de conta, listagem/cadastro de pets V2 ou termos LGPD
- **THEN** o arquivo correspondente em `docs/verification/features/` SHALL registrar os endpoints exercitados, resultados HTTP/headers esperados, verificações de efeitos colaterais e armadilhas conhecidas (como encaminhamento explícito do header `Cookie` em HTTP local e limpeza de requests no WireMock).

### Requirement: Zero-Dependency Runtime Verification CLI

O repositório SHALL prover o utilitário executável `scripts/verify/VerifyRuntime.java` em Java 21 padrão (sem dependências externas ao JDK) capaz de verificar saúde do runtime e jornadas reais via HTTP, registrando métricas e resultados em `build/verification/evidence.md`.

#### Scenario: Execução de checagens de saúde e jornadas contra a aplicação ativa

- **WHEN** um operador executa `java scripts/verify/VerifyRuntime.java <comando>` (`doctor`, `auth`, `accounts`, `pets`, `terms` ou `all`) contra o `buddy-api` em execução com PostgreSQL, Redis e WireMock
- **THEN** o driver SHALL verificar status HTTP, contrato cookie-only (`HttpOnly`, rotação verificada na resposta de `/v1/auth/refresh`, `/v1/auth/me` sem sessão e autenticado validando `accountId`, `email`, `isVerified` e `profiles`, blocklist no Redis após `/v1/auth/logout`), headers CORS, rejeição sem aceite de termos, entrega assíncrona no WireMock (`POST /v1/gateway`) correlacionada por `content.recipients` na mesma requisição, listagem/autorização em `/v2/pets`, proteção/provisionamento (somente em `404`) em `/v1/terms` e logout auditado nas jornadas autenticadas
- **AND** SHALL gravar o relatório estruturado em `build/verification/evidence.md` encerrando com código de saída zero apenas quando todas as asserções passarem.

#### Scenario: Falha em asserção de runtime interrompe com código não zero

- **WHEN** qualquer serviço dependente estiver indisponível ou uma rota retornar status, cookie, header ou efeito colateral divergente do esperado
- **THEN** `scripts/verify/VerifyRuntime.java` SHALL registrar a divergência medida em `build/verification/evidence.md`
- **AND** SHALL retornar código de saída `1`.
