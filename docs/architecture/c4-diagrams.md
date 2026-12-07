# Diagramas C4 da Arquitetura — Buddy API

Visão estrutural da arquitetura atual do **Buddy API** em quatro níveis C4 (Context, Container e Component), atualizada para a stack vigente (`Java 21`, `Spring Boot 4.1.1`, PostgreSQL 15, Redis 7, Spring Security cookie-only, Bucket4j, OpenFeign + Resilience4j).

## 1. Context Diagram

Visão de alto nível das interações do sistema com usuários e sistemas externos.

```mermaid
C4Context
    title System Context Diagram for Buddy API

    Person(user, "Usuário", "Adotante, representante de Abrigo ou Admin da plataforma.")
    System_Ext(buddyClient, "Buddy Client", "Aplicação frontend Web (Next.js) consumidora da API via cookies HttpOnly.")
    System(buddyApi, "Buddy API", "Backend REST em Java 21 e Spring Boot 4.1.1 para contas, abrigos, pets, adoções e termos LGPD.")
    System_Ext(managerService, "Manager API", "Gateway externo de mensageria para envio de notificações por e-mail (simulado via WireMock em desenvolvimento).")

    Rel(user, buddyClient, "Interage", "HTTPS")
    Rel(buddyClient, buddyApi, "Consome endpoints REST", "HTTPS/JSON + HttpOnly Cookies")
    Rel(buddyApi, managerService, "Dispara notificações (AFTER_COMMIT em criação de conta/troca de senha; assíncrono direto em recuperação/verificação)", "HTTPS/REST em prod; HTTP com WireMock local (OpenFeign)")
```

## 2. Container Diagram

Containers de execução e armazenamento que compõem a solução em runtime.

```mermaid
C4Container
    title Container Diagram for Buddy API

    Person(user, "Usuário", "Adotante, representante de Abrigo ou Admin.")
    Container_Ext(webApp, "Buddy Client", "Frontend Web", "Envia requisições com CORS e cookies de sessão HttpOnly.")

    System_Boundary(c1, "Buddy API System") {
        Container(apiApp, "API Application", "Java 21, Spring Boot 4.1.1", "API REST stateless com Spring Security (JWT + cookies), MapStruct, Bean Validation e OpenAPI 3.")
        ContainerDb(database, "PostgreSQL 15", "Database", "Armazena contas, perfis, abrigos, pets V1/V2, adoções, termos LGPD e auditoria (migrações via Flyway).")
        ContainerDb(redis, "Redis 7", "In-Memory Store", "Armazena blocklist de JWT revogados, timestamps globais de revogação, cache da aplicação e buckets Bucket4j de rate limit.")
    }

    System_Ext(managerService, "Manager API", "Sistema externo de envio de e-mails (WireMock em ambiente local/testes).")

    Rel(user, webApp, "Usa", "HTTPS")
    Rel(webApp, apiApp, "Chama API", "HTTPS/JSON")
    Rel(apiApp, database, "Lê/Escreve", "JDBC (JPA/Hibernate + Flyway)")
    Rel(apiApp, redis, "Blocklist, Cache e Rate Limit", "Redis Protocol (Lettuce / Bucket4j)")
    Rel(apiApp, managerService, "Envia notificações assíncronas", "HTTPS/JSON conforme ambiente; HTTP com WireMock local (OpenFeign + Resilience4j)")
```

## 3. Component Diagram (API Application)

Estrutura interna modular (`Package-by-Domain`) e separação estrita de responsabilidades garantida via ArchUnit.

```mermaid
C4Component
    title Component Diagram for Buddy API Application

    Container(apiApp, "API Application", "Java 21 / Spring Boot 4.1.1", "Núcleo da API REST")

    ContainerDb(database, "PostgreSQL 15", "Relational DB")
    ContainerDb(redis, "Redis 7", "Cache, Rate Limit & Blocklist")
    System_Ext(managerService, "Manager API", "External Email Gateway")

    Component(webLayer, "Web Layer (com.buddy.api.web)", "Controllers, Request/Response records, MapStruct Mappers", "Expõe contratos OpenAPI, aplica Bean Validation e mapeia DTOs sem regras de negócio.")
    Component(domainLayer, "Domain Layer (com.buddy.api.domains)", "Bounded Contexts: account, address, adoption, audit, authentication, image, pet, profile, shelter, terms", "Regras de domínio isoladas por contexto, serviços, entidades JPA, repositórios e eventos AFTER_COMMIT.")
    Component(commonsLayer, "Commons Layer (com.buddy.api.commons)", "Spring Security, JWT, CookieManager, Bucket4j AOP, GlobalExceptionHandler", "Segurança JWT/HttpOnly/CORS, RateLimitAspect, RedisCacheManager e tratamento global de erros.")
    Component(integrationLayer, "Integrations Layer (com.buddy.api.integrations)", "OpenFeign ACL & CustomErrorDecoder", "Anti-Corruption Layer e tolerância a falhas com Resilience4j.")

    Rel(commonsLayer, webLayer, "Protege borda HTTP", "JWT / CORS / Rate Limit")
    Rel(webLayer, domainLayer, "Invoca portas de serviço", "Service Interfaces")
    Rel(domainLayer, commonsLayer, "Publica eventos e usa infra", "ApplicationEvent / Blocklist / Cripto LGPD")
    Rel(domainLayer, integrationLayer, "Dispara notificações (AFTER_COMMIT ou assíncrono direto)", "EmailSender / ACL")
    Rel(domainLayer, database, "Persiste e consulta", "Spring Data JPA / JDBC")
    Rel(commonsLayer, redis, "Controla sessão e taxa", "Lettuce / Bucket4j")
    Rel(integrationLayer, managerService, "Executa chamadas externas", "HTTP/REST")
```
