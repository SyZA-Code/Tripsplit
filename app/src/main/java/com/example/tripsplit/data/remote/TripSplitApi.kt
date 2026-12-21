package com.example.tripsplit.data.remote

import com.example.tripsplit.sync.ChangesResponse
import com.example.tripsplit.sync.HealthResponse
import com.example.tripsplit.sync.PushRequest
import com.example.tripsplit.sync.PushResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** Retrofit definition of the TripSplit backend (see :server). DTOs come from :sync-api. */
interface TripSplitApi {

    @GET("health")
    suspend fun health(): HealthResponse

    @POST("api/sync/push")
    suspend fun push(@Body request: PushRequest): PushResponse

    @GET("api/trips/{tripId}/changes")
    suspend fun changes(@Path("tripId") tripId: String, @Query("since") since: Long): ChangesResponse
}
