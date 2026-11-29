<#
.SYNOPSIS
    Mede RAM e GPU do app Android por estado da cadeia de Markov, pelo ADB.

.DESCRIPTION
    Para cada estado (tela) da cadeia em AppMarkovChain.kt:
      1. zera as estatísticas de frames (dumpsys gfxinfo <pacote> reset);
      2. espera alguns segundos enquanto a pessoa usa a tela (rolar, tocar, digitar);
      3. lê a memória do processo (dumpsys meminfo) e os tempos de frame e de GPU (dumpsys gfxinfo).

    No fim, pondera cada estado pela distribuição estacionária π da cadeia e mostra
    E[PSS], E[Graphics], E[janky] e E[GPU p90]. A cadeia é lida do próprio código Kotlin,
    então trocar a cadeia no app troca a análise aqui também.

    Números de cada coleta:
      - PSS total: memória do processo inteiro (Java, nativo, código, gráficos).
      - Graphics: memória de texturas e buffers da GPU (GL/EGL mtrack).
      - Janky frames: frames que perderam o prazo de desenho.
      - GPU p50/p90: tempo que a GPU levou por frame (percentis do gfxinfo).

.EXAMPLE
    # Interativo: o script pede para abrir cada tela e espera Enter.
    .\scripts\perf-adb.ps1

.EXAMPLE
    # Só uma tela, sem perguntas (a tela já tem que estar aberta no celular).
    .\scripts\perf-adb.ps1 -State Home -Seconds 15

.EXAMPLE
    # Só o resumo ponderado de um CSV já coletado.
    .\scripts\perf-adb.ps1 -SummaryOnly
#>
param(
    [string] $Package = "grupotp.medcall",
    [int] $Seconds = 20,
    [string] $State,
    [string] $Csv = (Join-Path $PSScriptRoot "..\docs\desempenho\adb-medicoes.csv"),
    [switch] $SummaryOnly,
    [string] $Serial
)

$ErrorActionPreference = "Stop"
$ChainFile = Join-Path $PSScriptRoot "..\client\app\src\jsMain\kotlin\grupotp\medcall\app\performance\AppMarkovChain.kt"
$Invariant = [System.Globalization.CultureInfo]::InvariantCulture

function Find-Adb {
    $candidates = @()
    foreach ($name in "ANDROID_HOME", "ANDROID_SDK_ROOT") {
        $value = [Environment]::GetEnvironmentVariable($name)
        if ($value) { $candidates += (Join-Path $value "platform-tools\adb.exe") }
    }
    if ($env:LOCALAPPDATA) { $candidates += (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe") }
    foreach ($candidate in $candidates) { if (Test-Path $candidate) { return $candidate } }
    $onPath = Get-Command adb -ErrorAction SilentlyContinue
    if ($onPath) { return $onPath.Source }
    throw "adb não encontrado. Instale o Android SDK Platform-Tools ou ponha o adb no PATH."
}

function Invoke-Adb([string[]] $Arguments) {
    $all = @()
    if ($Serial) { $all += @("-s", $Serial) }
    & $script:Adb @($all + $Arguments) 2>&1 | Out-String
}

# Lê estados e matriz de AppMarkovChain.kt (uma única fonte da cadeia).
function Read-Chain {
    $text = Get-Content $ChainFile -Raw -Encoding UTF8
    $states = [regex]::Matches($text, 'MarkovState\("([^"]+)",\s*"([^"]+)"\)') |
        ForEach-Object { [pscustomobject]@{ Id = $_.Groups[1].Value; Label = $_.Groups[2].Value } }
    $rows = [regex]::Matches($text, '/\*\s*(\w+)\s*\*/\s*listOf\(([^)]*)\)') | ForEach-Object {
        , ($_.Groups[2].Value -split ',' | ForEach-Object { [double]::Parse($_.Trim(), $Invariant) })
    }
    if ($states.Count -eq 0 -or $rows.Count -ne $states.Count) {
        throw "Não consegui ler a cadeia de $ChainFile ($($states.Count) estados, $($rows.Count) linhas)."
    }
    [pscustomobject]@{ States = $states; Rows = $rows }
}

# Distribuição estacionária π (π = πP) por iteração de potência, como MarkovChain.stationary().
function Get-Stationary($chain) {
    $n = $chain.States.Count
    $pi = [double[]]::new($n); for ($i = 0; $i -lt $n; $i++) { $pi[$i] = 1.0 / $n }
    for ($iteration = 0; $iteration -lt 10000; $iteration++) {
        $next = [double[]]::new($n)
        for ($from = 0; $from -lt $n; $from++) {
            for ($to = 0; $to -lt $n; $to++) { $next[$to] += $pi[$from] * $chain.Rows[$from][$to] }
        }
        $change = 0.0; for ($i = 0; $i -lt $n; $i++) { $change += [math]::Abs($next[$i] - $pi[$i]) }
        $pi = $next
        if ($change -lt 1e-12) { break }
    }
    $pi
}

function Get-Number([string] $text, [string] $pattern) {
    $match = [regex]::Match($text, $pattern)
    if ($match.Success) { [double]::Parse($match.Groups[1].Value, $Invariant) } else { $null }
}

function Measure-State([string] $stateId, [string] $label) {
    Invoke-Adb @("shell", "dumpsys", "gfxinfo", $Package, "reset") | Out-Null
    Write-Host "  Medindo '$label' por $Seconds s. Use a tela: role, toque, digite." -ForegroundColor Cyan
    Start-Sleep -Seconds $Seconds
    $gfx = Invoke-Adb @("shell", "dumpsys", "gfxinfo", $Package)
    $mem = Invoke-Adb @("shell", "dumpsys", "meminfo", $Package)
    if ($mem -match "No process found") { throw "O app $Package não está aberto no celular." }

    [pscustomobject]@{
        quando          = (Get-Date).ToString("yyyy-MM-dd HH:mm:ss")
        estado          = $stateId
        tela            = $label
        segundos        = $Seconds
        pss_total_kb    = Get-Number $mem 'TOTAL PSS:\s+(\d+)'
        java_heap_kb    = Get-Number $mem 'Java Heap:\s+(\d+)'
        native_heap_kb  = Get-Number $mem 'Native Heap:\s+(\d+)'
        graphics_kb     = Get-Number $mem 'Graphics:\s+(\d+)'
        frames          = Get-Number $gfx 'Total frames rendered:\s+(\d+)'
        janky_pct       = Get-Number $gfx 'Janky frames:\s+\d+\s+\(([\d.]+)%\)'
        frame_p50_ms    = Get-Number $gfx '(?m)^50th percentile:\s+(\d+)ms'
        frame_p90_ms    = Get-Number $gfx '(?m)^90th percentile:\s+(\d+)ms'
        gpu_p50_ms      = Get-Number $gfx '50th gpu percentile:\s+(\d+)ms'
        gpu_p90_ms      = Get-Number $gfx '90th gpu percentile:\s+(\d+)ms'
    }
}

function Save-Row($row) {
    $folder = Split-Path $Csv -Parent
    if (-not (Test-Path $folder)) { New-Item -ItemType Directory -Force $folder | Out-Null }
    # Números com ponto, qualquer que seja o idioma do Windows (Export-Csv usaria a vírgula do pt-BR).
    $plain = [ordered]@{}
    foreach ($property in $row.PSObject.Properties) {
        $plain[$property.Name] = if ($property.Value -is [double]) { $property.Value.ToString($Invariant) } else { $property.Value }
    }
    [pscustomobject]$plain | Export-Csv -Path $Csv -Append -NoTypeInformation -Encoding UTF8
}

# Lê um número do CSV com ponto ou com vírgula decimal.
function ConvertTo-Number($text) {
    if ([string]::IsNullOrWhiteSpace($text)) { return $null }
    [double]::Parse(($text -replace ',', '.'), $Invariant)
}

function Show-Summary($chain) {
    if (-not (Test-Path $Csv)) { Write-Host "Ainda não há medições em $Csv."; return }
    $pi = Get-Stationary $chain
    $rows = Import-Csv $Csv
    # Última medição de cada estado.
    $latest = @{}
    foreach ($row in $rows) { $latest[$row.estado] = $row }

    $table = for ($i = 0; $i -lt $chain.States.Count; $i++) {
        $s = $chain.States[$i]; $m = $latest[$s.Id]
        $pss = $null; $graphics = $null; $janky = $null; $gpu = $null
        if ($m) {
            $pss = ConvertTo-Number $m.pss_total_kb
            $graphics = ConvertTo-Number $m.graphics_kb
            $janky = ConvertTo-Number $m.janky_pct
            $gpu = ConvertTo-Number $m.gpu_p90_ms
        }
        [pscustomobject]@{
            Estado      = $s.Label
            'pi %'      = [math]::Round($pi[$i] * 100, 1)
            'PSS MB'    = $(if ($null -ne $pss) { [math]::Round($pss / 1024, 1) } else { $null })
            'Graph MB'  = $(if ($null -ne $graphics) { [math]::Round($graphics / 1024, 1) } else { $null })
            'Janky %'   = $janky
            'GPU p90'   = $gpu
        }
    }
    $table | Format-Table -AutoSize | Out-String | Write-Host

    function Weighted([string] $column, [double] $scale) {
        $sum = 0.0; $weight = 0.0
        for ($i = 0; $i -lt $chain.States.Count; $i++) {
            $m = $latest[$chain.States[$i].Id]
            $value = $null
            if ($m) { $value = ConvertTo-Number $m.$column }
            if ($null -ne $value) { $sum += $pi[$i] * $value / $scale; $weight += $pi[$i] }
        }
        if ($weight -eq 0) { return @{ Value = $null; Coverage = 0 } }
        @{ Value = [math]::Round($sum / $weight, 2); Coverage = [math]::Round($weight * 100, 1) }
    }
    $pss = Weighted "pss_total_kb" 1024
    $gfxMem = Weighted "graphics_kb" 1024
    $janky = Weighted "janky_pct" 1
    $gpu = Weighted "gpu_p90_ms" 1
    Write-Host "Valores esperados pela cadeia (Σ π · valor do estado), cobertura de π: $($pss.Coverage)%"
    Write-Host "  E[PSS total]   = $($pss.Value) MB"
    Write-Host "  E[Graphics]    = $($gfxMem.Value) MB"
    Write-Host "  E[janky]       = $($janky.Value) %"
    Write-Host "  E[GPU p90]     = $($gpu.Value) ms"
}

$script:Adb = Find-Adb
$chain = Read-Chain

if ($SummaryOnly) { Show-Summary $chain; return }

$devices = (Invoke-Adb @("devices")) -split "`n" | Where-Object { $_ -match "\tdevice\s*$" }
if (-not $devices) { throw "Nenhum celular autorizado no ADB. Ligue a depuração USB e aceite o aviso no celular." }

if ($State) {
    $target = $chain.States | Where-Object Id -eq $State
    if (-not $target) { throw "Estado '$State' não existe na cadeia. Estados: $($chain.States.Id -join ', ')" }
    $row = Measure-State $target.Id $target.Label
    Save-Row $row
    $row | Format-List | Out-String | Write-Host
    return
}

Write-Host "Medição por estado da cadeia de Markov ($($chain.States.Count) telas, $Seconds s cada)."
Write-Host "Resultados em $Csv`n"
foreach ($s in $chain.States) {
    $answer = Read-Host "Abra a tela '$($s.Label)' no celular e tecle Enter (P para pular, S para sair)"
    if ($answer -match '^[sS]') { break }
    if ($answer -match '^[pP]') { continue }
    Save-Row (Measure-State $s.Id $s.Label)
}
Show-Summary $chain
