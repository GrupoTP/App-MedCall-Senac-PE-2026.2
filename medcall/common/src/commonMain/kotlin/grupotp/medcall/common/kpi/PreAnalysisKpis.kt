package grupotp.medcall.common.kpi

import grupotp.medcall.common.pretriage.RiskLevel
import kotlinx.serialization.Serializable

/*
 * KPIs of the pre-analysis made by the Jev model on each pre-triage. Codes C10 to C13 (clinic)
 * and M11 to M14 (MedCall panel), formulas in docs/kpis.md.
 */

/**
 * Pre-analysis block of a dashboard. In the clinic portal it covers the appointments booked in the
 * period; in the MedCall panel it covers every pre-triage sent in the period, booked or not.
 *
 * @property coverage C10: pre-triages with a pre-analysis ÷ pre-triages of the scope.
 * @property availability M11: pre-analyses answered ÷ pre-analyses attempted (the model may be off or slow).
 * @property medianLatencyMillis M11: median time the model took to answer.
 * @property risk C11/M14: how many pre-analyses ended in each level (the clinic's level once reviewed).
 * @property agreement C12: reviewed with the level the model suggested ÷ reviewed.
 * @property reviewed C12: pre-analyses reviewed by the clinic ÷ pre-analyses.
 * @property adherence C13: booked in the specialty the model ranked first ÷ booked with a pre-analysis.
 * @property meanTopProbability average probability of the first suggestion, 0.0 to 1.0.
 * @property specialties C13/M12: demand the model suggested, per specialty.
 */
@Serializable
data class PreAnalysisKpis(
    val coverage: Rate = Rate.EMPTY,
    val availability: Rate = Rate.EMPTY,
    val medianLatencyMillis: Double? = null,
    val risk: List<RiskCount> = emptyList(),
    val agreement: Rate = Rate.EMPTY,
    val reviewed: Rate = Rate.EMPTY,
    val adherence: Rate = Rate.EMPTY,
    val meanTopProbability: Double? = null,
    val specialties: List<SuggestedDemand> = emptyList(),
)

/**
 * @property count null in the MedCall panel when it is under [Rate.MIN_GROUP].
 */
@Serializable
data class RiskCount(
    val level: RiskLevel,
    val count: Int?,
)

/**
 * What the pre-analysis said about one specialty.
 *
 * @property first pre-analyses that ranked it first.
 * @property expected sum of its probabilities over all pre-analyses: the demand the model expects,
 * counting the second and third choices too.
 * @property booked of [first], how many were booked in this specialty.
 * @property withoutBooking M13: of [first], how many never became an appointment.
 * Null fields are masked in the MedCall panel (fewer than [Rate.MIN_GROUP]).
 */
@Serializable
data class SuggestedDemand(
    val specialtyId: Int,
    val name: String,
    val first: Int?,
    val expected: Double?,
    val booked: Int?,
    val withoutBooking: Int? = null,
)
