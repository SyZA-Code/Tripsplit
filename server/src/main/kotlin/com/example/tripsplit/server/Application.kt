package com.example.tripsplit.server

import com.example.tripsplit.server.db.Database
import com.example.tripsplit.server.db.SyncStore
import com.example.tripsplit.sync.ErrorResponse
import com.example.tripsplit.sync.HealthResponse
import com.example.tripsplit.sync.PushRequest
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("TripSplitServer")

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    // AUTO_SERVER lets you open the same file DB from an IDE/console while the server runs.
    val dbUrl = System.getenv("DATABASE_URL") ?: "jdbc:h2:file:./data/tripsplit;AUTO_SERVER=TRUE"
    val database = Database(dbUrl, System.getenv("DATABASE_USER") ?: "sa", System.getenv("DATABASE_PASSWORD") ?: "")

    embeddedServer(Netty, port = port, host = "0.0.0.0") { module(database) }.start(wait = true)
}

val SyncJson = Json {
    ignoreUnknownKeys = true // older/newer clients can add fields without breaking each other
    encodeDefaults = true
}

/** Wires plugins and routes. Takes the [Database] so tests can pass an in-memory one. */
fun Application.module(database: Database) {
    database.migrate()
    val store = SyncStore(database, SyncJson)

    install(ContentNegotiation) { json(SyncJson) }
    install(CallLogging)
    install(StatusPages) {
        exception<BadRequestException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(cause.message ?: "Bad request"))
        }
        exception<Throwable> { call, cause ->
            log.error("Unhandled error", cause)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Internal server error"))
        }
    }

    routing {
        get("/health") {
            call.respond(HealthResponse(status = "ok", serverTime = System.currentTimeMillis()))
        }

        route("/api") {
            /** Upload offline changes. Idempotent: re-sending the same batch is harmless. */
            post("/sync/push") {
                val request = call.receive<PushRequest>()
                val response = store.push(request)
                log.info(
                    "push from {}: {} accepted, {} stale, {} rejected",
                    request.deviceId, response.accepted.size, response.stale.size, response.rejected.size,
                )
                call.respond(response)
            }

            /** Everything in a trip that changed after `since` (0 = full trip snapshot). */
            get("/trips/{tripId}/changes") {
                val tripId = call.parameters["tripId"] ?: throw BadRequestException("Missing trip id")
                val since = call.request.queryParameters["since"]?.let {
                    it.toLongOrNull() ?: throw BadRequestException("'since' must be a number")
                } ?: 0L
                val changes = store.changes(tripId, since)
                if (changes == null) {
                    call.respond(HttpStatusCode.NotFound, ErrorResponse("Trip $tripId not found"))
                } else {
                    call.respond(changes)
                }
            }
        }
    }
}
