package grupotp.medcall.server.database.table

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.dao.id.IntIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

/**
 * One pre-analysis attempt per pre-triage, made by the Jev model when the patient sends it. A
 * table of its own, so an existing database (MySQL in production) only gains a new table on start:
 * `SchemaUtils.create` never adds columns to `pre_triages`.
 *
 * Failed attempts are kept too (with [status] `failed`), so the panel can tell how often the model
 * answered. Nothing is written while the pre-analysis is off.
 *
 * The risk level is health data seen only by the clinic of the appointment: no patient route reads
 * [riskLevel], [riskProbabilities] or the review columns.
 *
 * @property status `done` or `failed`.
 * @property suggestions JSON list of [grupotp.medcall.common.pretriage.SpecialtySuggestion], most likely first.
 * @property topSpecialty first suggestion, repeated as a column for the dashboards.
 * @property riskLevel wire name of [grupotp.medcall.common.pretriage.RiskLevel] the model chose.
 * @property riskProbabilities JSON list of [grupotp.medcall.common.clinic.RiskProbability].
 * @property reviewedLevel level the clinic decided, once someone reviewed it.
 */
object PreAnalysesTable : IntIdTable("pre_analyses") {
    val preTriage = reference("pre_triage_id", PreTriagesTable, onDelete = ReferenceOption.CASCADE).uniqueIndex()
    val status = varchar("status", 10)
    val model = varchar("model", 120).default("")
    val suggestions = text("suggestions")
    val topSpecialty = optReference("top_specialty_id", SpecialtiesTable)
    val topProbability = double("top_probability").nullable()
    val riskLevel = varchar("risk_level", 10).nullable()
    val riskConfidence = double("risk_confidence").nullable()
    val riskProbabilities = text("risk_probabilities")
    val latencyMillis = long("latency_ms")
    val error = varchar("error", 200).default("")
    val createdAt = timestamp("created_at").index()
    val reviewedLevel = varchar("reviewed_level", 10).nullable()
    val reviewedBy = optReference("reviewed_by", StaffUsersTable)
    val reviewedAt = timestamp("reviewed_at").nullable()

    const val DONE = "done"
    const val FAILED = "failed"
}
