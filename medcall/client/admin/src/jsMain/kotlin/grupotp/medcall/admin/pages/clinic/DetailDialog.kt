package grupotp.medcall.admin.pages.clinic

import grupotp.medcall.admin.api.ApiException
import grupotp.medcall.admin.useSession
import grupotp.medcall.admin.ui.Format
import grupotp.medcall.admin.ui.errorAlert
import grupotp.medcall.admin.ui.loading
import grupotp.medcall.admin.ui.modal
import grupotp.medcall.admin.ui.statusBadge
import grupotp.medcall.common.clinic.AppointmentEventType
import grupotp.medcall.common.clinic.ClinicAppointmentDetail
import grupotp.medcall.common.clinic.RiskAssessment
import grupotp.medcall.common.pretriage.RiskLevel
import grupotp.medcall.admin.ui.Kinds
import grupotp.medcall.admin.ui.riskBadge
import grupotp.medcall.admin.appScope
import kotlinx.coroutines.launch
import react.ChildrenBuilder
import react.Key
import react.dom.html.ReactHTML.button
import react.FC
import react.Props
import react.dom.html.ReactHTML.dd
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.dl
import react.dom.html.ReactHTML.dt
import react.dom.html.ReactHTML.i
import react.dom.html.ReactHTML.label
import react.dom.html.ReactHTML.li
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.small
import react.dom.html.ReactHTML.span
import react.dom.html.ReactHTML.strong
import react.dom.html.ReactHTML.ul
import react.useEffect
import react.useState
import web.cssom.ClassName

external interface DetailProps : Props {
    var id: Int
    var onClose: () -> Unit

    /** Called after the clinic reviewed the risk level, so the agenda can show the new badge. */
    var onChanged: (() -> Unit)?
}


/** Appointment detail: reason, history of status changes, the pre-triage and its pre-analysis, if any. */
internal val DetailDialog = FC<DetailProps> { props ->
    val session = useSession()
    var detail by useState<ClinicAppointmentDetail?>(null)
    var error by useState<String?>(null)
    var reviewError by useState<String?>(null)
    var reviewing by useState(false)
    fun review(level: RiskLevel) {
        if (reviewing) return
        reviewing = true
        reviewError = null
        appScope.launch {
            try {
                val updated = session.api.reviewRisk(props.id, level)
                detail = detail?.copy(riskAssessment = updated)
                props.onChanged?.invoke()
            } catch (failure: ApiException) {
                reviewError = failure.message
            }
            reviewing = false
        }
    }
    useEffect(props.id) {
        try {
            detail = session.api.appointment(props.id)
        } catch (failure: ApiException) {
            error = failure.message
        }
        Unit
    }
    modal("Agendamento", props.onClose, size = "modal-lg") {
        errorAlert(error)
        val current = detail
        if (current == null) {
            if (error == null) loading()
            return@modal
        }
        val a = current.appointment
        dl {
            className = ClassName("row mb-3")
            fun item(label: String, value: ChildrenBuilder.() -> Unit) {
                dt { className = ClassName("col-sm-4 text-secondary fw-semibold"); +label }
                dd { className = ClassName("col-sm-8"); value() }
            }
            item("Paciente") { +a.patientName; span { className = ClassName("text-secondary ms-2"); +a.patientPhone.formatted() } }
            item("Consulta") { +"${Format.weekdayDate(a.date)} às ${Format.time(a.time)}" }
            item("Profissional") { +"${a.professionalName} · ${a.specialtyName}" }
            item("Situação") { statusBadge(a.status, a.rescheduled) }
            item("Motivo") { +a.reason.ifBlank { "Não informado" } }
            if (a.notes.isNotBlank()) item("Observações") { +a.notes }
            if (a.declineReason.isNotBlank()) item("Motivo da recusa") { +a.declineReason }
        }
        strong { +"Histórico" }
        ul {
            className = ClassName("list-unstyled small mt-2 mb-3")
            current.history.forEach { entry ->
                li {
                    className = ClassName("mb-1")
                    i { className = ClassName("bi ${historyIcon(entry.type)} me-2 text-primary") }
                    span { className = ClassName("text-secondary me-2"); +Format.dateTime(entry.occurredAt) }
                    +historyText(entry.type)
                    if (entry.actorName.isNotBlank()) span { className = ClassName("text-secondary"); +" · ${entry.actorName}" }
                    if (entry.detail.isNotBlank()) div { className = ClassName("ms-4 text-secondary"); +entry.detail }
                }
            }
        }
        current.riskAssessment?.let { assessment ->
            riskPanel(assessment, a.specialtyId, reviewing, reviewError, ::review)
        }
        val form = current.preTriage
        if (form != null) {
            strong { +"Pré-triagem do paciente" }
            p { className = ClassName("small text-secondary mb-2"); +"Respostas do paciente, sem interpretação. Dado de saúde: use só para o atendimento." }
            dl {
                className = ClassName("row small mb-0")
                fun answer(label: String, value: String?) {
                    if (value.isNullOrBlank()) return
                    dt { className = ClassName("col-sm-4 text-secondary"); +label }
                    dd { className = ClassName("col-sm-8"); +value }
                }
                answer("Motivo", form.reason)
                answer("Sintomas", form.currentSymptoms)
                answer("Intensidade", form.intensity?.let { "$it de 10" })
                answer("Doenças prévias", form.previousConditions)
                answer("Alergias", form.allergies)
                answer("Medicamentos", form.continuousMedications.ifBlank { form.regularMedications })
            }
        }
    }
}


/**
 * The pre-analysis as the professional reads it: the suggested level with the probability of every
 * level, the specialties the model suggested, and the buttons to keep or correct the level.
 */
private fun ChildrenBuilder.riskPanel(
    assessment: RiskAssessment,
    bookedSpecialtyId: Int,
    reviewing: Boolean,
    error: String?,
    onReview: (RiskLevel) -> Unit,
) {
    val review = assessment.review
    div {
        className = ClassName("risk-panel mb-3")
        div {
            className = ClassName("d-flex flex-wrap align-items-center gap-2 mb-1")
            strong { +"Pré-análise de risco" }
            riskBadge(assessment.finalLevel, reviewed = review != null)
            span { className = ClassName("text-secondary small ms-auto"); +Format.riskWait(assessment.finalLevel) }
        }
        p {
            className = ClassName("small text-secondary mb-3")
            +(
                "Sugestão do modelo de IA Jev a partir das respostas do paciente, pela classificação de risco de referência " +
                    "(cores do Protocolo de Manchester). Não é diagnóstico e o paciente não vê esta classificação. Quem decide é a clínica."
                )
        }
        div {
            className = ClassName("d-grid gap-1 mb-3")
            assessment.probabilities.forEach { item ->
                div {
                    key = Key(item.level.name)
                    className = ClassName("risk-bar")
                    span {
                        className = ClassName(if (item.level == assessment.level) "fw-semibold" else "text-secondary")
                        +Format.riskShort(item.level)
                    }
                    div {
                        className = ClassName("track")
                        div {
                            className = ClassName("fill")
                            style = js("({})").unsafeCast<react.CSSProperties>().also {
                                it.asDynamic().width = "${(item.probability * 100).coerceIn(0.0, 100.0)}%"
                                it.asDynamic().background = Format.riskColor(item.level)
                            }
                        }
                    }
                    span { className = ClassName("text-end"); +Format.percent(item.probability) }
                }
            }
            small {
                className = ClassName("text-secondary")
                title = "Mede o quanto as probabilidades se concentram num só nível. Baixa quando dois níveis ficam próximos."
                +"Confiança do Jev nesta resposta: ${Format.percent(assessment.confidence)}"
            }
        }
        if (assessment.suggestions.isNotEmpty()) {
            div {
                className = ClassName("small mb-3")
                span { className = ClassName("text-secondary fw-semibold me-1"); +"Especialidades sugeridas:" }
                // The first suggestion, then only those the model gave at least 5 %.
                +assessment.suggestions.take(3)
                    .filterIndexed { index, it -> index == 0 || it.probability >= 0.05 }
                    .joinToString(" · ") { "${it.name} ${Format.percent(it.probability)}" }
                if (assessment.suggestions.first().specialtyId != bookedSpecialtyId) {
                    div {
                        className = ClassName("text-secondary")
                        i { className = ClassName("bi bi-info-circle me-1") }
                        +"O paciente marcou uma especialidade diferente da mais indicada."
                    }
                }
            }
        }
        if (review != null) {
            div {
                className = ClassName("small mb-2")
                i { className = ClassName("bi bi-person-check me-1 text-success") }
                +(if (review.agreed) "Classificação confirmada" else "Corrigida de ${Format.riskShort(assessment.level)} para ${Format.riskShort(review.level)}")
                +" por ${review.reviewerName.ifBlank { "equipe da clínica" }} em ${Format.dateTime(review.reviewedAt)}."
            }
        }
        div {
            className = ClassName("small text-secondary fw-semibold mb-1")
            +(if (review == null) "A classificação está certa?" else "Mudar a classificação")
        }
        div {
            className = ClassName("risk-levels")
            if (review == null) {
                button {
                    type = Kinds.button
                    className = ClassName("btn btn-primary")
                    disabled = reviewing
                    onClick = { onReview(assessment.level) }
                    i { className = ClassName("bi bi-check2 me-1") }
                    +"Confirmar ${Format.riskShort(assessment.level)}"
                }
            }
            RiskLevel.entries.filter { it != assessment.finalLevel }.forEach { level ->
                button {
                    key = Key(level.name)
                    type = Kinds.button
                    className = ClassName("btn btn-outline-secondary")
                    disabled = reviewing
                    title = "Corrigir para ${Format.risk(level)}"
                    onClick = { onReview(level) }
                    span { className = ClassName("risk-badge ${Format.riskClass(level)} p-0 bg-transparent") }
                    +Format.riskShort(level)
                }
            }
        }
        errorAlert(error)
        div { className = ClassName("small text-secondary mt-2"); +"Modelo: ${assessment.model}" }
    }
}

private fun historyIcon(type: AppointmentEventType): String = when (type) {
    AppointmentEventType.Created -> "bi-plus-circle"
    AppointmentEventType.Confirmed -> "bi-check-circle"
    AppointmentEventType.Declined -> "bi-x-circle"
    AppointmentEventType.Rescheduled -> "bi-arrow-left-right"
    AppointmentEventType.Cancelled -> "bi-slash-circle"
    AppointmentEventType.Attended -> "bi-person-check"
    AppointmentEventType.NoShow -> "bi-person-x"
    AppointmentEventType.AttendanceCleared -> "bi-arrow-counterclockwise"
}


private fun historyText(type: AppointmentEventType): String = when (type) {
    AppointmentEventType.Created -> "Agendado pelo paciente no app"
    AppointmentEventType.Confirmed -> "Confirmado pela clínica"
    AppointmentEventType.Declined -> "Recusado pela clínica"
    AppointmentEventType.Rescheduled -> "Remarcado pela clínica"
    AppointmentEventType.Cancelled -> "Cancelado pelo paciente"
    AppointmentEventType.Attended -> "Paciente compareceu"
    AppointmentEventType.NoShow -> "Paciente faltou"
    AppointmentEventType.AttendanceCleared -> "Registro de comparecimento desfeito"
}

