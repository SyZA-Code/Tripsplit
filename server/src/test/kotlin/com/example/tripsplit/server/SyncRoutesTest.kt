package com.example.tripsplit.server

import com.example.tripsplit.server.db.Database
import com.example.tripsplit.sync.ChangesResponse
import com.example.tripsplit.sync.ExpenseDto
import com.example.tripsplit.sync.MemberDto
import com.example.tripsplit.sync.PushRequest
import com.example.tripsplit.sync.PushResponse
import com.example.tripsplit.sync.ShareDto
import com.example.tripsplit.sync.TripDto
import com.google.common.truth.Truth.assertThat
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.junit.Test
import java.util.UUID

/** End-to-end through HTTP + JSON + H2 (in memory): push from one device, pull from another. */
class SyncRoutesTest {

    private fun ApplicationTestBuilder.setUp() = run {
        val db = Database("jdbc:h2:mem:${UUID.randomUUID()};DB_CLOSE_DELAY=-1")
        application { module(db) }
        createClient { install(ContentNegotiation) { json(SyncJson) } }
    }

    private val trip = TripDto("t1", "Lisbon", "USD", listOf("EUR"), createdAt = 1, updatedAt = 1)
    private val alex = MemberDto("a", "t1", "Alex", "USD", updatedAt = 1)
    private val sam = MemberDto("s", "t1", "Sam", "USD", updatedAt = 1)
    private val dinner = ExpenseDto(
        id = "e1", tripId = "t1", description = "Dinner", amountMinor = 4000, currency = "EUR",
        paidByMemberId = "a", splitType = "EQUAL", shares = listOf(ShareDto("a", 1), ShareDto("s", 1)),
        lockedRate = "1.0869565217391304", lockedRateTo = "USD", lockedRateAsOf = 1,
        occurredAt = 1, createdAt = 1, updatedAt = 1,
    )

    @Test
    fun `push then pull returns the trip, and later pulls only return newer changes`() = testApplication {
        val client = setUp()

        val push = client.post("/api/sync/push") {
            contentType(ContentType.Application.Json)
            setBody(PushRequest("device-A", listOf(trip), listOf(alex, sam), listOf(dinner)))
        }.body<PushResponse>()
        assertThat(push.accepted).containsExactly("t1", "a", "s", "e1")
        assertThat(push.rejected).isEmpty()

        val full = client.get("/api/trips/t1/changes?since=0").body<ChangesResponse>()
        assertThat(full.members.map { it.name }).containsExactly("Alex", "Sam")
        assertThat(full.expenses.single().lockedRate).isEqualTo("1.0869565217391304")

        // Nothing new since the cursor.
        val empty = client.get("/api/trips/t1/changes?since=${full.cursor}").body<ChangesResponse>()
        assertThat(empty.expenses).isEmpty()

        // Device B deletes the expense (newer updatedAt) -> only the tombstone comes back.
        client.post("/api/sync/push") {
            contentType(ContentType.Application.Json)
            setBody(PushRequest("device-B", expenses = listOf(dinner.copy(isDeleted = true, updatedAt = 2))))
        }
        val delta = client.get("/api/trips/t1/changes?since=${full.cursor}").body<ChangesResponse>()
        assertThat(delta.expenses.single().isDeleted).isTrue()
        assertThat(delta.members).isEmpty()
    }

    @Test
    fun `older edits lose (last write wins) and orphans are rejected`() = testApplication {
        val client = setUp()
        client.post("/api/sync/push") {
            contentType(ContentType.Application.Json)
            setBody(PushRequest("A", listOf(trip.copy(name = "New name", updatedAt = 5))))
        }
        val result = client.post("/api/sync/push") {
            contentType(ContentType.Application.Json)
            setBody(
                PushRequest(
                    "B",
                    trips = listOf(trip.copy(name = "Old name", updatedAt = 3)),
                    members = listOf(alex.copy(id = "x", tripId = "missing")),
                ),
            )
        }.body<PushResponse>()
        assertThat(result.stale).containsExactly("t1")
        assertThat(result.rejected.single().id).isEqualTo("x")

        val changes = client.get("/api/trips/t1/changes").body<ChangesResponse>()
        assertThat(changes.trips.single().name).isEqualTo("New name")
        assertThat(client.get("/api/trips/nope/changes").status).isEqualTo(HttpStatusCode.NotFound)
    }
}
