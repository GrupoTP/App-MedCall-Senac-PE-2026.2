package grupotp.medcall.server.repository

import grupotp.medcall.common.pretriage.RiskLevel
import grupotp.medcall.common.pretriage.SpecialtySuggestion
import kotlin.time.Instant

/**
 * One pre-analysis, reduced to what the KPIs read. No answer of the pre-triage is here.
 *
 * @property done false for a failed attempt, which only counts in the availability (M11).
 * @property bookedSpecialtyId specialty of the appointment the pre-triage went with, if any.
 */
data class PreAnalysisFact(
    val createdAt: Instant,
    val done: Boolean,
    val latencyMillis: Long,
    val suggestions: List<SpecialtySuggestion>,
    val level: RiskLevel?,
    val reviewedLevel: RiskLevel?,
    val clinicId: Int? = null,
    val bookedSpecialtyId: Int? = null,
) {
    val top: SpecialtySuggestion? get() = suggestions.firstOrNull()

    /** The clinic's level once reviewed, the model's before that. */
    val finalLevel: RiskLevel? get() = reviewedLevel ?: level
}
