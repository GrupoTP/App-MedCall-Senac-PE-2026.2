package grupotp.medcall.server.repository

import grupotp.medcall.common.clinic.RiskAssessment
import grupotp.medcall.common.clinic.RiskProbability
import grupotp.medcall.common.clinic.RiskReview
import grupotp.medcall.common.pretriage.RiskLevel
import grupotp.medcall.common.pretriage.SpecialtySuggestion
import grupotp.medcall.server.database.table.AppointmentsTable
import grupotp.medcall.server.database.table.PreAnalysesTable
import grupotp.medcall.server.database.table.PreTriagesTable
import grupotp.medcall.server.database.table.ProfessionalsTable
import grupotp.medcall.server.database.table.StaffUsersTable
import grupotp.medcall.server.database.wireName
import grupotp.medcall.server.database.wireValue
import grupotp.medcall.server.preanalysis.PreAnalysisOutcome
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Instant

/** Pre-analyses of the pre-triages. Patient reads only get the specialty suggestions, never the risk. */
class PreAnalysisRepository(
    private val database: Database,
) {
    fun save(preTriageId: Int, outcome: PreAnalysisOutcome, at: Instant) {
        if (outcome == PreAnalysisOutcome.Off) {
            return
        }
        transaction(database) {
            PreAnalysesTable.insert {
                it[preTriage] = preTriageId
                it[createdAt] = at
                when (outcome) {
                    is PreAnalysisOutcome.Done -> {
                        it[status] = PreAnalysesTable.DONE
                        it[model] = outcome.model.take(MODEL_LENGTH)
                        it[suggestions] = preAnalysisJson.encodeToString(outcome.suggestions)
                        it[topSpecialty] = outcome.suggestions.first().specialtyId
                        it[topProbability] = outcome.suggestions.first().probability
                        it[riskLevel] = outcome.level.wireName()
                        it[riskConfidence] = outcome.confidence
                        it[riskProbabilities] = preAnalysisJson.encodeToString(outcome.probabilities)
                        it[latencyMillis] = outcome.latencyMillis
                    }
                    is PreAnalysisOutcome.Failed -> {
                        it[status] = PreAnalysesTable.FAILED
                        it[suggestions] = "[]"
                        it[riskProbabilities] = "[]"
                        it[latencyMillis] = outcome.latencyMillis
                        it[error] = outcome.reason.take(ERROR_LENGTH)
                    }
                    PreAnalysisOutcome.Off -> error("unreachable")
                }
            }
        }
    }

    /** Specialty suggestions of each pre-triage that has a finished pre-analysis. */
    fun suggestionsOf(preTriageIds: Collection<Int>): Map<Int, List<SpecialtySuggestion>> = transaction(database) {
        if (preTriageIds.isEmpty()) return@transaction emptyMap()
        PreAnalysesTable.select(PreAnalysesTable.preTriage, PreAnalysesTable.suggestions)
            .where { (PreAnalysesTable.preTriage inList preTriageIds) and (PreAnalysesTable.status eq PreAnalysesTable.DONE) }
            .associate { it[PreAnalysesTable.preTriage].value to preAnalysisJson.decodeFromString(it[PreAnalysesTable.suggestions]) }
    }

    /**
     * Records the clinic's level on the pre-analysis of the appointment's latest pre-triage. False
     * when the appointment is not the clinic's, or has no finished pre-analysis.
     */
    fun review(clinicId: Int, appointmentId: Int, level: RiskLevel, staffId: Int, at: Instant): Boolean = transaction(database) {
        val id = PreAnalysesTable.innerJoin(PreTriagesTable).innerJoin(AppointmentsTable).innerJoin(ProfessionalsTable)
            .select(PreAnalysesTable.id)
            .where {
                (AppointmentsTable.id eq appointmentId) and (ProfessionalsTable.clinic eq clinicId) and
                    (PreAnalysesTable.status eq PreAnalysesTable.DONE)
            }
            .orderBy(PreTriagesTable.id to SortOrder.DESC)
            .limit(1)
            .singleOrNull()
            ?.get(PreAnalysesTable.id)
            ?: return@transaction false
        PreAnalysesTable.update({ PreAnalysesTable.id eq id }) {
            it[reviewedLevel] = level.wireName()
            it[reviewedBy] = staffId
            it[reviewedAt] = at
        }
        true
    }

    private companion object {
        const val MODEL_LENGTH = 120
        const val ERROR_LENGTH = 200
    }
}

internal val preAnalysisJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

/**
 * Finished pre-analysis of the latest pre-triage attached to [appointmentId], for the clinic.
 * Runs inside the caller's transaction, which already checked the appointment is the clinic's.
 */
internal fun riskAssessmentOf(appointmentId: Int): RiskAssessment? =
    PreAnalysesTable.innerJoin(PreTriagesTable)
        .join(StaffUsersTable, JoinType.LEFT, PreAnalysesTable.reviewedBy, StaffUsersTable.id)
        .selectAll()
        .where { (PreTriagesTable.appointment eq appointmentId) and (PreAnalysesTable.status eq PreAnalysesTable.DONE) }
        .orderBy(PreTriagesTable.id to SortOrder.DESC)
        .limit(1)
        .singleOrNull()
        ?.toRiskAssessment()

/** Final level (the clinic's once reviewed) of each appointment whose pre-triage has a pre-analysis. */
internal fun riskLevelsOf(appointmentIds: List<Int>): Map<Int, Pair<RiskLevel, Boolean>> {
    val result = mutableMapOf<Int, Pair<RiskLevel, Boolean>>()
    appointmentIds.chunked(IN_LIST_CHUNK).forEach { chunk ->
        PreAnalysesTable.innerJoin(PreTriagesTable)
            .select(PreTriagesTable.appointment, PreTriagesTable.id, PreAnalysesTable.riskLevel, PreAnalysesTable.reviewedLevel)
            .where { (PreTriagesTable.appointment inList chunk) and (PreAnalysesTable.status eq PreAnalysesTable.DONE) }
            .orderBy(PreTriagesTable.id to SortOrder.ASC)
            .forEach { row ->
                val id = row[PreTriagesTable.appointment]?.value ?: return@forEach
                val reviewed = row[PreAnalysesTable.reviewedLevel]
                val level = (reviewed ?: row[PreAnalysesTable.riskLevel])?.let { wireValue<RiskLevel>(it) } ?: return@forEach
                // Ordered by pre-triage, so the latest one wins.
                result[id] = level to (reviewed != null)
            }
    }
    return result
}

private fun ResultRow.toRiskAssessment(): RiskAssessment? {
    val level = this[PreAnalysesTable.riskLevel]?.let { wireValue<RiskLevel>(it) } ?: return null
    val reviewed = this[PreAnalysesTable.reviewedLevel]?.let { wireValue<RiskLevel>(it) }
    val reviewedAt = this[PreAnalysesTable.reviewedAt]
    return RiskAssessment(
        level = level,
        confidence = this[PreAnalysesTable.riskConfidence] ?: 0.0,
        probabilities = preAnalysisJson.decodeFromString<List<RiskProbability>>(this[PreAnalysesTable.riskProbabilities]),
        suggestions = preAnalysisJson.decodeFromString<List<SpecialtySuggestion>>(this[PreAnalysesTable.suggestions]),
        model = this[PreAnalysesTable.model],
        assessedAt = this[PreAnalysesTable.createdAt],
        review = if (reviewed != null && reviewedAt != null) {
            RiskReview(
                level = reviewed,
                agreed = reviewed == level,
                reviewerName = getOrNull(StaffUsersTable.fullName).orEmpty(),
                reviewedAt = reviewedAt,
            )
        } else {
            null
        },
    )
}
