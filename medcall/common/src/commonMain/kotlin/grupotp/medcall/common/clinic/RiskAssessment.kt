package grupotp.medcall.common.clinic

import grupotp.medcall.common.pretriage.RiskLevel
import grupotp.medcall.common.pretriage.SpecialtySuggestion
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Pre-analysis of the pre-triage attached to an appointment, as the clinic sees it. It is a
 * suggestion to the professional, never a diagnosis: the clinic confirms or corrects the level.
 *
 * @property level level the model found most likely.
 * @property confidence 0.0 to 1.0, how concentrated the model's probabilities are on [level].
 * @property probabilities every level with its probability, most urgent first.
 * @property model model that answered, as the provider named it.
 * @property review the clinic's decision, once someone reviewed it.
 */
@Serializable
data class RiskAssessment(
    val level: RiskLevel,
    val confidence: Double,
    val probabilities: List<RiskProbability>,
    val suggestions: List<SpecialtySuggestion>,
    val model: String,
    val assessedAt: Instant,
    val review: RiskReview? = null,
) {
    /** The level that counts: the clinic's once reviewed, the model's before that. */
    val finalLevel: RiskLevel get() = review?.level ?: level
}

@Serializable
data class RiskProbability(
    val level: RiskLevel,
    val probability: Double,
)

/**
 * @property agreed true when the clinic kept the level the model suggested.
 */
@Serializable
data class RiskReview(
    val level: RiskLevel,
    val agreed: Boolean,
    val reviewerName: String,
    val reviewedAt: Instant,
)

/** Body of `POST /api/v1/clinic/appointments/{id}/risk-review`: the level the clinic decided. */
@Serializable
data class RiskReviewRequest(
    val level: RiskLevel,
)
