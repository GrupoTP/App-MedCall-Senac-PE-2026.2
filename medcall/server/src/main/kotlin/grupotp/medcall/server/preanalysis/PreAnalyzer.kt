package grupotp.medcall.server.preanalysis

import grupotp.medcall.common.clinic.RiskProbability
import grupotp.medcall.common.pretriage.PreTriageForm
import grupotp.medcall.common.pretriage.RiskLevel
import grupotp.medcall.common.pretriage.SpecialtySuggestion
import grupotp.medcall.common.pretriage.SymptomsStart
import grupotp.medcall.common.scheduling.Specialty
import grupotp.medcall.server.database.wireName
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.datetime.yearsUntil
import org.slf4j.LoggerFactory
import kotlin.time.Duration.Companion.milliseconds

/** What the pre-analysis of one pre-triage gave. */
sealed interface PreAnalysisOutcome {
    /** The model answered both questions. [suggestions] and [probabilities] are most likely first. */
    data class Done(
        val suggestions: List<SpecialtySuggestion>,
        val level: RiskLevel,
        val confidence: Double,
        val probabilities: List<RiskProbability>,
        val model: String,
        val latencyMillis: Long,
    ) : PreAnalysisOutcome

    /** The model was called and gave no usable answer. The pre-triage goes on without one. */
    data class Failed(val reason: String, val latencyMillis: Long) : PreAnalysisOutcome

    /** `JEV_BASE_URL` is blank: nothing was called. */
    data object Off : PreAnalysisOutcome
}

/**
 * Asks Jev two questions about a pre-triage: which specialty fits it best, and which level of the
 * reference risk classification it suggests. Both are suggestions: the patient picks the specialty
 * and the clinic decides the level.
 *
 * Only what describes the complaint leaves the server: age, complaint, history and medications.
 * Name, social name, phones and the emergency contact never go to the model (LGPD, data minimisation).
 */
class PreAnalyzer(
    private val settings: JevSettings,
    private val client: DecisionClient,
) {
    private val log = LoggerFactory.getLogger(PreAnalyzer::class.java)

    val enabled: Boolean get() = settings.enabled

    suspend fun analyse(form: PreTriageForm, specialties: List<Specialty>, today: LocalDate): PreAnalysisOutcome {
        if (!settings.enabled || specialties.isEmpty()) {
            return PreAnalysisOutcome.Off
        }
        val started = System.nanoTime()
        fun elapsed() = (System.nanoTime() - started) / NANOS_PER_MILLI
        val request = request(form, specialties, today)
        val response = try {
            // The HTTP timeout covers the request; this one also covers a slow body.
            withTimeout(settings.timeout.toMillis().milliseconds + GRACE) { client.decide(request) }
        } catch (error: DecisionFailure) {
            log.warn("Pre-analysis failed: {}", error.message)
            return PreAnalysisOutcome.Failed(error.message.orEmpty(), elapsed())
        } catch (error: TimeoutCancellationException) {
            log.warn("Pre-analysis timed out after {} ms.", elapsed())
            return PreAnalysisOutcome.Failed("timeout", elapsed())
        }
        return read(response, specialties, elapsed())
    }

    internal fun request(form: PreTriageForm, specialties: List<Specialty>, today: LocalDate): DecisionRequest =
        DecisionRequest(
            model = settings.model,
            input = state(form, today),
            questions = listOf(
                DecisionQuestion(
                    name = SPECIALTY,
                    instructions = "Pelos sintomas relatados, qual especialidade é a mais indicada para a primeira " +
                        "consulta desta pessoa? É só uma sugestão de encaminhamento, não um diagnóstico.",
                    choices = specialties.map { DecisionChoice(it.name, SPECIALTY_HINTS[it.name] ?: it.name) },
                ),
                DecisionQuestion(
                    name = RISK,
                    instructions = "Pela classificação de risco de referência do Ministério da Saúde (cores do " +
                        "Protocolo de Manchester), qual a prioridade de atendimento sugerida pelos sintomas? " +
                        "Classifique pelo que foi relatado, sem diagnosticar.",
                    choices = RiskLevel.entries.map { DecisionChoice(it.wireName(), RISK_CRITERIA.getValue(it)) },
                ),
            ),
        )

    private fun read(response: DecisionResponse, specialties: List<Specialty>, latencyMillis: Long): PreAnalysisOutcome {
        val specialtyAnswer = response.answers.firstOrNull { it.name == SPECIALTY && it.type == "choice" }
        val riskAnswer = response.answers.firstOrNull { it.name == RISK && it.type == "choice" }
        if (specialtyAnswer == null || riskAnswer == null) {
            return PreAnalysisOutcome.Failed("refusal or missing answer", latencyMillis)
        }
        val byName = specialties.associateBy { it.name }
        val suggestions = specialtyAnswer.probabilities
            .mapNotNull { p -> byName[p.value]?.let { SpecialtySuggestion(it.id, it.name, p.probability.clamped()) } }
            .sortedByDescending { it.probability }
        val levels = RiskLevel.entries.associateBy { it.wireName() }
        val level = riskAnswer.choice?.let(levels::get)
        val probabilities = RiskLevel.entries.map { candidate ->
            RiskProbability(candidate, riskAnswer.probabilities.firstOrNull { it.value == candidate.wireName() }?.probability?.clamped() ?: 0.0)
        }
        if (suggestions.isEmpty() || level == null) {
            return PreAnalysisOutcome.Failed("answer outside the offered options", latencyMillis)
        }
        return PreAnalysisOutcome.Done(
            suggestions = suggestions,
            level = level,
            confidence = (riskAnswer.confidence ?: probabilities.first { it.level == level }.probability).clamped(),
            probabilities = probabilities,
            model = response.model.ifBlank { settings.model },
            latencyMillis = latencyMillis,
        )
    }

    /** The pre-triage as the model reads it: labelled lines in Portuguese, empty answers left out. */
    internal fun state(form: PreTriageForm, today: LocalDate): String = buildList {
        form.birthDate?.let { add("Idade: ${it.yearsUntil(today)} anos") }
        add("Motivo da consulta: ${form.reason}")
        line("Sintomas atuais", form.currentSymptoms)
        form.symptomsStart?.let { add("Início dos sintomas: ${START_TEXT.getValue(it)}") }
        line("Como os sintomas se apresentam", form.symptomsPattern)
        form.intensity?.let { add("Intensidade relatada: $it de 10") }
        line("Observações sobre a queixa", form.complaintNotes)
        line("Doenças prévias", form.previousConditions)
        line("Cirurgias", form.surgeries)
        line("Alergias", form.allergies)
        line("Tratamento atual", form.currentTreatment)
        line("Observações do histórico", form.historyNotes)
        line("Medicamentos de uso regular", form.regularMedications)
        line("Medicamentos contínuos", form.continuousMedications)
        line("Suplementos", form.supplements)
        line("Outros medicamentos", form.otherMedications)
        line("Observações sobre medicamentos", form.medicationNotes)
    }.joinToString("\n")

    private fun MutableList<String>.line(label: String, value: String) {
        if (value.isNotBlank()) add("$label: $value")
    }

    private fun Double.clamped(): Double = coerceIn(0.0, 1.0)

    internal companion object {
        const val SPECIALTY = "especialidade"
        const val RISK = "risco"
        private const val NANOS_PER_MILLI = 1_000_000L
        private val GRACE = 1_000.milliseconds

        /** What each specialty of the catalog covers, in the patient's words. Unknown names go as they are. */
        val SPECIALTY_HINTS = mapOf(
            "Clínica Geral" to "Queixas gerais ou pouco específicas, check-up e primeira avaliação quando não há uma área clara",
            "Cardiologia" to "Coração e circulação: dor no peito, palpitação, pressão alta, falta de ar ao esforço, inchaço nas pernas",
            "Ortopedia" to "Ossos, articulações e músculos: dor nas costas, no joelho ou no ombro, entorse, fratura, lesão esportiva",
            "Neurologia" to "Cérebro e nervos: dor de cabeça forte ou frequente, enxaqueca, tontura, formigamento, convulsão, perda de força",
            "Ginecologia" to "Saúde da mulher: menstruação, corrimento, dor pélvica, gravidez, contracepção, mamas",
            "Pediatria" to "Crianças e adolescentes de até 18 anos",
            "Dermatologia" to "Pele, cabelo e unhas: manchas, coceira, alergia de pele, acne, queda de cabelo",
            "Oftalmologia" to "Olhos e visão: visão embaçada, olho vermelho, dor nos olhos",
            "Urologia" to "Rins, vias urinárias e saúde masculina: dor ou ardor ao urinar, sangue na urina, próstata",
            "Psiquiatria" to "Saúde mental: ansiedade, tristeza persistente, insônia, crises de pânico, pensamentos de se machucar",
            "Endocrinologia" to "Hormônios e metabolismo: diabetes, tireoide, obesidade, mudança de peso sem motivo",
        )

        /** Criteria of each level, after the Ministry of Health manual (2009) and the Manchester colours. */
        val RISK_CRITERIA = mapOf(
            RiskLevel.Red to "Emergência, atendimento imediato: risco de vida, como dificuldade grave para respirar, " +
                "dor no peito intensa com suor frio ou falta de ar, desmaio, convulsão, sangramento intenso",
            RiskLevel.Orange to "Muito urgente, até 10 minutos: dor intensa (8 a 10), falta de ar importante, " +
                "confusão ou fala alterada de repente, febre muito alta com prostração",
            RiskLevel.Yellow to "Urgente, até 60 minutos: dor moderada (5 a 7), febre, vômitos que não param, " +
                "sintomas que estão piorando, sem sinal de gravidade imediata",
            RiskLevel.Green to "Pouco urgente, até 120 minutos: dor leve (1 a 4), sintomas recentes e estáveis",
            RiskLevel.Blue to "Não urgente, até 240 minutos: queixa antiga ou crônica, acompanhamento, " +
                "renovação de receita, exame de rotina",
        )

        val START_TEXT = mapOf(
            SymptomsStart.Today to "hoje",
            SymptomsStart.TwoToThreeDays to "há 2 ou 3 dias",
            SymptomsStart.OneWeek to "há uma semana",
            SymptomsStart.TwoWeeks to "há duas semanas",
            SymptomsStart.OneMonth to "há um mês",
            SymptomsStart.OverOneMonth to "há mais de um mês",
            SymptomsStart.OverSixMonths to "há mais de seis meses",
            SymptomsStart.Chronic to "condição crônica",
        )
    }
}
