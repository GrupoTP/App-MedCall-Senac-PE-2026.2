package grupotp.medcall.server.plugin

import grupotp.medcall.common.api.ErrorCode
import grupotp.medcall.common.staff.StaffRole
import grupotp.medcall.server.controller.respondError
import grupotp.medcall.server.security.StaffPrincipal
import grupotp.medcall.server.security.demoMayCall
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.install
import io.ktor.server.auth.AuthenticationChecked
import io.ktor.server.auth.principal
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.routing.route

/** Roles a [staffRoute] answers. */
class StaffRolesConfig {
    var roles: Set<StaffRole> = emptySet()
    var allowTemporaryPassword: Boolean = false
}


/**
 * Refuses, after authentication, a staff member whose role is not allowed (403 FORBIDDEN), who
 * still has a temporary password (403 PASSWORD_CHANGE_REQUIRED), or a demo account outside what
 * the public demonstration may do (403 DEMO_READ_ONLY).
 */
private val StaffRoles = createRouteScopedPlugin("StaffRoles", ::StaffRolesConfig) {
    val roles = pluginConfig.roles
    val allowTemporaryPassword = pluginConfig.allowTemporaryPassword
    on(AuthenticationChecked) { call ->
        val principal = call.principal<StaffPrincipal>() ?: return@on
        when {
            principal.role !in roles -> call.respondError(HttpStatusCode.Forbidden, ErrorCode.FORBIDDEN)
            principal.mustChangePassword && !allowTemporaryPassword ->
                call.respondError(HttpStatusCode.Forbidden, ErrorCode.PASSWORD_CHANGE_REQUIRED)
            // A demo account still on a temporary password may set its first one; after that, no change.
            principal.demo && !(principal.mustChangePassword && call.request.path() == "/api/v1/staff/auth/password") &&
                !demoMayCall(call.request.httpMethod, call.request.path()) ->
                call.respondError(HttpStatusCode.Forbidden, ErrorCode.DEMO_READ_ONLY)
        }
    }
}


/**
 * Route at [path] for signed-in staff with one of [roles]. Anyone else gets 401 (no staff session)
 * or 403 (another role). Clinic routes read the clinic from the principal, never from the request,
 * so one clinic can never name another's data.
 */
fun Route.staffRoute(
    path: String,
    roles: Set<StaffRole>,
    allowTemporaryPassword: Boolean = false,
    build: Route.() -> Unit,
) {
    authenticate(STAFF_AUTH) {
        route(path) {
            // A child per set of roles: the same path can hold routes for different roles, and
            // Ktor merges equal routes, which would install the check twice on one of them.
            val limited = createChild(RolesSelector(roles, allowTemporaryPassword))
            limited.install(StaffRoles) {
                this.roles = roles
                this.allowTemporaryPassword = allowTemporaryPassword
            }
            limited.build()
        }
    }
}

