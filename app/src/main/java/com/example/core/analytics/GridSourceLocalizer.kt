package com.example.core.analytics

import com.example.core.model.GridCellReading
import com.example.core.model.GridGradientVector
import com.example.core.model.GridPlotMetric
import com.example.core.model.GridSourceEstimate
import com.example.core.model.GridSurveyConfig
import com.example.core.model.VibrationOriginClass
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Analyzes persisted multi-location readings on a configurable R x C physical survey grid
 * to estimate 2D anomaly gradients, localize peak hotspot coordinates, and infer likely
 * physical anomaly source type (Mechanical, Acoustically-Derived, Magnetic, or Optical).
 */
object GridSourceLocalizer {

    fun analyzeGrid(
        survey: GridSurveyConfig,
        cells: List<GridCellReading>,
        metric: GridPlotMetric = survey.activeMetric
    ): GridSourceEstimate {
        val totalCells = survey.rows * survey.cols
        val metricCells = cells.mapNotNull { c ->
            val v = c.metricValue(metric)
            if (v != null && c.row in 0 until survey.rows && c.col in 0 until survey.cols) c to v else null
        }

        if (metricCells.isEmpty()) {
            return GridSourceEstimate(
                surveyId = survey.id,
                metric = metric,
                sampledCellCount = 0,
                totalCellCount = totalCells,
                baselineValue = 0f,
                peakValue = 0f,
                peakRow = null,
                peakCol = null,
                estimatedRow = null,
                estimatedCol = null,
                estimatedXMeters = null,
                estimatedYMeters = null,
                localizationFocusScore = 0f,
                inferredSourceType = "No Grid Samples Recorded",
                dominantOriginClass = VibrationOriginClass.NONE,
                confidence = 0f,
                gradientVectors = emptyList(),
                rankedSuspectCells = emptyList(),
                explanation = "Tap any cell on the ${survey.rows}×${survey.cols} grid and record sensor readings across multiple positions to localize anomaly sources.",
                methodologyNote = "Requires >= 3 spatially distributed cell measurements for meaningful 2D gradient source estimation."
            )
        }

        val sortedVals = metricCells.map { it.second }.sorted()
        val baseline = if (sortedVals.size <= 3) sortedVals.first() else percentile(sortedVals, 0.25f)
        val peakPair = metricCells.maxBy { it.second }
        val peakCell = peakPair.first
        val peakVal = peakPair.second

        if (metricCells.size == 1) {
            return GridSourceEstimate(
                surveyId = survey.id,
                metric = metric,
                sampledCellCount = 1,
                totalCellCount = totalCells,
                baselineValue = baseline,
                peakValue = peakVal,
                peakRow = peakCell.row,
                peakCol = peakCell.col,
                estimatedRow = peakCell.row.toFloat(),
                estimatedCol = peakCell.col.toFloat(),
                estimatedXMeters = peakCell.col * survey.cellSpacingMeters,
                estimatedYMeters = peakCell.row * survey.cellSpacingMeters,
                localizationFocusScore = 0.2f,
                inferredSourceType = classifyCellSourceType(listOf(peakCell), metric, isFlat = false),
                dominantOriginClass = peakCell.originClass,
                confidence = 0.25f,
                gradientVectors = emptyList(),
                rankedSuspectCells = listOf(peakCell),
                explanation = "Only 1 cell sampled at R${peakCell.row + 1},C${peakCell.col + 1}. Sample at least 2 more grid locations to compute spatial gradients and pinpoint the anomaly source.",
                methodologyNote = "Single-cell readings cannot establish spatial attenuation gradients."
            )
        }

        // Compute excess above grid baseline and squared-excess weighted centroid
        val span = (peakVal - baseline).coerceAtLeast(1e-5f)
        var weightSum = 0.0
        var weightedRow = 0.0
        var weightedCol = 0.0

        val cellGridMap = HashMap<Pair<Int, Int>, Pair<GridCellReading, Float>>(metricCells.size)
        metricCells.forEach { (cell, v) ->
            cellGridMap[cell.row to cell.col] = cell to v
            val excess = max(0f, v - baseline)
            val w = (excess / span).toDouble().let { it * it } + 1e-4
            weightSum += w
            weightedRow += cell.row * w
            weightedCol += cell.col * w
        }

        val estRow = (weightedRow / weightSum).toFloat()
        val estCol = (weightedCol / weightSum).toFloat()
        val estX = estCol * survey.cellSpacingMeters
        val estY = estRow * survey.cellSpacingMeters

        // Compute 2D finite-difference up-gradient vectors for sampled cells
        val vectors = mutableListOf<GridGradientVector>()
        metricCells.forEach { (cell, v) ->
            var gx = 0f
            var gy = 0f
            var weightX = 0f
            var weightY = 0f

            for (dc in listOf(-1, 1)) {
                val neighbor = cellGridMap[cell.row to (cell.col + dc)]
                if (neighbor != null) {
                    val slope = (neighbor.second - v) * dc
                    gx += slope
                    weightX += 1f
                }
            }
            for (dr in listOf(-1, 1)) {
                val neighbor = cellGridMap[(cell.row + dr) to cell.col]
                if (neighbor != null) {
                    val slope = (neighbor.second - v) * dr
                    gy += slope
                    weightY += 1f
                }
            }
            if (weightX == 0f && weightY == 0f) {
                // Sparse fallback: point weakly toward weighted centroid if local neighbors unsampled
                val dxC = estCol - cell.col
                val dyC = estRow - cell.row
                val dist = sqrt(dxC * dxC + dyC * dyC).coerceAtLeast(1e-3f)
                if (dist > 0.2f && v < peakVal) {
                    vectors.add(GridGradientVector(cell.row, cell.col, dxC / dist, dyC / dist, 0.35f))
                }
            } else {
                val dx = if (weightX > 0f) gx / weightX else 0f
                val dy = if (weightY > 0f) gy / weightY else 0f
                val mag = sqrt(dx * dx + dy * dy)
                if (mag > 1e-5f) {
                    vectors.add(
                        GridGradientVector(
                            row = cell.row,
                            col = cell.col,
                            dx = dx / mag,
                            dy = dy / mag,
                            magnitude = (mag / span).coerceIn(0.15f, 1.0f)
                        )
                    )
                }
            }
        }

        // Spatial spread & focus: how sharply does hotspot stand out relative to grid spread?
        val medianVal = percentile(sortedVals, 0.50f)
        val isFlat = when (metric) {
            GridPlotMetric.ACOUSTIC_DBFS -> (peakVal - baseline) < 4.5f
            GridPlotMetric.VIBRATION_VELOCITY -> (peakVal - baseline) < 0.08f
            GridPlotMetric.MICROVIBRATION_RMS -> (peakVal - baseline) < 0.012f
            GridPlotMetric.MAGNETIC_DELTA -> (peakVal - baseline) < 3.0f
            GridPlotMetric.ILLUMINANCE_LUX -> (peakVal - baseline) < 25f
            GridPlotMetric.COMPOSITE_ANOMALY -> (peakVal - baseline) < 0.45f
        }
        var spreadSqSum = 0.0
        metricCells.forEach { (cell, v) ->
            val excess = max(0f, v - medianVal) / span
            val dr = cell.row - estRow
            val dc = cell.col - estCol
            spreadSqSum += excess * (dr * dr + dc * dc)
        }
        val avgSpreadCells = sqrt((spreadSqSum / metricCells.size).coerceAtLeast(0.0)).toFloat()
        val maxDiag = sqrt((survey.rows * survey.rows + survey.cols * survey.cols).toDouble()).toFloat().coerceAtLeast(1f)
        val focusScore = if (isFlat) {
            0.12f
        } else {
            (1f - (avgSpreadCells / (maxDiag * 0.65f))).coerceIn(0.25f, 0.96f)
        }

        val ranked = metricCells.sortedByDescending { it.second }.map { it.first }
        val topSuspects = ranked.take(3)
        val domOrigin = topSuspects
            .filter { it.originClass != VibrationOriginClass.NONE }
            .groupingBy { it.originClass }
            .eachCount()
            .maxByOrNull { it.value }?.key ?: peakCell.originClass

        val inferredType = classifyCellSourceType(topSuspects, metric, isFlat)
        val coverageFactor = (metricCells.size.toFloat() / totalCells.coerceAtLeast(1)).coerceIn(0.2f, 1f)
        val confidence = ((if (isFlat) 0.25f else focusScore * 0.72f) + coverageFactor * 0.28f).coerceIn(0.15f, 0.96f)

        val explanation = buildString {
            if (isFlat) {
                append("Persisted ${metricCells.size}/$totalCells cells show a nearly uniform field (${metric.label} span ${"%.2f".format(peakVal - baseline)} ${metric.unit}). ")
                append("No sharp localized anomaly emitter stands out across the sampled grid.")
            } else {
                append("Estimated anomaly source near (${"%.2f".format(estX)} m, ${"%.2f".format(estY)} m), ")
                append("closest to cell R${peakCell.row + 1},C${peakCell.col + 1} (${"%.2f".format(peakVal)} ${metric.unit} vs baseline ${"%.2f".format(baseline)}). ")
                append("Hotspot signature: $inferredType.")
            }
        }

        return GridSourceEstimate(
            surveyId = survey.id,
            metric = metric,
            sampledCellCount = metricCells.size,
            totalCellCount = totalCells,
            baselineValue = baseline,
            peakValue = peakVal,
            peakRow = peakCell.row,
            peakCol = peakCell.col,
            estimatedRow = estRow,
            estimatedCol = estCol,
            estimatedXMeters = estX,
            estimatedYMeters = estY,
            localizationFocusScore = focusScore,
            inferredSourceType = inferredType,
            dominantOriginClass = domOrigin,
            confidence = confidence,
            gradientVectors = vectors,
            rankedSuspectCells = topSuspects,
            explanation = explanation,
            methodologyNote = "Centroid weighted by excess² above grid p25 baseline; gradient arrows point up-slope toward higher sensor intensity."
        )
    }

    private fun classifyCellSourceType(
        hotspots: List<GridCellReading>,
        activeMetric: GridPlotMetric,
        isFlat: Boolean
    ): String {
        if (isFlat || hotspots.isEmpty()) return "Diffuse / Ambient Background Field"
        val lead = hotspots.first()
        val avgMech = hotspots.map { it.mechanicalScore }.average().toFloat()
        val avgAcous = hotspots.map { it.acousticScore }.average().toFloat()
        val maxMagDelta = hotspots.maxOf { abs(it.magDeltaUt) }

        return when (activeMetric) {
            GridPlotMetric.MAGNETIC_DELTA ->
                if (maxMagDelta > 4f) "Ferromagnetic / DC Electromagnetic Source" else "Subtle Magnetic Gradient"
            GridPlotMetric.ILLUMINANCE_LUX -> "Localized Optical / Luminaire Source"
            GridPlotMetric.ACOUSTIC_DBFS ->
                if (avgAcous >= 0.4f || lead.vibrationMmS > 0.12f) "Acoustic Emitter Coupling Into Structure"
                else "Airborne Acoustic / Fan / Speaker Source"
            GridPlotMetric.VIBRATION_VELOCITY, GridPlotMetric.MICROVIBRATION_RMS -> when (lead.originClass) {
                VibrationOriginClass.MECHANICAL -> "Mechanical / Solid-Borne Machinery Source"
                VibrationOriginClass.ACOUSTICALLY_DERIVED -> "Acoustically-Derived Surface Resonance"
                VibrationOriginClass.MIXED_COUPLED -> "Mixed Mechanical + Acoustic Emitter"
                VibrationOriginClass.UNVERIFIED_MIC_OFF -> "Vibration Source (Enable Mic for Acoustic Check)"
                VibrationOriginClass.NONE -> "Low-Amplitude Mechanical Perturbation"
            }
            GridPlotMetric.COMPOSITE_ANOMALY -> when {
                lead.originClass == VibrationOriginClass.ACOUSTICALLY_DERIVED || (avgAcous > avgMech + 0.12f && avgAcous > 0.42f) ->
                    "Acoustically-Derived Vibration / Sound Source"
                lead.originClass == VibrationOriginClass.MECHANICAL || avgMech > 0.45f ->
                    "Mechanical Vibration / Rotating Machinery Source"
                maxMagDelta > 8f -> "Localized Magnetic / Electrical Anomaly"
                else -> "Multi-Sensor Localized Perturbation"
            }
        }
    }

    private fun percentile(sorted: List<Float>, p: Float): Float {
        if (sorted.isEmpty()) return 0f
        val idx = p.coerceIn(0f, 1f) * (sorted.size - 1)
        val lo = idx.toInt()
        val hi = (lo + 1).coerceAtMost(sorted.lastIndex)
        val f = idx - lo
        return sorted[lo] * (1f - f) + sorted[hi] * f
    }
}
