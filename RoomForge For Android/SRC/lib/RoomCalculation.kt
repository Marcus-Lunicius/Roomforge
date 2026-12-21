package app.roomforge.feature.planner.chip

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Architecture
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.max

enum class UnitSystem(val label: String) {
    METRIC("m"),
    IMPERIAL("ft")
}

@Immutable
data class RoomDimensionsInput(
    val roomId: String,
    val widthMeters: Double,
    val depthMeters: Double,
    val heightMeters: Double,
    val wallThicknessMeters: Double = 0.10,
    val printScaleDenominator: Int = 50,
    val bedSizeMm: Double = 220.0,
    val unitSystem: UnitSystem = UnitSystem.METRIC
) {
    fun isValid(): Boolean =
        widthMeters > 0.0 &&
            depthMeters > 0.0 &&
            heightMeters > 0.0 &&
            wallThicknessMeters >= 0.0 &&
            printScaleDenominator in 10..500 &&
            bedSizeMm > 0.0
}

@Immutable
data class RoomCalculationResult(
    val floorAreaSqMeters: Double,
    val perimeterMeters: Double,
    val volumeCubicMeters: Double,
    val netFloorAreaSqMeters: Double,
    val printedWidthMm: Double,
    val printedDepthMm: Double,
    val fitsPrintBed: Boolean,
    val suggestedScaleDenominator: Int?,
    val estimatedFilamentGrams: Double,
    val computedAtEpochMs: Long
)

sealed interface CalculationChipState {
    data object Idle : CalculationChipState
    data object Calculating : CalculationChipState
    data class Ready(val result: RoomCalculationResult, val isStale: Boolean = false) : CalculationChipState
    data class Error(val message: String, val fallback: RoomCalculationResult? = null) : CalculationChipState
}

@Immutable
data class RoomChipUiState(
    val input: RoomDimensionsInput,
    val chipState: CalculationChipState = CalculationChipState.Idle,
    val expanded: Boolean = false
)

interface RoomCalculationApi {
    suspend fun calculateRoom(input: RoomDimensionsInput): Result<RoomCalculationResult>
}

class RoomCalculationChipViewModel(
    initialInput: RoomDimensionsInput,
    private val api: RoomCalculationApi,
    private val debounceMs: Long = 220L
) : ViewModel() {

    private val _uiState = MutableStateFlow(RoomChipUiState(input = initialInput))
    val uiState: StateFlow<RoomChipUiState> = _uiState.asStateFlow()

    private var calculationJob: Job? = null

    init {
        if (initialInput.isValid()) {
            triggerCalculation(immediate = true)
        }
    }

    fun onDimensionsChanged(
        widthMeters: Double,
        depthMeters: Double,
        heightMeters: Double,
        wallThicknessMeters: Double = _uiState.value.input.wallThicknessMeters
    ) {
        _uiState.update { state ->
            val updated = state.input.copy(
                widthMeters = widthMeters,
                depthMeters = depthMeters,
                heightMeters = heightMeters,
                wallThicknessMeters = wallThicknessMeters
            )
            val previousResult = (state.chipState as? CalculationChipState.Ready)?.result
                ?: (state.chipState as? CalculationChipState.Error)?.fallback
            state.copy(
                input = updated,
                chipState = if (previousResult != null) {
                    CalculationChipState.Ready(previousResult, isStale = true)
                } else {
                    CalculationChipState.Calculating
                }
            )
        }
        triggerCalculation(immediate = false)
    }

    fun onScaleChanged(scaleDenominator: Int) {
        _uiState.update { it.copy(input = it.input.copy(printScaleDenominator = scaleDenominator)) }
        triggerCalculation(immediate = true)
    }

    fun onUnitSystemToggled() {
        _uiState.update { state ->
            val next = if (state.input.unitSystem == UnitSystem.METRIC) {
                UnitSystem.IMPERIAL
            } else {
                UnitSystem.METRIC
            }
            state.copy(input = state.input.copy(unitSystem = next))
        }
    }

    fun onToggleExpanded() {
        _uiState.update { it.copy(expanded = !it.expanded) }
    }

    fun onRetry() {
        triggerCalculation(immediate = true)
    }

    private fun triggerCalculation(immediate: Boolean) {
        calculationJob?.cancel()
        val current = _uiState.value.input
        if (!current.isValid()) {
            val fallback = (_uiState.value.chipState as? CalculationChipState.Ready)?.result
            _uiState.update {
                it.copy(
                    chipState = CalculationChipState.Error(
                        message = "Enter positive room dimensions to calculate.",
                        fallback = fallback
                    )
                )
            }
            return
        }

        calculationJob = viewModelScope.launch {
            if (!immediate) delay(debounceMs)
            val fallback = (_uiState.value.chipState as? CalculationChipState.Ready)?.result
                ?: (_uiState.value.chipState as? CalculationChipState.Error)?.fallback
            if (fallback == null) {
                _uiState.update { it.copy(chipState = CalculationChipState.Calculating) }
            }

            api.calculateRoom(current)
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(chipState = CalculationChipState.Ready(result, isStale = false))
                    }
                }
                .onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            chipState = CalculationChipState.Error(
                                message = throwable.message ?: "Calculation service unavailable.",
                                fallback = fallback
                            )
                        )
                    }
                }
        }
    }
}

object RoomMetricFormatter {
    private const val METERS_TO_FEET = 3.280839895
    private const val SQ_METERS_TO_SQ_FEET = 10.763910417
    private const val CU_METERS_TO_CU_FEET = 35.314666721

    fun formatArea(sqMeters: Double, unitSystem: UnitSystem): String = when (unitSystem) {
        UnitSystem.METRIC -> String.format(Locale.US, "%.2f m²", sqMeters)
        UnitSystem.IMPERIAL -> String.format(Locale.US, "%.1f ft²", sqMeters * SQ_METERS_TO_SQ_FEET)
    }

    fun formatLength(meters: Double, unitSystem: UnitSystem): String = when (unitSystem) {
        UnitSystem.METRIC -> String.format(Locale.US, "%.2f m", meters)
        UnitSystem.IMPERIAL -> String.format(Locale.US, "%.1f ft", meters * METERS_TO_FEET)
    }

    fun formatVolume(cuMeters: Double, unitSystem: UnitSystem): String = when (unitSystem) {
        UnitSystem.METRIC -> String.format(Locale.US, "%.2f m³", cuMeters)
        UnitSystem.IMPERIAL -> String.format(Locale.US, "%.1f ft³", cuMeters * CU_METERS_TO_CU_FEET)
    }

    fun formatPrintSize(widthMm: Double, depthMm: Double): String =
        String.format(Locale.US, "%.0f × %.0f mm", widthMm, depthMm)

    fun formatFilament(grams: Double): String =
        String.format(Locale.US, "~%.0f g PLA", max(0.0, grams))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoomCalculationChip(
    uiState: RoomChipUiState,
    onToggleExpanded: () -> Unit,
    onRetry: () -> Unit,
    onToggleUnits: () -> Unit,
    modifier: Modifier = Modifier
) {
    val result = when (val s = uiState.chipState) {
        is CalculationChipState.Ready -> s.result
        is CalculationChipState.Error -> s.fallback
        else -> null
    }
    val isStale = (uiState.chipState as? CalculationChipState.Ready)?.isStale == true
    val errorMessage = (uiState.chipState as? CalculationChipState.Error)?.message

    val summaryText = remember(uiState.chipState, uiState.input.unitSystem) {
        when {
            result != null -> {
                val area = RoomMetricFormatter.formatArea(result.floorAreaSqMeters, uiState.input.unitSystem)
                val perim = RoomMetricFormatter.formatLength(result.perimeterMeters, uiState.input.unitSystem)
                "$area · $perim · 1:${uiState.input.printScaleDenominator}"
            }
            uiState.chipState is CalculationChipState.Calculating -> "Calculating room..."
            errorMessage != null -> errorMessage
            else -> "Room metrics"
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            .semantics { contentDescription = "Room calculation chip: $summaryText" },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                errorMessage != null && result == null -> MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                result?.fitsPrintBed == false -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleExpanded),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusDot(
                    state = uiState.chipState,
                    fitsBed = result?.fitsPrintBed ?: true
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Outlined.Architecture,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isStale || uiState.chipState is CalculationChipState.Calculating) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(14.dp),
                        strokeWidth = 2.dp
                    )
                }
                if (errorMessage != null) {
                    IconButton(onClick = onRetry, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Retry calculation",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Icon(
                    imageVector = if (uiState.expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (uiState.expanded) "Collapse metrics" else "Expand metrics",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(
                visible = uiState.expanded && result != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                result?.let { metrics ->
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Spacer(modifier = Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MetricPill(
                                label = "Net floor",
                                value = RoomMetricFormatter.formatArea(metrics.netFloorAreaSqMeters, uiState.input.unitSystem)
                            )
                            MetricPill(
                                label = "Volume",
                                value = RoomMetricFormatter.formatVolume(metrics.volumeCubicMeters, uiState.input.unitSystem)
                            )
                            MetricPill(
                                label = "Print size",
                                value = RoomMetricFormatter.formatPrintSize(metrics.printedWidthMm, metrics.printedDepthMm)
                            )
                            MetricPill(
                                label = "Filament",
                                value = RoomMetricFormatter.formatFilament(metrics.estimatedFilamentGrams)
                            )
                            AssistChip(
                                onClick = onToggleUnits,
                                label = { Text("Units: ${uiState.input.unitSystem.label}") },
                                colors = AssistChipDefaults.assistChipColors()
                            )
                        }
                        if (!metrics.fitsPrintBed) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                val suggestion = metrics.suggestedScaleDenominator?.let { "Try 1:$it." } ?: ""
                                Text(
                                    text = "Exceeds print bed (${uiState.input.bedSizeMm.toInt()} mm). $suggestion",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusDot(state: CalculationChipState, fitsBed: Boolean) {
    val color: Color = when (state) {
        is CalculationChipState.Error -> MaterialTheme.colorScheme.error
        is CalculationChipState.Calculating -> MaterialTheme.colorScheme.secondary
        is CalculationChipState.Ready -> when {
            state.isStale -> MaterialTheme.colorScheme.secondary
            !fitsBed -> MaterialTheme.colorScheme.tertiary
            else -> Color(0xFF2E7D32)
        }
        CalculationChipState.Idle -> MaterialTheme.colorScheme.outline
    }
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun MetricPill(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$label: ",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
