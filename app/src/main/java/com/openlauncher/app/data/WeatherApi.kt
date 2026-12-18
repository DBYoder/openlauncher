package com.openlauncher.app.data

import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

data class OpenMeteoResponse(
    @SerializedName("current_weather") val currentWeather: CurrentWeather?,
    @SerializedName("hourly") val hourly: HourlyForecast? = null,
)

/** Parallel arrays, one entry per hour; any value can be null where the model has no data. */
data class HourlyForecast(
    @SerializedName("time")           val time: List<Long>?,
    @SerializedName("temperature_2m") val temperature: List<Double?>?,
    @SerializedName("weather_code")   val weatherCode: List<Int?>?,
    @SerializedName("wind_speed_10m") val windSpeed: List<Double?>?,
    @SerializedName("is_day")         val isDay: List<Int?>?,
)

data class CurrentWeather(
    @SerializedName("temperature")  val temperature: Double,
    @SerializedName("windspeed")    val windspeed: Double,
    @SerializedName("weathercode")  val weathercode: Int,
    @SerializedName("is_day")       val isDay: Int
)

interface WeatherApiService {
    @GET("v1/forecast")
    suspend fun getForecast(
        @Query("latitude")         latitude: Double,
        @Query("longitude")        longitude: Double,
        @Query("current_weather")  currentWeather: Boolean = true,
        @Query("temperature_unit") temperatureUnit: String = "celsius",
        @Query("windspeed_unit")   windspeedUnit: String = "kmh",
        // The next 7 days hour by hour, kept for when the head unit is offline (see WeatherForecast)
        @Query("hourly")           hourly: String = "temperature_2m,weather_code,wind_speed_10m,is_day",
        @Query("forecast_days")    forecastDays: Int = 7,
        @Query("timeformat")       timeFormat: String = "unixtime"
    ): OpenMeteoResponse
}

object WeatherApi {
    private val client = OkHttpClient.Builder().build()

    val service: WeatherApiService = Retrofit.Builder()
        .baseUrl("https://api.open-meteo.com/")
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(WeatherApiService::class.java)
}
