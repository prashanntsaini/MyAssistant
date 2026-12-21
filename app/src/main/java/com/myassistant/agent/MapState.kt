package com.myassistant.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One place on the map: a restaurant, a school, a pharmacy and so on. */
data class MapPin(
    val name: String,
    val lat: Double,
    val lon: Double,
    val kind: String,
    val distanceM: Int,
    val detail: String
)

/** What the Map tab shows. [stamp] changes every time new results arrive, so the map knows to recentre. */
data class MapSnapshot(
    val centerLat: Double = 0.0,
    val centerLon: Double = 0.0,
    val centerLabel: String = "",
    val kind: String = "",
    val pins: List<MapPin> = emptyList(),
    val stamp: Int = 0
)

/**
 * The bridge between the brain and the map. When the AI (or a voice command) finds nearby places, they are
 * published here and the Map tab draws them. [openRequests] goes up when the brain wants the Map tab in front.
 */
object MapState {
    private val _view = MutableStateFlow(MapSnapshot())
    val view: StateFlow<MapSnapshot> = _view.asStateFlow()

    private val _openRequests = MutableStateFlow(0)
    val openRequests: StateFlow<Int> = _openRequests.asStateFlow()

    fun publish(lat: Double, lon: Double, label: String, kind: String, pins: List<MapPin>) {
        _view.value = MapSnapshot(lat, lon, label, kind, pins, _view.value.stamp + 1)
    }

    fun requestOpen() {
        _openRequests.value = _openRequests.value + 1
    }
}
