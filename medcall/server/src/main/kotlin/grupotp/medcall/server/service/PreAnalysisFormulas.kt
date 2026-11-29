package grupotp.medcall.server.service

import grupotp.medcall.common.kpi.PreAnalysisKpis
import grupotp.medcall.common.kpi.Rate
import grupotp.medcall.common.kpi.RiskCount
import grupotp.medcall.common.kpi.SuggestedDemand
import grupotp.medcall.common.pretriage.RiskLevel
import grupotp.medcall.server.repository.AppointmentFact
import grupotp.medcall.server.repository.PreAnalysisFact

/**
 * Formulas C10 to C13 and M11 to M14 of docs/kpis.md, over facts already read. Kept apart from
 * [KpiService] so they can be tested without a database.
 */
internal object PreAnalysisFormulas {
    /**
     * Clinic portal: the appointments booked in the period (already narrowed by the filters) and
     * the pre-analysis of the pre-triage each one carries.
     */
    fun clinic(booked: List<AppointmentFact>): PreAnalysisKpis {
        val withPreTriage = booked.filter { it.hasPreTriage }
        val attempts = withPreTriage.mapNotNull { a -> a.preAnalysis?.copy(clinicId = a.clinicId, bookedSpecialtyId = a.specialtyId) }
        val done = attempts.filter { it.done }
        return summary(done, masked = false).copy(
            // C10
            coverage = Rate(done.size, withPreTriage.size),
            availability = Rate(done.size, attempts.size),
            medianLatencyMillis = median(done.map { it.latencyMillis.toDouble() }),
        )
    }

    /**
     * MedCall panel: every pre-analysis attempted in the period, booked or not. Groups under
     * [Rate.MIN_GROUP] are masked, as in the rest of the panel.
     */
    fun platform(attempts: List<PreAnalysisFact>, preTriages: Int): PreAnalysisKpis {
        val done = attempts.filter { it.done }
        return summary(done, masked = true).copy(
            coverage = mask(Rate(done.size, preTriages)),
            // M11
            availability = mask(Rate(done.size, attempts.size)),
            medianLatencyMillis = done.takeIf { it.size >= Rate.MIN_GROUP }?.let { list -> median(list.map { it.latencyMillis.toDouble() }) },
        )
    }

    private fun summary(done: List<PreAnalysisFact>, masked: Boolean): PreAnalysisKpis {
        fun rate(rate: Rate) = if (masked) mask(rate) else rate
        fun count(value: Int): Int? = if (masked && value in 1 until Rate.MIN_GROUP) null else value
        val reviewed = done.filter { it.reviewedLevel != null }
        val booked = done.filter { it.bookedSpecialtyId != null }
        val names = done.flatMap { it.suggestions }.associate { it.specialtyId to it.name }
        return PreAnalysisKpis(
            // C11 / M14
            risk = RiskLevel.entries.map { level -> RiskCount(level, count(done.count { it.finalLevel == level })) },
            // C12
            agreement = rate(Rate(reviewed.count { it.reviewedLevel == it.level }, reviewed.size)),
            reviewed = rate(Rate(reviewed.size, done.size)),
            // C13
            adherence = rate(Rate(booked.count { it.bookedSpecialtyId == it.top?.specialtyId }, booked.size)),
            meanTopProbability = done.mapNotNull { it.top?.probability }
                .takeIf { it.isNotEmpty() && (!masked || it.size >= Rate.MIN_GROUP) }
                ?.average(),
            // M12 / M13
            specialties = names.map { (id, name) ->
                val first = done.filter { it.top?.specialtyId == id }
                val expected = done.sumOf { analysis -> analysis.suggestions.firstOrNull { it.specialtyId == id }?.probability ?: 0.0 }
                SuggestedDemand(
                    specialtyId = id,
                    name = name,
                    first = count(first.size),
                    expected = if (masked && expected < Rate.MIN_GROUP) null else Math.round(expected * 10) / 10.0,
                    booked = count(first.count { it.bookedSpecialtyId == id }),
                    withoutBooking = if (masked) count(first.count { it.bookedSpecialtyId == null }) else null,
                )
            }.sortedWith(compareByDescending<SuggestedDemand> { it.expected ?: 0.0 }.thenBy { it.name }),
        )
    }

    private fun mask(rate: Rate): Rate = if (rate.denominator in 1 until Rate.MIN_GROUP) Rate.MASKED else rate

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
    }
}
