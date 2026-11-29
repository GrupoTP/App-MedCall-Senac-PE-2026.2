package grupotp.medcall.server.database

import grupotp.medcall.common.account.Phone
import grupotp.medcall.common.clinic.RiskProbability
import grupotp.medcall.common.pretriage.PreTriageForm
import grupotp.medcall.common.pretriage.RiskLevel
import grupotp.medcall.common.pretriage.SpecialtySuggestion
import grupotp.medcall.common.scheduling.AppointmentStatus
import grupotp.medcall.server.database.table.AppointmentsTable
import grupotp.medcall.server.database.table.PreAnalysesTable
import grupotp.medcall.server.database.table.PreTriagesTable
import grupotp.medcall.server.database.table.ProfessionalsTable
import grupotp.medcall.server.database.table.SpecialtiesTable
import grupotp.medcall.server.database.table.StaffUsersTable
import grupotp.medcall.server.database.table.UsersTable
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory
import java.time.Clock
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

/**
 * Fictitious pre-analyses for the dashboards, as if the Jev model had answered every pre-triage of
 * the demo base. Runs with `DEMO_SEED=true` when the table is still empty, also on a database that
 * already had the demo appointments. It has its own random generator, so the numbers of
 * [DemoSeed] stay as they were.
 *
 * The pattern inserted on purpose (docs/base-sintetica.md): Psiquiatria and Ginecologia get more
 * suggestions than bookings, because part of the pre-triages that point to them never become an
 * appointment. It is the signal the MedCall panel uses to decide which clinics to bring in.
 */
class DemoPreAnalysisSeed(
    private val database: Database,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(DemoPreAnalysisSeed::class.java)
    private val random = Random(SEED)
    private val json = Json

    private class Row(
        val preTriageId: Int,
        val createdAt: Instant,
        val suggestions: List<SpecialtySuggestion>,
        val level: RiskLevel,
        val failed: Boolean,
        val review: Pair<RiskLevel, Int>?,
    )

    fun runIfEmpty() {
        val empty = transaction(database) { PreAnalysesTable.selectAll().limit(1).empty() }
        if (!empty) return
        val now = clock.instant().toKotlinInstant()
        val specialties = transaction(database) {
            SpecialtiesTable.selectAll().associate { it[SpecialtiesTable.id].value to it[SpecialtiesTable.name] }
        }
        if (specialties.size < 3) return
        val reviewers = transaction(database) { StaffUsersTable.selectAll().map { it[StaffUsersTable.id].value } }
        val booked = transaction(database) {
            PreTriagesTable.innerJoin(AppointmentsTable).innerJoin(ProfessionalsTable)
                .select(PreTriagesTable.id, PreTriagesTable.createdAt, ProfessionalsTable.specialty, AppointmentsTable.status)
                .where { PreTriagesTable.appointment.isNotNull() }
                .map { Triple(it[PreTriagesTable.id].value, it[PreTriagesTable.createdAt], it[ProfessionalsTable.specialty].value to it[AppointmentsTable.status]) }
        }
        val rows = booked.map { (id, createdAt, specialtyAndStatus) ->
            val (specialtyId, status) = specialtyAndStatus
            val reviewable = status in REVIEWABLE && reviewers.isNotEmpty()
            row(id, createdAt, specialties, specialtyId, reviewable, reviewers)
        } + unbooked(now, specialties)
        rows.chunked(BATCH).forEach { chunk ->
            transaction(database) {
                PreAnalysesTable.batchInsert(chunk) { r ->
                    this[PreAnalysesTable.preTriage] = r.preTriageId
                    this[PreAnalysesTable.createdAt] = r.createdAt + 1.minutes
                    this[PreAnalysesTable.latencyMillis] = 250L + random.nextInt(650)
                    if (r.failed) {
                        this[PreAnalysesTable.status] = PreAnalysesTable.FAILED
                        this[PreAnalysesTable.suggestions] = "[]"
                        this[PreAnalysesTable.riskProbabilities] = "[]"
                        this[PreAnalysesTable.error] = "timeout"
                    } else {
                        this[PreAnalysesTable.status] = PreAnalysesTable.DONE
                        this[PreAnalysesTable.model] = MODEL
                        this[PreAnalysesTable.suggestions] = json.encodeToString(r.suggestions)
                        this[PreAnalysesTable.topSpecialty] = r.suggestions.first().specialtyId
                        this[PreAnalysesTable.topProbability] = r.suggestions.first().probability
                        this[PreAnalysesTable.riskLevel] = r.level.wireName()
                        val probabilities = probabilities(r.level)
                        this[PreAnalysesTable.riskConfidence] = probabilities.first { it.level == r.level }.probability
                        this[PreAnalysesTable.riskProbabilities] = json.encodeToString(probabilities)
                        r.review?.let { (level, reviewer) ->
                            this[PreAnalysesTable.reviewedLevel] = level.wireName()
                            this[PreAnalysesTable.reviewedBy] = reviewer
                            this[PreAnalysesTable.reviewedAt] = r.createdAt + (30 + random.nextInt(60 * 24)).minutes
                        }
                    }
                }
            }
        }
        log.info("Demo data: {} pre-analyses.", rows.size)
    }

    private fun row(
        preTriageId: Int,
        createdAt: Instant,
        specialties: Map<Int, String>,
        bookedSpecialtyId: Int,
        reviewable: Boolean,
        reviewers: List<Int>,
    ): Row {
        // About 4 in 5 patients book the specialty the model ranked first.
        val top = if (random.nextDouble() < 0.8) bookedSpecialtyId else specialties.keys.filter { it != bookedSpecialtyId }.random(random)
        val level = level()
        val review = if (reviewable && random.nextDouble() < 0.6) {
            // The clinic keeps the model's level most of the time, and moves it one step otherwise.
            val decided = if (random.nextDouble() < 0.84) level else neighbour(level)
            decided to reviewers.random(random)
        } else {
            null
        }
        return Row(preTriageId, createdAt, suggestions(top, specialties), level, random.nextDouble() < 0.03, review)
    }

    /** Pre-triages that never became an appointment, most of them pointing to the two specialties of the pattern. */
    private fun unbooked(now: Instant, specialties: Map<Int, String>): List<Row> {
        // Only the fictitious patients of DemoSeed: a real or test account must never find a
        // made-up pre-triage waiting for its next booking.
        val patients = transaction(database) {
            UsersTable.select(UsersTable.id).where { UsersTable.email like "%@demo.medcall.dev" }.map { it[UsersTable.id].value }
        }
        if (patients.isEmpty()) return emptyList()
        val byName = specialties.entries.associate { it.value to it.key }
        val pattern = listOfNotNull(byName["Psiquiatria"], byName["Ginecologia"])
        val planned = (1..UNBOOKED).map {
            val top = if (pattern.isNotEmpty() && random.nextDouble() < 0.7) pattern.random(random) else specialties.keys.random(random)
            val createdAt = now - random.nextInt(HISTORY_MINUTES).minutes
            Triple(patients.random(random), createdAt, top)
        }
        val ids = transaction(database) {
            PreTriagesTable.batchInsert(planned) { (patient, createdAt, _) ->
                this[PreTriagesTable.patient] = patient
                this[PreTriagesTable.createdAt] = createdAt
                this[PreTriagesTable.form] = json.encodeToString(
                    PreTriageForm(
                        fullName = "Paciente de demonstração",
                        primaryPhone = Phone.EMPTY,
                        reason = "Pré-triagem fictícia gerada para demonstração.",
                        intensity = 1 + random.nextInt(10),
                    ),
                )
            }.map { it[PreTriagesTable.id].value }
        }
        return planned.zip(ids).map { (plan, id) ->
            Row(id, plan.second, suggestions(plan.third, specialties), level(), random.nextDouble() < 0.03, null)
        }
    }

    /** The first suggestion takes 55 to 95 %; two others share the rest. */
    private fun suggestions(top: Int, specialties: Map<Int, String>): List<SpecialtySuggestion> {
        val first = 0.55 + random.nextDouble() * 0.4
        val second = (1 - first) * (0.55 + random.nextDouble() * 0.3)
        val others = specialties.keys.filter { it != top }.shuffled(random).take(2)
        return listOf(
            SpecialtySuggestion(top, specialties.getValue(top), round(first)),
            SpecialtySuggestion(others[0], specialties.getValue(others[0]), round(second)),
            SpecialtySuggestion(others[1], specialties.getValue(others[1]), round(1 - first - second)),
        )
    }

    /** Scheduled consultations are mostly green and blue; red and orange are rare. */
    private fun level(): RiskLevel {
        val draw = random.nextDouble()
        return when {
            draw < 0.02 -> RiskLevel.Red
            draw < 0.09 -> RiskLevel.Orange
            draw < 0.33 -> RiskLevel.Yellow
            draw < 0.78 -> RiskLevel.Green
            else -> RiskLevel.Blue
        }
    }

    private fun neighbour(level: RiskLevel): RiskLevel {
        val levels = RiskLevel.entries
        val index = when (level.ordinal) {
            0 -> 1
            levels.lastIndex -> levels.lastIndex - 1
            else -> level.ordinal + if (random.nextBoolean()) 1 else -1
        }
        return levels[index]
    }

    private fun probabilities(level: RiskLevel): List<RiskProbability> {
        val main = 0.6 + random.nextDouble() * 0.35
        val rest = 1 - main
        val neighbours = RiskLevel.entries.filter { kotlin.math.abs(it.ordinal - level.ordinal) == 1 }
        return RiskLevel.entries.map {
            RiskProbability(
                it,
                round(
                    when (it) {
                        level -> main
                        in neighbours -> rest * 0.8 / neighbours.size
                        else -> rest * 0.2 / (RiskLevel.entries.size - 1 - neighbours.size)
                    },
                ),
            )
        }
    }

    private fun round(value: Double): Double = Math.round(value * 100) / 100.0

    private companion object {
        const val SEED = 20261129
        const val BATCH = 500
        const val UNBOOKED = 160
        const val HISTORY_MINUTES = 90 * 24 * 60
        const val MODEL = "typesafe/jev-1.14 (demonstração)"
        val REVIEWABLE = setOf(
            AppointmentStatus.Confirmed.wireName(),
            AppointmentStatus.Attended.wireName(),
            AppointmentStatus.NoShow.wireName(),
        )
    }
}
