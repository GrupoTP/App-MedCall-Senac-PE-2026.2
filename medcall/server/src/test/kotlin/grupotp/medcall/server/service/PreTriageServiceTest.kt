package grupotp.medcall.server.service

import grupotp.medcall.server.database.MedcallSchema
import grupotp.medcall.common.account.Phone
import grupotp.medcall.common.auth.RegisterAccountRequest
import grupotp.medcall.common.pretriage.PreTriageForm
import grupotp.medcall.common.pretriage.SymptomsStart
import grupotp.medcall.common.scheduling.CreateAppointmentRequest
import grupotp.medcall.common.security.SecretString
import grupotp.medcall.server.database.table.AppointmentsTable
import grupotp.medcall.server.database.table.ClinicsTable
import grupotp.medcall.server.database.DatabaseConnector
import grupotp.medcall.server.database.DatabaseSettings
import grupotp.medcall.server.database.table.PreTriagesTable
import grupotp.medcall.server.database.table.ProfessionalsTable
import grupotp.medcall.server.database.table.SessionsTable
import grupotp.medcall.server.database.table.SpecialtiesTable
import grupotp.medcall.server.database.table.UsersTable
import grupotp.medcall.server.database.entity.PreTriageEntity
import grupotp.medcall.server.database.entity.UserEntity
import grupotp.medcall.server.database.table.PreAnalysesTable
import grupotp.medcall.server.preanalysis.DecisionAnswer
import grupotp.medcall.server.preanalysis.DecisionClient
import grupotp.medcall.server.preanalysis.DecisionFailure
import grupotp.medcall.server.preanalysis.DecisionProbability
import grupotp.medcall.server.preanalysis.DecisionRequest
import grupotp.medcall.server.preanalysis.DecisionResponse
import grupotp.medcall.server.preanalysis.JevSettings
import grupotp.medcall.server.preanalysis.PreAnalyzer
import grupotp.medcall.server.repository.PreAnalysisRepository
import grupotp.medcall.server.repository.PreTriageRepository
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.selectAll
import grupotp.medcall.server.repository.SchedulingRepository
import grupotp.medcall.server.repository.UserRepository
import grupotp.medcall.server.service.result.BookingResult
import grupotp.medcall.server.service.result.PreTriageResult
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.time.Clock
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

class PreTriageServiceTest {
    private val recife = ZoneId.of("America/Recife")

    // Monday, 12 October 2026, 10:10 in Recife.
    private val clock = Clock.fixed(ZonedDateTime.of(2026, 10, 12, 10, 10, 0, 0, recife).toInstant(), recife)

    private lateinit var database: Database
    private lateinit var service: PreTriageService
    private lateinit var scheduling: SchedulingService
    private lateinit var users: UserRepository
    private var maria = 0
    private var ana = 0
    private var cardiology = 0
    private var lucia = 0
    private lateinit var appointments: SchedulingRepository
    private lateinit var preTriages: PreTriageRepository

    /** What the fake model answers; each test may change it before submitting. */
    private var model: DecisionClient = DecisionClient { request ->
        lastRequest = request
        answer(specialty = "Cardiologia" to 0.9, risk = "yellow" to 0.7)
    }
    private var lastRequest: DecisionRequest? = null

    private fun serviceWith(settings: JevSettings = enabled) = PreTriageService(
        preTriages, users, appointments, clock,
        PreAnalyzer(settings) { model.decide(it) },
        PreAnalysisRepository(database),
    )

    private fun submit(patient: Int, form: PreTriageForm) = runBlocking { service.submit(patient, form) }

    @BeforeTest
    fun openDatabase() {
        database = DatabaseConnector().connect(
            DatabaseSettings(
                jdbcUrl = "jdbc:h2:mem:${UUID.randomUUID()};DB_CLOSE_DELAY=-1",
                driver = "org.h2.Driver",
                user = "sa",
                password = "",
            ),
        )
        transaction(database) {
            SchemaUtils.create(*MedcallSchema.tables)
        }
        appointments = SchedulingRepository(database).also { it.seedCatalogIfEmpty() }
        cardiology = appointments.specialties().first { it.name == "Cardiologia" }.id
        lucia = appointments.professionals(cardiology).first { it.name == "Dra. Lúcia Oliveira" }.id
        preTriages = PreTriageRepository(database)
        users = UserRepository(database)
        service = serviceWith()
        scheduling = SchedulingService(appointments, clock, preTriages)
        maria = users.insert(registration("maria@email.com"), "hash", clock.instant().toKotlinInstant())!!.id
        ana = users.insert(registration("ana@email.com"), "hash", clock.instant().toKotlinInstant())!!.id
    }

    @AfterTest
    fun closeDatabase() {
        TransactionManager.closeAndUnregister(database)
    }

    @Test
    fun firstDraftComesFromTheProfile() {
        // Act
        val draft = service.draft(maria)!!

        // Assert
        assertEquals("Maria das Graças Silva", draft.fullName)
        assertEquals("Graça", draft.socialName)
        assertEquals("81999999999", draft.primaryPhone.digits)
        assertEquals(true, draft.primaryPhoneWhatsapp)
        assertNull(draft.birthDate)
        assertEquals("", draft.allergies)
    }

    @Test
    fun nextDraftKeepsHistoryAndMedicationsButNotTheComplaintNorEditedPersonalData() {
        // Arrange
        submit(maria, form(fullName = "Outro Nome", primaryPhone = "(81) 3333-3333"))

        // Act
        val draft = service.draft(maria)!!

        // Assert
        assertEquals("Maria das Graças Silva", draft.fullName)
        assertEquals("81999999999", draft.primaryPhone.digits)
        assertEquals(LocalDate(1980, 5, 31), draft.birthDate)
        assertEquals("Hipertensão", draft.previousConditions)
        assertEquals("Dipirona", draft.allergies)
        assertEquals("Losartana 50mg", draft.regularMedications)
        assertEquals("Vitamina D", draft.supplements)
        assertEquals("", draft.reason)
        assertNull(draft.intensity)
    }

    @Test
    fun symptomsStartIsStoredAsItsCode() {
        // Arrange
        val sent = assertIs<PreTriageResult.Created>(submit(maria, form().copy(symptomsStart = SymptomsStart.TwoWeeks)))

        // Act
        val stored = transaction(database) { PreTriageEntity[sent.preTriage.id].form }
        val pending = service.pending(maria).preTriage!!

        // Assert
        assertTrue("\"symptomsStart\":\"two_weeks\"" in stored)
        assertEquals(SymptomsStart.TwoWeeks, pending.form.symptomsStart)
    }

    @Test
    fun anOldFreeTextSymptomsStartReadsAsUnanswered() {
        // Arrange: stored before SymptomsStart existed, with the option's text.
        transaction(database) {
            PreTriageEntity.new {
                patient = UserEntity[maria]
                form = """{"fullName":"Maria","reason":"Dor","symptomsStart":"Há 2 semanas"}"""
                createdAt = Instant.fromEpochSeconds(0)
            }
        }

        // Act
        val pending = service.pending(maria).preTriage!!

        // Assert
        assertEquals("Dor", pending.form.reason)
        assertNull(pending.form.symptomsStart)
    }

    @Test
    fun invalidFormsAreRejected() {
        // Act
        val results = listOf(
            form(fullName = " "),
            form(birthDate = null),
            form(birthDate = LocalDate(1899, 12, 31)),
            form(birthDate = LocalDate(2027, 1, 1)),
            form(primaryPhone = ""),
            form(reason = ""),
            form(intensity = 0),
            form(intensity = 11),
        ).map { submit(maria, it) }

        // Assert
        results.forEach { assertIs<PreTriageResult.Rejected>(it) }
        assertNull(service.pending(maria).preTriage)
    }

    @Test
    fun theLatestPreTriageGoesWithTheNextBookingOnly() {
        // Arrange
        val sent = assertIs<PreTriageResult.Created>(submit(maria, form())).preTriage

        // Act
        val pendingBefore = service.pending(maria).preTriage
        val booked = scheduling.book(maria, request("09:00", sent.id))
        val pendingAfter = service.pending(maria).preTriage
        val second = scheduling.book(maria, request("10:00", sent.id))

        // Assert
        assertEquals(sent.id, pendingBefore?.id)
        assertEquals(sent.id, assertIs<BookingResult.Created>(booked).appointment.preTriageId)
        assertNull(pendingAfter)
        assertIs<BookingResult.Rejected>(second)
    }

    @Test
    fun bookingWithoutThePreTriageKeepsItForLater() {
        // Arrange
        val sent = assertIs<PreTriageResult.Created>(submit(maria, form())).preTriage

        // Act
        val booked = scheduling.book(maria, request("09:00", preTriageId = null))

        // Assert
        assertNull(assertIs<BookingResult.Created>(booked).appointment.preTriageId)
        assertEquals(sent.id, service.pending(maria).preTriage?.id)
    }

    @Test
    fun cancellingTheAppointmentFreesThePreTriage() {
        // Arrange
        val sent = assertIs<PreTriageResult.Created>(submit(maria, form())).preTriage
        val booked = assertIs<BookingResult.Created>(scheduling.book(maria, request("09:00", sent.id))).appointment

        // Act
        scheduling.cancel(maria, booked.id)

        // Assert
        assertEquals(sent.id, service.pending(maria).preTriage?.id)
    }

    @Test
    fun anotherPatientCannotAttachThePreTriage() {
        // Arrange
        val sent = assertIs<PreTriageResult.Created>(submit(maria, form())).preTriage

        // Act
        val result = scheduling.book(ana, request("09:00", sent.id))

        // Assert
        assertIs<BookingResult.Rejected>(result)
        assertNull(service.pending(ana).preTriage)
    }

    @Test
    fun thePatientGetsTheSpecialtySuggestionsAndTheRiskStaysStored() {
        // Act
        val sent = assertIs<PreTriageResult.Created>(submit(maria, form())).preTriage
        val pending = service.pending(maria).preTriage!!
        val stored = transaction(database) { PreAnalysesTable.selectAll().single() }

        // Assert
        assertEquals(listOf("Cardiologia", "Clínica Geral"), sent.suggestions.map { it.name })
        assertEquals(0.9, sent.suggestions.first().probability)
        assertEquals(cardiology, sent.suggestions.first().specialtyId)
        assertEquals(sent.suggestions, pending.suggestions)
        assertEquals(PreAnalysesTable.DONE, stored[PreAnalysesTable.status])
        assertEquals("yellow", stored[PreAnalysesTable.riskLevel])
        assertEquals(0.7, stored[PreAnalysesTable.riskConfidence])
        assertEquals(cardiology, stored[PreAnalysesTable.topSpecialty]?.value)
    }

    @Test
    fun aFailingModelDoesNotLoseThePreTriage() {
        // Arrange
        model = DecisionClient { throw DecisionFailure("HTTP 502") }

        // Act
        val result = submit(maria, form())
        val stored = transaction(database) { PreAnalysesTable.selectAll().single() }

        // Assert
        val sent = assertIs<PreTriageResult.Created>(result).preTriage
        assertTrue(sent.suggestions.isEmpty())
        assertEquals(sent.id, service.pending(maria).preTriage?.id)
        assertEquals(PreAnalysesTable.FAILED, stored[PreAnalysesTable.status])
        assertNull(stored[PreAnalysesTable.riskLevel])
    }

    @Test
    fun anUnexpectedErrorOfTheModelDoesNotLoseThePreTriage() {
        // Arrange
        model = DecisionClient { error("boom") }

        // Act
        val result = submit(maria, form())

        // Assert
        assertTrue(assertIs<PreTriageResult.Created>(result).preTriage.suggestions.isEmpty())
    }

    @Test
    fun anAnswerOutsideTheOfferedOptionsCountsAsFailed() {
        // Arrange
        model = DecisionClient { answer(specialty = "Astrologia" to 1.0, risk = "purple" to 1.0) }

        // Act
        val result = submit(maria, form())
        val stored = transaction(database) { PreAnalysesTable.selectAll().single() }

        // Assert
        assertTrue(assertIs<PreTriageResult.Created>(result).preTriage.suggestions.isEmpty())
        assertEquals(PreAnalysesTable.FAILED, stored[PreAnalysesTable.status])
    }

    @Test
    fun withThePreAnalysisOffNothingIsCalledNorStored() {
        // Arrange
        service = serviceWith(JevSettings.DISABLED)
        model = DecisionClient { error("must not be called") }

        // Act
        val result = submit(maria, form())

        // Assert
        assertTrue(assertIs<PreTriageResult.Created>(result).preTriage.suggestions.isEmpty())
        assertTrue(transaction(database) { PreAnalysesTable.selectAll().empty() })
    }

    @Test
    fun personalDataNeverGoesToTheModel() {
        // Act
        submit(maria, form().copy(socialName = "Graça", emergencyContactName = "José Silva", emergencyContactPhone = Phone.parse("(81) 98888-7777")))

        // Assert
        val request = lastRequest!!
        assertEquals("typesafe/jev-1.14", request.model)
        assertTrue("Idade: 46 anos" in request.input)
        assertTrue("Motivo da consulta: Dor no peito ao subir escadas" in request.input)
        assertTrue("Alergias: Dipirona" in request.input)
        listOf("Maria", "Graça", "José", "99999", "98888").forEach { assertTrue(it !in request.input, "leaked $it") }
        assertEquals(listOf("especialidade", "risco"), request.questions.map { it.name })
        assertTrue(request.questions.first().choices.any { it.value == "Cardiologia" })
        assertEquals(listOf("red", "orange", "yellow", "green", "blue"), request.questions.last().choices.map { it.value })
    }

    private fun answer(specialty: Pair<String, Double>, risk: Pair<String, Double>) = DecisionResponse(
        model = "typesafe/jev-1.14-20261014",
        answers = listOf(
            DecisionAnswer(
                type = "choice",
                name = "especialidade",
                choice = specialty.first,
                probabilities = listOf(
                    DecisionProbability(specialty.first, specialty.second),
                    DecisionProbability("Clínica Geral", 1 - specialty.second),
                ),
                confidence = specialty.second,
            ),
            DecisionAnswer(
                type = "choice",
                name = "risco",
                choice = risk.first,
                probabilities = listOf(DecisionProbability(risk.first, risk.second), DecisionProbability("green", 1 - risk.second)),
                confidence = risk.second,
            ),
        ),
    )

    private val enabled = JevSettings(
        endpoint = java.net.URI.create("https://jev.test/v1/decisions"),
        apiKey = SecretString("test-key"),
        model = "typesafe/jev-1.14",
        timeout = java.time.Duration.ofSeconds(2),
    )

    private fun form(
        fullName: String = "Maria das Graças Silva",
        birthDate: LocalDate? = LocalDate(1980, 5, 31),
        primaryPhone: String = "(81) 99999-9999",
        reason: String = "Dor no peito ao subir escadas",
        intensity: Int? = 6,
    ) = PreTriageForm(
        fullName = fullName,
        birthDate = birthDate,
        primaryPhone = Phone.parse(primaryPhone),
        reason = reason,
        intensity = intensity,
        previousConditions = "Hipertensão",
        allergies = "Dipirona",
        regularMedications = "Losartana 50mg",
        supplements = "Vitamina D",
    )

    private fun request(time: String, preTriageId: Int?) = CreateAppointmentRequest(
        specialtyId = cardiology,
        professionalId = lucia,
        date = LocalDate(2026, 10, 13),
        time = LocalTime.parse(time),
        reason = "Dor no peito ao subir escadas",
        notes = "",
        preTriageId = preTriageId,
    )

    private fun registration(email: String) = RegisterAccountRequest(
        fullName = "Maria das Graças Silva",
        socialName = "Graça",
        email = email,
        password = SecretString("segredo"),
        primaryPhone = Phone.parse("(81) 99999-9999"),
        primaryPhoneWhatsapp = true,
        secondaryPhone = Phone.parse(""),
        secondaryPhoneWhatsapp = false,
        emergencyContactName = "",
        emergencyContactPhone = Phone.parse(""),
        acceptedPrivacyPolicy = true,
        acceptedTreatment = true,
        wantsNotifications = false,
    )
}
