package grupotp.medcall.app.ui.component.performance

import grupotp.medcall.app.performance.AppMarkovChain
import grupotp.medcall.app.performance.MarkovPerformanceAnalysis
import grupotp.medcall.app.performance.PerformanceMonitor
import grupotp.medcall.app.performance.PerformanceSnapshot
import grupotp.medcall.app.ui.component.button.pressable
import grupotp.medcall.app.ui.component.button.primaryButton
import grupotp.medcall.app.ui.component.button.secondaryButton
import grupotp.medcall.app.ui.hook.useScreenScope
import grupotp.medcall.app.ui.icon.performanceIcon
import grupotp.medcall.app.ui.theme.Palette
import grupotp.medcall.app.ui.theme.Styles
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ojaynico.kotlin.react.json
import ojaynico.kotlin.react.native.component.Modal
import ojaynico.kotlin.react.native.component.Pressable
import ojaynico.kotlin.react.native.component.ScrollView
import ojaynico.kotlin.react.native.component.Text
import ojaynico.kotlin.react.native.component.View
import ojaynico.kotlin.react.native.safearea.useSafeAreaInsets
import react.ChildrenBuilder
import react.FC
import react.Key
import react.Props
import react.useEffectOnce
import react.useState

private const val BUTTON_TOP = 16
private const val REFRESH_MS = 1000L
private const val BYTES_PER_MB = 1024.0 * 1024.0

internal external interface PerformanceButtonProps : Props {
    /** The home header has its settings button at the top-right: sit to the left of it. */
    var besideSettings: Boolean?
}

/** Settings button of the home header (36) plus the gap between the two buttons. */
private const val BESIDE_SETTINGS_RIGHT = 16 + 36 + 8

/**
 * Button fixed at the top-right of every screen. It opens the GPU and RAM analysis on top of the
 * Markov chain of the app's screens.
 */
internal val PerformanceButton = FC<PerformanceButtonProps> { props ->
    var open by useState(false)
    val insets = useSafeAreaInsets()
    Pressable {
        style = pressable(
            Styles.performanceButton,
            json {
                top = BUTTON_TOP + insets.top
                if (props.besideSettings == true) right = BESIDE_SETTINGS_RIGHT
            },
        )
        accessibilityRole = "button"
        accessibilityLabel = "Desempenho: uso de GPU e memória RAM"
        testID = "performance-button"
        onPress = { open = true }
        performanceIcon(Palette.BLUE)
    }
    if (open) {
        PerformancePanel {
            onClose = { open = false }
        }
    }
}

private external interface PerformancePanelProps : Props {
    var onClose: () -> Unit
}

private val PerformancePanel = FC<PerformancePanelProps> { props ->
    var snapshot by useState { PerformanceMonitor.snapshot() }
    val scope = useScreenScope()
    // The panel only exists while it is open, so the refresh loop ends with it.
    useEffectOnce {
        scope.launch {
            while (true) {
                delay(REFRESH_MS)
                snapshot = PerformanceMonitor.snapshot()
            }
        }
    }
    val analysis = MarkovPerformanceAnalysis.of(AppMarkovChain.chain, snapshot)

    Modal {
        visible = true
        transparent = true
        animationType = "fade"
        onRequestClose = props.onClose
        View {
            style = Styles.dialogBackdrop
            Pressable {
                style = Styles.fill
                accessibilityLabel = "Fechar"
                onPress = props.onClose
            }
            View {
                style = Styles.performanceCard
                role = "dialog"
                ariaModal = true
                ariaLabel = "Desempenho: GPU e memória RAM"
                ScrollView {
                    contentContainerStyle = Styles.performanceContent
                    Text {
                        style = Styles.dialogTitle
                        accessibilityRole = "header"
                        +"Desempenho: GPU e memória RAM"
                    }
                    Text {
                        style = Styles.performanceNote
                        +("${snapshot.runtime}. Medindo há ${duration(snapshot.measuringForMillis)}. " +
                            "Tela atual: ${labelOf(snapshot.currentState)}.")
                    }
                    nowSection(snapshot)
                    chainSection(analysis, snapshot.currentState)
                    expectedSection(analysis)
                    methodNotes(snapshot)
                }
                View {
                    style = Styles.performanceFooter
                    secondaryButton("Zerar", grow = true) {
                        PerformanceMonitor.reset()
                        snapshot = PerformanceMonitor.snapshot()
                    }
                    primaryButton("Fechar", grow = true, onPress = props.onClose)
                }
            }
        }
    }
}

private fun ChildrenBuilder.nowSection(snapshot: PerformanceSnapshot) {
    sectionTitle("Agora")
    View {
        style = Styles.performanceTiles
        tile(
            label = "RAM do JavaScript",
            value = megabytes(snapshot.heapBytes),
            note = snapshot.heapCapacityBytes?.let { "de ${megabytes(it)} reservados" } ?: "heap em uso",
        )
        tile(
            label = "Tempo por frame (GPU)",
            value = snapshot.recentFrameMs?.let { "${fixed(it, 1)} ms" } ?: "—",
            note = snapshot.recentFrameMs?.let { "≈ ${fixed(1000.0 / it, 0)} FPS" } ?: "sem frames ainda",
        )
        tile(
            label = "Frames atrasados",
            value = percent(snapshot.recentJankShare),
            note = "acima de ${fixed(PerformanceMonitor.JANK_FRAME_MS, 1)} ms",
        )
        val collections = snapshot.garbageCollections
        if (collections != null) {
            // Hermes (Android) counts its garbage collections; the device RAM comes from the ADB.
            tile("Coletas de lixo", fixed(collections, 0), "desde que o app abriu")
        } else {
            tile(
                label = "RAM do aparelho",
                value = snapshot.deviceMemoryGb?.let { "${fixed(it, 0)} GB" } ?: "—",
                note = if (snapshot.deviceMemoryGb == null) "o navegador não informa" else "informado pelo navegador",
            )
        }
    }
    snapshot.gpuName?.let {
        Text {
            style = Styles.performanceNote
            +"GPU: $it"
        }
    }
}

private fun ChildrenBuilder.chainSection(analysis: MarkovPerformanceAnalysis, current: String?) {
    sectionTitle("Por estado da cadeia de Markov")
    Text {
        style = Styles.performanceNote
        +"${analysis.chainName}. π é a fração do tempo que o paciente passa em cada tela no longo prazo."
    }
    View {
        style = Styles.performanceTable
        View {
            style = Styles.performanceHeaderRow
            cell("Estado", Styles.performanceHeadCellState)
            cell("π", Styles.performanceHeadCell)
            cell("RAM", Styles.performanceHeadCell)
            cell("Frame", Styles.performanceHeadCell)
            cell("Atraso", Styles.performanceHeadCell)
        }
        analysis.rows.forEach { row ->
            val metrics = row.metrics
            View {
                key = Key(row.state.id)
                style = arrayOf(Styles.performanceRow, if (row.state.id == current) Styles.performanceRowCurrent else json {})
                cell(row.state.label + (metrics?.visits?.takeIf { it > 0 }?.let { " (${it}×)" } ?: ""), Styles.performanceCellState, lines = 2)
                cell(fixed(row.stationary * 100, 1), Styles.performanceCell)
                cell(metrics?.meanHeapBytes?.let { fixed(it / BYTES_PER_MB, 1) } ?: "—", Styles.performanceCell)
                cell(metrics?.meanFrameMs?.let { fixed(it, 1) } ?: "—", Styles.performanceCell)
                cell(metrics?.jankShare?.let { fixed(it * 100, 1) } ?: "—", Styles.performanceCell)
            }
        }
    }
    Text {
        style = Styles.performanceNote
        +"π e atraso em %, RAM em MB (média da tela), frame em ms (média do tempo entre frames). Entre parênteses, quantas vezes a tela foi aberta."
    }
}

private fun ChildrenBuilder.expectedSection(analysis: MarkovPerformanceAnalysis) {
    sectionTitle("Valor esperado pela cadeia")
    View {
        style = Styles.performanceTiles
        tile("E[RAM]", megabytes(analysis.expectedHeapBytes), "Σ π · RAM do estado")
        tile("E[frame]", analysis.expectedFrameMs?.let { "${fixed(it, 1)} ms" } ?: "—", "Σ π · tempo por frame")
        tile("E[atraso]", percent(analysis.expectedJankShare), "Σ π · frames atrasados")
        tile("Cobertura", percent(analysis.coverage), "do π já medido")
    }
    val findings = buildList {
        analysis.heaviestByHeap?.let { add("Maior peso de RAM na cadeia: ${it.state.label}.") }
        analysis.heaviestByJank?.let { add("Maior peso de frames atrasados: ${it.state.label}.") }
        analysis.unexpectedTransitionShare?.takeIf { it > 0.0 }?.let {
            add("${percent(it)} das navegações desta sessão têm chance zero no modelo.")
        }
        if (analysis.coverage < 1.0) add("Visite as telas que faltam para completar a análise.")
    }
    findings.forEach {
        Text {
            style = Styles.performanceNote
            +it
        }
    }
}

private fun ChildrenBuilder.methodNotes(snapshot: PerformanceSnapshot) {
    sectionTitle("Como medimos")
    Text {
        style = Styles.performanceNote
        +("RAM: memória usada pelo JavaScript do app (Hermes no Android, performance.memory no Chrome). " +
            "GPU: o JavaScript não tem acesso à carga da GPU, então medimos o tempo entre frames, que cresce " +
            "quando a GPU não termina o quadro a tempo. Os números do processo inteiro (PSS e tempo de GPU " +
            "por frame) saem do ADB, com medcall/scripts/perf-adb.ps1.")
    }
    if (snapshot.heapBytes == null) {
        Text {
            style = Styles.performanceNote
            +"Este navegador não informa a memória do JavaScript. Use o Chrome ou o app Android."
        }
    }
}

private fun ChildrenBuilder.sectionTitle(title: String) {
    Text {
        style = Styles.performanceSection
        accessibilityRole = "header"
        +title
    }
}

/** One table cell. Numbers stay on one line; the state name may take two. */
private fun ChildrenBuilder.cell(value: String, cellStyle: dynamic, lines: Int = 1) {
    Text {
        style = cellStyle
        numberOfLines = lines
        +value
    }
}

private fun ChildrenBuilder.tile(label: String, value: String, note: String) {
    View {
        style = Styles.performanceTile
        Text { style = Styles.performanceTileLabel; +label }
        Text { style = Styles.performanceTileValue; +value }
        Text { style = Styles.performanceTileNote; +note }
    }
}

private fun labelOf(stateId: String?): String =
    AppMarkovChain.chain.states.firstOrNull { it.id == stateId }?.label ?: "—"

private fun megabytes(bytes: Double?): String = bytes?.let { "${fixed(it / BYTES_PER_MB, 1)} MB" } ?: "—"

private fun percent(share: Double?): String = share?.let { "${fixed(it * 100, 1)}%" } ?: "—"

private fun duration(millis: Double): String {
    val seconds = (millis / 1000).toInt()
    return if (seconds < 60) "${seconds}s" else "${seconds / 60}min ${seconds % 60}s"
}

private fun fixed(value: Double, digits: Int): String =
    (value.asDynamic().toFixed(digits) as String).replace('.', ',')
