# Tasks: Verificação em Runtime, Feature Map e Higiene Documental

- [x] 1. Remover os documentos legados defasados `architecture.md` e `best_practices.md` via `git rm`.
- [x] 2. Criar o Feature Map versionado em `docs/verification/README.md` e `docs/verification/features/{authentication,account-lifecycle,pets-v2,terms-and-lgpd}.md`.
- [x] 3. Implementar o driver executável zero-dependência em `scripts/verify/VerifyRuntime.java` suportando `doctor`, `auth`, `accounts`, `pets`, `terms` e `all` com saída estruturada em `build/verification/evidence.md`.
- [x] 4. Atualizar `AGENTS.md` e `openspec/config.yaml` com referência enxuta ao harness de verificação em runtime.
- [x] 5. Executar a prova ponta a ponta contra o runtime real (`docker compose up -d --wait postgres redis wiremock`, `./gradlew bootRun`, `./gradlew seedLocal`, `java scripts/verify/VerifyRuntime.java all`), confirmar `build/verification/evidence.md` e encerrar os serviços com segurança.
- [x] 6. Arquivar a change no OpenSpec, validar com `openspec validate --specs --strict` e rodar `./gradlew build` completo após todas as edições.
