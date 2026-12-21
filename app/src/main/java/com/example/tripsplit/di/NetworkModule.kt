package com.example.tripsplit.di

import android.content.Context
import android.content.SharedPreferences
import com.example.tripsplit.BuildConfig
import com.example.tripsplit.data.remote.TripSplitApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true // tolerate fields added by newer servers
        encodeDefaults = true
    }

    @Provides
    @Singleton
    fun provideOkHttp(): OkHttpClient = OkHttpClient.Builder()
        // Short timeouts: on a campsite or ship, failing fast and retrying later beats hanging.
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .apply {
            if (BuildConfig.DEBUG) {
                addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
            }
        }
        .build()

    @Provides
    @Singleton
    fun provideRetrofit(client: OkHttpClient, json: Json): Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides
    @Singleton
    fun provideTripSplitApi(retrofit: Retrofit): TripSplitApi = retrofit.create(TripSplitApi::class.java)

    /** Small key-value store for sync bookkeeping (device ID, last successful sync). */
    @Provides
    @Singleton
    @Named("syncPrefs")
    fun provideSyncPrefs(@ApplicationContext context: Context): SharedPreferences =
        context.getSharedPreferences("sync", Context.MODE_PRIVATE)

    /** Stable per-install ID sent with pushes, so the server can tell devices apart in logs. */
    @Provides
    @Singleton
    @Named("deviceId")
    fun provideDeviceId(@Named("syncPrefs") prefs: SharedPreferences): String {
        return prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }
    }
}
