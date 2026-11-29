package grupotp.medcall.common.pretriage

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * A pre-triage the server stored.
 *
 * @property appointmentId appointment it was attached to when booking, if any.
 * @property suggestions specialties the pre-analysis suggests, most likely first. Empty when the
 * pre-analysis is off or did not answer: the pre-triage is stored the same way.
 */
@Serializable
data class PreTriage(
    val id: Int,
    val createdAt: Instant,
    val form: PreTriageForm,
    val appointmentId: Int? = null,
    val suggestions: List<SpecialtySuggestion> = emptyList(),
)
