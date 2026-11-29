package grupotp.medcall.server.service

import grupotp.medcall.common.kpi.Rate
import grupotp.medcall.common.pretriage.RiskLevel
import grupotp.medcall.common.pretriage.SpecialtySuggestion
import grupotp.medcall.common.scheduling.AppointmentStatus
import grupotp.medcall.server.repository.AppointmentFact
import grupotp.medcall.server.repository.PreAnalysisFact
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class PreAnalysisFormulasTest {
    private val cardio = SpecialtySuggestion(1, "Cardiologia", 0.8)
    private val general = SpecialtySuggestion(2, "Clínica Geral", 0.2)
    private val psychiatry = SpecialtySuggestion(3, "Psiquiatria", 0.7)

    @Test
    fun clinicFormulas() {
        // Arrange: 5 bookings; 4 with pre-triage, 3 of them analysed (one attempt failed).
        val booked = listOf(
            appointment(1, specialty = 1, analysis = done(listOf(cardio, general), RiskLevel.Yellow, reviewed = RiskLevel.Yellow)),
            appointment(2, specialty = 2, analysis = done(listOf(cardio, general), RiskLevel.Green, reviewed = RiskLevel.Yellow)),
            appointment(3, specialty = 1, analysis = done(listOf(cardio, general), RiskLevel.Green)),
            appointment(4, specialty = 1, analysis = failed()),
            appointment(5, specialty = 1, analysis = null, preTriage = false),
        )

        // Act
        val kpis = PreAnalysisFormulas.clinic(booked)

        // Assert
        assertEquals(Rate(3, 4), kpis.coverage)
        assertEquals(Rate(3, 4), kpis.availability)
        // C11: the clinic's level once reviewed.
        assertEquals(2, kpis.risk.first { it.level == RiskLevel.Yellow }.count)
        assertEquals(1, kpis.risk.first { it.level == RiskLevel.Green }.count)
        // C12: one review kept the level, one changed it.
        assertEquals(Rate(1, 2), kpis.agreement)
        assertEquals(Rate(2, 3), kpis.reviewed)
        // C13: two of the three booked in the first suggestion.
        assertEquals(Rate(2, 3), kpis.adherence)
        assertEquals(0.8, kpis.meanTopProbability!!, 1e-9)
        val cardiology = kpis.specialties.first { it.name == "Cardiologia" }
        assertEquals(3, cardiology.first)
        assertEquals(2.4, cardiology.expected)
        assertEquals(2, cardiology.booked)
        assertEquals("Cardiologia", kpis.specialties.first().name)
    }

    @Test
    fun platformCountsUnbookedSuggestionsAndMasksSmallGroups() {
        // Arrange: 6 pre-triages pointed to psychiatry, 1 booked; 2 to cardiology; 1 attempt failed.
        val analyses = List(6) { done(listOf(psychiatry, general), RiskLevel.Green, bookedSpecialty = if (it == 0) 3 else null) } +
            List(2) { done(listOf(cardio, general), RiskLevel.Blue, bookedSpecialty = 1) } +
            failed()

        // Act
        val kpis = PreAnalysisFormulas.platform(analyses, preTriages = 10)

        // Assert
        assertEquals(Rate(8, 10), kpis.coverage)
        assertEquals(Rate(8, 9), kpis.availability)
        val psychiatryDemand = kpis.specialties.first { it.name == "Psiquiatria" }
        assertEquals(6, psychiatryDemand.first)
        assertEquals(5, psychiatryDemand.withoutBooking)
        // Fewer than 5: masked.
        assertNull(psychiatryDemand.booked)
        assertNull(kpis.specialties.first { it.name == "Cardiologia" }.first)
        assertNull(kpis.risk.first { it.level == RiskLevel.Blue }.count)
        assertEquals(6, kpis.risk.first { it.level == RiskLevel.Green }.count)
        assertEquals(Rate.MASKED, kpis.adherence)
    }

    @Test
    fun nothingToCountGivesEmptyRates() {
        // Act
        val kpis = PreAnalysisFormulas.clinic(emptyList())

        // Assert
        assertNull(kpis.coverage.value)
        assertNull(kpis.meanTopProbability)
        assertNull(kpis.medianLatencyMillis)
        assertEquals(emptyList(), kpis.specialties)
    }

    private fun done(
        suggestions: List<SpecialtySuggestion>,
        level: RiskLevel,
        reviewed: RiskLevel? = null,
        bookedSpecialty: Int? = null,
    ) = PreAnalysisFact(Instant.fromEpochSeconds(0), true, 400, suggestions, level, reviewed, bookedSpecialtyId = bookedSpecialty)

    private fun failed() = PreAnalysisFact(Instant.fromEpochSeconds(0), false, 8000, emptyList(), null, null)

    private fun appointment(id: Int, specialty: Int, analysis: PreAnalysisFact?, preTriage: Boolean = true) = AppointmentFact(
        id = id,
        clinicId = 1,
        professionalId = specialty,
        specialtyId = specialty,
        patientId = id,
        date = LocalDate(2026, 11, 30),
        time = LocalTime(9, 0),
        status = AppointmentStatus.Pending,
        createdAt = Instant.fromEpochSeconds(0),
        hasPreTriage = preTriage,
        preAnalysis = analysis,
    )
}
