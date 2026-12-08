package com.example.core.export

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import androidx.core.content.FileProvider
import com.example.core.database.ObservationRepository
import com.example.core.database.SamplePointEntity
import com.example.core.database.SessionEntity
import com.example.core.model.AnomalyRecord
import com.example.core.model.CorrelationRecord
import com.example.core.model.SensorDescriptor
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ExportResult(
    val file: File,
    val formatLabel: String,
    val byteCount: Long
)

/**
 * Generates scientific exports in CSV, JSON, PDF (via android.graphics.pdf.PdfDocument),
 * and ZIP observation packages (including associated WAV audio clips).
 */
class SessionExporter(
    private val context: Context,
    private val repository: ObservationRepository
) {
    private fun exportDir(): File = File(context.filesDir, "exports").apply { mkdirs() }

    suspend fun exportCsv(sessionId: Long): ExportResult {
        val session = repository.getSessionById(sessionId) ?: error("Session $sessionId not found")
        val samples = repository.getSamplesForSession(sessionId)
        val file = File(exportDir(), "environ_session_${sessionId}.csv")
        file.bufferedWriter().use { w ->
            w.appendLine("timestamp_ms,pitch_deg,roll_deg,yaw_deg,accel_mag_ms2,gyro_mag_rads,mag_bx_ut,mag_by_ut,mag_bz_ut,mag_total_ut,pressure_hpa,lux,dominant_hz,audio_dbfs")
            samples.forEach { s ->
                w.appendLine("${s.timestampMs},${s.pitchDeg},${s.rollDeg},${s.yawDeg},${s.accelMag},${s.gyroMag},${s.magBx},${s.magBy},${s.magBz},${s.magTotalUt},${s.pressureHpa ?: ""},${s.lux ?: ""},${s.dominantHz},${s.audioDbFs ?: ""}")
            }
        }
        return ExportResult(file, "CSV", file.length())
    }

    suspend fun exportJson(sessionId: Long, sensors: List<SensorDescriptor>): ExportResult {
        val session = repository.getSessionById(sessionId) ?: error("Session $sessionId not found")
        val samples = repository.getSamplesForSession(sessionId)
        val anomalies = repository.getAnomaliesForSession(sessionId)
        val correlations = repository.getCorrelationsForSession(sessionId)

        val root = JSONObject().apply {
            put("app", "ENVIRON")
            put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
            put("session", JSONObject().apply {
                put("id", session.id)
                put("name", session.name)
                put("profile", session.profileName)
                put("notes", session.notes)
                put("startedAtMs", session.startedAtMs)
                put("endedAtMs", session.endedAtMs ?: JSONObject.NULL)
                put("samplingMode", session.samplingModeName)
            })
            put("sensors", JSONArray().apply {
                sensors.forEach { s ->
                    put(JSONObject().apply {
                        put("name", s.name)
                        put("vendor", s.vendor)
                        put("type", s.typeName)
                        put("unit", s.unit)
                        put("status", s.status.label)
                    })
                }
            })
            put("anomalies", JSONArray().apply {
                anomalies.forEach { a ->
                    put(JSONObject().apply {
                        put("id", a.id)
                        put("sensor", a.sensorName)
                        put("severity", a.severity.label)
                        put("peak", a.peakValue)
                        put("baseline", a.baselineValue)
                        put("zScore", a.deviationScore)
                        put("algorithm", a.algorithm)
                        put("timestampMs", a.startTimeMs)
                    })
                }
            })
            put("correlations", JSONArray().apply {
                correlations.forEach { c ->
                    put(JSONObject().apply {
                        put("sensorA", c.sensorA)
                        put("sensorB", c.sensorB)
                        put("pearsonR", c.pearsonR)
                        put("confidence", c.confidence)
                        put("summary", c.summary)
                    })
                }
            })
            put("samples", JSONArray().apply {
                samples.forEach { sp ->
                    put(JSONObject().apply {
                        put("ts", sp.timestampMs)
                        put("pitch", sp.pitchDeg)
                        put("roll", sp.rollDeg)
                        put("yaw", sp.yawDeg)
                        put("accelMag", sp.accelMag)
                        put("gyroMag", sp.gyroMag)
                        put("magTotalUt", sp.magTotalUt)
                        put("pressureHpa", sp.pressureHpa ?: JSONObject.NULL)
                        put("lux", sp.lux ?: JSONObject.NULL)
                        put("dominantHz", sp.dominantHz)
                    })
                }
            })
        }

        val file = File(exportDir(), "environ_session_${sessionId}.json")
        file.writeText(root.toString(2))
        return ExportResult(file, "JSON", file.length())
    }

    suspend fun exportPdfReport(sessionId: Long, sensors: List<SensorDescriptor>): ExportResult {
        val session = repository.getSessionById(sessionId) ?: error("Session $sessionId not found")
        val samples = repository.getSamplesForSession(sessionId)
        val anomalies = repository.getAnomaliesForSession(sessionId)
        val correlations = repository.getCorrelationsForSession(sessionId)

        val file = File(exportDir(), "environ_report_${sessionId}.pdf")
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint = Paint().apply { color = Color.BLACK; textSize = 18f; isFakeBoldText = true }
        val headPaint = Paint().apply { color = Color.DKGRAY; textSize = 12f; isFakeBoldText = true }
        val bodyPaint = Paint().apply { color = Color.BLACK; textSize = 10f }

        var y = 48f
        fun line(text: String, paint: Paint = bodyPaint, step: Float = 15f) {
            if (y < 800f) {
                canvas.drawText(text.take(92), 40f, y, paint)
                y += step
            }
        }

        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        line("ENVIRON SCIENTIFIC OBSERVATION REPORT", titlePaint, 24f)
        line("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})", bodyPaint)
        line("Session: ${session.name} (ID ${session.id}) | Profile: ${session.profileName}", bodyPaint)
        line("Observation Period: ${fmt.format(Date(session.startedAtMs))} -> ${session.endedAtMs?.let { fmt.format(Date(it)) } ?: "Active"}", bodyPaint)
        line("Sampling Mode: ${session.samplingModeName} | Recorded Frames: ${samples.size}", bodyPaint, 20f)

        line("1. AVAILABLE HARDWARE SENSORS (${sensors.size})", headPaint, 16f)
        sensors.take(10).forEach { s ->
            line("• ${s.name} [${s.typeName}] (${s.unit}) — ${s.status.label}", bodyPaint, 13f)
        }
        y += 6f

        line("2. ENVIRONMENTAL & MAGNETIC SUMMARY", headPaint, 16f)
        if (samples.isNotEmpty()) {
            val avgMag = samples.map { it.magTotalUt }.average()
            val maxAccel = samples.maxOf { it.accelMag }
            val maxDomHz = samples.maxOf { it.dominantHz }
            line("• Mean Magnetic Flux |B|: ${"%.2f".format(avgMag)} µT", bodyPaint)
            line("• Peak Acceleration |a|: ${"%.2f".format(maxAccel)} m/s² | Peak Dominant Freq: ${"%.1f".format(maxDomHz)} Hz", bodyPaint)
        } else {
            line("• No time-series samples recorded in this session yet.", bodyPaint)
        }
        y += 6f

        line("3. ANOMALY FINDINGS (${anomalies.size})", headPaint, 16f)
        if (anomalies.isEmpty()) {
            line("• No statistical anomalies recorded.", bodyPaint)
        } else {
            anomalies.take(8).forEach { a ->
                line("• [${a.severity.label}] ${a.sensorName}: ${"%.2f".format(a.peakValue)} ${a.unit} vs ${"%.2f".format(a.baselineValue)} (${a.algorithm})", bodyPaint, 13f)
            }
        }
        y += 6f

        line("4. SENSOR CORRELATIONS (${correlations.size})", headPaint, 16f)
        if (correlations.isEmpty()) {
            line("• No significant cross-sensor correlations detected.", bodyPaint)
        } else {
            correlations.take(5).forEach { c ->
                line("• ${c.sensorA} <-> ${c.sensorB} (conf ${(c.confidence * 100).toInt()}%): ${c.summary}", bodyPaint, 13f)
            }
        }
        y += 6f

        line("5. METHODOLOGY & SCIENTIFIC LIMITATIONS", headPaint, 16f)
        line("• Evidence taxonomy separates MEASURED, DERIVED, INFERRED, and UNKNOWN.", bodyPaint, 13f)
        line("• Smartphone magnetometers measure low-frequency magnetic flux, not RF transmissions.", bodyPaint, 13f)
        line("• Statistical correlation does not prove a common physical source.", bodyPaint, 13f)
        line("• Battery/internal device temperatures do not represent ambient room temperature.", bodyPaint, 13f)

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return ExportResult(file, "PDF", file.length())
    }

    suspend fun exportZipPackage(sessionId: Long, sensors: List<SensorDescriptor>): ExportResult {
        val csv = exportCsv(sessionId).file
        val json = exportJson(sessionId, sensors).file
        val pdf = exportPdfReport(sessionId, sensors).file
        val zipFile = File(exportDir(), "environ_package_${sessionId}.zip")

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            listOf(csv, json, pdf).forEach { f ->
                zos.putNextEntry(ZipEntry(f.name))
                FileInputStream(f).use { it.copyTo(zos) }
                zos.closeEntry()
            }
            val audioDir = File(context.filesDir, "audio")
            audioDir.listFiles()?.filter { it.extension == "wav" }?.take(5)?.forEach { wav ->
                zos.putNextEntry(ZipEntry("audio/${wav.name}"))
                FileInputStream(wav).use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        return ExportResult(zipFile, "ZIP Package", zipFile.length())
    }

    fun exportAnalyticsCsv(snapshot: com.example.core.model.AnalyticsSnapshot): ExportResult {
        val file = File(exportDir(), "environ_analytics_${snapshot.generatedAtMs}.csv")
        file.bufferedWriter().use { w ->
            w.appendLine("channel,unit,n,fs_hz,min,max,mean,median,p5,p95,iqr,std_dev,mad,skewness,excess_kurtosis,crest_factor,snr_db,allan_dev,drift_per_sec,stationarity_pct,shape")
            snapshot.channelStats.forEach { st ->
                w.appendLine("${st.label},${st.unit},${st.sampleCount},${st.sampleRateHz},${st.min},${st.max},${st.mean},${st.median},${st.p5},${st.p95},${st.iqr},${st.stdDev},${st.mad},${st.skewness},${st.excessKurtosis},${st.crestFactor},${st.snrDb},${st.allanDeviation},${st.linearDriftPerSec},${st.stationarityScore},\"${st.distributionShape}\"")
            }
            w.appendLine()
            w.appendLine("correlation_matrix")
            if (snapshot.correlationMatrix.labels.isNotEmpty()) {
                w.appendLine("," + snapshot.correlationMatrix.labels.joinToString(","))
                snapshot.correlationMatrix.labels.forEachIndexed { idx, rowLabel ->
                    val row = snapshot.correlationMatrix.matrix[idx].joinToString(",") { "%.4f".format(it) }
                    w.appendLine("$rowLabel,$row")
                }
            }
        }
        return ExportResult(file, "CSV", file.length())
    }

    fun exportGridSurveyCsv(
        survey: com.example.core.model.GridSurveyConfig,
        cells: List<com.example.core.model.GridCellReading>,
        estimate: com.example.core.model.GridSourceEstimate
    ): ExportResult {
        val file = File(exportDir(), "environ_grid_survey_${survey.id}.csv")
        file.bufferedWriter().use { w ->
            w.appendLine("# Grid Survey: ${survey.name} (${survey.rows}x${survey.cols}, spacing ${survey.cellSpacingMeters} m)")
            w.appendLine("# Active Layer: ${estimate.metric.label} (${estimate.metric.unit})")
            w.appendLine("# Estimated Anomaly Source: x=${estimate.estimatedXMeters?.let { "%.2f".format(it) } ?: "N/A"} m, y=${estimate.estimatedYMeters?.let { "%.2f".format(it) } ?: "N/A"} m | Type=${estimate.inferredSourceType} | Conf=${(estimate.confidence * 100).toInt()}%")
            w.appendLine("row,col,x_m,y_m,vib_mms,microvib_ac_ms2,vib_dom_hz,vib_state,origin_class,mech_score,acoustic_score,acoustic_dbfs,acoustic_dom_hz,mag_total_ut,mag_delta_ut,lux,pressure_hpa,composite_anomaly,samples,captured_ms")
            cells.forEach { c ->
                val xM = c.col * survey.cellSpacingMeters
                val yM = c.row * survey.cellSpacingMeters
                w.appendLine(
                    "${c.row + 1},${c.col + 1},${"%.2f".format(xM)},${"%.2f".format(yM)},${c.vibrationMmS},${c.microVibrationAcMs2},${c.vibrationDomHz},${c.vibrationState.name},${c.originClass.name},${c.mechanicalScore},${c.acousticScore},${c.acousticDbFs ?: ""},${c.acousticDomHz},${c.magTotalUt},${c.magDeltaUt},${c.lux ?: ""},${c.pressureHpa ?: ""},${c.compositeAnomalyScore},${c.sampleCount},${c.capturedAtMs}"
                )
            }
        }
        return ExportResult(file, "CSV", file.length())
    }

    fun exportExperimentCsv(
        title: String,
        summaryHeadline: String,
        samples: List<com.example.core.model.ExperimentSamplePoint>
    ): ExportResult {
        val safeName = title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "experiment" }
        val file = File(exportDir(), "environ_exp_${safeName}_${System.currentTimeMillis()}.csv")
        file.bufferedWriter().use { w ->
            w.appendLine("# Experiment: $title")
            w.appendLine("# Result: $summaryHeadline")
            w.appendLine("t_sec,channel_a,channel_b,derived")
            samples.forEach { pt ->
                w.appendLine("${"%.4f".format(pt.tSec)},${pt.valA},${pt.valB ?: ""},${pt.derivedVal}")
            }
        }
        return ExportResult(file, "CSV", file.length())
    }

    fun exportCustomExperimentJson(config: com.example.core.model.CustomExperimentConfig): ExportResult {
        val safeName = config.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "custom_exp" }
        val file = File(exportDir(), "environ_custom_exp_${safeName}.json")
        file.writeText(com.example.core.analytics.PhysicsExperimentEngine.toJsonString(config))
        return ExportResult(file, "JSON", file.length())
    }

    fun shareFile(file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share ENVIRON Export").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
