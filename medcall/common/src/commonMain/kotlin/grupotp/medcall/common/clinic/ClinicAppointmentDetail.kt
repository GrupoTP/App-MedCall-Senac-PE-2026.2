package grupotp.medcall.common.clinic

import grupotp.medcall.common.pretriage.PreTriageForm
import kotlinx.serialization.Serializable

/**
 * @property riskAssessment pre-analysis of [preTriage], when there is one.
 */
@Serializable
data class ClinicAppointmentDetail(
    val appointment: ClinicAppointment,
    val history: List<AppointmentHistoryEntry>,
    val preTriage: PreTriageForm? = null,
    val riskAssessment: RiskAssessment? = null,
)

