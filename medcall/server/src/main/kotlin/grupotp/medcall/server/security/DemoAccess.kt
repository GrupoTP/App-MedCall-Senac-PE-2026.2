package grupotp.medcall.server.security

import io.ktor.http.HttpMethod

/**
 * The public demonstration. The README publishes the password of the staff accounts that end in
 * [DEMO_EMAIL_DOMAIN], so anyone can sign in with them. Such an account:
 *
 * - can look at every screen of its panel;
 * - can act on the agenda (confirm, decline, reschedule, attendance, risk review), but only on
 *   appointments of fictitious patients, whose email also ends in [DEMO_EMAIL_DOMAIN];
 * - never sees a real patient, a real staff member, or anyone's integration data;
 * - cannot change any password, account, clinic, professional, specialty or integration, so a
 *   visitor cannot lock the next one out or make the server call an address of their choice.
 */
const val DEMO_EMAIL_DOMAIN = "@demo.medcall.dev"

fun isDemoEmail(email: String): Boolean = email.trim().lowercase().endsWith(DEMO_EMAIL_DOMAIN)

private val readMethods = setOf(HttpMethod.Get, HttpMethod.Head)

/** Integration screens: webhook URLs, delivery payloads and API keys stay hidden from the demo. */
private val hiddenFromDemo = Regex("^/api/v1/(clinic|admin)/(webhooks|webhook-deliveries|api-keys)(/.*)?$")

/** Holds names and phones of every patient of the period. */
private val demoExportPath = Regex("^/api/v1/clinic/export/.*$")

/** The only changes a demo account can make. */
private val demoWrites = listOf(
    Regex("^/api/v1/staff/auth/logout$"),
    Regex("^/api/v1/clinic/appointments/\\d+/(confirm|decline|reschedule|attendance|attendance/undo|risk-review)$"),
)

/** Whether a demo account may call [method] on [path]. */
fun demoMayCall(method: HttpMethod, path: String): Boolean {
    val raw = path.substringBefore('?')
    // Dot segments, empty segments or escapes could reach another route after the check.
    if ("%" in raw || "//" in raw || raw.split('/').any { it == "." || it == ".." }) return false
    val clean = raw.trimEnd('/').ifEmpty { "/" }
    if (hiddenFromDemo.matches(clean) || demoExportPath.matches(clean)) return false
    if (method in readMethods) return true
    return method == HttpMethod.Post && demoWrites.any { it.matches(clean) }
}
