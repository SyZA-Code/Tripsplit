package com.example.tripsplit.server.db

import com.example.tripsplit.sync.ChangesResponse
import com.example.tripsplit.sync.ExpenseDto
import com.example.tripsplit.sync.MemberDto
import com.example.tripsplit.sync.PushRequest
import com.example.tripsplit.sync.PushResponse
import com.example.tripsplit.sync.RejectedRecord
import com.example.tripsplit.sync.SettlementDto
import com.example.tripsplit.sync.ShareDto
import com.example.tripsplit.sync.SplitTypes
import com.example.tripsplit.sync.TripDto
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import java.sql.Connection
import java.sql.ResultSet

/**
 * Stores synced records and serves per-trip change feeds.
 *
 * Writes are serialized (single lock) so the server-wide `version` counter increases without
 * gaps or races — simple and correct for one server instance. Scale-out would move this to a
 * database sequence.
 */
class SyncStore(private val db: Database, private val json: Json) {

    private val writeLock = Any()
    private val sharesSerializer = ListSerializer(ShareDto.serializer())

    // region Push

    fun push(request: PushRequest): PushResponse = synchronized(writeLock) {
        db.transaction { conn ->
            val result = PushCollector(conn, currentVersion(conn))

            // Parents before children so references can be validated within one batch.
            request.trips.forEach { trip ->
                result.apply(trip.id, validateTrip(trip)) { version ->
                    upsertIfNewer(
                        conn, "trips", trip.id, trip.updatedAt, version,
                        "id" to trip.id,
                        "name" to trip.name,
                        "base_currency" to trip.baseCurrency,
                        "planned_currencies" to trip.plannedCurrencies.joinToString(","),
                        "created_at" to trip.createdAt,
                        "updated_at" to trip.updatedAt,
                        "is_deleted" to trip.isDeleted,
                    )
                }
            }
            request.members.forEach { member ->
                result.apply(member.id, validateMember(conn, member)) { version ->
                    upsertIfNewer(
                        conn, "members", member.id, member.updatedAt, version,
                        "id" to member.id,
                        "trip_id" to member.tripId,
                        "name" to member.name,
                        "home_currency" to member.homeCurrency,
                        "updated_at" to member.updatedAt,
                        "is_deleted" to member.isDeleted,
                    )
                }
            }
            request.expenses.forEach { expense ->
                result.apply(expense.id, validateExpense(conn, expense)) { version ->
                    upsertIfNewer(
                        conn, "expenses", expense.id, expense.updatedAt, version,
                        "id" to expense.id,
                        "trip_id" to expense.tripId,
                        "description" to expense.description,
                        "amount_minor" to expense.amountMinor,
                        "currency" to expense.currency,
                        "paid_by_member_id" to expense.paidByMemberId,
                        "split_type" to expense.splitType,
                        "shares_json" to json.encodeToString(sharesSerializer, expense.shares),
                        "locked_rate" to expense.lockedRate,
                        "locked_rate_to" to expense.lockedRateTo,
                        "locked_rate_as_of" to expense.lockedRateAsOf,
                        "occurred_at" to expense.occurredAt,
                        "created_at" to expense.createdAt,
                        "updated_at" to expense.updatedAt,
                        "is_deleted" to expense.isDeleted,
                    )
                }
            }
            request.settlements.forEach { s ->
                result.apply(s.id, validateSettlement(conn, s)) { version ->
                    upsertIfNewer(
                        conn, "settlements", s.id, s.updatedAt, version,
                        "id" to s.id,
                        "trip_id" to s.tripId,
                        "from_member_id" to s.fromMemberId,
                        "to_member_id" to s.toMemberId,
                        "amount_minor" to s.amountMinor,
                        "currency" to s.currency,
                        "settled_at" to s.settledAt,
                        "updated_at" to s.updatedAt,
                        "is_deleted" to s.isDeleted,
                    )
                }
            }

            conn.prepareStatement("UPDATE sync_meta SET last_version = ? WHERE id = 1").use {
                it.setLong(1, result.version)
                it.executeUpdate()
            }
            PushResponse(result.accepted, result.stale, result.rejected)
        }
    }

    /** Tracks the running version counter and per-record outcome during one push. */
    private class PushCollector(val conn: Connection, var version: Long) {
        val accepted = mutableListOf<String>()
        val stale = mutableListOf<String>()
        val rejected = mutableListOf<RejectedRecord>()

        /** [write] receives the version to stamp and returns true if the row was stored. */
        fun apply(id: String, rejection: String?, write: (Long) -> Boolean) {
            if (rejection != null) {
                rejected += RejectedRecord(id, rejection)
                return
            }
            if (write(version + 1)) {
                version += 1
                accepted += id
            } else {
                stale += id
            }
        }
    }

    /**
     * Last-write-wins upsert: stores the row only if it's new or its client `updatedAt` is
     * newer than the stored one. The first column must be `id`.
     */
    private fun upsertIfNewer(
        conn: Connection,
        table: String,
        id: String,
        updatedAt: Long,
        version: Long,
        vararg columns: Pair<String, Any>,
    ): Boolean {
        val existingUpdatedAt = conn.prepareStatement("SELECT updated_at FROM $table WHERE id = ?").use { ps ->
            ps.setString(1, id)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else null }
        }
        if (existingUpdatedAt != null && existingUpdatedAt >= updatedAt) return false

        val (sql, values) = if (existingUpdatedAt == null) {
            val names = columns.map { it.first } + "version"
            "INSERT INTO $table (${names.joinToString()}) VALUES (${names.joinToString { "?" }})" to
                columns.map { it.second } + version
        } else {
            val assignments = columns.drop(1).map { "${it.first} = ?" } + "version = ?"
            "UPDATE $table SET ${assignments.joinToString()} WHERE id = ?" to
                columns.drop(1).map { it.second } + version + id
        }
        conn.prepareStatement(sql).use { ps ->
            values.forEachIndexed { i, v -> ps.setObject(i + 1, v) }
            ps.executeUpdate()
        }
        return true
    }

    // endregion

    // region Validation (returns a rejection reason, or null when valid)

    private fun validateTrip(t: TripDto): String? = when {
        t.name.isBlank() -> "Trip name is blank"
        !isCurrency(t.baseCurrency) -> "Invalid base currency '${t.baseCurrency}'"
        t.plannedCurrencies.any { !isCurrency(it) } -> "Invalid planned currency"
        else -> null
    }

    private fun validateMember(conn: Connection, m: MemberDto): String? = when {
        !exists(conn, "trips", m.tripId) -> "Unknown trip ${m.tripId}"
        m.name.isBlank() -> "Member name is blank"
        !isCurrency(m.homeCurrency) -> "Invalid home currency '${m.homeCurrency}'"
        else -> null
    }

    private fun validateExpense(conn: Connection, e: ExpenseDto): String? = when {
        !exists(conn, "trips", e.tripId) -> "Unknown trip ${e.tripId}"
        !memberInTrip(conn, e.paidByMemberId, e.tripId) -> "Payer ${e.paidByMemberId} is not on this trip"
        e.amountMinor <= 0 -> "Amount must be positive"
        !isCurrency(e.currency) || !isCurrency(e.lockedRateTo) -> "Invalid currency"
        e.splitType !in SplitTypes.ALL -> "Unknown split type '${e.splitType}'"
        e.shares.isEmpty() -> "Expense has no participants"
        e.lockedRate.toBigDecimalOrNull()?.let { it.signum() > 0 } != true -> "Invalid locked rate"
        else -> null
    }

    private fun validateSettlement(conn: Connection, s: SettlementDto): String? = when {
        !exists(conn, "trips", s.tripId) -> "Unknown trip ${s.tripId}"
        s.fromMemberId == s.toMemberId -> "Cannot settle with yourself"
        s.amountMinor <= 0 -> "Amount must be positive"
        !isCurrency(s.currency) -> "Invalid currency"
        else -> null
    }

    private fun isCurrency(code: String) = code.length == 3 && code.all { it in 'A'..'Z' }

    private fun exists(conn: Connection, table: String, id: String): Boolean =
        conn.prepareStatement("SELECT 1 FROM $table WHERE id = ?").use { ps ->
            ps.setString(1, id)
            ps.executeQuery().use { it.next() }
        }

    private fun memberInTrip(conn: Connection, memberId: String, tripId: String): Boolean =
        conn.prepareStatement("SELECT 1 FROM members WHERE id = ? AND trip_id = ?").use { ps ->
            ps.setString(1, memberId)
            ps.setString(2, tripId)
            ps.executeQuery().use { it.next() }
        }

    // endregion

    // region Pull

    /** Returns null if the trip is unknown. */
    fun changes(tripId: String, since: Long): ChangesResponse? = db.transaction { conn ->
        // Read the cursor *before* the rows: anything committed later has a higher version and
        // will be picked up next time, so nothing can slip through the gap.
        val cursor = currentVersion(conn)
        if (!exists(conn, "trips", tripId)) return@transaction null

        ChangesResponse(
            tripId = tripId,
            cursor = cursor,
            trips = query(conn, "SELECT * FROM trips WHERE id = ? AND version > ?", tripId, since) { it.toTrip() },
            members = query(conn, CHANGES_SQL.format("members"), tripId, since) { it.toMember() },
            expenses = query(conn, CHANGES_SQL.format("expenses"), tripId, since) { it.toExpense() },
            settlements = query(conn, CHANGES_SQL.format("settlements"), tripId, since) { it.toSettlement() },
        )
    }

    private fun <T> query(conn: Connection, sql: String, tripId: String, since: Long, map: (ResultSet) -> T): List<T> =
        conn.prepareStatement(sql).use { ps ->
            ps.setString(1, tripId)
            ps.setLong(2, since)
            ps.executeQuery().use { rs ->
                buildList { while (rs.next()) add(map(rs)) }
            }
        }

    private fun currentVersion(conn: Connection): Long =
        conn.createStatement().use { st ->
            st.executeQuery("SELECT last_version FROM sync_meta WHERE id = 1").use { rs ->
                check(rs.next()) { "sync_meta not initialised" }
                rs.getLong(1)
            }
        }

    private fun ResultSet.toTrip() = TripDto(
        id = getString("id"),
        name = getString("name"),
        baseCurrency = getString("base_currency"),
        plannedCurrencies = getString("planned_currencies").split(',').filter { it.isNotBlank() },
        createdAt = getLong("created_at"),
        updatedAt = getLong("updated_at"),
        isDeleted = getBoolean("is_deleted"),
    )

    private fun ResultSet.toMember() = MemberDto(
        id = getString("id"),
        tripId = getString("trip_id"),
        name = getString("name"),
        homeCurrency = getString("home_currency"),
        updatedAt = getLong("updated_at"),
        isDeleted = getBoolean("is_deleted"),
    )

    private fun ResultSet.toExpense() = ExpenseDto(
        id = getString("id"),
        tripId = getString("trip_id"),
        description = getString("description"),
        amountMinor = getLong("amount_minor"),
        currency = getString("currency"),
        paidByMemberId = getString("paid_by_member_id"),
        splitType = getString("split_type"),
        shares = json.decodeFromString(sharesSerializer, getString("shares_json")),
        lockedRate = BigDecimal(getString("locked_rate")).toPlainString(),
        lockedRateTo = getString("locked_rate_to"),
        lockedRateAsOf = getLong("locked_rate_as_of"),
        occurredAt = getLong("occurred_at"),
        createdAt = getLong("created_at"),
        updatedAt = getLong("updated_at"),
        isDeleted = getBoolean("is_deleted"),
    )

    private fun ResultSet.toSettlement() = SettlementDto(
        id = getString("id"),
        tripId = getString("trip_id"),
        fromMemberId = getString("from_member_id"),
        toMemberId = getString("to_member_id"),
        amountMinor = getLong("amount_minor"),
        currency = getString("currency"),
        settledAt = getLong("settled_at"),
        updatedAt = getLong("updated_at"),
        isDeleted = getBoolean("is_deleted"),
    )

    // endregion

    private companion object {
        const val CHANGES_SQL = "SELECT * FROM %s WHERE trip_id = ? AND version > ? ORDER BY version"
    }
}
