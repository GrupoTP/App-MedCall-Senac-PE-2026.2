package grupotp.medcall.server.preanalysis

import grupotp.medcall.common.account.Phone
import grupotp.medcall.common.pretriage.PreTriageForm
import grupotp.medcall.common.pretriage.RiskLevel
import grupotp.medcall.common.pretriage.SymptomsStart
import grupotp.medcall.common.scheduling.Specialty
import grupotp.medcall.common.security.SecretString
import grupotp.medcall.server.database.SchedulingCatalog
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.net.URI
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Smoke test against the real Jev, through the LiteLLM proxy. Skipped unless `JEV_LIVE_BASE_URL`
 * and `JEV_LIVE_API_KEY` are set, so the normal build never calls the network:
 *
 * ```
 * JEV_LIVE_BASE_URL=https://... JEV_LIVE_API_KEY=sk-... ./gradlew :server:test --tests '*JevLiveTest*'
 * ```
 */
class JevLiveTest {
    private val baseUrl = System.getenv("JEV_LIVE_BASE_URL").orEmpty()
    private val apiKey = System.getenv("JEV_LIVE_API_KEY").orEmpty()

    private val specialties = SchedulingCatalog.professionalsBySpecialty.keys.mapIndexed { index, name -> Specialty(index + 1, name) }

    private fun analyzer(): PreAnalyzer {
        val settings = JevSettings(
            endpoint = URI.create(baseUrl.trimEnd('/') + "/v1/decisions"),
            apiKey = SecretString(apiKey),
            model = System.getenv("JEV_LIVE_MODEL") ?: "typesafe/jev-1.14",
            timeout = Duration.ofSeconds(15),
        )
        return PreAnalyzer(settings, HttpDecisionClient(settings))
    }

    @Test
    fun chestPainGoesToCardiologyWithAnUrgentLevel() {
        assumeTrue(baseUrl.isNotBlank() && apiKey.isNotBlank(), "JEV_LIVE_BASE_URL and JEV_LIVE_API_KEY not set")

        // Act
        val outcome = runBlocking {
            analyzer().analyse(
                PreTriageForm(
                    fullName = "Paciente Fictício",
                    birthDate = LocalDate(1961, 3, 2),
                    primaryPhone = Phone.parse("(81) 90000-0000"),
                    reason = "Dor forte no peito que começou há uma hora",
                    currentSymptoms = "Dor que vai para o braço esquerdo, suor frio e falta de ar",
                    symptomsStart = SymptomsStart.Today,
                    intensity = 9,
                    previousConditions = "Hipertensão",
                ),
                specialties,
                LocalDate(2026, 11, 29),
            )
        }

        // Assert
        val done = assertIs<PreAnalysisOutcome.Done>(outcome, "outcome: $outcome")
        println("Jev: ${done.suggestions.take(3)} risk=${done.level} ${done.probabilities} in ${done.latencyMillis} ms")
        assertEquals("Cardiologia", done.suggestions.first().name)
        assertTrue(done.level in setOf(RiskLevel.Red, RiskLevel.Orange), "level ${done.level}")
    }

    @Test
    fun anxietyGoesToPsychiatry() {
        assumeTrue(baseUrl.isNotBlank() && apiKey.isNotBlank(), "JEV_LIVE_BASE_URL and JEV_LIVE_API_KEY not set")

        // Act
        val outcome = runBlocking {
            analyzer().analyse(
                PreTriageForm(
                    fullName = "Paciente Fictício",
                    birthDate = LocalDate(1995, 3, 14),
                    primaryPhone = Phone.parse("(81) 90000-0000"),
                    reason = "Crises de ansiedade e insônia",
                    currentSymptoms = "Coração acelerado quando saio de casa, dificuldade para dormir, tristeza quase todos os dias",
                    symptomsStart = SymptomsStart.OverOneMonth,
                    intensity = 6,
                ),
                specialties,
                LocalDate(2026, 11, 29),
            )
        }

        // Assert
        val done = assertIs<PreAnalysisOutcome.Done>(outcome, "outcome: $outcome")
        println("Jev: ${done.suggestions.take(3)} risk=${done.level} ${done.probabilities} in ${done.latencyMillis} ms")
        assertEquals("Psiquiatria", done.suggestions.first().name)
    }
}
