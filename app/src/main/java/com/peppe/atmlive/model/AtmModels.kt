package com.peppe.atmlive.model

import com.google.gson.annotations.SerializedName

data class NearbyStopsResponse(
    @SerializedName("Stops") val stops: List<AtmStop>?
)

data class AtmStop(
    @SerializedName("Code") val code: String?,
    @SerializedName("CustomerCode") val customerCode: String?,
    @SerializedName("Description") val description: String?,
    @SerializedName("Distance") val distance: Double? = null,
    @SerializedName("Location") val location: StopLocation? = null
)

data class StopLocation(
    @SerializedName("X") val lng: Double?,
    @SerializedName("Y") val lat: Double?
)

data class StopDetailsResponse(
    @SerializedName("Description") val description: String?,
    @SerializedName("Lines") val lines: List<AtmLine>?
)

data class AtmLine(
    @SerializedName("Line") val lineInfo: LineInfo?,
    @SerializedName("WaitMessage") val waitMessage: String?,
    @SerializedName("Direction") val direction: String?
)

data class LineInfo(
    @SerializedName("LineCode") val lineCode: String?,
    @SerializedName("LineDescription") val lineDescription: String?
)

data class WidgetDepartureItem(
    val stopName: String,
    val distanceMeters: Int,
    val lineCode: String,
    val direction: String,
    val waitTime: String,
    val stopCode: String = ""
)
