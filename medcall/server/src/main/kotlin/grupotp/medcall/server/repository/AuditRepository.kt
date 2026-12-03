package grupotp.medcall.server.repository

import grupotp.medcall.common.admin.AuditEntry
import grupotp.medcall.server.database.table.ApiKeysTable
import grupotp.medcall.server.database.table.AuditLogTable
import grupotp.medcall.server.database.table.StaffUsersTable
import grupotp.medcall.server.security.DEMO_EMAIL_DOMAIN
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.time.Instant

/** Who did what in the portals. */
class AuditRepository(
    private val database: Database,
) {
    fun record(at: Instant, action: String, target: String, clinicId: Int?, staffUserId: Int? = null, apiKeyId: Int? = null) {
        transaction(database) {
            AuditLogTable.insert {
                it[occurredAt] = at
                it[this.action] = action
                it[this.target] = target.take(200)
                it[clinic] = clinicId
                it[staffUser] = staffUserId
                it[apiKey] = apiKeyId
            }
        }
    }

    /**
     * Newest first. With [demoActorsOnly], only what the public demonstration accounts did, so a
     * demo account never reads the names of real staff (see DemoAccess.kt).
     */
    fun list(clinicId: Int?, limit: Int, demoActorsOnly: Boolean = false): List<AuditEntry> = transaction(database) {
        var condition: Op<Boolean>? = clinicId?.let { AuditLogTable.clinic eq it }
        if (demoActorsOnly) {
            val demo = StaffUsersTable.email like "%$DEMO_EMAIL_DOMAIN"
            condition = condition?.let { it and demo } ?: demo
        }
        AuditLogTable
            .join(StaffUsersTable, JoinType.LEFT, AuditLogTable.staffUser, StaffUsersTable.id)
            .join(ApiKeysTable, JoinType.LEFT, AuditLogTable.apiKey, ApiKeysTable.id)
            .selectAll()
            .apply { if (condition != null) where(condition) }
            .orderBy(AuditLogTable.id to SortOrder.DESC)
            .limit(limit)
            .map {
                AuditEntry(
                    occurredAt = it[AuditLogTable.occurredAt],
                    actorName = it.getOrNull(StaffUsersTable.fullName)
                        ?: it.getOrNull(ApiKeysTable.name)?.let { name -> "Chave de API \"$name\"" }
                        ?: "Sistema",
                    action = it[AuditLogTable.action],
                    target = it[AuditLogTable.target],
                    clinicId = it[AuditLogTable.clinic]?.value,
                )
            }
    }
}

