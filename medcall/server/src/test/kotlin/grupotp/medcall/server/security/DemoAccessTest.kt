package grupotp.medcall.server.security

import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DemoAccessTest {
    @Test
    fun demoEmailsAreRecognized() {
        assertTrue(isDemoEmail("admin.boavista@demo.medcall.dev"))
        assertTrue(isDemoEmail(" MedCall@Demo.MedCall.dev "))
        assertFalse(isDemoEmail("admin@medcall.dev"))
        assertFalse(isDemoEmail("pessoa@demo.medcall.dev.evil.com"))
        assertFalse(isDemoEmail("demo.medcall.dev@gmail.com"))
    }

    @Test
    fun demoAccountsReadThePanelsAndUseTheAgenda() {
        assertTrue(demoMayCall(HttpMethod.Get, "/api/v1/admin/kpis"))
        assertTrue(demoMayCall(HttpMethod.Get, "/api/v1/admin/clinics"))
        assertTrue(demoMayCall(HttpMethod.Get, "/api/v1/clinic/appointments?from=2026-12-01"))
        assertTrue(demoMayCall(HttpMethod.Post, "/api/v1/clinic/appointments/12/confirm"))
        assertTrue(demoMayCall(HttpMethod.Post, "/api/v1/clinic/appointments/12/attendance/undo"))
        assertTrue(demoMayCall(HttpMethod.Post, "/api/v1/clinic/appointments/12/risk-review"))
        assertTrue(demoMayCall(HttpMethod.Post, "/api/v1/staff/auth/logout"))
    }

    @Test
    fun demoAccountsChangeNoAccountClinicOrIntegration() {
        val refused = listOf(
            HttpMethod.Post to "/api/v1/staff/auth/password",
            HttpMethod.Post to "/api/v1/clinic/users",
            HttpMethod.Put to "/api/v1/clinic/users/3",
            HttpMethod.Post to "/api/v1/clinic/users/3/reset-password",
            HttpMethod.Post to "/api/v1/admin/clinics",
            HttpMethod.Put to "/api/v1/admin/clinics/1",
            HttpMethod.Post to "/api/v1/admin/clinics/1/status",
            HttpMethod.Post to "/api/v1/admin/clinics/1/users",
            HttpMethod.Post to "/api/v1/admin/users/3/reset-password",
            HttpMethod.Post to "/api/v1/admin/users/3/active",
            HttpMethod.Post to "/api/v1/admin/specialties",
            HttpMethod.Post to "/api/v1/admin/professionals",
            HttpMethod.Put to "/api/v1/admin/professionals/2",
            HttpMethod.Post to "/api/v1/clinic/appointments/12/confirm/../../users",
            HttpMethod.Delete to "/api/v1/clinic/appointments/12",
        )
        refused.forEach { (method, path) -> assertFalse(demoMayCall(method, path), "$method $path") }
    }

    @Test
    fun integrationsAndTheExportStayHiddenFromTheDemo() {
        listOf(
            "/api/v1/clinic/webhooks",
            "/api/v1/clinic/webhook-deliveries",
            "/api/v1/clinic/api-keys",
            "/api/v1/admin/webhooks/",
            "/api/v1/admin/webhook-deliveries?webhookId=1",
            "/api/v1/clinic/export/appointments.csv",
        ).forEach { assertFalse(demoMayCall(HttpMethod.Get, it), it) }
        assertFalse(demoMayCall(HttpMethod.Post, "/api/v1/clinic/webhooks/1/test"))
    }

    @Test
    fun pathTricksAreRefused() {
        listOf(
            "/api/v1/clinic/appointments/../webhooks",
            "/api/v1/clinic/./webhooks",
            "/api/v1/clinic//webhooks",
            "/api/v1/clinic/%77ebhooks",
            "/api/v1/clinic/appointments/%2e%2e/api-keys",
        ).forEach { assertFalse(demoMayCall(HttpMethod.Get, it), it) }
    }
}
