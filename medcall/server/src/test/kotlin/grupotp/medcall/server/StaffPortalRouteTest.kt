package grupotp.medcall.server

import grupotp.medcall.common.account.Phone
import grupotp.medcall.common.admin.ManagedClinic
import grupotp.medcall.common.admin.SaveClinicRequest
import grupotp.medcall.common.api.ApiError
import grupotp.medcall.common.api.ErrorCode
import grupotp.medcall.common.auth.AuthenticatedAccount
import grupotp.medcall.common.auth.RegisterAccountRequest
import grupotp.medcall.common.clinic.ClinicAppointment
import grupotp.medcall.common.clinic.ClinicCatalog
import grupotp.medcall.common.clinic.DeclineReason
import grupotp.medcall.common.clinic.DeclineRequest
import grupotp.medcall.common.kpi.ClinicDashboard
import grupotp.medcall.common.scheduling.Appointment
import grupotp.medcall.common.scheduling.AppointmentStatus
import grupotp.medcall.common.scheduling.ClinicAvailability
import grupotp.medcall.common.scheduling.CreateAppointmentRequest
import grupotp.medcall.common.scheduling.Specialty
import grupotp.medcall.common.security.SecretString
import grupotp.medcall.common.staff.ChangeStaffPasswordRequest
import grupotp.medcall.common.staff.CreateStaffUserRequest
import grupotp.medcall.common.staff.StaffAccount
import grupotp.medcall.common.staff.StaffRole
import grupotp.medcall.common.staff.StaffSignInRequest
import grupotp.medcall.common.staff.StaffUser
import grupotp.medcall.common.staff.StaffUserWithPassword
import grupotp.medcall.common.staff.UpdateStaffUserRequest
import com.sun.net.httpserver.HttpServer
import grupotp.medcall.common.clinic.ClinicAppointmentDetail
import grupotp.medcall.common.clinic.RiskAssessment
import grupotp.medcall.common.clinic.RiskReviewRequest
import grupotp.medcall.common.pretriage.PreTriage
import grupotp.medcall.common.pretriage.PreTriageForm
import grupotp.medcall.common.pretriage.RiskLevel
import grupotp.medcall.common.kpi.Rate
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.config.mergeWith
import kotlinx.datetime.LocalDate
import java.net.InetSocketAddress
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The clinic portal and the MedCall panel: roles, clinic scope, agenda actions and the rule that
 * the panel never returns patient data. Shares the in-memory database of the other route tests.
 */
class StaffPortalRouteTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun rolesAndTemporaryPasswordsAreEnforced() = staffTest {
        // Arrange
        val medcall = signIn(ADMIN_EMAIL, ADMIN_PASSWORD)
        val clinic = newClinic(medcall)
        val (admin, adminPassword) = createUser(medcall, "/api/v1/admin/clinics/${clinic.id}/users", StaffRole.ClinicAdmin)
        val patient = registerPatient()

        // Act
        val medcallOnClinicRoute = client.get("/api/v1/clinic/catalog") { bearerAuth(medcall) }
        val patientOnClinicRoute = client.get("/api/v1/clinic/catalog") { bearerAuth(patient.sessionToken.value) }
        val adminToken = signIn(admin.email, adminPassword.value)
        val beforeChange = client.get("/api/v1/clinic/catalog") { bearerAuth(adminToken) }
        val changed = client.post("/api/v1/staff/auth/password") {
            bearerAuth(adminToken)
            jsonBody(ChangeStaffPasswordRequest(adminPassword, SecretString("nova-senha-segura")))
        }
        val afterChange = client.get("/api/v1/clinic/catalog") { bearerAuth(adminToken) }
        val clinicOnAdminRoute = client.get("/api/v1/admin/clinics") { bearerAuth(adminToken) }
        val (receptionist, receptionistPassword) = createUser(adminToken, "/api/v1/clinic/users", StaffRole.Receptionist)
        val receptionistToken = signIn(receptionist.email, receptionistPassword.value)
        client.post("/api/v1/staff/auth/password") {
            bearerAuth(receptionistToken)
            jsonBody(ChangeStaffPasswordRequest(receptionistPassword, SecretString("outra-senha-boa")))
        }
        val receptionistOnKpis = client.get("/api/v1/clinic/kpis") { bearerAuth(receptionistToken) }
        val receptionistOnAgenda = client.get("/api/v1/clinic/appointments") { bearerAuth(receptionistToken) }

        // Assert
        assertEquals(HttpStatusCode.Forbidden, medcallOnClinicRoute.status)
        assertEquals(HttpStatusCode.Unauthorized, patientOnClinicRoute.status)
        assertEquals(HttpStatusCode.Forbidden, beforeChange.status)
        assertEquals(ErrorCode.PASSWORD_CHANGE_REQUIRED, error(beforeChange).code)
        assertEquals(HttpStatusCode.OK, changed.status)
        assertEquals(clinic.id, json.decodeFromString<ClinicCatalog>(afterChange.bodyAsText()).clinic.id)
        assertEquals(HttpStatusCode.Forbidden, clinicOnAdminRoute.status)
        assertEquals(HttpStatusCode.Forbidden, receptionistOnKpis.status)
        assertEquals(HttpStatusCode.OK, receptionistOnAgenda.status)
    }

    @Test
    fun theLastAdministratorCannotBeRemoved() = staffTest {
        // Arrange
        val medcall = signIn(ADMIN_EMAIL, ADMIN_PASSWORD)
        val clinic = newClinic(medcall)
        val adminToken = activeUser(medcall, clinic, StaffRole.ClinicAdmin)
        val me = json.decodeFromString<StaffAccount>(client.get("/api/v1/staff/auth/me") { bearerAuth(adminToken) }.bodyAsText())
        val (other, _) = createUser(adminToken, "/api/v1/clinic/users", StaffRole.ClinicAdmin)

        // Act
        val selfDemotion = client.put("/api/v1/clinic/users/${me.id}") {
            bearerAuth(adminToken)
            jsonBody(UpdateStaffUserRequest(role = StaffRole.Receptionist))
        }
        val otherDeactivated = client.put("/api/v1/clinic/users/${other.id}") {
            bearerAuth(adminToken)
            jsonBody(UpdateStaffUserRequest(active = false))
        }

        // Assert
        assertEquals(ErrorCode.CANNOT_CHANGE_SELF, error(selfDemotion).code)
        assertEquals(HttpStatusCode.OK, otherDeactivated.status)
        assertFalse(json.decodeFromString<StaffUser>(otherDeactivated.bodyAsText()).active)
    }

    @Test
    fun theClinicConfirmsAndDeclinesAndThePatientSeesIt() = staffTest {
        // Arrange: a patient books at Clínica Boa Vista, whose staff answers.
        val medcall = signIn(ADMIN_EMAIL, ADMIN_PASSWORD)
        val clinics = json.decodeFromString<List<ManagedClinic>>(client.get("/api/v1/admin/clinics") { bearerAuth(medcall) }.bodyAsText())
        val boaVista = clinics.first { it.name == "Clínica Boa Vista" }
        val reception = activeUser(medcall, boaVista, StaffRole.ClinicAdmin)
        val otherClinic = activeUser(medcall, newClinic(medcall), StaffRole.ClinicAdmin)
        val patient = registerPatient()
        val first = book(patient, "Neurologia", 0)
        val second = book(patient, "Neurologia", 1)

        // Act
        val confirmed = client.post("/api/v1/clinic/appointments/${first.id}/confirm") { bearerAuth(reception) }
        val confirmedAgain = client.post("/api/v1/clinic/appointments/${first.id}/confirm") { bearerAuth(reception) }
        val fromOtherClinic = client.post("/api/v1/clinic/appointments/${second.id}/confirm") { bearerAuth(otherClinic) }
        val declined = client.post("/api/v1/clinic/appointments/${second.id}/decline") {
            bearerAuth(reception)
            jsonBody(DeclineRequest(DeclineReason.ProfessionalUnavailable, "Médico em congresso"))
        }
        val seenByPatient = json.decodeFromString<List<Appointment>>(
            client.get("/api/v1/appointments") { bearerAuth(patient.sessionToken.value) }.bodyAsText(),
        ).associateBy { it.id }
        val dashboard = client.get("/api/v1/clinic/kpis") { bearerAuth(reception) }

        // Assert
        assertEquals(AppointmentStatus.Confirmed, json.decodeFromString<ClinicAppointment>(confirmed.bodyAsText()).status)
        assertEquals(HttpStatusCode.Conflict, confirmedAgain.status)
        assertEquals(ErrorCode.APPOINTMENT_TRANSITION_INVALID, error(confirmedAgain).code)
        assertEquals(HttpStatusCode.NotFound, fromOtherClinic.status)
        assertEquals(AppointmentStatus.Declined, json.decodeFromString<ClinicAppointment>(declined.bodyAsText()).status)
        assertEquals(AppointmentStatus.Confirmed, seenByPatient.getValue(first.id).status)
        assertEquals(AppointmentStatus.Declined, seenByPatient.getValue(second.id).status)
        assertTrue(seenByPatient.getValue(second.id).declineReason.contains("Médico em congresso"))
        assertEquals(HttpStatusCode.OK, dashboard.status)
        val kpis = json.decodeFromString<ClinicDashboard>(dashboard.bodyAsText())
        assertTrue(kpis.received >= 2)
        assertTrue(kpis.confirmation.denominator >= 2)
    }

    @Test
    fun theMedcallPanelNeverReturnsPatientData() = staffTest {
        // Arrange: a patient with recognizable data books an appointment.
        val medcall = signIn(ADMIN_EMAIL, ADMIN_PASSWORD)
        val patient = registerPatient(name = "Zuleica Privada Teste", phone = "(81) 98765-4321")
        book(patient, "Urologia", 0)
        val clinics = json.decodeFromString<List<ManagedClinic>>(client.get("/api/v1/admin/clinics") { bearerAuth(medcall) }.bodyAsText())

        // Act: every read route of the panel.
        val bodies = buildList {
            add(client.get("/api/v1/admin/kpis") { bearerAuth(medcall) }.bodyAsText())
            add(client.get("/api/v1/admin/clinics") { bearerAuth(medcall) }.bodyAsText())
            add(client.get("/api/v1/admin/users") { bearerAuth(medcall) }.bodyAsText())
            add(client.get("/api/v1/admin/professionals") { bearerAuth(medcall) }.bodyAsText())
            add(client.get("/api/v1/admin/audit") { bearerAuth(medcall) }.bodyAsText())
            clinics.forEach { clinic ->
                add(client.get("/api/v1/admin/clinics/${clinic.id}/kpis") { bearerAuth(medcall) }.bodyAsText())
                add(client.get("/api/v1/admin/clinics/${clinic.id}/users") { bearerAuth(medcall) }.bodyAsText())
            }
        }

        // Assert
        bodies.forEach { body ->
            assertFalse(body.contains("Zuleica"), "Patient name leaked: $body")
            assertFalse(body.contains("98765"), "Patient phone leaked")
            assertFalse(body.contains(patient.email), "Patient e-mail leaked")
            assertFalse(body.contains("patientName") || body.contains("patientPhone"), "Appointment rows leaked")
        }
    }

    @Test
    fun theRiskOfThePreAnalysisOnlyReachesTheClinic() {
        // Arrange: a fake Jev behind the decisions route, answering Cardiologia and orange.
        val jev = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        jev.createContext("/v1/decisions") { exchange ->
            exchange.requestBody.readBytes()
            val bytes = JEV_ANSWER.toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        jev.start()
        try {
            staffTest(MapApplicationConfig("preAnalysis.baseUrl" to "http://127.0.0.1:${jev.address.port}")) {
                val medcall = signIn(ADMIN_EMAIL, ADMIN_PASSWORD)
                val clinics = json.decodeFromString<List<ManagedClinic>>(client.get("/api/v1/admin/clinics") { bearerAuth(medcall) }.bodyAsText())
                val boaVista = activeUser(medcall, clinics.first { it.name == "Clínica Boa Vista" }, StaffRole.Receptionist)
                val otherClinic = activeUser(medcall, newClinic(medcall), StaffRole.ClinicAdmin)
                val patient = registerPatient()
                val token = patient.sessionToken.value

                // Act
                val sent = client.post("/api/v1/pre-triages") {
                    bearerAuth(token)
                    jsonBody(
                        PreTriageForm(
                            fullName = "Paciente do Portal",
                            birthDate = LocalDate(1970, 1, 1),
                            primaryPhone = Phone.parse("(81) 99999-0000"),
                            reason = "Dor no peito forte há uma hora",
                            intensity = 9,
                        ),
                    )
                }
                val preTriage = json.decodeFromString<PreTriage>(sent.bodyAsText())
                val pending = client.get("/api/v1/pre-triages/pending") { bearerAuth(token) }.bodyAsText()
                val appointment = book(patient, "Cardiologia", 0, preTriage.id)
                val beforeReview = json.decodeFromString<ClinicAppointmentDetail>(
                    client.get("/api/v1/clinic/appointments/${appointment.id}") { bearerAuth(boaVista) }.bodyAsText(),
                )
                val fromOtherClinic = client.post("/api/v1/clinic/appointments/${appointment.id}/risk-review") {
                    bearerAuth(otherClinic)
                    jsonBody(RiskReviewRequest(RiskLevel.Green))
                }
                val reviewed = client.post("/api/v1/clinic/appointments/${appointment.id}/risk-review") {
                    bearerAuth(boaVista)
                    jsonBody(RiskReviewRequest(RiskLevel.Yellow))
                }
                val listed = json.decodeFromString<List<ClinicAppointment>>(
                    client.get("/api/v1/clinic/appointments?from=${appointment.date}&to=${appointment.date}") { bearerAuth(boaVista) }.bodyAsText(),
                ).first { it.id == appointment.id }
                val patientAppointments = client.get("/api/v1/appointments") { bearerAuth(token) }.bodyAsText()
                val panel = client.get("/api/v1/admin/kpis") { bearerAuth(medcall) }

                // Assert: the patient gets the specialty suggestion, never the risk.
                assertEquals(HttpStatusCode.Created, sent.status)
                assertEquals("Cardiologia", preTriage.suggestions.first().name)
                assertEquals(0.92, preTriage.suggestions.first().probability)
                listOf(sent.bodyAsText(), pending, patientAppointments).forEach { body ->
                    assertFalse(body.contains("orange") || body.contains("risk"), "Risk leaked to the patient: $body")
                }
                assertTrue(pending.contains("Cardiologia"))
                // The clinic sees and decides it.
                val assessment = beforeReview.riskAssessment!!
                assertEquals(RiskLevel.Orange, assessment.level)
                assertEquals(0.81, assessment.confidence)
                assertEquals(RiskLevel.entries, assessment.probabilities.map { it.level })
                assertEquals(HttpStatusCode.NotFound, fromOtherClinic.status)
                assertEquals(HttpStatusCode.OK, reviewed.status, reviewed.bodyAsText())
                val review = json.decodeFromString<RiskAssessment>(reviewed.bodyAsText()).review!!
                assertEquals(RiskLevel.Yellow, review.level)
                assertFalse(review.agreed)
                assertEquals(RiskLevel.Yellow, listed.riskLevel)
                assertTrue(listed.riskReviewed)
                // The panel counts it without patient data; a single case shows as "< 5".
                val kpis = json.decodeFromString<grupotp.medcall.common.kpi.PlatformDashboard>(panel.bodyAsText())
                assertTrue(kpis.preAnalysis.availability.masked || kpis.preAnalysis.availability.denominator >= Rate.MIN_GROUP)
                assertFalse(panel.bodyAsText().contains("Dor no peito"))
            }
        } finally {
            jev.stop(0)
        }
    }

    @Test
    fun demoAccountsOnlySeeFictitiousPatientsAndChangeNoAccount() = staffTest {
        // Arrange: demo staff of Clínica Boa Vista, a fictitious patient and a real one booked there.
        val medcall = signIn(ADMIN_EMAIL, ADMIN_PASSWORD)
        val clinics = json.decodeFromString<List<ManagedClinic>>(client.get("/api/v1/admin/clinics") { bearerAuth(medcall) }.bodyAsText())
        val boaVista = clinics.first { it.name == "Clínica Boa Vista" }
        val stamp = System.nanoTime()
        val demoAdmin = activeUser(medcall, boaVista, StaffRole.ClinicAdmin, "admin.teste$stamp@demo.medcall.dev")
        val demoReception = activeUser(medcall, boaVista, StaffRole.Receptionist, "recepcao.teste$stamp@demo.medcall.dev")
        val realAdmin = activeUser(medcall, boaVista, StaffRole.ClinicAdmin)
        val fictitious = book(registerPatient("Paciente Fictício", email = "paciente.teste$stamp@demo.medcall.dev"), "Neurologia", 0)
        val real = book(registerPatient("Maria Paciente Real", "(81) 98888-1234"), "Neurologia", 1)
        val days = "from=${fictitious.date}&to=${real.date}"

        // Act
        val seenByDemo = json.decodeFromString<List<ClinicAppointment>>(
            client.get("/api/v1/clinic/appointments?$days") { bearerAuth(demoReception) }.bodyAsText(),
        )
        val seenByRealAdmin = json.decodeFromString<List<ClinicAppointment>>(
            client.get("/api/v1/clinic/appointments?$days") { bearerAuth(realAdmin) }.bodyAsText(),
        )
        val realDetail = client.get("/api/v1/clinic/appointments/${real.id}") { bearerAuth(demoReception) }
        val realConfirm = client.post("/api/v1/clinic/appointments/${real.id}/confirm") { bearerAuth(demoReception) }
        val fictitiousConfirm = client.post("/api/v1/clinic/appointments/${fictitious.id}/confirm") { bearerAuth(demoReception) }
        val passwordChange = client.post("/api/v1/staff/auth/password") {
            bearerAuth(demoAdmin)
            jsonBody(ChangeStaffPasswordRequest(SecretString("senha-definitiva"), SecretString("trancar-o-proximo")))
        }
        val newUser = client.post("/api/v1/clinic/users") {
            bearerAuth(demoAdmin)
            jsonBody(CreateStaffUserRequest("Invasor", "invasor@email.com", StaffRole.ClinicAdmin))
        }
        val team = json.decodeFromString<List<StaffUser>>(client.get("/api/v1/clinic/users") { bearerAuth(demoAdmin) }.bodyAsText())
        val webhooks = client.get("/api/v1/clinic/webhooks") { bearerAuth(demoAdmin) }
        val export = client.get("/api/v1/clinic/export/appointments.csv") { bearerAuth(demoAdmin) }
        val kpis = client.get("/api/v1/clinic/kpis") { bearerAuth(demoAdmin) }
        val sneaky = client.get("/api/v1/clinic/appointments/../webhooks") { bearerAuth(demoAdmin) }
        val logout = client.post("/api/v1/staff/auth/logout") { bearerAuth(demoReception) }

        // Assert
        assertTrue(seenByDemo.any { it.id == fictitious.id })
        assertTrue(seenByDemo.none { it.id == real.id || it.patientName.contains("Real") })
        assertTrue(seenByRealAdmin.any { it.id == real.id }, "the real admin still sees every patient")
        assertEquals(HttpStatusCode.NotFound, realDetail.status)
        assertEquals(HttpStatusCode.NotFound, realConfirm.status)
        assertEquals(AppointmentStatus.Confirmed, json.decodeFromString<ClinicAppointment>(fictitiousConfirm.bodyAsText()).status)
        assertEquals(HttpStatusCode.Forbidden, passwordChange.status)
        assertEquals(ErrorCode.DEMO_READ_ONLY, error(passwordChange).code)
        assertEquals(ErrorCode.DEMO_READ_ONLY, error(newUser).code)
        assertTrue(team.isNotEmpty() && team.all { it.email.endsWith("@demo.medcall.dev") })
        assertEquals(ErrorCode.DEMO_READ_ONLY, error(webhooks).code)
        assertEquals(ErrorCode.DEMO_READ_ONLY, error(export).code)
        assertEquals(HttpStatusCode.OK, kpis.status)
        assertTrue(sneaky.status != HttpStatusCode.OK, "a dot segment must not reach the webhooks")
        assertEquals(HttpStatusCode.OK, logout.status)
    }

    // --- helpers ---

    private fun staffTest(extra: ApplicationConfig? = null, block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        environment {
            val base = ApplicationConfig("application.yaml")
            config = if (extra == null) base else base.mergeWith(extra)
        }
        block()
    }

    private inline fun <reified T> io.ktor.client.request.HttpRequestBuilder.jsonBody(value: T) {
        contentType(ContentType.Application.Json)
        setBody(json.encodeToString(value))
    }

    private suspend fun error(response: HttpResponse): ApiError = json.decodeFromString(response.bodyAsText())

    private suspend fun ApplicationTestBuilder.signIn(email: String, password: String): String {
        val response = client.post("/api/v1/staff/auth/login") { jsonBody(StaffSignInRequest(email, SecretString(password))) }
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        return json.decodeFromString<StaffAccount>(response.bodyAsText()).sessionToken.value
    }

    private suspend fun ApplicationTestBuilder.newClinic(medcall: String): ManagedClinic {
        val response = client.post("/api/v1/admin/clinics") {
            bearerAuth(medcall)
            jsonBody(SaveClinicRequest("Clínica Teste ${System.nanoTime()}", "Recife", "America/Recife"))
        }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        return json.decodeFromString(response.bodyAsText())
    }

    private suspend fun ApplicationTestBuilder.createUser(
        token: String,
        path: String,
        role: StaffRole,
        email: String = "staff.${System.nanoTime()}@clinica.test",
    ): Pair<StaffUser, SecretString> {
        val response = client.post(path) {
            bearerAuth(token)
            jsonBody(CreateStaffUserRequest("Pessoa ${role.name}", email, role))
        }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val created = json.decodeFromString<StaffUserWithPassword>(response.bodyAsText())
        return created.user to created.temporaryPassword
    }

    /** A clinic account that already changed its temporary password. */
    private suspend fun ApplicationTestBuilder.activeUser(
        medcall: String,
        clinic: ManagedClinic,
        role: StaffRole,
        email: String = "staff.${System.nanoTime()}@clinica.test",
    ): String {
        val (user, temporary) = createUser(medcall, "/api/v1/admin/clinics/${clinic.id}/users", role, email)
        val token = signIn(user.email, temporary.value)
        client.post("/api/v1/staff/auth/password") {
            bearerAuth(token)
            jsonBody(ChangeStaffPasswordRequest(temporary, SecretString("senha-definitiva")))
        }
        return token
    }

    private suspend fun ApplicationTestBuilder.registerPatient(
        name: String = "Paciente do Portal",
        phone: String = "(81) 99999-0000",
        email: String = "portal.${System.nanoTime()}@email.com",
    ): AuthenticatedAccount {
        val response = client.post("/api/v1/auth/register") {
            jsonBody(
                RegisterAccountRequest(
                    fullName = name,
                    socialName = "",
                    email = email,
                    password = SecretString("segredo"),
                    primaryPhone = Phone.parse(phone),
                    primaryPhoneWhatsapp = false,
                    secondaryPhone = Phone.parse(""),
                    secondaryPhoneWhatsapp = false,
                    emergencyContactName = "",
                    emergencyContactPhone = Phone.parse(""),
                    acceptedPrivacyPolicy = true,
                    acceptedTreatment = true,
                    wantsNotifications = false,
                ),
            )
        }
        return json.decodeFromString(response.bodyAsText())
    }

    /** Books the [index]-th open time of the first open day for [specialtyName]. */
    private suspend fun ApplicationTestBuilder.book(
        patient: AuthenticatedAccount,
        specialtyName: String,
        index: Int,
        preTriageId: Int? = null,
    ): Appointment {
        val token = patient.sessionToken.value
        val specialty = json.decodeFromString<List<Specialty>>(client.get("/api/v1/specialties") { bearerAuth(token) }.bodyAsText())
            .first { it.name == specialtyName }
        val day = json.decodeFromString<List<ClinicAvailability>>(
            client.get("/api/v1/availability?specialtyId=${specialty.id}") { bearerAuth(token) }.bodyAsText(),
        ).first().days.first { it.times.size > index }
        val response = client.post("/api/v1/appointments") {
            bearerAuth(token)
            jsonBody(
                CreateAppointmentRequest(
                    specialty.id, null, date = day.date, time = day.times[index], reason = "Teste", notes = "", preTriageId = preTriageId,
                ),
            )
        }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        return json.decodeFromString(response.bodyAsText())
    }

    private companion object {
        // Set for the test task in server/build.gradle.kts.
        const val ADMIN_EMAIL = "admin@medcall.test"
        const val ADMIN_PASSWORD = "medcall-test-admin"

        val JEV_ANSWER = """
            {"model":"typesafe/jev-1.14","answers":[
            {"type":"choice","name":"especialidade","choice":"Cardiologia","confidence":0.92,
             "probabilities":[{"value":"Cardiologia","probability":0.92},{"value":"Clínica Geral","probability":0.08}]},
            {"type":"choice","name":"risco","choice":"orange","confidence":0.81,
             "probabilities":[{"value":"red","probability":0.1},{"value":"orange","probability":0.81},{"value":"yellow","probability":0.09}]}]}
        """.trimIndent()
    }
}
