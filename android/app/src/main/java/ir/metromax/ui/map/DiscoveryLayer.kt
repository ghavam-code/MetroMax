package ir.metromax.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.guide.FacilityKind
import ir.metromax.data.guide.GuideData
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.guide.AttractionCard
import ir.metromax.ui.guide.FacilityCard
import ir.metromax.ui.guide.FacilityMark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import ir.metromax.data.settings.shown

private const val SETTLE_MS = 120L
private const val MIN_HOP_DP = 92f
private const val CHIP_HEIGHT = 48f
private const val ICON_SIZE = 25f
private const val CHIP_ALPHA = 0.96f
private const val ICON_WIDTH = 30f
private const val CHIP_PADDING = 18f
private const val GAP = 16f
private const val LEADER = 6f
private const val MAX_ICONS = 3
private const val MAX_CHIPS = 8

private data class Camera(val scale: Float, val offset: Offset, val size: Size, val names: Boolean)
private data class GuideChip(
    val id: Int,
    val anchor: Offset,
    val box: DiscoveryBox,
    val icons: List<Int>,
    val services: List<FacilityKind>
)

/** Use station-relative chips only. The guide has no independent coordinates for its places. */
@Composable
internal fun BoxScope.DiscoveryLayer(
    guide: GuideData, network: MetroNetwork, geometry: MapGeometry, labels: MapLabels,
    view: MapViewState, offsetNow: () -> Offset,
) {
    val density = LocalDensity.current
    val currentOffset by rememberUpdatedState(offsetNow)
    var chips by remember(geometry, guide) { mutableStateOf(emptyList<GuideChip>()) }
    var settled by remember(geometry, guide) { mutableStateOf(true) }
    var selected by remember(geometry, guide) { mutableStateOf<Int?>(null) }
    LaunchedEffect(guide, geometry, labels.placements, labels.metroNames, view, density) {
        snapshotFlow {
            Camera(
                view.scale,
                currentOffset(),
                view.size,
                view.showNames
            )
        }.collectLatest { camera ->
            // Hide once at the start of a pan; do not rebuild or clear chips on every frame.
            settled = false
            if (camera.scale * DETAIL_DISTANCE_M < MIN_HOP_DP * density.density) {
                chips = emptyList()
                settled = true
                return@collectLatest
            }
            delay(SETTLE_MS)
            chips = withContext(Dispatchers.Default) {
                placeChips(guide, geometry, labels, camera, density.density)
            }
            settled = true
        }
    }
    val connector = MaterialTheme.colorScheme.onSurfaceVariant
    if (settled && chips.isNotEmpty()) Canvas(Modifier.matchParentSize()) {
        for (chip in chips) {
            val box = chip.box
            val center = Offset((box.left + box.right) / 2, (box.top + box.bottom) / 2)
            val delta = center - chip.anchor
            val start = chip.anchor + delta / delta.getDistance() * GAP.dp.toPx()
            drawLine(connector, start, center, 1.5.dp.toPx(), StrokeCap.Round)
        }
    }
    if (settled) chips.forEach { chip ->
        val name = network.stationById[chip.id]?.shown() ?: return@forEach
        val description = stringResource(R.string.map_discover_station, name)
        val width = with(density) { (chip.box.right - chip.box.left).toDp() }
        key(chip.id) {
            Surface(
                onClick = { selected = chip.id },
                modifier = Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset {
                        IntOffset(chip.box.left.roundToInt(), chip.box.top.roundToInt())
                    }
                    .size(width, CHIP_HEIGHT.dp)
                    .semantics { contentDescription = description },
                shape = RoundedCornerShape(14.dp), shadowElevation = 5.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = CHIP_ALPHA),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(
                        5.dp,
                        Alignment.CenterHorizontally
                    ), verticalAlignment = Alignment.CenterVertically
                ) {
                    chip.icons.forEach {
                        Image(
                            painterResource(it),
                            null,
                            Modifier.size(ICON_SIZE.dp)
                        )
                    }
                    chip.services.forEach {
                        FacilityMark(
                            it,
                            18.dp,
                            MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
    selected?.let { id ->
        StationDiscoveries(id, guide, network) { selected = null }
    }
}

/** Reserve station dots and rotated name bounds first, then give central stations priority. */
private fun placeChips(
    guide: GuideData, geometry: MapGeometry, labels: MapLabels, camera: Camera, density: Float,
): List<GuideChip> {
    val screen = DiscoveryBox(0f, 0f, camera.size.width, camera.size.height)
    val gap = GAP * density
    val occupied = mutableListOf<DiscoveryBox>()
    val visible = mutableMapOf<Int, Offset>()
    for ((id, point) in geometry.points) {
        val p = point * camera.scale + camera.offset
        val dot = DiscoveryBox(p.x - gap, p.y - gap, p.x + gap, p.y + gap)
        if (dot.overlaps(screen)) occupied.add(dot)
        if (p.x in 0f..screen.right && p.y in 0f..screen.bottom && id !in geometry.closedStations) visible[id] =
            p
        if (camera.names) labels.placements[id]?.let { placement ->
            val point = geometry.points[id] ?: return@let
            val ratio = labels.ratio(id, camera.scale)
            val origin = placement.anchoredOrigin(point, ratio) * camera.scale + camera.offset
            val station = point * camera.scale + camera.offset
            val labelScale = camera.scale * ratio
            val fitted = LabelScreenFit.fittedOrigin(
                origin, placement.rotationDeg, placement.plate, labelScale,
                Rect(screen.left, screen.top, screen.right, screen.bottom), station
            )
            val box = LabelScreenFit.bounds(fitted, placement.rotationDeg, placement.plate, labelScale)
            val name = DiscoveryBox(
                box.left - density, box.top - density, box.right + density, box.bottom + density
            )
            if (name.overlaps(screen)) occupied.add(name)
        }
    }
    val center = Offset(screen.right / 2, screen.bottom / 2)
    val result = mutableListOf<GuideChip>()
    for ((id, point) in visible.entries.sortedBy { (it.value - center).getDistanceSquared() }) {
        val services = FacilityKind.entries.filter { kind ->
            guide.facilitiesOf[id].orEmpty().any { it.k == kind.key }
        }
        val icons = guide.byStation[id].orEmpty().map { it.category.icon }.distinct()
            .take(MAX_ICONS - services.size)
        val count = services.size + icons.size
        if (count == 0) continue
        val slot = discoverySlot(
            point.x, point.y, (CHIP_PADDING + ICON_WIDTH * count) * density,
            CHIP_HEIGHT * density, gap + density * LEADER, screen, occupied
        ) ?: continue
        occupied.add(slot)
        result.add(GuideChip(id, point, slot, icons, services))
        if (result.size == MAX_CHIPS) break
    }
    return result
}

/** Reuse the full guide entries, including access directions, without changing the current trip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StationDiscoveries(
    id: Int,
    guide: GuideData,
    network: MetroNetwork,
    dismiss: () -> Unit
) {
    val station = network.stationById[id] ?: return
    ModalBottomSheet(onDismissRequest = dismiss) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    stringResource(R.string.map_discover_station, station.shown()),
                    style = MaterialTheme.typography.titleLarge
                )
            }
            guide.facilitiesOf[id]?.let { facilities -> item { FacilityCard(facilities) } }
            items(guide.byStation[id].orEmpty()) {
                AttractionCard(
                    it,
                    network,
                    showStation = false
                )
            }
            item { TextButton(onClick = dismiss) { Text(stringResource(R.string.map_close)) } }
        }
    }
}
