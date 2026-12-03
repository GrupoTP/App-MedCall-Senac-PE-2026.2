# MedCall

App Kotlin Multiplatform da MedCall. A interface é escrita só em Kotlin, com React Native, e o mesmo código roda como PWA no navegador e como app Android. O shell Expo em `client/expo` só registra o componente Kotlin; no navegador o Metro troca `react-native` por `react-native-web`.

Na web, o `sw.js` inicia o bundle Kotlin do worker, que guarda a interface em cache e, no IndexedDB, o cadastro autenticado e as consultas dele. No Android não existe service worker: os mesmos dados ficam em SQLite (expo-sqlite), pelo mesmo gateway Kotlin.

A web do paciente, os dois portais em `/admin/`, o Android e o iOS usam a mesma versão do [AccessAbility Widget](https://github.com/thaynabds/accessability-widget). O número fica só em `client/accessability-widget.version`. A web do paciente carrega esse script em `client/expo/public/index.html`. O Portal da Clínica e o Painel de Controle carregam o mesmo script em `client/admin/src/jsMain/resources/index.html`. O Android e o iOS recebem o mesmo endereço em `extra.accessabilityWidgetUrl`, lido por `app.config.js`, e abrem o widget por cima da interface. O teste `scripts/verify-widget-platforms.mjs` recusa uma versão diferente entre os três. O pacote publicado é `@thaynabds/accessability-widget`. O painel tem 30 recursos, alinhados à WCAG 2.2 e à Lei Brasileira de Inclusão (Lei nº 13.146/2015). Na web o botão abre com clique ou Alt+A. No Android e no iOS o contraste, a fonte e a leitura desse painel valem para o documento do widget. A interface em Kotlin segue o tema do aplicativo. As preferências da web ficam no navegador. Sem rede, o script do CDN não carrega.

## Agendamento e modo offline

O botão Agendar abre o fluxo do protótipo em três etapas (especialidade e profissional, data e horário, confirmação). Especialidades, profissionais e horários livres vêm sempre do servidor, que confere tudo de novo ao confirmar; um índice único por profissional, data e horário impede que a mesma vaga seja marcada duas vezes. Os horários são os dias úteis dos próximos 14 dias.

Cada profissional atende numa clínica, e cada clínica tem o seu fuso (IANA, como `America/Manaus`): datas e horários das consultas são o relógio da clínica, nunca o do servidor ou do aparelho. Quando o aparelho está em outro fuso, o app mostra o horário da clínica com o equivalente no horário do paciente (`09:00 em Manaus · 10:00 no seu horário`). Se a especialidade escolhida é oferecida em clínicas de fusos diferentes, o paciente escolhe a clínica antes do horário. Profissionais e disponibilidade citam a clínica pelo id (`clinicId`), e a lista de clínicas vem uma vez só de `/api/v1/clinics`. O catálogo de exemplo põe Psiquiatria em Recife e em Manaus para exercitar isso.

O agendamento só funciona com internet. Sem conexão, o cartão Agendar aparece como indisponível e o fluxo nunca confirma uma consulta que o servidor não gravou. As consultas já marcadas continuam visíveis offline, na tela inicial e em Minhas consultas: cada lista recebida do servidor substitui a cópia guardada no aparelho, que só guarda as consultas da última conta conectada.

As rotas de paciente (`/api/v1/specialties`, `/professionals`, `/clinics`, `/availability` e `/appointments`) exigem `Authorization: Bearer <token>`. O login e o cadastro devolvem esse token em `sessionToken`, junto com a conta. Ele é um JWT assinado com HS256 pela chave `JWT_SECRET`, com o usuário em `sub` e o id da sessão em `jti`; o servidor guarda só esse id e confere em toda requisição, pelo plugin de autenticação do Ktor, se a sessão continua aberta. Por isso o JWT não tem `exp`: logout e revogação valem na hora, e a sessão não expira enquanto o app é usado: ela só cai depois de `SESSION_IDLE_DAYS` dias sem nenhuma requisição (padrão 180; `0` desliga a expiração). Trocar a senha pode encerrar as sessões dos outros aparelhos (o app pergunta), e pedir a exclusão da conta encerra todas. Se o servidor recusar o token, o app pede para entrar de novo e apaga o banco local do aparelho. Só fica a fila de logouts feitos offline, enviada ao servidor quando a conexão volta.

As senhas são guardadas com PBKDF2-HMAC-SHA256 (600.000 iterações), no formato `pbkdf2-sha256$<iterações>$<salt>$<hash>`. Bancos criados antes desse formato precisam ser apagados (`server/data`), porque as contas antigas não conseguem mais entrar.

## Pré-análise com IA (modelo Jev)

Cada pré-triagem enviada vai para o Jev, o modelo de decisão da TypeSafe AI. Ele não escreve texto: responde perguntas com opções fixas e devolve a probabilidade de cada uma. O servidor faz duas perguntas, a especialidade mais indicada para a queixa e o nível da classificação de risco de referência (cores do Protocolo de Manchester, conforme o manual do Ministério da Saúde de 2009).

- O paciente vê as especialidades sugeridas, com a porcentagem, no fim da pré-triagem. A tela leva direto ao agendamento, que já começa na especialidade mais indicada. Ele pode escolher outra.
- O nível de risco nunca vai para o app do paciente. A clínica vê o nível e as probabilidades no detalhe do agendamento (e um selo na agenda) e confirma ou corrige. A correção fica registrada.
- Para o modelo só vão a idade e as respostas sobre a queixa, o histórico e os medicamentos. Nome, nome social, telefones e contato de emergência ficam no servidor.
- A pré-análise é opcional. Se o modelo estiver desligado, demorar mais que `JEV_TIMEOUT_MS` ou falhar, a pré-triagem é gravada e o fluxo segue igual, sem sugestões.
- Cada tentativa vira uma linha em `pre_analyses` (tabela nova; o banco existente só ganha a tabela). Os indicadores C10 a C13 e M11 a M14 saem dela ([docs/kpis.md](docs/kpis.md)).

A chamada passa pelo proxy LiteLLM, na rota de decisões (`POST {JEV_BASE_URL}/v1/decisions`). Tudo é configurado por variável de ambiente, sem mudar código:

| Variável | Padrão | O que é |
|---|---|---|
| `JEV_BASE_URL` | vazia (desligado) | Endereço do LiteLLM |
| `JEV_API_KEY` | vazia | Chave virtual do LiteLLM, enviada como `Authorization: Bearer` |
| `JEV_MODEL` | `typesafe/jev-1.14` | Nome do modelo no LiteLLM |
| `JEV_DECISIONS_PATH` | `/v1/decisions` | Rota de decisões do proxy |
| `JEV_TIMEOUT_MS` | `8000` | Quanto o paciente espera pela resposta no fim da pré-triagem |

No Kubernetes, as três primeiras vêm do Secret opcional `medcall-jev` (`k8s/server.yaml`). Sem ele o servidor sobe normalmente, com a pré-análise desligada.

Para testar contra o Jev de verdade, há um teste que só roda com as variáveis definidas:

```bash
JEV_LIVE_BASE_URL=https://... JEV_LIVE_API_KEY=sk-... ./gradlew :server:test --tests '*JevLiveTest*'
```

## Portais administrativos

Além do app do paciente, o MedCall tem dois portais web, num só app (`client/admin`, Kotlin/JS com kotlin-react e o template AdminLTE 4), que falam com o mesmo servidor:

- **Portal da Clínica**, para a equipe de cada clínica parceira. O **administrador** vê os indicadores da clínica, gerencia administradores e recepcionistas e cadastra a integração (webhooks e chaves de API). A **recepcionista** cuida da agenda: confirma, recusa ou remarca os agendamentos feitos pelo app e registra comparecimento ou falta.
- **Painel de Controle MedCall**, para a equipe interna: indicadores de toda a plataforma e de cada clínica, cadastro de clínicas, profissionais, especialidades e do primeiro administrador de cada clínica. O painel **só vê números agregados**: nenhuma rota dele devolve agendamentos individuais ou dados de pacientes, e grupos com menos de 5 casos aparecem como "< 5".

As contas de equipe ficam em `staff_users`, separadas das de paciente: o token de um paciente não abre os portais (e vice-versa), porque o JWT da equipe tem outro público (`medcall-staff`). Cada rota declara os papéis que aceita (`staffRoute`), e as rotas da clínica sempre leem a clínica da conta, nunca do pedido. Uma conta nova recebe uma senha provisória e só usa o resto do portal depois de trocá-la. O primeiro administrador MedCall é criado na subida a partir de `MEDCALL_ADMIN_EMAIL` e `MEDCALL_ADMIN_PASSWORD`, só quando ainda não existe nenhuma conta de equipe.

Cada mudança de situação de um agendamento vira uma linha em `appointment_events` (só inserção), na mesma transação da mudança. As situações são `pending`, `confirmed` (também depois de uma remarcação), `declined`, `cancelled`, `attended` e `no_show`; recusada e cancelada liberam o horário no app. É desses eventos que saem os indicadores.

### Indicadores (KPIs)

Os indicadores, com fórmula, fonte de dados, decisão que apoiam e limite de cada um, estão em [docs/kpis.md](docs/kpis.md). O código e os gráficos usam os códigos de lá (`C01`, `M03`...). A base fictícia da demonstração e o dicionário do CSV exportado estão em [docs/base-sintetica.md](docs/base-sintetica.md).

### Integração da clínica

Uma clínica com sistema próprio pode dispensar a Agenda do portal. Cada evento de agendamento é gravado também numa tabela `outbox`, na mesma transação; um publicador manda o evento para a fila (RabbitMQ quando `RABBITMQ_URL` está definida; uma fila em memória, sem ela), e o consumidor faz o POST para os webhooks que a clínica cadastrou. O corpo vai assinado com HMAC-SHA256 (`X-MedCall-Signature`), e falhas são tentadas de novo após 1 min, 5 min, 30 min, 2 h e 6 h; depois, o evento vai para a fila de mortas e pode ser reenviado pelo portal. O sistema da clínica responde pela API pública (`/api/public/v1`), com uma chave de API gerada no portal, `Idempotency-Key` e limite de 60 chamadas por minuto. A documentação publicada fica em https://medcall.grupotp.polyclub.com.br/api/public/docs (`/api/public/docs`). Em 26 de novembro de 2026 o `openapi.yaml` dessa página listava cinco operações: listar agendamentos, confirmar, recusar, remarcar e registrar comparecimento.

Webhooks só aceitam HTTPS para endereços públicos (proteção contra SSRF). Para testar com um receptor nesta máquina, as tasks locais ligam `WEBHOOKS_ALLOW_PRIVATE=true`.

### Rodar os portais

```bash
./gradlew :server:run
```

Em outro terminal:

```bash
./gradlew :client:admin:jsBrowserDevelopmentRun --continuous
```

O portal abre em `http://localhost:8082`. Link do Painel de ADM do Sistema e do Painel do ADM da Clínica: `https://medcall.grupotp.polyclub.com.br/admin/`. Os dois painéis usam esse endereço. Ele chama a própria origem, e o servidor de desenvolvimento repassa `/api` ao `:server:run`. Para mudar as portas, use `ADMIN_DEV_PORT` (padrão 8082) e `ADMIN_DEV_API_URL` (padrão `http://localhost:8080`). As tasks locais do servidor sobem com a base fictícia (`DEMO_SEED=true`) e com estas contas. Em 26 de novembro de 2026, a demonstração publicada aceitou as três senhas `medcall-demo` e respondeu `WRONG_CREDENTIALS` para `admin@medcall.dev` com `medcall-dev-admin`:

| Conta | Senha | Perfil |
|---|---|---|
| `admin@medcall.dev` | `medcall-dev-admin` | Equipe MedCall (criada por `MEDCALL_ADMIN_*`) |
| `medcall@demo.medcall.dev` | `medcall-demo` | Equipe MedCall |
| `admin.boavista@demo.medcall.dev` | `medcall-demo` | Administrador da Clínica Boa Vista |
| `recepcao.boavista@demo.medcall.dev` | `medcall-demo` | Recepcionista da Clínica Boa Vista |
| `admin.derby@demo.medcall.dev` | `medcall-demo` | Administrador da Policlínica Derby |
| `recepcao.derby@demo.medcall.dev` | `medcall-demo` | Recepcionista da Policlínica Derby |
| `admin.manaus@demo.medcall.dev` | `medcall-demo` | Administrador da Teleconsulta Manaus |
| `recepcao.manaus@demo.medcall.dev` | `medcall-demo` | Recepcionista da Teleconsulta Manaus |

No aplicativo do paciente, a conta de teste é `teste@medcall.grupotp.polyclub.com.br` com a senha `MedCall2026`. As contas `@demo.medcall.dev` só veem pacientes fictícios e não mudam senha, usuários, clínicas nem integrações (`server/src/main/kotlin/grupotp/medcall/server/security/DemoAccess.kt`). Em produção, o portal é servido pela imagem web em `/admin/`.

O endereço da API dos portais não fica no bundle: ele vem do `admin/config.js`, lido em tempo de execução. Com `apiBaseUrl` vazio, os portais chamam a própria origem, e o Ingress leva `/api` ao servidor. Para a API em outro host, há dois caminhos:

- a variável `ADMIN_API_BASE_URL` no container web, que reescreve o `config.js` na subida (`docker/admin-config.sh`);
- um `config.js` próprio montado em `/usr/share/nginx/html/admin/config.js`, por exemplo um ConfigMap. Arquivo montado vale mais que a variável.

Com a API em outro host, a origem dos portais precisa entrar em `CORS_ALLOWED_ORIGINS` do servidor.

## Análise de desempenho (GPU e RAM)

Análise de uso de GPU e memória RAM sobre uma cadeia de Markov, pedida em Coding Mobile. O código fica em `client/app/src/jsMain/kotlin/grupotp/medcall/app/performance/`.

### Como abrir

Em qualquer tela, toque no botão com a linha de pulso no canto superior direito. Na tela inicial ele fica à esquerda do botão de configurações. O modal se atualiza a cada segundo. "Zerar" recomeça a contagem sem fechar o app.

### A cadeia

`AppMarkovChain.kt` define os estados (uma tela de `AppScreen` por estado) e a matriz de transição: a chance de o paciente ir de uma tela para outra. É um modelo do grupo, com probabilidades estimadas a partir dos fluxos principais (entrar, fazer a pré-triagem, agendar, ver consultas). Nas telas logadas, cada item do menu lateral recebe 2 % da linha, e o app que abre com a sessão salva vai de Boas-vindas direto ao Início. `MarkovChain.stationary()` calcula a distribuição estacionária π (π = πP) por iteração de potência: a fração do tempo que o paciente passa em cada tela no longo prazo.

Para mudar a cadeia, edite `states` e `transitions` em `AppMarkovChain.kt`. Cada linha da matriz precisa somar 1, e o app recusa a cadeia se não somar. O modal e o script do ADB leem a cadeia desse arquivo.

### O que o app mede

`PerformanceMonitor` registra cada medição sob a tela aberta naquele momento:

| Métrica | Como é obtida | Android | PWA |
|---|---|---|---|
| RAM do JavaScript | `HermesInternal.getInstrumentedStats()` no Android, `performance.memory` no navegador, lida a cada segundo | sim | Navegadores Chromium, como o Chrome. Firefox e Safari não informam. |
| Tempo por frame | Intervalo entre chamadas de `requestAnimationFrame` | sim | sim |
| Frames atrasados | Frames acima de 25 ms (1,5 vez o orçamento de 16,7 ms de uma tela de 60 Hz) | sim | sim |
| RAM do aparelho | `navigator.deviceMemory`, arredondado pelo navegador | pelo ADB | Chromium |
| Nome da GPU | Extensão `WEBGL_debug_renderer_info` | pelo ADB | quando o navegador permite |

O JavaScript não tem acesso à carga da GPU em nenhuma das duas plataformas. Por isso o app usa o tempo entre frames: quando a GPU (ou a thread de interface) não termina o quadro a tempo, o intervalo cresce e o frame conta como atrasado. É a mesma ideia dos "janky frames" do Android.

`MarkovPerformanceAnalysis` pondera o custo de cada tela por π: E[RAM] = Σ πᵢ · RAMᵢ, e o mesmo para o tempo por frame e os frames atrasados. Só entram as telas já visitadas, com π renormalizado. A "cobertura" mostra quanto de π já foi medido. O modal também aponta a tela que mais pesa na RAM esperada e a que mais pesa nos frames atrasados. Quando a pessoa faz uma navegação que a matriz trata como impossível, o modal mostra a fração dessas navegações na sessão, para indicar que a matriz precisa de ajuste.

A medição custa um callback por frame e uma leitura por segundo, igual em todas as telas, então não muda a comparação entre elas. Ela começa quando o app abre.

### Números do processo inteiro pelo ADB (Android)

O app só enxerga a memória do JavaScript. A memória do processo inteiro e o tempo da GPU por frame saem do Android, pelo ADB, com `scripts/perf-adb.ps1`:

```powershell
# Celular com depuração USB (ou por Wi-Fi) e o app aberto
.\scripts\perf-adb.ps1                       # pede cada tela, mede 20 s cada e mostra o resumo
.\scripts\perf-adb.ps1 -State Home -Seconds 15   # só a tela aberta agora
.\scripts\perf-adb.ps1 -SummaryOnly          # só o resumo do CSV já coletado
```

Para cada tela o script zera as estatísticas de frames (`dumpsys gfxinfo <pacote> reset`), espera a pessoa usar a tela e lê `dumpsys meminfo` (PSS total, heap Java, heap nativo, Graphics) e `dumpsys gfxinfo` (frames, janky frames, percentis de tempo de frame e de GPU). As medições vão para `docs/desempenho/adb-medicoes.csv`. O resumo pondera cada tela pelo π da mesma cadeia e mostra E[PSS], E[Graphics], E[janky] e E[GPU p90].

Meça no build release (`./gradlew :client:expo:runAndroid`). No build de desenvolvimento o JavaScript roda sem otimização e os números saem piores que os reais.

Os resultados da medição de 29/11/2026, com as capturas do modal, estão em [docs/desempenho/README.md](docs/desempenho/README.md).

## Módulos

- `common`: código compartilhado, com kotlinx-serialization. Alvos JVM e JavaScript.
- `server`: backend Kotlin/JVM com Ktor, na porta 8080.
- `client/app`: interface Kotlin/JS com React Native (wrappers do `grupotp-kotlin-react-native`), casos de uso e gateways de cada plataforma. Os testes unitários rodam em Node; o `test-support/native-module-stubs.js` troca os módulos do React Native e do Expo por stubs, porque eles só existem no `client/expo`.
- `client/worker`: service worker em Kotlin/JS, carregado por `sw.js`.
- `client/expo`: shell Expo (Metro) que empacota o bundle Kotlin para a web e para o Android.
- `client/admin`: Portal da Clínica e Painel de Controle MedCall, em Kotlin/JS com kotlin-react (react-dom), AdminLTE 4 e Chart.js. Servido em `/admin/`.
- `build-logic`: plugins Gradle do próprio repositório, incluídos via `pluginManagement`. `medcall.dropbox-ignore` (settings) tira as pastas geradas do Dropbox; `medcall.ktor-dev-mode` adiciona a task `:server:runDev`.
- `grupotp-kotlin-react-native`: submódulo com o fork da biblioteca de wrappers, branch `modern`, incluído via `includeBuild`.

## Pré-requisitos

- JDK 21
- Node.js 24
- Android: Android SDK com CMake 4.1.2 ou mais novo (ver [Android no Windows](#android-no-windows))

Depois de clonar não há passo manual. O primeiro `./gradlew` baixa o submódulo (`git submodule update --init`), pelo `settings.gradle.kts`: o build incluído precisa existir antes de qualquer task rodar. As dependências npm do `client/expo` ficam com a task `:client:expo:npmInstall` (`npm ci`), que as tasks do cliente chamam sozinhas. Ela só roda quando `package.json` ou `package-lock.json` mudam ou a pasta `node_modules` some; fora isso fica `UP-TO-DATE`.

No Windows, use `gradlew` no lugar de `./gradlew`.

## Comandos

Na pasta `medcall`:

```bash
./gradlew :common:allTests
./gradlew :server:test
./gradlew :client:app:jsNodeTest
./gradlew :client:worker:jsNodeTest
./gradlew :server:run
```

O servidor responde em `http://localhost:8080/healthz` (processo no ar) e `http://localhost:8080/readyz` (pronto para atender, o que inclui o banco responder). O `/healthz` não consulta o banco, para que uma queda do banco não faça o servidor ser reiniciado à toa.

O banco padrão é um arquivo H2 em `data/medcall.mv.db`, na pasta de execução do servidor. Para apontar outro lugar, defina `DATABASE_JDBC_URL`, `DATABASE_DRIVER`, `DATABASE_USER` e `DATABASE_PASSWORD`. Os testes de rota (`:server:test`) usam um H2 em memória e não tocam nesse arquivo.

O acesso ao banco usa o DAO do Exposed: cada tabela é uma `IntIdTable` com chave numérica gerada pelo banco, e os repositórios trabalham com as entidades (`server/.../entity`). Datas e horários são colunas próprias do `exposed-kotlin-datetime`: `timestamp` para momentos, `date` e `time` para o dia e a hora da consulta na clínica. O Exposed cria as tabelas que faltam, mas não altera colunas existentes; um banco criado antes dos ids numéricos é recusado na subida, com a instrução de apagar `server/data`.

O servidor não sobe sem `JWT_SECRET`, a chave que assina os tokens de sessão (no mínimo 32 bytes; gere uma com `openssl rand -base64 48`). As tasks `:server:run`, `:server:runDev` e `:server:test` usam uma chave pública de desenvolvimento quando a variável não está definida. Trocar a chave invalida todos os tokens, e as pessoas precisam entrar de novo.

O navegador só pode chamar a API a partir das origens em `CORS_ALLOWED_ORIGINS`, separadas por vírgula (padrão: `http://localhost:8081`). O app Android não envia origem e não depende dessa lista.

O cliente usa `API_BASE_URL` como endereço do servidor, lida pelo `client/expo/app.config.js` quando o Metro sobe ou quando o app é exportado. Sem ela, o cliente chama a porta 8080 da máquina que serve o bundle. Exemplo de build para outro ambiente:

```bash
API_BASE_URL=https://api.exemplo.com ./gradlew :client:expo:exportWeb
```

#### Servidor em desenvolvimento

```bash
./gradlew :server:runDev
```

Sobe o servidor no [modo de desenvolvimento do Ktor](https://ktor.io/docs/server-development-mode.html) e, ao lado, um segundo build Gradle contínuo (`gradlew -t :server:classes`) que recompila `server` e `common` a cada arquivo salvo. As linhas desse build aparecem com o prefixo `[watch]`, inclusive os erros de compilação. O Ktor recarrega as classes das pastas listadas em `ktor.deployment.watch` (`application.yaml`) na primeira requisição depois da mudança, sem reiniciar o processo. Por isso a `runDev` põe no classpath as classes compiladas de `common` no lugar do `common-jvm.jar`: o Ktor só recarrega classes que vêm de pastas. Mudanças no `application.yaml` ou nas dependências ainda pedem reiniciar a task, porque a configuração só é lida quando o servidor sobe. Para parar, use Ctrl+C: o build contínuo para junto. Os dois builds usam um daemon Gradle cada.

### Cliente

O Metro só lê o bundle Kotlin já compilado (`:client:app:buildClientBundle`). As tasks abaixo geram esse bundle e instalam as dependências npm antes de abrir o cliente. O `startWeb` e o `startLan` também acompanham o código Kotlin enquanto rodam: ao salvar um arquivo de `common`, `client/app`, `client/worker` ou do submódulo, o bundle é gerado de novo e o Metro recarrega o app. Para parar, use Ctrl+C.

#### PWA em desenvolvimento

```bash
./gradlew :client:expo:startWeb
```

Sobe o Metro com recarga automática (`expo start --web`). O cliente abre em `http://localhost:8081`, a única origem que o CORS do servidor aceita. Esse modo não funciona offline: o bundle de desenvolvimento vem do Metro a cada carga e o service worker não o guarda.

#### PWA instalável e modo offline

```bash
./gradlew :client:expo:serveWeb
```

Gera a versão de produção em `client/expo/dist` (`expo export --platform web`) e a serve em `http://localhost:8081` (`expo serve`). Não tem recarga automática: depois de mudar o código, rode a task de novo. Para testar offline, abra a página (ou a PWA instalada) uma vez com a task rodando, para o service worker guardar a interface, e então pare a task. Para ver as consultas offline, entre na conta e abra a tela inicial com o `:server:run` rodando, para o app guardar a lista; depois pare o servidor também. Teste o modo offline no Chrome ou no Edge.

#### Celular na mesma rede Wi‑Fi (Expo Go)

```bash
./gradlew :client:expo:startLan
```

Mostra o QR code e a URL `exp://IP:8081` para abrir no Expo Go. O `expo start` só desenha o QR code quando a saída é um terminal, e sob o Gradle não é; por isso o `scripts/start-metro.js` escolhe o IP da rede como o Expo CLI faz e mostra o QR code. Deixe o `:server:run` rodando: no Expo Go o app chama o servidor no mesmo IP do Metro (`hostUri` do expo-constants), na porta 8080. Na primeira vez, o Firewall do Windows pede para liberar o Java na rede privada.

A PWA não funciona aberta pelo IP da rede (`http://IP:8081`): o navegador só libera service worker em HTTPS ou em `localhost`.

#### Android por USB

```bash
./gradlew :client:expo:runAndroid
```

Com o aparelho conectado e o servidor rodando, faz o `adb reverse tcp:8080 tcp:8080` e instala o build release (`expo run:android --variant release`). A task acha o `adb` no Android SDK (`ANDROID_HOME`, `ANDROID_SDK_ROOT`, `sdk.dir` do `local.properties` ou a pasta padrão do Android Studio); se não achar, usa o do `PATH`.

No build release o app chama `http://localhost:8080`, que o `adb reverse` leva ao computador. Por isso o `app.config.js` libera HTTP sem TLS (`usesCleartextTraffic`, via `expo-build-properties`). Isso é só para desenvolvimento; em produção a API deve usar HTTPS e essa opção sai.

A pasta `android/` é gerada pelo `expo prebuild` e não vai para o git. Ajustes nativos ficam no config plugin `plugins/withKotlinAndroidBuild.js`, registrado no `app.config.js`. Ele faz a task de bundle do React Native acompanhar o bundle Kotlin, que fica fora da pasta do cliente, para o APK sempre levar o bundle novo.

### Imagens Docker e produção

O `Dockerfile` desta pasta gera duas imagens, publicadas no ghcr.io pelo workflow `.github/workflows/publish-images.yml` a cada push na `main`:

- `ghcr.io/grupotp/medcall-server` (`--target server`): o servidor Ktor na porta 8080.
- `ghcr.io/grupotp/medcall-web` (`--target web`): o PWA exportado (`:client:expo:exportWeb`), servido pelo nginx na porta 8080, e os portais em `/admin/`. O `API_BASE_URL` do PWA entra como `--build-arg`; o dos portais é `ADMIN_API_BASE_URL`, lido quando o container sobe (veja "Rodar os portais").

```bash
git submodule update --init
docker build --target server -t medcall-server .
docker build --target web --build-arg API_BASE_URL=https://medcall.grupotp.polyclub.com.br -t medcall-web .
```

Em produção o servidor usa MySQL: `DATABASE_DRIVER=com.mysql.cj.jdbc.Driver` e `DATABASE_JDBC_URL=jdbc:mysql://<host>:3306/<database>`. O driver entra só em tempo de execução; o H2 continua sendo o padrão no desenvolvimento e nos testes.

#### Publicação no Kubernetes (`k8s/`)

Depois do merge na `main`, o `publish-images.yml` constrói as duas imagens com a tag `sha-<7>` e o job `deploy` grava essa tag em `k8s/kustomization.yaml`; o ArgoCD leva a versão nova para o cluster. Os portais usam o mesmo host da API, então não há variável de build nem rota nova no Ingress (`/admin/` cai no `medcall-web`, `/api/v1/admin/*` e `/api/public/*` caem no servidor). O servidor cria no MySQL só as tabelas novas na subida (`SchemaUtils.create`); nenhuma tabela existente muda.

Variáveis do servidor que dependem do ambiente:

| Variável | Em produção | Onde fica |
|---|---|---|
| `MEDCALL_ADMIN_EMAIL`, `MEDCALL_ADMIN_PASSWORD` | Primeiro administrador do Painel MedCall, criado só se `staff_users` estiver vazia | SealedSecret `medcall-admin-bootstrap` (`k8s/sealedsecret-medcall-admin.yaml`) |
| `RABBITMQ_URL` | Não definida: os webhooks usam a fila em memória; um evento já na fila e ainda não entregue se perde se o pod reiniciar (o que ainda não saiu do `outbox` no MySQL é publicado depois) | (futuro) SealedSecret |
| `WEBHOOKS_ALLOW_PRIVATE`, `DEMO_SEED`, `DEMO_STAFF_PASSWORD` | Nunca definir | |

### Android no Windows

O código C++ gerado pelo React Native para `react-native-svg` e `react-native-safe-area-context` produz caminhos de arquivo acima de 260 caracteres. O ninja do CMake 3.22.1, que o Android Gradle Plugin usa por padrão, não aceita caminhos assim, e o build falha com `Filename longer than 260 characters` ou `build.ninja still dirty after 100 tries`. Para compilar:

1. Ative caminhos longos no Windows (PowerShell como administrador, depois reinicie):

   ```powershell
   New-ItemProperty -Path "HKLM:\SYSTEM\CurrentControlSet\Control\FileSystem" -Name "LongPathsEnabled" -Value 1 -PropertyType DWORD -Force
   ```

2. Instale o CMake 4.1.2 ou mais novo pelo SDK Manager do Android Studio (SDK Tools, Show Package Details). Ele traz o ninja 1.12, que aceita caminhos longos. No Windows, o `expo prebuild` grava em `android/local.properties` o `cmake.dir` do CMake mais novo (4.1.2 ou acima) que encontrar em `ANDROID_HOME/cmake`. Se o arquivo já tiver um `cmake.dir`, ele é mantido.

### Dropbox

Se o clone estiver dentro de uma pasta do Dropbox, o Gradle marca as pastas geradas para o Dropbox ignorar, a cada execução e antes de qualquer task: `build/`, `.gradle/` e `.kotlin/` de cada build, `client/expo/node_modules`, `.expo`, `dist` e `android/`, e `server/data` (o banco H2 de desenvolvimento). Assim o código não commitado continua sincronizado entre computadores, mas cada um gera e instala as próprias saídas, e o Dropbox não sincroniza gigabytes de arquivos gerados, não trava arquivos no meio de um build nem copia o banco enquanto o servidor escreve. As pastas que somem com `clean`, `npm ci` ou `expo export` são marcadas de novo ao fim dessas tasks. A marcação é o atributo `com.dropbox.ignored` (stream NTFS no Windows, atributo estendido no Linux e no macOS), feita em `gradle/dropbox-ignore.settings.gradle.kts`.

No Windows, a marcação impede o envio, mas o Dropbox continua transformando cada arquivo criado dentro dessas pastas em arquivo de nuvem (ponto de nova análise com a marca `0x9000201a`). Como as pastas marcadas não são arquivos de nuvem, o Windows não esconde essa marca de quem lista o conteúdo delas, e o Node informa cada item de `node_modules` e `.expo` como link simbólico. O crawler do Metro pula links, por isso o build falhava com `Unable to resolve module` ou `EINVAL: readlink`. O `metro.config.js` corrige o tipo desses itens: um arquivo de nuvem não é link (o `readlink` falha com `EINVAL`), então vale o tipo que o `lstat` informa. Além disso, o `exportWeb` apaga `dist` pelo Gradle antes do `expo export`, porque o Expo tenta apagar a pasta uma vez só e falha com `EBUSY` enquanto o Dropbox ainda segura os arquivos recém-apagados. O Gradle tenta de novo até conseguir.
