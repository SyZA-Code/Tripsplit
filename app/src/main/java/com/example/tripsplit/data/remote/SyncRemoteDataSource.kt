package com.example.tripsplit.data.remote

import com.example.tripsplit.sync.ChangesResponse
import com.example.tripsplit.sync.PushRequest
import com.example.tripsplit.sync.PushResponse
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Why a network call failed, in terms the sync layer can act on. */
sealed class NetworkError(message: String, cause: Throwable?) : Exception(message, cause) {
    /** No connection, DNS failure, timeout… expected on a trip; just try again later. */
    class Offline(cause: Throwable) : NetworkError("Network unavailable", cause)

    /** The server answered with an error status. */
    class Http(val code: Int, cause: Throwable) : NetworkError("HTTP $code", cause)

    /** The trip doesn't exist on the server (yet). */
    class NotFound(cause: Throwable) : NetworkError("Not found on server", cause)
}

/**
 * Thin wrapper over [TripSplitApi] that never throws for expected network failures: every
 * call returns a [Result] whose failure is a [NetworkError]. Coroutine cancellation still
 * propagates normally.
 */
@Singleton
class SyncRemoteDataSource @Inject constructor(private val api: TripSplitApi) {

    suspend fun isReachable(): Boolean = call { api.health() }.isSuccess

    suspend fun push(request: PushRequest): Result<PushResponse> = call { api.push(request) }

    suspend fun changes(tripId: String, since: Long): Result<ChangesResponse> = call { api.changes(tripId, since) }

    private inline fun <T> call(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        Result.failure(if (e.code() == 404) NetworkError.NotFound(e) else NetworkError.Http(e.code(), e))
    } catch (e: IOException) {
        Result.failure(NetworkError.Offline(e))
    }
}
