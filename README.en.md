<div align="center">

## Language

[Português](README.md) · [English](README.en.md) · [Español](README.es.md)

<img src="medcall/client/expo/assets/brand/medcall-logo.svg" width="360" alt="MedCall" />

<img src="https://github.com/GrupoTP/Sistema-de-Envio-e-Armazenamento-dos-Projetos-ADS/blob/main/Senac_logo.svg.png" width="100" alt="Senac logo" />

# MedCall

**Your health in the palm of your hand.**

Informational pre-screening and appointment scheduling. Integrative Project, 3rd semester, Systems Analysis and Development, Faculdade Senac Pernambuco.

Link for the system admin panel and the clinic admin panel: https://medcall.grupotp.polyclub.com.br/admin/

The product was previously called Recife Saudável. The name is MedCall.

All rights reserved. Use of this code is limited to Polyana Fontes and Thayná Batista da Silva. The terms are in [LICENSE](LICENSE).

![Suite](https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/workflows/tests.yml/badge.svg)
<!-- test-badge:start -->
![Tests](https://img.shields.io/badge/tests-176%20passing-1E6B5E)
<!-- test-badge:end -->

> MedCall does not diagnose and does not replace professional care. In an emergency, call 192 (SAMU). That text lives in `ClinicalDisclaimer`.

[Live app](https://medcall.grupotp.polyclub.com.br) · [Requirements V8](https://grupotp.youtrack.cloud/articles/SPM-A-141) · [Figma prototype](https://www.figma.com/make/HgsxSju4V0c9LixmfcUxm7/App-Recife-Saud%C3%A1vel-Development?fullscreen=1&t=qW8P0oS0T6RXnKZX-1&code-node-id=0-6) · [Pitch](https://www.canva.com/design/DAHb31ads88/bK-cDvsyY1i6zaBu8-vvZA/edit)

</div>

## Test accounts

All of them exist on the live app and hold no real data.

| Where to sign in | Role | User | Password |
|---|---|---|---|
| [Patient app](https://medcall.grupotp.polyclub.com.br) | Patient | `teste@medcall.grupotp.polyclub.com.br` | `MedCall2026` |
| [System admin panel](https://medcall.grupotp.polyclub.com.br/admin/) | MedCall team (Control Panel) | `medcall@demo.medcall.dev` | `medcall-demo` |
| [Clinic admin panel](https://medcall.grupotp.polyclub.com.br/admin/) | Administrator of Clínica Boa Vista | `admin.boavista@demo.medcall.dev` | `medcall-demo` |
| [Clinic admin panel](https://medcall.grupotp.polyclub.com.br/admin/) | Reception of Clínica Boa Vista | `recepcao.boavista@demo.medcall.dev` | `medcall-demo` |
| [Clinic admin panel](https://medcall.grupotp.polyclub.com.br/admin/) | Administrator of Policlínica Derby | `admin.derby@demo.medcall.dev` | `medcall-demo` |
| [Clinic admin panel](https://medcall.grupotp.polyclub.com.br/admin/) | Reception of Policlínica Derby | `recepcao.derby@demo.medcall.dev` | `medcall-demo` |
| [Clinic admin panel](https://medcall.grupotp.polyclub.com.br/admin/) | Administrator of Teleconsulta Manaus | `admin.manaus@demo.medcall.dev` | `medcall-demo` |
| [Clinic admin panel](https://medcall.grupotp.polyclub.com.br/admin/) | Reception of Teleconsulta Manaus | `recepcao.manaus@demo.medcall.dev` | `medcall-demo` |

The `@demo.medcall.dev` accounts are demo accounts that anyone can use. They show every panel and can use the agenda, but only with the fictitious patients. Passwords, users, clinics, professionals, specialties, integrations and the CSV export are blocked. So nobody locks the account for the next visitor or sees a real person's data. The rule is in `medcall/server/src/main/kotlin/grupotp/medcall/server/security/DemoAccess.kt`.

## What it is for

MedCall is the patient app. It lets a person describe how they feel before the appointment and book a time with a professional. The report stays on the account. The booked appointment does too.

The app does not name a disease and does not replace a health professional. In an emergency, the on-screen notice says to call 192 (SAMU).

## How to use it

1. Open the [live app](https://medcall.grupotp.polyclub.com.br) in a browser, or open the Android app.
2. Create an account, or sign in with an existing one. Forgot password sends a code to the in-cluster Mailpit (`MAIL_HOST=mailpit`, port 1025, no user and no password). The from-address is `medcall@medcall.grupotp.polyclub.com.br`. That mailbox is not on the public internet. The code lasts 30 minutes, works once, and the answer is the same when the e-mail is unknown.
3. In pre-screening, describe how you feel. A draft can be resumed. That report is not a diagnosis.
4. Tap schedule. Choose a specialty and a professional, then a date and a time, and confirm. The server checks the slot again.
5. Open the appointments already booked. Without internet, that list stays on the screen. Booking another appointment needs a connection.
6. In the account, update the profile, notification consent, or password, or request data deletion.
7. The accessibility button (AccessAbility Widget) opens with a click or Alt+A on the patient web app, on `/admin/`, and with the same button on Android and iOS. The version is the one in `medcall/client/accessability-widget.version`. Changing that number without updating the web app, the portals, Android, and iOS makes the GitHub test fail. The file's SRI hash lives in `medcall/client/accessability-widget.integrity`; when you change the version, run `node scripts/verify-widget-integrity.mjs`, which prints the new hash, and copy it to that file and to both HTML pages. If the CDN serves different content, the browser does not run the widget. On Android and iOS, contrast, type size, and reading from that panel apply to the widget document. On the portals, which are HTML, those controls apply to the page. The patient app's Kotlin interface keeps the app theme.

## Interface resources

The interface is Kotlin using React Native components. The Expo shell in `medcall/client/expo` only registers that component. It is not the old site inside a WebView.

| Resource | Where | Role |
|---|---|---|
| Screen navigation | `AppScreen` in `App.kt` | Welcome, register, login, home, pre-screening, schedule, appointments, account, and privacy. State is `useState`. |
| Menu | `FloatingMenu.kt` | Opens over a signed-in screen and goes to home, pre-screening, schedule, appointments, and account. |
| ScrollView | Register, schedule, appointments, account, and privacy | Scrolls the content. |
| TextInput | `TextField.kt` | Register, login, and schedule fields. |
| Pressable | Buttons and links | Taps. |
| Modal | `ConfirmDialog.kt` and `PerformancePanel.kt` | Confirms account actions and shows the performance panel (GPU and RAM). |
| Icons | `ui/icon/Icons.kt` | Menu, appointments, account, sign-out, and the performance button at the top right. |

## Performance analysis (GPU and RAM)

The button with the pulse line, at the top right of every screen, opens a modal with the app's performance analysis on a Markov chain. Each screen is a state of the chain. While the person uses the app, it measures the JavaScript memory and the time between frames on each screen. It then weights each screen by the share of time a patient spends on it in the long run (the stationary distribution π of the chain) and shows the expected RAM and frame time.

The chain is the group's model, with probabilities estimated from the main flows and the side menu. It is in `AppMarkovChain.kt`. On Android, the script `medcall/scripts/perf-adb.ps1` measures each screen through ADB, with the memory of the whole process and the GPU time per frame, and applies the same weighting. The method is described in Portuguese in [medcall/README.md](medcall/README.md#análise-de-desempenho-gpu-e-ram), and the results of the measurement on a phone are in [medcall/docs/desempenho/README.md](medcall/docs/desempenho/README.md).

## With and without internet

On the PWA, the interface opens again offline after the first visit that installed the service worker. Sending new data needs the server.

| Screen | Offline |
|---|---|
| Welcome, login, and register | The screen opens. Signing in or creating an account needs the server. |
| Home and appointments | The list already received stays. |
| Schedule and pre-screening | They need the network. The app says so and does not confirm what the server did not store. |
| Account | A saved profile can be read. Saving the profile, the password, or a deletion needs the network. |

## Data on the device

On the web, IndexedDB is named `medcall`, version 2, with stores `accounts` and `appointments`. On Android the same data is in SQLite. The password is not stored on the device. Source: `LocalAccountDatabase.kt`.

| Data | Where | When it leaves |
|---|---|---|
| Signed-in profile | key `signed-in` | Sign-out, or when the server refuses the session. |
| Appointments of the last account | store `appointments`, keyed by account id | A new list replaces the old one. Sign-out clears the store. |
| Offline sign-out queue | key `pending-sign-outs` | It survives the wipe and is sent when the network returns. |

The device has no separate expiry. The server ends the session after `SESSION_IDLE_DAYS` without a request. The default is 180 days.

## Tests run

<!-- test-results:start -->
Last run on 3 December 2026, with the command in [Run](#run).

| Result | Count |
|---|---|
| Tests run | 176 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 2 |
| Of the runs, configuration checks | 4 (0 com falha) |

The numbers come from the Gradle XML reports under `common`, `server`, `client/app`, and `client/worker`, and from the report of `node scripts/run-checks.mjs`, which runs each `scripts/verify-*.mjs` (same widget version and hash on every platform, hash equal to the CDN file, mailbox without a password). `common` tests are counted twice when they run on the JVM and on JavaScript. The [Tests](https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/workflows/tests.yml) workflow writes this table and a row in [TESTES.md](TESTES.md) after every run on main, whether it passes or fails. Record: https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2/actions/runs/47183003106. Commit: `d4e6f2b495f72881744a4a63d6d1260944e9cac9`. A failed test is named in TESTES.md.
<!-- test-results:end -->

## What this repository contains

The interface is Kotlin with React Native. The same code runs as a PWA and as an Android app. The Expo shell in `medcall/client/expo` only registers the Kotlin component. In the browser, Metro swaps `react-native` for `react-native-web`.

The server is Kotlin/JVM 21, with Ktor, Koin, and Exposed. Development and tests use H2. Production uses MySQL. Delivery is GitOps: images on ghcr.io, Kubernetes namespace `medcall`, ArgoCD, and Traefik.

Modules, offline behavior, clinic time zones, and environment variables are in [medcall/README.md](medcall/README.md). This file is the repository front page.

## What the app does now

- Welcome, registration, login, and a one-time code to set a new password.
- Informational pre-screening. No diagnosis.
- Scheduling in three steps: specialty and professional, date and time, confirmation.
- Booked appointments stay visible offline. Booking needs a connection. The server checks the slot again, and a unique index blocks two bookings of the same slot.
- Account: profile, notification consent, password change, and a deletion request.
- Privacy policy screen.

AI risk pre-analysis is conditionally implemented in the clinic dashboard. When `JEV_BASE_URL` is configured, the model suggests a specialty and a reference risk level from the Manchester Triage System. Only the clinic and the professional see the level, not the patient. The professional makes the final decision. If the model is disabled or unavailable, pre-screening continues without a suggestion. Spec: [SPM-A-139](https://grupotp.youtrack.cloud/articles/SPM-A-139/Pre-analise-de-risco-Feita-por-AI). Brazilian Ministry of Health and CFM rules require risk classification at reception and do not mandate one protocol. Manchester is the reference. [Ministry publication](https://bvsms.saude.gov.br/bvs/publicacoes/acolhimento_classificaao_risco_servico_urgencia.pdf).

## API

21 routes under `/api/v1`. Patient routes require `Authorization: Bearer`. The token is an HS256 JWT (`JWT_SECRET`, at least 32 bytes). The server stores only the session id and revokes it on logout. A reset with the code also ends that account's sessions.

| Area | Routes |
|---|---|
| Auth | `POST /auth/register`, `POST /auth/login`, `POST /auth/password-recovery`, `POST /auth/password-recovery/confirm`, `GET /auth/me`, `POST /auth/logout` |
| Account | `GET /account`, `PUT /account`, `PUT /account/consents`, `POST /account/password`, `POST /account/deletion-request` |
| Pre-screening | `GET /pre-triages/draft`, `GET /pre-triages/pending`, `POST /pre-triages` |
| Scheduling | `GET /specialties`, `GET /professionals`, `GET /clinics`, `GET /availability`, `GET /appointments`, `POST /appointments`, `POST /appointments/{id}/cancel` |

Outside the API: `GET /healthz` (process up, database not queried) and `GET /readyz` (database answers).

Passwords use PBKDF2-HMAC-SHA256, 600,000 iterations. Format source: [medcall/README.md](medcall/README.md).

## Staff portals

`/admin/` on the same host is not the patient app. Two portals live in `medcall/client/admin` and ship in the web image:

- Clinic portal: the administrator sees clinic KPIs, including scheduling, confirmation, cancellation, no-show, attendance, and pre-analysis, plus the team, integrations, and the action log. The receptionist confirms, declines, reschedules, and records attendance on the agenda.
- MedCall control panel: aggregated platform and per-clinic KPIs, rankings, and clinic details, plus clinics, professionals, clinic users, integrations, and the action log. Those routes do not return an individual patient record.

Both load the same AccessAbility Widget named in `medcall/client/accessability-widget.version`.

Link for the system admin panel and the clinic admin panel: https://medcall.grupotp.polyclub.com.br/admin/ . Both panels use this address.

| Role | User | Password |
|---|---|---|
| MedCall team, local tasks | `admin@medcall.dev` | `medcall-dev-admin` |
| MedCall team, control panel | `medcall@demo.medcall.dev` | `medcall-demo` |
| Boa Vista clinic admin, clinic portal | `admin.boavista@demo.medcall.dev` | `medcall-demo` |
| Boa Vista reception, clinic portal | `recepcao.boavista@demo.medcall.dev` | `medcall-demo` |

On 26 November 2026, `POST /api/v1/staff/auth/login` on that host accepted the three accounts with password `medcall-demo`. `medcall@demo.medcall.dev` signed in as the MedCall team, `admin.boavista@demo.medcall.dev` as the Boa Vista clinic administrator, and `recepcao.boavista@demo.medcall.dev` as reception. `admin@medcall.dev` with `medcall-dev-admin` is the local-task account (`MEDCALL_ADMIN_*`). That day the published server answered `WRONG_CREDENTIALS` for that password.

The command to run the portals on this machine is in [medcall/README.md](medcall/README.md).

## Public API

The published page is https://medcall.grupotp.polyclub.com.br/api/public/docs . On 26 November 2026 it returned 200 and loaded `openapi.yaml` (OpenAPI 3.0.3, version 1.0, base `/api/public/v1`).

This API is for the clinic's own system, so it can answer appointments made in the app. The key is created under Integrations in the clinic portal and applies only to that clinic. POST actions accept `Idempotency-Key`. The limit is 60 calls per minute. Above that the response is 429.

Published operations: `GET /appointments` lists appointments. `POST /appointments/{id}/confirm` confirms one. `POST /appointments/{id}/decline` declines or cancels. `POST /appointments/{id}/reschedule` moves it and leaves it confirmed. `POST /appointments/{id}/attendance` records attendance or a no-show. Screenshots of that page are in the V8 requirements document.

## Beyond the mobile coding assignment

Professor Ícaro Ferreira's required mobile delivery asks for React Native with Expo, the main screens, navigation, the main feature of the PWA, at least three resources from stage 2, tests, and the package with README, screenshots, a video and GitHub. Source: the final delivery PDF, 18 November 2026.

Outside that required list, MedCall has the AccessAbility Widget on the app and both panels, the clinic portal and the MedCall control panel with KPIs, the public API, password recovery, already booked appointments visible without internet, and AI risk pre-analysis conditional on the Jev service. Camera, geolocation and push notifications are not implemented.

## Architecture

```text
Kotlin/JS + React Native client (PWA and Android)
        |
        | REST /api/v1
        v
Ktor server
  controller  ->  service  ->  repository (Exposed)
        |
        v
H2 in development, MySQL in production
```

Business rules stay in the service. The controller receives the request and returns the response.

## Layout

```text
medcall/
  common/          shared, JVM and JavaScript
  server/          Ktor, port 8080
  client/app/      interface and use cases
  client/worker/   service worker
  client/expo/     Expo shell
  docker/          images
k8s/               medcall namespace, ingress, MySQL
argocd/            GitOps Application
.github/workflows/ image publish to ghcr.io
```

Production: [https://medcall.grupotp.polyclub.com.br](https://medcall.grupotp.polyclub.com.br). The legacy host `recifesaudavel.grupotp.polyclub.com.br` still serves the API. Other paths redirect to the new host. See `k8s/ingress.yaml`.

## Run

Prerequisites, from [medcall/README.md](medcall/README.md): JDK 21 and Node.js 24. The first `./gradlew` initializes the submodule.

```bash
git clone --recurse-submodules https://github.com/GrupoTP/App-MedCall-Senac-PE-2026.2.git
cd App-MedCall-Senac-PE-2026.2/medcall
./gradlew :server:run
./gradlew :client:expo:startWeb
```

The development client opens at `http://localhost:8081`. The server answers at `http://localhost:8080/healthz`. Do not commit `JWT_SECRET`, database passwords, or `.env` files. In production the recovery code is sent by SMTP to the in-cluster Mailpit, with an empty `MAIL_PASSWORD`. Port 587 turns STARTTLS on. Port 1025, used by Mailpit, stays without STARTTLS. Without `MAIL_HOST` and `MAIL_FROM`, the route says the code cannot be sent. Tests set `MAIL_MODE=capture` and do not open a mail connection.

Tests:

```bash
./gradlew :common:allTests :server:test :client:app:jsNodeTest :client:worker:jsNodeTest
node ../scripts/run-checks.mjs   # widget version and hash, CDN hash, mailbox without a password
```

## Team

Faculdade Senac Pernambuco, Recife-PE, Brazil. Systems Analysis and Development. Integrative Project, August to December 2026. Faculty advisor: Ícaro Santos Ferreira.

- Thayná Batista da Silva: Scrum Master, requirements, prototyping, and development.
- Polyana Fontes: database modeling, documentation, and development.

Thayná: [thaynabdstec@gmail.com](mailto:thaynabdstec@gmail.com).

## Sources

- Code and commands: [medcall/README.md](medcall/README.md) and `medcall/server/src/main/kotlin/grupotp/medcall/server/controller/`.
- Current requirements: [SPM-A-141](https://grupotp.youtrack.cloud/articles/SPM-A-141). V7 is marked superseded at [SPM-A-133](https://grupotp.youtrack.cloud/articles/SPM-A-133).
- [LGPD, Law No. 13,709/2018](https://www.planalto.gov.br/ccivil_03/_ato2015-2018/2018/lei/l13709.htm).
- [Ktor development mode](https://ktor.io/docs/server-development-mode.html).
- [WCAG 2.2](https://www.w3.org/TR/WCAG22/), the project's accessibility requirement. Screen-reader test coverage is not finished in this repository.
- [OWASP Forgot Password Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html): one-time code, the same answer for an unknown e-mail, and sessions ended after the reset.
