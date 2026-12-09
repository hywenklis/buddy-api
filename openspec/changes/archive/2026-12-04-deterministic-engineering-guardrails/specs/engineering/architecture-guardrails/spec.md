# Architecture Guardrails Specification

## Purpose

Garantir deterministicamente durante o build local e de CI o isolamento entre bounded contexts DDD, a separação de responsabilidades da camada HTTP e a imutabilidade estrutural de DTOs, requests e responses.

## ADDED Requirements

### Requirement: Cross-Domain Repository Isolation

O build do sistema SHALL rejeitar automaticamente qualquer dependência direta de classes pertencentes a um bounded context (`domains.<context>`) sobre repositories de outro bounded context, exigindo que a comunicação inter-domínio ocorra exclusivamente por interfaces de serviço.

#### Scenario: Serviço de um domínio consome outro domínio via interface de serviço

- **WHEN** um caso de uso no domínio `pet` necessita localizar um recurso pertencente ao domínio `shelter`
- **THEN** o módulo SHALL consultar exclusivamente a interface de serviço pública do domínio `shelter`
- **AND** a verificação arquitetural no build SHALL aprovar a dependência sem violações.

#### Scenario: Violação de acesso direto a repository de outro domínio

- **WHEN** uma classe em um bounded context importa ou injeta um repository pertencente a outro bounded context
- **THEN** a verificação arquitetural SHALL falhar o build com uma mensagem descritiva indicando a regra violada e instruindo a substituição pelo contrato de serviço correspondente.

### Requirement: Web Layer Isolation

O build do sistema SHALL impedir que a camada de apresentação HTTP (`web`) acesse diretamente repositories de domínio, entidades de persistência de domínio ou clientes de integração externa (`integrations.clients`).

#### Scenario: Controller delega exclusivamente para camada de serviço e mappers

- **WHEN** um controller REST depende apenas de interfaces de serviço de domínio e mappers da camada `web`
- **THEN** a verificação arquitetural no build SHALL aprovar a estrutura da camada `web`.

#### Scenario: Controller acessa repository, entidade de domínio ou cliente externo diretamente

- **WHEN** qualquer classe na camada `web` referencia diretamente um repository, uma entidade JPA de domínio ou um cliente de integração externa
- **THEN** a verificação arquitetural SHALL falhar o build com mensagem explicando qual camada intermediária (serviço de domínio ou mapper) deve ser usada.

### Requirement: Immutable Record Discipline for Data Contracts

O build do sistema SHALL impor que contratos de transporte em pacotes `dtos`, `requests` e `responses` sejam declarados como Java `record` imutáveis, admitindo apenas exceções explicitamente justificadas por contrato de framework ou tipos utilitários de anotação/validação.

#### Scenario: Novo DTO, request ou response declarado como classe mutável comum

- **WHEN** um desenvolvedor ou agente adiciona uma classe não-`record` em um pacote `dtos`, `requests` ou `responses` fora das exceções explicitamente documentadas
- **THEN** a verificação arquitetural SHALL falhar o build indicando o tipo infrator e instruindo a conversão para Java `record`.

#### Scenario: Exceções justificadas permanecem isoladas e documentadas

- **WHEN** tipos exigidos por contrato de interface do framework de segurança ou anotações/constantes de validação residem nos pacotes de contrato
- **THEN** somente essas exceções explicitamente listadas na regra SHALL ser toleradas pela verificação arquitetural.
