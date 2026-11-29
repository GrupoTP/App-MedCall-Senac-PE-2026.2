package grupotp.medcall.server.service

import grupotp.medcall.common.api.ErrorCode
import grupotp.medcall.common.pretriage.PendingPreTriage
import grupotp.medcall.common.pretriage.PreTriageForm
import grupotp.medcall.common.scheduling.AppointmentStatus
import grupotp.medcall.server.preanalysis.PreAnalysisOutcome
import grupotp.medcall.server.preanalysis.PreAnalyzer
import grupotp.medcall.server.repository.PreAnalysisRepository
import grupotp.medcall.server.repository.PreTriageRepository
import kotlinx.coroutines.CancellationException
import grupotp.medcall.server.repository.SchedulingRepository
import grupotp.medcall.server.repository.UserRepository
import grupotp.medcall.server.service.result.PreTriageResult
import grupotp.medcall.server.domain.ServiceError
import kotlinx.datetime.toKotlinLocalDate
import java.time.Clock
import java.time.LocalDate
import kotlin.time.toKotlinInstant

/**
 * Pre-triage rules. The personal data typed here belongs to the pre-triage only: the profile
 * is never written from it.
 *
 * Each stored pre-triage goes to the pre-analysis ([PreAnalyzer]) before the answer. Its specialty
 * suggestions come back to the patient; its risk level stays with the clinic. When the model is
 * off, slow or fails, the pre-triage is stored and answered the same way, with no suggestion.
 */
class PreTriageService(
    private val preTriages: PreTriageRepository,
    private val users: UserRepository,
    private val appointments: SchedulingRepository,
    private val clock: Clock,
    private val analyzer: PreAnalyzer,
    private val analyses: PreAnalysisRepository,
) {
    /**
     * Form to start from. Personal data comes from the current profile; the birth date, the
     * medical history and the medications come from the last pre-triage, since they rarely
     * change. The complaint always starts empty. Null when the user does not exist.
     */
    fun draft(patientId: Int): PreTriageForm? {
        val profile = users.findProfile(patientId) ?: return null
        val last = preTriages.latestOf(patientId)?.form ?: PreTriageForm()
        return PreTriageForm(
            fullName = profile.fullName,
            socialName = profile.socialName,
            birthDate = last.birthDate,
            primaryPhone = profile.primaryPhone,
            primaryPhoneWhatsapp = profile.primaryPhoneWhatsapp,
            secondaryPhone = profile.secondaryPhone,
            secondaryPhoneWhatsapp = profile.secondaryPhoneWhatsapp,
            emergencyContactName = profile.emergencyContactName,
            emergencyContactPhone = profile.emergencyContactPhone,
            previousConditions = last.previousConditions,
            surgeries = last.surgeries,
            allergies = last.allergies,
            currentTreatment = last.currentTreatment,
            historyNotes = last.historyNotes,
            regularMedications = last.regularMedications,
            continuousMedications = last.continuousMedications,
            supplements = last.supplements,
            otherMedications = last.otherMedications,
            medicationNotes = last.medicationNotes,
        )
    }

    suspend fun submit(patientId: Int, form: PreTriageForm): PreTriageResult {
        val clean = form.trimmed()
        validate(clean)?.let { return PreTriageResult.Rejected(it) }
        val created = preTriages.insert(patientId = patientId, form = clean, createdAt = clock.instant().toKotlinInstant())
        val outcome = try {
            analyzer.analyse(clean, appointments.specialties(), LocalDate.now(clock).toKotlinLocalDate())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // The pre-analysis is optional: no failure of it may lose the pre-triage.
            PreAnalysisOutcome.Failed(error.javaClass.simpleName, 0)
        }
        runCatching { analyses.save(created.id, outcome, clock.instant().toKotlinInstant()) }
        val suggestions = (outcome as? PreAnalysisOutcome.Done)?.suggestions.orEmpty()
        return PreTriageResult.Created(created.copy(suggestions = suggestions))
    }

    /**
     * The latest pre-triage, if the next booking may attach it: it is not attached yet, or the
     * appointment it was attached to has been cancelled. Carries its specialty suggestions, which
     * the booking uses to start on the specialty the pre-analysis ranked first.
     */
    fun pending(patientId: Int): PendingPreTriage {
        val latest = preTriages.latestOf(patientId) ?: return PendingPreTriage()
        val withSuggestions = latest.copy(suggestions = analyses.suggestionsOf(listOf(latest.id))[latest.id].orEmpty())
        val appointmentId = latest.appointmentId ?: return PendingPreTriage(withSuggestions)
        val status = appointments.findAppointment(appointmentId)?.status
        return if (status == null || status == AppointmentStatus.Cancelled) {
            PendingPreTriage(withSuggestions.copy(appointmentId = null))
        } else {
            PendingPreTriage()
        }
    }

    private fun validate(form: PreTriageForm): ServiceError? {
        val birthDate = form.birthDate
        val texts = listOf(
            form.reason, form.currentSymptoms, form.symptomsPattern, form.complaintNotes,
            form.previousConditions, form.surgeries, form.allergies, form.currentTreatment, form.historyNotes,
            form.regularMedications, form.continuousMedications, form.supplements, form.otherMedications,
            form.medicationNotes,
        )
        val shortTexts = listOf(form.fullName, form.socialName, form.emergencyContactName)
        val phones = listOf(form.primaryPhone, form.secondaryPhone, form.emergencyContactPhone)
        return when {
            form.fullName.isBlank() -> ServiceError(ErrorCode.FULL_NAME_REQUIRED)
            birthDate == null -> ServiceError(ErrorCode.BIRTH_DATE_REQUIRED)
            birthDate > LocalDate.now(clock).toKotlinLocalDate() || birthDate.year < MIN_BIRTH_YEAR ->
                ServiceError(ErrorCode.BIRTH_DATE_INVALID)
            form.primaryPhone.isEmpty() -> ServiceError(ErrorCode.PRIMARY_PHONE_REQUIRED)
            form.reason.isBlank() -> ServiceError(ErrorCode.REASON_REQUIRED)
            form.intensity != null && form.intensity !in INTENSITY ->
                ServiceError(ErrorCode.INTENSITY_OUT_OF_RANGE, INTENSITY.first, INTENSITY.last)
            texts.any { it.length > MAX_TEXT } -> ServiceError(ErrorCode.TEXT_TOO_LONG, MAX_TEXT)
            shortTexts.any { it.length > MAX_SHORT_TEXT } -> ServiceError(
                ErrorCode.TEXT_TOO_LONG,
                MAX_SHORT_TEXT
            )
            phones.any { !it.hasValidLength } -> ServiceError(ErrorCode.PHONE_INVALID)
            else -> null
        }
    }

    private fun PreTriageForm.trimmed(): PreTriageForm = copy(
        fullName = fullName.trim(),
        socialName = socialName.trim(),
        emergencyContactName = emergencyContactName.trim(),
        reason = reason.trim(),
        currentSymptoms = currentSymptoms.trim(),
        symptomsPattern = symptomsPattern.trim(),
        complaintNotes = complaintNotes.trim(),
        previousConditions = previousConditions.trim(),
        surgeries = surgeries.trim(),
        allergies = allergies.trim(),
        currentTreatment = currentTreatment.trim(),
        historyNotes = historyNotes.trim(),
        regularMedications = regularMedications.trim(),
        continuousMedications = continuousMedications.trim(),
        supplements = supplements.trim(),
        otherMedications = otherMedications.trim(),
        medicationNotes = medicationNotes.trim(),
    )

    private companion object {
        const val MAX_TEXT = 1000
        const val MAX_SHORT_TEXT = 200
        const val MIN_BIRTH_YEAR = 1900
        val INTENSITY = 1..10
    }
}
