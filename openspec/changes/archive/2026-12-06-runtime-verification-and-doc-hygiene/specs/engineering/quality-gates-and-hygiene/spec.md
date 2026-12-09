# Quality Gates and Repository Hygiene Delta Specification

## ADDED Requirements

### Requirement: Elimination of Stale Root Shadow Documentation

O repositório SHALL remover documentos legados duplicados ou defasados na raiz cujas informações já vivam no OpenSpec, na Wiki oficial ou nos guardrails determinísticos de build.

#### Scenario: Remoção de guias legados defasados na raiz

- **WHEN** a higiene documental da Fase 2 é aplicada
- **THEN** `architecture.md` e `best_practices.md` SHALL ser removidos da raiz do repositório
- **AND** [AGENTS.md](../../../../../AGENTS.md) e [openspec/config.yaml](../../../../../openspec/config.yaml) SHALL referenciar exclusivamente fontes vivas (`openspec/` e `docs/verification/`).
