package com.example.helldivers2wrist_pad.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.helldivers2wrist_pad.galaxy.GalaxyAssignment
import com.example.helldivers2wrist_pad.galaxy.GalaxyFilter
import com.example.helldivers2wrist_pad.galaxy.GalaxyLogic
import com.example.helldivers2wrist_pad.galaxy.GalaxyPlanet
import com.example.helldivers2wrist_pad.galaxy.GalaxyHistorySample
import com.example.helldivers2wrist_pad.galaxy.GalaxyRepository
import com.example.helldivers2wrist_pad.galaxy.GalaxySnapshot
import com.example.helldivers2wrist_pad.galaxy.MajorOrderPace
import com.example.helldivers2wrist_pad.galaxy.ObjectivePace
import com.example.helldivers2wrist_pad.galaxy.PaceVerdict
import com.example.helldivers2wrist_pad.ui.theme.Amber
import com.example.helldivers2wrist_pad.ui.theme.DarkGray
import com.example.helldivers2wrist_pad.ui.theme.FailureRed
import com.example.helldivers2wrist_pad.ui.theme.MilitaryYellow
import com.example.helldivers2wrist_pad.ui.theme.NearBlack
import com.example.helldivers2wrist_pad.ui.theme.SuccessGreen
import com.example.helldivers2wrist_pad.ui.theme.Typography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Live galactic war map (MAP module). Data comes from the community API via
 * [GalaxyRepository]; this screen only renders it. Entry point for the
 * coordinator's integration into MainActivity.
 */
@Composable
fun GalacticMapScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { GalaxyRepository(context.filesDir) }
    DisposableEffect(repository) { onDispose { repository.close() } }

    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<GalaxySnapshot?>(null) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf(GalaxyFilter.ALL) }
    var query by remember { mutableStateOf("") }
    var selectedIndex by remember { mutableIntStateOf(-1) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastManualRefreshMillis by remember { mutableLongStateOf(0L) }

    fun refresh(force: Boolean) {
        if (loading) return
        loading = true
        scope.launch {
            try {
                snapshot = repository.load(forceRefresh = force)
                errorMessage = null
            } catch (error: Exception) {
                errorMessage = error.message ?: "Unknown error while loading galactic war data."
            } finally {
                loading = false
            }
        }
    }

    // Initial load, then auto-refresh at most once per cache TTL (5 minutes).
    LaunchedEffect(Unit) {
        refresh(force = false)
        while (true) {
            delay(GalaxyRepository.CACHE_TTL_MILLIS)
            refresh(force = false)
        }
    }
    // One-second tick drives countdowns and the manual-refresh guard label.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val planets = snapshot?.planets ?: emptyList()
    val filtered = remember(planets, filter, query) {
        GalaxyLogic.filterPlanets(planets, filter, query)
    }
    val selected = planets.firstOrNull { it.index == selectedIndex }
    val manualWaitSeconds = if (lastManualRefreshMillis == 0L) 0L else {
        val remaining = GalaxyRepository.MIN_MANUAL_INTERVAL_MILLIS -
            (nowMillis - lastManualRefreshMillis)
        if (remaining > 0L) (remaining + 999L) / 1000L else 0L
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
            .padding(12.dp),
    ) {
        // Header: back, title, manual refresh (spam-guarded).
        Row(verticalAlignment = Alignment.CenterVertically) {
            MapButton(text = "< BACK", enabled = true) { onBack() }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "GALACTIC MAP",
                color = Amber,
                style = Typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            MapButton(
                text = when {
                    loading -> "LOADING..."
                    manualWaitSeconds > 0L -> "WAIT ${manualWaitSeconds}s"
                    else -> "REFRESH"
                },
                enabled = !loading && manualWaitSeconds == 0L,
            ) {
                lastManualRefreshMillis = System.currentTimeMillis()
                refresh(force = true)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = when {
                snapshot == null && loading -> "Loading galactic war data..."
                snapshot == null -> "No galactic war data loaded yet."
                else -> "Updated ${formatClock(snapshot!!.fetchedAtMillis)}" +
                    if (loading) " (refreshing...)" else ""
            },
            color = Color.Gray,
            style = Typography.labelSmall,
        )

        // Explicit stale / error states: text, not colour alone.
        val staleError = snapshot?.takeIf { it.stale }?.errorMessage
        if (staleError != null) {
            Spacer(Modifier.height(6.dp))
            StatusBanner(
                text = "STALE DATA - showing last cached update. Refresh failed: $staleError",
                color = FailureRed,
            )
        }
        if (snapshot == null && errorMessage != null) {
            Spacer(Modifier.height(10.dp))
            StatusBanner(text = "ERROR: $errorMessage", color = FailureRed)
            Spacer(Modifier.height(8.dp))
            MapButton(text = "RETRY", enabled = !loading && manualWaitSeconds == 0L) {
                lastManualRefreshMillis = System.currentTimeMillis()
                refresh(force = true)
            }
        }
        if (snapshot == null && loading) {
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = Amber, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("Contacting Super Earth command...", color = Color.White, style = Typography.bodyLarge)
            }
        }

        val data = snapshot
        if (data != null) {
            // Major Order banner(s).
            if (data.assignments.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                AssignmentBanner(
                    assignment = data.assignments.first(),
                    planets = data.planets,
                    history = data.history,
                    nowMillis = nowMillis,
                    onSelectPlanet = { selectedIndex = it },
                )
                if (data.assignments.size > 1) {
                    Text(
                        text = "+${data.assignments.size - 1} more active order(s) not shown",
                        color = Color.Gray,
                        style = Typography.labelSmall,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search planet or sector") },
                singleLine = true,
                textStyle = Typography.bodyLarge.copy(color = Color.White),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GalaxyFilter.entries.forEach { option ->
                    FilterChip(
                        text = option.label.uppercase(Locale.US),
                        selected = filter == option,
                    ) { filter = option }
                }
            }

            Spacer(Modifier.height(8.dp))
            GalaxyCanvas(
                allPlanets = planets,
                visiblePlanets = filtered,
                selectedIndex = selectedIndex,
                onSelect = { selectedIndex = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .border(1.dp, DarkGray),
            )
            Spacer(Modifier.height(4.dp))
            LegendRow()

            Spacer(Modifier.height(8.dp))
            val searching = query.isNotBlank()
            val listPlanets = remember(filtered, searching) {
                val base = if (searching) filtered else filtered.filter { GalaxyLogic.isActive(it) }
                GalaxyLogic.sortedByActivity(base)
            }
            Text(
                text = if (searching) {
                    "SEARCH RESULTS (${listPlanets.size})"
                } else {
                    "ACTIVE PLANETS (${listPlanets.size}) - sorted by players"
                },
                color = Amber,
                style = Typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
            LazyColumn(modifier = Modifier.weight(1f)) {
                if (selected != null) {
                    item(key = "details-${selected.index}") {
                        PlanetDetails(selected, nowMillis)
                        Spacer(Modifier.height(10.dp))
                    }
                }
                if (listPlanets.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = if (planets.isEmpty()) {
                                "The API returned no planets. Try REFRESH."
                            } else if (searching) {
                                "No planet matches \"$query\" with this filter."
                            } else {
                                "No active planets match this filter. " +
                                    "Tap a planet on the map or search by name."
                            },
                            color = Color.Gray,
                            style = Typography.bodyLarge,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                }
                items(listPlanets, key = { it.index }) { planet ->
                    PlanetRow(
                        planet = planet,
                        selected = planet.index == selectedIndex,
                    ) { selectedIndex = planet.index }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Map canvas
// ---------------------------------------------------------------------------

@Composable
private fun GalaxyCanvas(
    allPlanets: List<GalaxyPlanet>,
    visiblePlanets: List<GalaxyPlanet>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val dotBasePx = with(density) { 4.dp.toPx() }
    val ringWidthPx = with(density) { 2.dp.toPx() }

    val bounds = remember(allPlanets) { MapBounds.from(allPlanets) }
    val byIndex = remember(allPlanets) { allPlanets.associateBy { it.index } }

    fun screenPosition(planet: GalaxyPlanet, size: IntSize): Offset {
        val base = bounds.toBase(planet, size)
        val center = Offset(size.width / 2f, size.height / 2f)
        return center + (base - center) * scale + pan
    }

    Box(modifier = modifier.background(Color(0xFF050505))) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(visiblePlanets) {
                    detectTapGestures { tap ->
                        if (canvasSize == IntSize.Zero) return@detectTapGestures
                        val nearest = visiblePlanets.minByOrNull { planet ->
                            val pos = screenPosition(planet, canvasSize)
                            val dx = pos.x - tap.x
                            val dy = pos.y - tap.y
                            dx * dx + dy * dy
                        }
                        if (nearest != null) {
                            val pos = screenPosition(nearest, canvasSize)
                            val dx = pos.x - tap.x
                            val dy = pos.y - tap.y
                            val threshold = 48.dp.toPx()
                            if (dx * dx + dy * dy <= threshold * threshold) {
                                onSelect(nearest.index)
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, panChange, zoomChange, _ ->
                        scale = (scale * zoomChange).coerceIn(1f, 6f)
                        val limitX = size.width / 2f
                        val limitY = size.height / 2f
                        pan = Offset(
                            (pan.x + panChange.x).coerceIn(-limitX, limitX),
                            (pan.y + panChange.y).coerceIn(-limitY, limitY),
                        )
                        if (scale <= 1f) pan = Offset.Zero
                    }
                },
        ) {
            val size = IntSize(this.size.width.toInt(), this.size.height.toInt())
            // Background grid.
            val gridColor = Color(0xFF1C1C1C)
            for (i in 1..7) {
                val x = this.size.width * i / 8f
                val y = this.size.height * i / 8f
                drawLine(gridColor, Offset(x, 0f), Offset(x, this.size.height), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, y), Offset(this.size.width, y), strokeWidth = 1f)
            }
            // Waypoint lanes.
            val laneColor = Color.Gray.copy(alpha = 0.22f)
            for (planet in visiblePlanets) {
                val from = screenPosition(planet, size)
                for (targetIndex in planet.waypoints) {
                    val target = byIndex[targetIndex] ?: continue
                    if (targetIndex < planet.index) continue // draw each lane once
                    drawLine(laneColor, from, screenPosition(target, size), strokeWidth = 1f)
                }
            }
            // Planet dots, activity rings, event rings, selection ring.
            for (planet in visiblePlanets) {
                val pos = screenPosition(planet, size)
                if (pos.x < -40f || pos.y < -40f ||
                    pos.x > this.size.width + 40f || pos.y > this.size.height + 40f
                ) continue
                val color = Color(GalaxyLogic.factionColorArgb(planet.currentOwner))
                    .copy(alpha = if (planet.disabled) 0.35f else 1f)
                val players = planet.statistics.playerCount
                val radius = dotBasePx + if (players > 0L) {
                    min(dotBasePx * 1.6f, sqrt(players.toDouble()).toFloat() / 25f * dotBasePx)
                } else {
                    0f
                }
                if (GalaxyLogic.isActive(planet)) {
                    drawCircle(
                        color = color.copy(alpha = 0.55f),
                        radius = radius + dotBasePx * 1.4f,
                        center = pos,
                        style = Stroke(width = ringWidthPx),
                    )
                }
                if (planet.event != null) {
                    drawCircle(
                        color = MilitaryYellow,
                        radius = radius + dotBasePx * 2.4f,
                        center = pos,
                        style = Stroke(width = ringWidthPx),
                    )
                }
                drawCircle(color = color, radius = radius, center = pos)
                if (planet.index == selectedIndex) {
                    drawCircle(
                        color = Color.White,
                        radius = radius + dotBasePx * 3.4f,
                        center = pos,
                        style = Stroke(width = ringWidthPx),
                    )
                }
            }
        }

        if (visiblePlanets.isEmpty()) {
            Text(
                text = "No planets to show for this filter/search.",
                color = Color.Gray,
                style = Typography.bodyLarge,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
            )
        } else if (canvasSize != IntSize.Zero) {
            // Labels: selected planet plus the most active ones, to avoid clutter.
            val labelled = LinkedHashMap<Int, GalaxyPlanet>()
            visiblePlanets.firstOrNull { it.index == selectedIndex }
                ?.let { labelled[it.index] = it }
            GalaxyLogic.sortedByActivity(visiblePlanets.filter { GalaxyLogic.isActive(it) })
                .take(5)
                .forEach { labelled[it.index] = it }
            for (planet in labelled.values) {
                val pos = screenPosition(planet, canvasSize)
                if (pos.x < 0f || pos.y < 0f ||
                    pos.x > canvasSize.width || pos.y > canvasSize.height
                ) continue
                val isSelected = planet.index == selectedIndex
                Text(
                    text = planet.name.ifBlank { "unknown" },
                    color = if (isSelected) Color.White else Amber,
                    fontSize = if (isSelected) 13.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.offset {
                        IntOffset(
                            x = (pos.x + 10f).toInt()
                                .coerceIn(0, max(0, canvasSize.width - 90)),
                            y = (pos.y - 22f).toInt()
                                .coerceIn(0, max(0, canvasSize.height - 18)),
                        )
                    },
                )
            }
        }

        if (scale > 1f || pan != Offset.Zero) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(NearBlack.copy(alpha = 0.85f))
                    .border(1.dp, Amber)
                    .clickable {
                        scale = 1f
                        pan = Offset.Zero
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text("RESET VIEW", color = Amber, style = Typography.labelSmall)
            }
        }
    }
}

/** Normalises API planet positions (roughly -1..1) into canvas coordinates. */
private class MapBounds(
    private val minX: Double,
    private val maxX: Double,
    private val minY: Double,
    private val maxY: Double,
) {
    fun toBase(planet: GalaxyPlanet, size: IntSize): Offset {
        val padX = size.width * 0.06f
        val padY = size.height * 0.06f
        val usableW = max(1f, size.width - padX * 2f)
        val usableH = max(1f, size.height - padY * 2f)
        val fractionX = if (maxX > minX) {
            ((planet.position.x - minX) / (maxX - minX)).toFloat()
        } else {
            0.5f
        }
        // API y grows "north"; canvas y grows down, so flip it.
        val fractionY = if (maxY > minY) {
            1f - ((planet.position.y - minY) / (maxY - minY)).toFloat()
        } else {
            0.5f
        }
        return Offset(padX + fractionX * usableW, padY + fractionY * usableH)
    }

    companion object {
        fun from(planets: List<GalaxyPlanet>): MapBounds {
            if (planets.isEmpty()) return MapBounds(-1.0, 1.0, -1.0, 1.0)
            return MapBounds(
                minX = planets.minOf { it.position.x },
                maxX = planets.maxOf { it.position.x },
                minY = planets.minOf { it.position.y },
                maxY = planets.maxOf { it.position.y },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Panels and rows
// ---------------------------------------------------------------------------

@Composable
private fun AssignmentBanner(
    assignment: GalaxyAssignment,
    planets: List<GalaxyPlanet>,
    history: List<GalaxyHistorySample>,
    nowMillis: Long,
    onSelectPlanet: (Int) -> Unit,
) {
    val paces = remember(assignment, planets, history, nowMillis / 60_000L) {
        MajorOrderPace.assess(assignment, planets, history, nowMillis)
    }
    val overall = MajorOrderPace.overallVerdict(paces)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MilitaryYellow)
            .background(Color(0xFF1A1600))
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "MAJOR ORDER: ${assignment.title.ifBlank { "unknown" }}",
                color = MilitaryYellow,
                style = Typography.bodyLarge,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f),
            )
            PaceChip(overall)
        }
        if (assignment.briefing.isNotBlank()) {
            Text(assignment.briefing, color = Color.White, style = Typography.labelSmall)
        }
        val reward = assignment.reward?.takeIf { it.amount > 0L }
        Text(
            text = "Time left: " + GalaxyLogic.formatRemaining(assignment.expiration, nowMillis) +
                (reward?.let { "   Reward: ${GalaxyLogic.formatCount(it.amount)}" } ?: ""),
            color = Amber,
            style = Typography.labelSmall,
        )
        if (paces.isEmpty()) {
            val progressText = if (assignment.progress.isEmpty()) {
                "unknown"
            } else {
                assignment.progress.joinToString(" / ") { GalaxyLogic.formatCount(it) }
            }
            Text("Progress: $progressText", color = Amber, style = Typography.labelSmall)
        }
        paces.forEach { pace ->
            Spacer(Modifier.height(6.dp))
            ObjectivePaceRow(pace, planets, nowMillis, onSelectPlanet)
        }
        if (paces.any { it.verdict == PaceVerdict.COLLECTING }) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pace is measured from samples this device records at each " +
                    "refresh; the first rate appears after about 20 minutes.",
                color = Color.Gray,
                style = Typography.labelSmall,
            )
        }
    }
}

@Composable
private fun PaceChip(verdict: PaceVerdict) {
    val color = when (verdict) {
        PaceVerdict.COMPLETE, PaceVerdict.ON_PACE -> SuccessGreen
        PaceVerdict.BEHIND, PaceVerdict.EXPIRED -> FailureRed
        PaceVerdict.COLLECTING, PaceVerdict.UNKNOWN -> Amber
    }
    Text(
        text = verdict.label,
        color = NearBlack,
        style = Typography.labelSmall,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.background(color).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun ObjectivePaceRow(
    pace: ObjectivePace,
    planets: List<GalaxyPlanet>,
    nowMillis: Long,
    onSelectPlanet: (Int) -> Unit,
) {
    val objective = pace.objective
    val planet = objective.planetIndex?.let { idx -> planets.firstOrNull { it.index == idx } }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, DarkGray)
            .then(
                if (objective.planetIndex != null) {
                    Modifier.clickable { onSelectPlanet(objective.planetIndex) }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = objective.label,
                color = Color.White,
                style = Typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            PaceChip(pace.verdict)
        }
        // Progress bar with an explicit percent next to it.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .background(DarkGray),
            ) {
                val fraction = ((objective.percent ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(8.dp)
                            .background(
                                if (pace.verdict == PaceVerdict.BEHIND) FailureRed else SuccessGreen
                            ),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = GalaxyLogic.formatPercent(objective.percent),
                color = Amber,
                style = Typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        val detail = buildString {
            if (!objective.isLiberation && !objective.isHold && objective.goal != null) {
                append(GalaxyLogic.formatCount(objective.progress))
                append(" / ")
                append(GalaxyLogic.formatCount(objective.goal))
                append("   ")
            }
            if (planet != null) {
                append(GalaxyLogic.formatCount(planet.statistics.playerCount))
                append(" divers")
                if (objective.isLiberation && planet.maxHealth > 0L) {
                    val regenPercentPerHour =
                        planet.regenPerSecond * 3600.0 / planet.maxHealth.toDouble() * 100.0
                    append("   regen ")
                    append(String.format("%.2f%%/h", regenPercentPerHour))
                }
            }
        }
        if (detail.isNotBlank()) {
            Text(detail, color = Color.Gray, style = Typography.labelSmall)
        }
        if (pace.verdict != PaceVerdict.COMPLETE) {
            val paceText = buildString {
                append("Rate ")
                append(MajorOrderPace.formatRate(pace.ratePerHour, pace.unitLabel))
                append("   Need ")
                append(MajorOrderPace.formatRequired(pace.requiredPerHour, pace.unitLabel))
                when {
                    pace.etaMillis != null -> {
                        append("   ETA ")
                        append(GalaxyLogic.formatDuration(pace.etaMillis - nowMillis))
                    }
                    pace.ratePerHour != null && pace.ratePerHour <= 0.0 ->
                        append("   not progressing")
                }
                pace.sampleSpanMillis?.let { span ->
                    append("   (measured over ")
                    append(GalaxyLogic.formatDuration(span))
                    append(")")
                }
            }
            Text(
                paceText,
                color = if (pace.verdict == PaceVerdict.BEHIND) FailureRed else Color.White,
                style = Typography.labelSmall,
            )
        }
    }
}

@Composable
private fun PlanetRow(planet: GalaxyPlanet, selected: Boolean, onClick: () -> Unit) {
    val factionColor = Color(GalaxyLogic.factionColorArgb(planet.currentOwner))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(if (selected) DarkGray else Color.Transparent)
            .border(1.dp, if (selected) Amber else DarkGray)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(factionColor),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = planet.name.ifBlank { "unknown" } +
                    if (planet.event != null) "  [DEFENCE EVENT]" else "",
                color = Color.White,
                style = Typography.bodyLarge,
            )
            Text(
                text = "${GalaxyLogic.factionDisplayName(planet.currentOwner)} - " +
                    "${GalaxyLogic.progressLabel(planet)} " +
                    GalaxyLogic.formatPercent(GalaxyLogic.liberationPercent(planet)),
                color = Color.Gray,
                style = Typography.labelSmall,
            )
        }
        Text(
            text = "${GalaxyLogic.formatCount(planet.statistics.playerCount)} players",
            color = Amber,
            style = Typography.labelSmall,
        )
    }
}

@Composable
private fun PlanetDetails(planet: GalaxyPlanet, nowMillis: Long) {
    val factionColor = Color(GalaxyLogic.factionColorArgb(planet.currentOwner))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Amber)
            .background(Color(0xFF111111))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(14.dp).background(factionColor))
            Spacer(Modifier.width(10.dp))
            Text(
                text = planet.name.ifBlank { "unknown" },
                color = Amber,
                style = Typography.titleLarge,
            )
        }
        DetailLine("Sector", planet.sector.ifBlank { "unknown" })
        DetailLine("Owner", GalaxyLogic.factionDisplayName(planet.currentOwner))
        DetailLine(
            GalaxyLogic.progressLabel(planet),
            GalaxyLogic.formatPercent(GalaxyLogic.liberationPercent(planet)),
        )
        DetailLine(
            "Health",
            if (planet.maxHealth > 0L) {
                "${GalaxyLogic.formatCount(planet.health)} / " +
                    GalaxyLogic.formatCount(planet.maxHealth)
            } else {
                "unknown"
            },
        )
        DetailLine("Regen / sec", String.format(Locale.US, "%.2f", planet.regenPerSecond))
        DetailLine("Players", GalaxyLogic.formatCount(planet.statistics.playerCount))
        DetailLine(
            "Biome",
            planet.biome?.name?.ifBlank { "unknown" } ?: "unknown",
        )
        if (!planet.biome?.description.isNullOrBlank()) {
            Text(planet.biome!!.description, color = Color.Gray, style = Typography.labelSmall)
        }
        DetailLine(
            "Hazards",
            if (planet.hazards.isEmpty()) {
                "none reported"
            } else {
                planet.hazards.joinToString(", ") { it.name.ifBlank { "unknown" } }
            },
        )
        if (planet.disabled) {
            Text("DISABLED - not currently in play", color = FailureRed, style = Typography.labelSmall)
        }
        val event = planet.event
        if (event != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "DEFENCE EVENT vs ${GalaxyLogic.factionDisplayName(event.faction)}",
                color = MilitaryYellow,
                style = Typography.bodyLarge,
                fontWeight = FontWeight.Bold,
            )
            DetailLine(
                "Event health",
                if (event.maxHealth > 0L) {
                    "${GalaxyLogic.formatCount(event.health)} / " +
                        GalaxyLogic.formatCount(event.maxHealth)
                } else {
                    "unknown"
                },
            )
            DetailLine("Event ends in", GalaxyLogic.formatRemaining(event.endTime, nowMillis))
        }
        if (planet.regions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text("REGIONS", color = Amber, style = Typography.labelSmall, fontWeight = FontWeight.Bold)
            for (region in planet.regions) {
                val regionPercent = if (region.maxHealth > 0L) {
                    GalaxyLogic.formatPercent(
                        (1.0 - region.health.toDouble() / region.maxHealth.toDouble()) * 100.0
                    )
                } else {
                    "unknown"
                }
                Text(
                    text = "- ${region.name.ifBlank { "unknown" }}: $regionPercent liberated, " +
                        "${GalaxyLogic.formatCount(region.activePlayers)} players",
                    color = Color.White,
                    style = Typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            text = label,
            color = Color.Gray,
            style = Typography.labelSmall,
            modifier = Modifier.width(130.dp),
        )
        Text(text = value, color = Color.White, style = Typography.labelSmall)
    }
}

@Composable
private fun LegendRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LegendItem("Humans", "Humans")
        LegendItem("Terminids", "Terminids")
        LegendItem("Automaton", "Automatons")
        LegendItem("Illuminate", "Illuminate")
        Text(
            text = "ring = active, yellow ring = defence event, line = waypoint",
            color = Color.Gray,
            style = Typography.labelSmall,
        )
    }
}

@Composable
private fun LegendItem(owner: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(Color(GalaxyLogic.factionColorArgb(owner))),
        )
        Spacer(Modifier.width(4.dp))
        Text(label, color = Color.Gray, style = Typography.labelSmall)
    }
}

@Composable
private fun FilterChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (selected) Amber else Color.Transparent)
            .border(1.dp, Amber)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            color = if (selected) NearBlack else Amber,
            style = Typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun MapButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .border(1.dp, if (enabled) Amber else DarkGray)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            color = if (enabled) Amber else Color.Gray,
            style = Typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun StatusBanner(text: String, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, color)
            .background(Color(0xFF1A0505))
            .padding(10.dp),
    ) {
        Text(text = text, color = color, style = Typography.labelSmall)
    }
}

private fun formatClock(millis: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(millis))
