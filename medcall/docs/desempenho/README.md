# Análise de desempenho: GPU e RAM

Medição feita em 29/11/2026 no app Android (build release), num Realme RMX3760 com Android 15 e tela de 720 × 1600. O método está na seção "Análise de desempenho (GPU e RAM)" de [medcall/README.md](../../README.md#análise-de-desempenho-gpu-e-ram).

## A cadeia

Cada tela do app é um estado. A matriz de transição está em `client/app/src/jsMain/kotlin/grupotp/medcall/app/performance/AppMarkovChain.kt` e inclui o menu lateral, que leva de qualquer tela logada às outras. A distribuição estacionária π diz a fração do tempo que o paciente passa em cada tela no longo prazo. O Início fica com 28,5 % do tempo, seguido de Agendar consulta (14,6 %) e Minhas consultas (12,9 %).

## Medição pelo ADB (processo inteiro)

Cada tela foi medida por 12 segundos, com o conteúdo rolando para cima e para baixo (`adb shell input swipe`). Os números brutos estão em [adb-medicoes.csv](adb-medicoes.csv).

| Tela | π (%) | PSS (MB) | Graphics (MB) | Frames atrasados (%) | GPU p90 (ms) |
|---|---:|---:|---:|---:|---:|
| Boas-vindas | 3,2 | 191,2 | 22,8 | 0,00 | 7 |
| Cadastro | 1,0 | 185,0 | 14,1 | 0,76 | 5 |
| Login | 1,4 | 181,5 | 15,3 | 0,39 | 4 |
| Início | 28,5 | 191,8 | 21,5 | 0,29 | 6 |
| Pré-triagem | 10,5 | 180,8 | 14,0 | 0,90 | 5 |
| Pré-triagem enviada | 7,4 | 192,9 | 15,4 | 0,63 | 7 |
| Agendar consulta | 14,6 | 179,7 | 14,2 | 1,65 | 6 |
| Consulta agendada | 9,6 | 188,3 | 17,1 | 0,15 | 6 |
| Minhas consultas | 12,9 | 173,5 | 9,4 | 0,00 | 4 |
| Configurações | 8,0 | 182,1 | 12,4 | 0,61 | 5 |
| Privacidade | 2,9 | 179,1 | 12,0 | 0,00 | 5 |

Valores esperados pela cadeia (Σ πᵢ · valorᵢ), com 100 % de π medido:

| Métrica | Valor |
|---|---:|
| E[PSS total] | 184,9 MB |
| E[Graphics] | 16,1 MB |
| E[frames atrasados] | 0,54 % |
| E[GPU p90] | 5,6 ms |

A tela de 60 Hz dá 16,7 ms por frame. A GPU levou no máximo 7 ms no percentil 90 em qualquer tela, menos da metade desse prazo. A memória do processo ficou entre 173 e 193 MB em todas as telas. O Início é a tela que mais pesa na RAM esperada, porque junta o maior π com uma das maiores memórias de gráficos (o cabeçalho azul e os cartões). Agendar consulta tem a maior taxa de frames atrasados (1,65 %), com a grade de datas e horários.

Para repetir: com o celular conectado e o app aberto, `.\scripts\perf-adb.ps1`. Para só refazer a tabela a partir do CSV, `.\scripts\perf-adb.ps1 -SummaryOnly`.

## Medição dentro do app (modal)

O modal mostra a memória do JavaScript (Hermes) e o tempo entre frames, por tela, com os mesmos pesos π. Numa sessão de 4 minutos e meio passando pelas 11 telas, ele mostrou E[RAM] de 10,7 MB, E[frame] de 16,9 ms (60 FPS) e 0,7 % de frames atrasados.

| Captura | O que mostra |
|---|---|
| [01-inicio-botao-desempenho.png](capturas/01-inicio-botao-desempenho.png) | O botão de desempenho na tela inicial, ao lado de Configurações |
| [02-modal-agora.png](capturas/02-modal-agora.png) | Números do momento: RAM do JavaScript, tempo por frame, frames atrasados e coletas de lixo |
| [03-modal-cadeia-de-markov.png](capturas/03-modal-cadeia-de-markov.png) | A tabela por estado da cadeia, com π, RAM, frame e atraso de cada tela |
| [04-modal-valor-esperado.png](capturas/04-modal-valor-esperado.png) | Os valores esperados pela cadeia e a cobertura de 100 % |
| [05-boas-vindas-tela-inteira.png](capturas/05-boas-vindas-tela-inteira.png) | A tela de boas-vindas ocupando a tela inteira no Android |
