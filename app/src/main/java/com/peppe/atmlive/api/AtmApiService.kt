package com.peppe.atmlive.api

import com.peppe.atmlive.model.NearbyStopsResponse
import com.peppe.atmlive.model.StopDetailsResponse
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface AtmApiService {
    @GET("tpportal/geodata/pois/stops")
    suspend fun getNearbyStops(
        @Query("lat") lat: Double,
        @Query("lng") lng: Double,
        @Query("radius") radius: Int = 650
    ): NearbyStopsResponse

    @GET("tpportal/geodata/pois/stops/{stopCode}")
    suspend fun getStopDetails(
        @Path("stopCode") stopCode: String
    ): StopDetailsResponse

    companion object {
        fun create(): AtmApiService {
            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request().newBuilder()
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 15; Pixel 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
                        .header("Accept", "application/json, text/javascript, */*; q=0.01")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Referer", "https://giromilano.atm.it/")
                        .build()
                    chain.proceed(request)
                }
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .build()

            return Retrofit.Builder()
                .baseUrl("https://giromilano.atm.it/")
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(AtmApiService::class.java)
        }
    }
}
