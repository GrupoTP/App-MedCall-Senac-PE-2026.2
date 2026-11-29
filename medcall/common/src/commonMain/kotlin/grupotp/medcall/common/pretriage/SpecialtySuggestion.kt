package grupotp.medcall.common.pretriage

import kotlinx.serialization.Serializable

/**
 * A specialty the pre-analysis suggests for a pre-triage, with the probability the model gave it.
 * The patient sees these at the end of the pre-triage and can pick any other specialty.
 *
 * @property probability 0.0 to 1.0. The probabilities of one pre-triage add up to about 1.
 */
@Serializable
data class SpecialtySuggestion(
    val specialtyId: Int,
    val name: String,
    val probability: Double,
)
