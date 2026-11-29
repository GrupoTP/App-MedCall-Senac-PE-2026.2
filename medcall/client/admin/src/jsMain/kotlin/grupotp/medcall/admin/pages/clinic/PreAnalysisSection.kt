package grupotp.medcall.admin.pages.clinic

import grupotp.medcall.admin.ui.Brand
import grupotp.medcall.admin.ui.ChartView
import grupotp.medcall.admin.ui.Charts
import grupotp.medcall.admin.ui.Format
import grupotp.medcall.admin.ui.Tone
import grupotp.medcall.admin.ui.card
import grupotp.medcall.admin.ui.emptyState
import grupotp.medcall.admin.ui.kpiBox
import grupotp.medcall.common.kpi.PreAnalysisKpis
import grupotp.medcall.common.kpi.Rate
import grupotp.medcall.common.kpi.SuggestedDemand
import react.ChildrenBuilder
import react.Key
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.strong
import react.dom.html.ReactHTML.table
import react.dom.html.ReactHTML.tbody
import react.dom.html.ReactHTML.td
import react.dom.html.ReactHTML.th
import react.dom.html.ReactHTML.thead
import react.dom.html.ReactHTML.tr
import web.cssom.ClassName

/**
 * The pre-analysis made by the Jev model (C10 to C13 in the clinic portal, M11 to M14 in the
 * MedCall panel, docs/kpis.md): how often it answers, what risk it finds, whether the clinic agrees
 * and which specialties it points to.
 *
 * @param platform true in the MedCall panel, which also counts the pre-triages that never became
 * an appointment and masks small groups.
 */
fun ChildrenBuilder.preAnalysisSection(data: PreAnalysisKpis, platform: Boolean) {
    val title = if (platform) {
        "Pré-análise com IA: demanda sugerida e classificação de risco"
    } else {
        "4. O que a pré-análise com IA indica sobre quem agenda?"
    }
    val question = if (platform) {
        "Pré-triagens enviadas no período, com ou sem agendamento, analisadas pelo modelo Jev (M11 a M14)."
    } else {
        "Agendamentos do período com pré-triagem analisada pelo modelo Jev (C10 a C13). O nível conta como a clínica revisou, quando revisou."
    }
    card(title = title, question = question) {
        kpis(data, platform)
        val hasData = data.specialties.isNotEmpty() || data.risk.any { (it.count ?: 0) > 0 }
        if (!hasData) {
            emptyState("bi-stars", "Nenhuma pré-análise no período. Ela só existe quando o modelo está configurado (JEV_BASE_URL).")
            return@card
        }
        div {
            className = ClassName("row g-4")
            div {
                className = ClassName("col-12 col-xl-5")
                strong { className = ClassName("d-block mb-2"); +"Classificação de risco (${if (platform) "M14" else "C11"})" }
                val levels = data.risk
                val colours: dynamic = js("({})")
                colours.backgroundColor = levels.map { Format.riskColor(it.level) }.toTypedArray()
                colours.borderColor = colours.backgroundColor
                ChartView {
                    height = 240
                    description = "Pré-análises por nível de risco"
                    config = Charts.config(
                        type = "bar",
                        labels = levels.map { Format.riskShort(it.level) },
                        datasets = listOf(
                            Charts.dataset(
                                "Pré-análises",
                                levels.map { it.count },
                                Brand.BLUE,
                                extra = colours,
                            ),
                        ),
                        horizontal = true,
                        legend = false,
                    )
                }
                div {
                    className = ClassName("small text-secondary mt-2")
                    +"Revisadas pela clínica: ${Format.percent(data.reviewed)} (${Format.ratio(data.reviewed)}). "
                    +"Das revisadas, a clínica manteve o nível da IA em ${Format.percent(data.agreement)} (${Format.ratio(data.agreement)})."
                }
                if (platform) unmetDemandChart(data.specialties)
            }
            div {
                className = ClassName("col-12 col-xl-7")
                strong { className = ClassName("d-block mb-2"); +"Especialidades sugeridas (${if (platform) "M12" else "C13"})" }
                demandChart(data.specialties)
                demandTable(data.specialties, platform)
            }
        }
        div {
            className = ClassName("limits mt-3")
            strong { +"Como ler" }
            div {
                className = ClassName("mt-1")
                +(
                    "A IA sugere, não decide: a especialidade é escolhida pelo paciente e o nível de risco é confirmado pela clínica. " +
                        "A \"demanda esperada\" soma as probabilidades de cada especialidade em todas as pré-análises, então conta também " +
                        "a segunda e a terceira opção. " +
                        if (platform) {
                            "\"Sem agendamento\" mostra quem recebeu a sugestão e não marcou: é demanda que a rede de clínicas ainda não atende."
                        } else {
                            "Só entram pré-triagens vinculadas a agendamentos desta clínica."
                        }
                    )
            }
        }
    }
}

/**
 * M13: pre-triages whose first suggestion never became an appointment, per specialty, most first.
 * Masked groups (under 5) are left out of the chart; the table shows them as "< 5".
 */
private fun ChildrenBuilder.unmetDemandChart(rows: List<SuggestedDemand>) {
    val shown = rows.filter { (it.withoutBooking ?: 0) > 0 }.sortedByDescending { it.withoutBooking }
    strong { className = ClassName("d-block mt-4 mb-2"); +"Sugestões que não viraram agendamento (M13)" }
    if (shown.isEmpty()) {
        div { className = ClassName("small text-secondary"); +"Nenhuma especialidade com ${Rate.MIN_GROUP} ou mais casos no período." }
        return
    }
    ChartView {
        height = 60 + 30 * shown.size
        description = "Pré-triagens sem agendamento por especialidade sugerida"
        config = Charts.config(
            type = "bar",
            labels = shown.map { it.name },
            datasets = listOf(Charts.dataset("Sem agendamento", shown.map { it.withoutBooking }, Brand.AMBER)),
            horizontal = true,
            legend = false,
        )
    }
    div {
        className = ClassName("small text-secondary mt-2")
        +"Quem recebeu a sugestão e não marcou consulta. Muitos casos numa especialidade indicam onde vale buscar novas clínicas parceiras."
    }
}

private fun ChildrenBuilder.kpis(data: PreAnalysisKpis, platform: Boolean) {
    div {
        className = ClassName("row g-3 mb-4")
        fun col(block: ChildrenBuilder.() -> Unit) = div { className = ClassName("col-12 col-sm-6 col-xl-3"); block() }
        col {
            if (platform) {
                kpiBox(
                    "M11", "Disponibilidade da IA", Format.percent(data.availability), Format.ratio(data.availability) + " respondidas", "bi-cpu", Tone.Teal,
                    "Pré-análises que o modelo respondeu ÷ pré-análises tentadas. Mediana de resposta: " +
                        (data.medianLatencyMillis?.let { "${it.toInt()} ms" } ?: "—") + ".",
                )
            } else {
                kpiBox(
                    "C10", "Com pré-análise", Format.percent(data.coverage), Format.ratio(data.coverage) + " pré-triagens", "bi-stars", Tone.Teal,
                    "Agendamentos com pré-triagem que receberam pré-análise ÷ agendamentos com pré-triagem.",
                )
            }
        }
        col {
            kpiBox(
                "C12", "Concordância da clínica", Format.percent(data.agreement), Format.ratio(data.agreement) + " revisadas", "bi-person-check", Tone.Green,
                "Revisões em que a clínica manteve o nível sugerido pela IA ÷ revisões. Mede se a sugestão ajuda o profissional.",
            )
        }
        col {
            kpiBox(
                "C13", "Seguiram a sugestão", Format.percent(data.adherence), Format.ratio(data.adherence) + " agendamentos", "bi-signpost-split", Tone.Blue,
                "Agendamentos na especialidade que a IA indicou em primeiro ÷ agendamentos com pré-análise.",
            )
        }
        col {
            kpiBox(
                "IA", "Confiança média", Format.percent(data.meanTopProbability), "probabilidade da 1ª sugestão", "bi-bullseye", Tone.Purple,
                "Média da probabilidade que o modelo deu à especialidade sugerida em primeiro lugar.",
            )
        }
    }
}

private fun ChildrenBuilder.demandChart(rows: List<SuggestedDemand>) {
    ChartView {
        height = 70 + 34 * rows.size
        description = "Demanda sugerida pela IA por especialidade"
        config = Charts.config(
            type = "bar",
            labels = rows.map { it.name },
            datasets = listOf(
                Charts.dataset("Demanda esperada", rows.map { it.expected }, Brand.BLUE),
                Charts.dataset("Agendaram na sugerida", rows.map { it.booked }, Brand.GREEN),
            ),
            horizontal = true,
        )
    }
}

private fun ChildrenBuilder.demandTable(rows: List<SuggestedDemand>, platform: Boolean) {
    fun count(value: Int?): String = value?.let { Format.integer(it) } ?: "< ${Rate.MIN_GROUP}"
    div {
        className = ClassName("table-responsive mt-3")
        table {
            className = ClassName("table table-sm align-middle mb-0")
            thead {
                tr {
                    th { +"Especialidade" }
                    th { className = ClassName("text-end"); title = "Pré-análises que a indicaram em primeiro"; +"1ª sugestão" }
                    th { className = ClassName("text-end"); title = "Soma das probabilidades"; +"Esperada" }
                    th { className = ClassName("text-end"); +"Agendaram" }
                    if (platform) th { className = ClassName("text-end"); title = "Sugestões que não viraram agendamento (M13)"; +"Sem agend." }
                }
            }
            tbody {
                rows.forEach { row ->
                    tr {
                        key = Key(row.specialtyId.toString())
                        td { +row.name }
                        td { className = ClassName("text-end"); +count(row.first) }
                        td { className = ClassName("text-end"); +(row.expected?.let { Format.decimal(it) } ?: "< ${Rate.MIN_GROUP}") }
                        td { className = ClassName("text-end"); +count(row.booked) }
                        if (platform) td { className = ClassName("text-end"); +count(row.withoutBooking) }
                    }
                }
            }
        }
    }
}
