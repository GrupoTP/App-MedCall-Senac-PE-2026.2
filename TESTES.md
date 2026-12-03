# Registro de testes

Cada execução na main acrescenta uma linha. A tabela do README mostra a mais recente. Os XML ficam no artefato `test-reports` da mesma execução. O commit é o `GITHUB_SHA` que disparou o workflow.

O comando da suíte é `bash ./gradlew :common:allTests :server:test :client:app:jsNodeTest :client:worker:jsNodeTest --continue`, no diretório `medcall`. Os testes de `common` entram duas vezes quando rodam na JVM e no JavaScript. Desde 3 de dezembro de 2026 a contagem inclui também `node scripts/run-checks.mjs`, que roda cada `scripts/verify-*.mjs` como um caso de teste: mesma versão e mesmo hash do widget na web, no Android e no iOS, hash igual ao arquivo da CDN e caixa de e-mail sem senha no manifesto.

| Quando | Onde | Commit | Executados | Falhas | Erros | Ignorados |
|---|---|---|---:|---:|---:|---:|
| 25 de novembro de 2026 | máquina local | sem commit publicado | 128 | 0 | 0 | 0 |
| 25 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45549075023 | `9de9043a95905f7efa9ab5115dd56e15b94c3155` | 128 | 0 | 0 | 0 |
| 25 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45655652705 | `ccd50c96d9c4ef6bb722ad19af4075fab623d768` | 132 | 1 | 0 | 0 |
| 25 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45657081839 | `a395a1cdd625859ed5d79ebd51d2a0338a4ed6a7` | 132 | 0 | 0 | 0 |
| 25 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45665242462 | `01bfb3ddde31b1b73e0208acf0a40e974ee9ce90` | 132 | 0 | 0 | 0 |
| 25 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45719764437 | `c6d180bc6116b7509b82a8299dc2ae1eefd1135e` | 132 | 0 | 0 | 0 |
| 25 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45721384720 | `36a6e6a77cf1d0ce3af9c1694274097c0402a34e` | 132 | 0 | 0 | 0 |
| 25 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45724975177 | `4fb00c24de9016432786a88b2b91a8cbe84e2d9d` | 132 | 0 | 0 | 0 |
| 26 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45882583467 | `2426c5c06e7496e85fc2f11463c3d0d0599430b3` | 143 | 0 | 0 | 0 |
| 26 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45889295798 | `a3a1bc46241d2854768a2a440a037d07258f7b85` | 143 | 0 | 0 | 0 |
| 26 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45904014660 | `6edfb9f74fe1994fcdfde99bcbc95003c5a84a60` | 143 | 0 | 0 | 0 |
| 26 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45907049606 | `f839ba3cb3da187c7fddb1087aa3e9ed20709154` | 143 | 0 | 0 | 0 |
| 26 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45907767767 | `0fdacd860906962e3ae89cd67e852d26ba34188c` | 143 | 0 | 0 | 0 |
| 26 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45910126559 | `1bbd7b434a42c5bd5828a01f9069acf77e165ee2` | 143 | 0 | 0 | 0 |
| 26 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45913880537 | `97c034e95454a965801d385d7fbe8953f306c169` | 143 | 0 | 0 | 0 |
| 29 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/46290095613 | `16fe9ecf9be418b0ce0d5f1017fbc310c1e0329c` | 161 | 0 | 0 | 2 |
| 29 de novembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/46307171814 | `2b073af34af14aa874ad34ee89fd60004096c6b4` | 166 | 0 | 0 | 2 |
| 3 de dezembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/47028240114 | `63588bde2e5b27b3c4f801c9fdc535375de157a2` | 166 | 0 | 0 | 2 |
| 3 de dezembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/47037301259 | `e8b22a5bf8f327609bfea6c661ed6eff01a96edc` | 169 | 0 | 0 | 2 |
| 3 de dezembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/47178846500 | `b67403b70728d74adacaebe787591217ea0f3222` | 176 | 0 | 0 | 2 |
| 3 de dezembro de 2026 | https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/47183003106 | `d4e6f2b495f72881744a4a63d6d1260944e9cac9` | 176 | 0 | 0 | 2 |
<!-- rows:end -->

## Falhas nomeadas

O nome e a mensagem saem do XML do artefato `test-reports`. A execução seguinte, no commit `a395a1cdd625859ed5d79ebd51d2a0338a4ed6a7`, registrou 0 falhas.

Execução https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/45655652705, commit `ccd50c96d9c4ef6bb722ad19af4075fab623d768`:

- `grupotp.medcall.server.AuthRouteTest.passwordRecoveryReplacesThePasswordAndEndsOpenSessions(): java.lang.IllegalStateException: recovery did not keep a code. status=200 OK body={"accepted":true}`
