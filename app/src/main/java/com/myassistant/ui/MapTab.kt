package com.myassistant.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.myassistant.agent.MapPin
import com.myassistant.agent.MapSnapshot
import com.myassistant.agent.MapState
import com.myassistant.agent.Places
import com.myassistant.agent.Web
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File
import kotlin.math.max

/**
 * Mevora 25: the Map tab. An OpenStreetMap map that lives inside the app (no Google key, no account), with the owner's
 * position, the weather there, and pins for whatever the owner (or the brain) searched: restaurants, schools, hospitals...
 * The brain draws on this map too: "paas ke restaurant batao" fills it with pins.
 */
@Composable
fun MapTab(onPermissions: () -> Unit, onAsk: (String) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val web = remember { Web(app) }
    val places = remember { Places(app, web) }
    val scope = rememberCoroutineScope()
    val snapshot by MapState.view.collectAsState()

    var kind by rememberSaveable { mutableStateOf("restaurant") }
    var area by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var weather by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<MapPin?>(null) }

    fun search(id: String) {
        kind = id
        scope.launch {
            busy = true; status = ""; selected = null
            val result = places.nearby(id, area.trim(), 1500, 1)
            busy = false
            status = if (result.ok && !result.message.startsWith("No ")) "" else result.message.lineSequence().firstOrNull().orEmpty()
        }
    }

    // First time here: put the map on the owner.
    LaunchedEffect(Unit) {
        if (MapState.view.value.stamp == 0) {
            val r = places.whereAmI()
            if (!r.ok) status = r.message
        }
    }
    // Weather for wherever the map is centred.
    LaunchedEffect(snapshot.stamp) {
        if (snapshot.stamp > 0) {
            val r = web.weatherAt(snapshot.centerLat, snapshot.centerLon, snapshot.centerLabel.ifEmpty { "here" })
            weather = if (r.ok) r.message.lineSequence().first() else ""
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Map", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        if (weather.isNotEmpty()) Text(weather, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Places.kinds.forEach { k ->
                FilterChip(selected = kind == k.id && snapshot.kind == k.id, onClick = { search(k.id) },
                    label = { Text(k.id.replaceFirstChar { it.uppercase() }) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = area, onValueChange = { area = it }, modifier = Modifier.weight(1f), singleLine = true,
                label = { Text("Another area or city (empty = here)") }
            )
            FilledTonalButton(onClick = { search(kind) }, enabled = !busy) { Text(if (busy) "…" else "Go") }
        }
        if (status.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(status, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                if (status.contains("Location", ignoreCase = true)) TextButton(onClick = onPermissions) { Text("Allow") }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
            OsmMap(snapshot, onSelect = { selected = it }, modifier = Modifier.fillMaxSize())
        }

        val pick = selected
        if (pick != null) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)).padding(12.dp)) {
                Text(pick.name, fontWeight = FontWeight.SemiBold)
                Text(Places.distanceWords(pick.distanceM) + if (pick.detail.isNotBlank()) ", ${pick.detail}" else "", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { openDirections(context, pick) }) { Text("Directions") }
                    TextButton(onClick = { selected = null }) { Text("Close") }
                }
            }
        } else if (snapshot.pins.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().heightIn(max = 150.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                snapshot.pins.take(10).forEachIndexed { i, p ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { selected = p }.padding(vertical = 4.dp, horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${i + 1}. ${p.name}", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Places.distanceWords(p.distanceM), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Button(onClick = {
                onAsk("Mere paas ke ${snapshot.kind} me se best 3 chuno, weather dekhkar batao kaun sa sahi rahega aur kyun.")
            }, modifier = Modifier.fillMaxWidth()) { Text("Ask Mevora to choose") }
        }
    }
}

private fun openDirections(context: android.content.Context, pin: MapPin) {
    val name = Uri.encode(pin.name)
    val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:${pin.lat},${pin.lon}?q=${pin.lat},${pin.lon}($name)")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(geo) }.onFailure {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/?mlat=${pin.lat}&mlon=${pin.lon}#map=17/${pin.lat}/${pin.lon}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** The osmdroid map view, wrapped for Compose. It redraws its pins whenever [snapshot] changes. */
@Composable
private fun OsmMap(snapshot: MapSnapshot, onSelect: (MapPin) -> Unit, modifier: Modifier) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var mapRef by remember { mutableStateOf<MapView?>(null) }

    DisposableEffect(lifecycle, mapRef) {
        val map = mapRef
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> map?.onResume()
                Lifecycle.Event.ON_PAUSE -> map?.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); map?.onDetach() }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            // Tiles are cached in the app's own cache folder, so no storage permission is needed.
            Configuration.getInstance().apply {
                userAgentValue = ctx.packageName
                osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
                osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tiles")
            }
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
                minZoomLevel = 3.0
                controller.setZoom(15.0)
                mapRef = this
            }
        },
        update = { map ->
            if (snapshot.stamp == 0) return@AndroidView
            map.overlays.clear()
            val centre = GeoPoint(snapshot.centerLat, snapshot.centerLon)
            map.overlays.add(Marker(map).apply {
                position = centre
                title = snapshot.centerLabel.ifEmpty { "You are here" }
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            })
            snapshot.pins.forEach { pin ->
                map.overlays.add(Marker(map).apply {
                    position = GeoPoint(pin.lat, pin.lon)
                    title = pin.name
                    snippet = Places.distanceWords(pin.distanceM)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    setOnMarkerClickListener { marker, _ -> onSelect(pin); marker.showInfoWindow(); true }
                })
            }
            // Recentre only when new results arrive, not on every redraw, so the owner can pan and zoom freely.
            if (map.tag != snapshot.stamp) {
                map.tag = snapshot.stamp
                if (snapshot.pins.isEmpty()) {
                    map.controller.setZoom(15.0)
                    map.controller.setCenter(centre)
                } else {
                    val lats = snapshot.pins.map { it.lat } + snapshot.centerLat
                    val lons = snapshot.pins.map { it.lon } + snapshot.centerLon
                    val padLat = max(0.002, (lats.max() - lats.min()) * 0.15)
                    val padLon = max(0.002, (lons.max() - lons.min()) * 0.15)
                    map.zoomToBoundingBox(BoundingBox(lats.max() + padLat, lons.max() + padLon, lats.min() - padLat, lons.min() - padLon), true)
                }
            }
            map.invalidate()
        }
    )
}
