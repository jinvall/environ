package com.example.core.database

import com.example.core.model.AnomalyRecord
import com.example.core.model.AnomalySeverity
import com.example.core.model.CorrelationRecord
import com.example.core.model.CustomExperimentConfig
import com.example.core.model.EnvironmentalProfile
import com.example.core.model.EvidenceCategory
import com.example.core.model.ExperimentAnalysisMode
import com.example.core.model.ExperimentRunSummary
import com.example.core.model.GridCellReading
import com.example.core.model.GridPlotMetric
import com.example.core.model.GridSurveyConfig
import com.example.core.model.NarrativeItem
import com.example.core.model.ObservationSessionSummary
import com.example.core.model.SamplingMode
import com.example.core.model.SavedAudioClip
import com.example.core.model.SensorCategory
import com.example.core.model.TimelineEvent
import com.example.core.model.VibrationOriginClass
import com.example.core.model.VibrationStateLevel
import com.example.core.model.WaveformType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class ObservationRepository(private val db: EnvironDatabase) {
    private val pendingWriteCount = AtomicInteger(0)

    val profiles: Flow<List<EnvironmentalProfile>> = db.profileDao().observeAll().map { list ->
        list.map {
            EnvironmentalProfile(
                id = it.id,
                name = it.name,
                description = it.description,
                isBuiltIn = it.isBuiltIn,
                createdAtMs = it.createdAtMs
            )
        }
    }

    val sessions: Flow<List<ObservationSessionSummary>> = db.sessionDao().observeAll().map { list ->
        list.map {
            ObservationSessionSummary(
                id = it.id,
                name = it.name,
                profileName = it.profileName,
                notes = it.notes,
                startedAtMs = it.startedAtMs,
                endedAtMs = it.endedAtMs,
                isPaused = it.isPaused,
                samplingMode = runCatching { SamplingMode.valueOf(it.samplingModeName) }.getOrDefault(SamplingMode.BALANCED),
                sampleCount = it.sampleCount,
                anomalyCount = it.anomalyCount,
                correlationCount = it.correlationCount
            )
        }
    }

    val recentAnomalies: Flow<List<AnomalyRecord>> = db.anomalyDao().observeRecent().map { list ->
        list.map { it.toDomain() }
    }

    val recentCorrelations: Flow<List<CorrelationRecord>> = db.correlationDao().observeRecent().map { list ->
        list.map { it.toDomain() }
    }

    val recentTimeline: Flow<List<TimelineEvent>> = db.timelineDao().observeRecent().map { list ->
        list.map {
            TimelineEvent(
                id = it.id,
                timestampMs = it.timestampMs,
                type = it.type,
                sensorName = it.sensorName,
                severity = runCatching { AnomalySeverity.valueOf(it.severityName) }.getOrDefault(AnomalySeverity.INFO),
                title = it.title,
                detail = it.detail,
                evidenceCategory = runCatching { EvidenceCategory.valueOf(it.evidenceName) }.getOrDefault(EvidenceCategory.DERIVED),
                sessionId = it.sessionId
            )
        }
    }

    val recentNarratives: Flow<List<NarrativeItem>> = db.narrativeDao().observeRecent().map { list ->
        list.map {
            NarrativeItem(
                id = it.id,
                timestampMs = it.timestampMs,
                headline = it.headline,
                observation = it.observation,
                evidence = it.evidence,
                interpretation = it.interpretation,
                confidence = it.confidence,
                alternatives = it.alternativesPipe.split("||").filter { s -> s.isNotBlank() },
                limitations = it.limitationsPipe.split("||").filter { s -> s.isNotBlank() },
                evidenceCategory = runCatching { EvidenceCategory.valueOf(it.evidenceName) }.getOrDefault(EvidenceCategory.INFERRED)
            )
        }
    }

    val savedAudioClips: Flow<List<SavedAudioClip>> = db.audioClipDao().observeAll().map { list ->
        list.map {
            SavedAudioClip(
                id = it.id,
                fileName = it.fileName,
                filePath = it.filePath,
                durationMs = it.durationMs,
                sampleRateHz = it.sampleRateHz,
                createdAtMs = it.createdAtMs,
                sessionId = it.sessionId
            )
        }
    }

    val gridSurveys: Flow<List<GridSurveyConfig>> = db.gridSurveyDao().observeAll().map { list ->
        list.map { it.toDomain() }
    }

    fun observeGridCells(surveyId: Long): Flow<List<GridCellReading>> =
        db.gridCellReadingDao().observeForSurvey(surveyId).map { list ->
            list.map { it.toDomain() }
        }

    val customExperiments: Flow<List<CustomExperimentConfig>> = db.customExperimentDao().observeAll().map { list ->
        list.map { it.toDomain() }
    }

    val experimentRuns: Flow<List<ExperimentRunSummary>> = db.experimentRunDao().observeRecent().map { list ->
        list.map { it.toDomain() }
    }

    fun getPendingWriteQueueDepth(): Int = pendingWriteCount.get()

    suspend fun ensureBuiltInProfiles() {
        if (db.profileDao().count() > 0) return
        val now = System.currentTimeMillis()
        val defaults = listOf(
            ProfileEntity(name = "Indoor Room", description = "Standard residential indoor environment", isBuiltIn = true, createdAtMs = now),
            ProfileEntity(name = "Bedroom", description = "Quiet low-motion sleeping space", isBuiltIn = true, createdAtMs = now),
            ProfileEntity(name = "Office", description = "Workstation area with electronics and HVAC", isBuiltIn = true, createdAtMs = now),
            ProfileEntity(name = "Workshop", description = "Machinery, motors, tools, and higher vibration", isBuiltIn = true, createdAtMs = now),
            ProfileEntity(name = "Vehicle", description = "Moving cabin with engine vibration and magnetic steel", isBuiltIn = true, createdAtMs = now),
            ProfileEntity(name = "Outdoor", description = "Open-air environment with natural geomagnetic field", isBuiltIn = true, createdAtMs = now)
        )
        defaults.forEach { db.profileDao().insert(it) }
    }

    suspend fun createProfile(name: String, description: String): Long {
        return db.profileDao().insert(
            ProfileEntity(
                name = name.trim(),
                description = description.trim(),
                isBuiltIn = false,
                createdAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun renameProfile(id: Long, newName: String, newDescription: String) {
        db.profileDao().update(
            ProfileEntity(
                id = id,
                name = newName.trim(),
                description = newDescription.trim(),
                isBuiltIn = false,
                createdAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteCustomProfile(id: Long) = db.profileDao().deleteCustom(id)

    suspend fun getBaselines(profileName: String): List<BaselineEntity> =
        db.baselineDao().getForProfile(profileName)

    suspend fun upsertBaseline(entity: BaselineEntity) = db.baselineDao().upsert(entity)

    suspend fun setBaselinesFrozen(profileName: String, frozen: Boolean) =
        db.baselineDao().setFrozenForProfile(profileName, frozen)

    suspend fun resetBaselines(profileName: String) = db.baselineDao().resetProfile(profileName)

    suspend fun createSession(name: String, profileName: String, notes: String, mode: SamplingMode): Long {
        return db.sessionDao().insert(
            SessionEntity(
                name = name,
                profileName = profileName,
                notes = notes,
                startedAtMs = System.currentTimeMillis(),
                endedAtMs = null,
                isPaused = false,
                samplingModeName = mode.name,
                sampleCount = 0,
                anomalyCount = 0,
                correlationCount = 0
            )
        )
    }

    suspend fun updateSession(session: SessionEntity) = db.sessionDao().update(session)

    suspend fun getSessionById(id: Long): SessionEntity? = db.sessionDao().getById(id)

    suspend fun deleteSession(id: Long) {
        db.samplePointDao().deleteForSession(id)
        db.sessionDao().deleteById(id)
    }

    suspend fun insertSampleBatch(samples: List<SamplePointEntity>) {
        if (samples.isEmpty()) return
        pendingWriteCount.incrementAndGet()
        try {
            db.samplePointDao().insertBatch(samples)
        } finally {
            pendingWriteCount.decrementAndGet()
        }
    }

    suspend fun getSamplesForSession(sessionId: Long): List<SamplePointEntity> =
        db.samplePointDao().getForSession(sessionId)

    suspend fun insertAnomaly(record: AnomalyRecord) {
        db.anomalyDao().insert(
            AnomalyEntity(
                id = record.id,
                sessionId = record.sessionId,
                sensorName = record.sensorName,
                sensorCategoryName = record.sensorCategory.name,
                severityName = record.severity.name,
                startTimeMs = record.startTimeMs,
                endTimeMs = record.endTimeMs,
                peakValue = record.peakValue,
                baselineValue = record.baselineValue,
                deviationScore = record.deviationScore,
                unit = record.unit,
                algorithm = record.algorithm,
                confidence = record.confidence,
                correlatedSensorsPipe = record.correlatedSensors.joinToString("||"),
                explanationsPipe = record.possibleExplanations.joinToString("||"),
                suggestedFollowUp = record.suggestedFollowUp
            )
        )
    }

    suspend fun getAnomaliesForSession(sessionId: Long): List<AnomalyRecord> =
        db.anomalyDao().getForSession(sessionId).map { it.toDomain() }

    suspend fun insertCorrelation(record: CorrelationRecord, sessionId: Long?) {
        db.correlationDao().insert(
            CorrelationEntity(
                id = record.id,
                sessionId = sessionId,
                timestampMs = record.timestampMs,
                sensorA = record.sensorA,
                sensorB = record.sensorB,
                pearsonR = record.pearsonR,
                crossCorrPeak = record.crossCorrPeak,
                lagSamples = record.lagSamples,
                spectralOverlapHz = record.spectralOverlapHz,
                confidence = record.confidence,
                summary = record.summary,
                alternativesPipe = record.alternativeExplanations.joinToString("||")
            )
        )
    }

    suspend fun getCorrelationsForSession(sessionId: Long): List<CorrelationRecord> =
        db.correlationDao().getForSession(sessionId).map { it.toDomain() }

    suspend fun insertTimelineEvent(event: TimelineEvent) {
        db.timelineDao().insert(
            TimelineEntity(
                id = event.id,
                sessionId = event.sessionId,
                timestampMs = event.timestampMs,
                type = event.type,
                sensorName = event.sensorName,
                severityName = event.severity.name,
                title = event.title,
                detail = event.detail,
                evidenceName = event.evidenceCategory.name
            )
        )
    }

    suspend fun getTimelineForSession(sessionId: Long): List<TimelineEntity> =
        db.timelineDao().getForSession(sessionId)

    suspend fun insertNarrative(item: NarrativeItem) {
        db.narrativeDao().insert(
            NarrativeEntity(
                id = item.id,
                timestampMs = item.timestampMs,
                headline = item.headline,
                observation = item.observation,
                evidence = item.evidence,
                interpretation = item.interpretation,
                confidence = item.confidence,
                alternativesPipe = item.alternatives.joinToString("||"),
                limitationsPipe = item.limitations.joinToString("||"),
                evidenceName = item.evidenceCategory.name
            )
        )
    }

    suspend fun insertAnnotation(sessionId: Long?, text: String) {
        val now = System.currentTimeMillis()
        db.annotationDao().insert(AnnotationEntity(sessionId = sessionId, timestampMs = now, text = text))
        insertTimelineEvent(
            TimelineEvent(
                id = "note_$now",
                timestampMs = now,
                type = "User Annotation",
                sensorName = "Observer",
                severity = AnomalySeverity.INFO,
                title = "Observer Note",
                detail = text,
                evidenceCategory = EvidenceCategory.MEASURED,
                sessionId = sessionId
            )
        )
    }

    suspend fun insertAudioClip(clip: AudioClipEntity): Long = db.audioClipDao().insert(clip)

    suspend fun deleteAudioClip(clip: SavedAudioClip) {
        runCatching { File(clip.filePath).delete() }
        db.audioClipDao().deleteById(clip.id)
    }

    suspend fun applyRetentionPolicy(retentionDays: Int) {
        if (retentionDays <= 0) return
        val cutoff = System.currentTimeMillis() - retentionDays * 86_400_000L
        db.samplePointDao().deleteOlderThan(cutoff)
        db.anomalyDao().deleteOlderThan(cutoff)
        db.timelineDao().deleteOlderThan(cutoff)
    }

    suspend fun ensureDefaultGridSurvey(): Long {
        if (db.gridSurveyDao().count() > 0) {
            return db.gridSurveyDao().getById(1L)?.id ?: createGridSurvey("Room Survey Grid", 4, 4, 0.5f)
        }
        return createGridSurvey(
            name = "Room Survey Grid (4x4)",
            rows = 4,
            cols = 4,
            cellSpacingMeters = 0.5f
        )
    }

    suspend fun createGridSurvey(
        name: String,
        rows: Int,
        cols: Int,
        cellSpacingMeters: Float,
        activeMetric: GridPlotMetric = GridPlotMetric.COMPOSITE_ANOMALY,
        notes: String = ""
    ): Long {
        val now = System.currentTimeMillis()
        return db.gridSurveyDao().insert(
            GridSurveyEntity(
                name = name.trim().ifBlank { "Grid Survey" },
                rows = rows.coerceIn(2, 10),
                cols = cols.coerceIn(2, 10),
                cellSpacingMeters = cellSpacingMeters.coerceIn(0.1f, 50f),
                activeMetricName = activeMetric.name,
                createdAtMs = now,
                updatedAtMs = now,
                notes = notes
            )
        )
    }

    suspend fun updateGridActiveMetric(surveyId: Long, metric: GridPlotMetric) {
        val current = db.gridSurveyDao().getById(surveyId) ?: return
        db.gridSurveyDao().update(
            current.copy(
                activeMetricName = metric.name,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun getGridSurveyById(surveyId: Long): GridSurveyConfig? =
        db.gridSurveyDao().getById(surveyId)?.toDomain()

    suspend fun getGridCellsForSurvey(surveyId: Long): List<GridCellReading> =
        db.gridCellReadingDao().getForSurvey(surveyId).map { it.toDomain() }

    suspend fun upsertGridCellReading(reading: GridCellReading): Long {
        val id = db.gridCellReadingDao().upsert(
            GridCellReadingEntity(
                id = reading.id,
                surveyId = reading.surveyId,
                row = reading.row,
                col = reading.col,
                capturedAtMs = reading.capturedAtMs,
                sampleCount = reading.sampleCount,
                vibrationMmS = reading.vibrationMmS,
                microVibrationAcMs2 = reading.microVibrationAcMs2,
                vibrationDomHz = reading.vibrationDomHz,
                vibrationStateName = reading.vibrationState.name,
                originClassName = reading.originClass.name,
                mechanicalScore = reading.mechanicalScore,
                acousticScore = reading.acousticScore,
                acousticDbFs = reading.acousticDbFs,
                acousticDomHz = reading.acousticDomHz,
                magTotalUt = reading.magTotalUt,
                magDeltaUt = reading.magDeltaUt,
                lux = reading.lux,
                pressureHpa = reading.pressureHpa,
                compositeAnomalyScore = reading.compositeAnomalyScore,
                note = reading.note
            )
        )
        db.gridSurveyDao().getById(reading.surveyId)?.let { s ->
            db.gridSurveyDao().update(s.copy(updatedAtMs = System.currentTimeMillis()))
        }
        return id
    }

    suspend fun deleteGridCell(surveyId: Long, row: Int, col: Int) {
        db.gridCellReadingDao().deleteCell(surveyId, row, col)
    }

    suspend fun deleteGridSurvey(surveyId: Long) {
        db.gridCellReadingDao().deleteForSurvey(surveyId)
        db.gridSurveyDao().deleteById(surveyId)
    }

    suspend fun ensureDefaultCustomExperiments() {
        if (db.customExperimentDao().count() > 0) return
        val now = System.currentTimeMillis()
        saveCustomExperiment(
            CustomExperimentConfig(
                name = "G-Force & Rotation Correlation",
                description = "Plots linear acceleration vs angular velocity |ω| with live linear regression.",
                categoryLabel = "Mechanics",
                channelAName = "GYRO_MAG",
                channelBName = "LINEAR_ACCEL_MAG",
                analysisMode = ExperimentAnalysisMode.XY_SCATTER_REGRESSION,
                unitLabel = "rad/s",
                gain = 1f,
                offset = 0f,
                startDelaySec = 0,
                durationSec = 0,
                createdAtMs = now,
                updatedAtMs = now
            )
        )
        saveCustomExperiment(
            CustomExperimentConfig(
                name = "Magnetic Pulse Tachometer",
                description = "Counts magnetic field spikes past threshold to compute period T & RPM.",
                categoryLabel = "Fields",
                channelAName = "MAG_TOTAL",
                channelBName = null,
                analysisMode = ExperimentAnalysisMode.THRESHOLD_EVENT_COUNTER,
                unitLabel = "µT",
                gain = 1f,
                offset = 0f,
                startDelaySec = 0,
                durationSec = 0,
                threshold = 65f,
                createdAtMs = now,
                updatedAtMs = now
            )
        )
    }

    suspend fun saveCustomExperiment(config: CustomExperimentConfig): Long {
        val now = System.currentTimeMillis()
        return db.customExperimentDao().upsert(
            CustomExperimentEntity(
                id = config.id,
                name = config.name.trim().ifBlank { "Custom Experiment" },
                description = config.description.trim(),
                categoryLabel = config.categoryLabel.trim().ifBlank { "Custom" },
                channelAName = config.channelAName,
                channelBName = config.channelBName,
                analysisModeName = config.analysisMode.name,
                unitLabel = config.unitLabel.ifBlank { "u" },
                gain = config.gain,
                offset = config.offset,
                startDelaySec = config.startDelaySec.coerceIn(0, 30),
                durationSec = config.durationSec.coerceIn(0, 600),
                threshold = config.threshold,
                toneEnabled = config.toneEnabled,
                toneFreqHz = config.toneFreqHz.coerceIn(20f, 18000f),
                toneWaveformName = config.toneWaveform.name,
                createdAtMs = if (config.createdAtMs > 0L) config.createdAtMs else now,
                updatedAtMs = now
            )
        )
    }

    suspend fun getCustomExperimentById(id: Long): CustomExperimentConfig? =
        db.customExperimentDao().getById(id)?.toDomain()

    suspend fun deleteCustomExperiment(id: Long) = db.customExperimentDao().deleteById(id)

    suspend fun insertExperimentRun(run: ExperimentRunSummary): Long {
        return db.experimentRunDao().insert(
            ExperimentRunEntity(
                id = run.id,
                experimentKey = run.experimentKey,
                experimentName = run.experimentName,
                isCustom = run.isCustom,
                startedAtMs = run.startedAtMs,
                durationSec = run.durationSec,
                sampleCount = run.sampleCount,
                summaryHeadline = run.summaryHeadline,
                metricsPipe = run.metricsPipe,
                csvData = run.csvData
            )
        )
    }

    suspend fun getExperimentRunById(id: Long): ExperimentRunSummary? =
        db.experimentRunDao().getById(id)?.toDomain()

    suspend fun deleteExperimentRun(id: Long) = db.experimentRunDao().deleteById(id)

    suspend fun wipeAllLocalData() {
        db.samplePointDao().deleteAll()
        db.anomalyDao().deleteAll()
        db.correlationDao().deleteAll()
        db.timelineDao().deleteAll()
        db.narrativeDao().deleteAll()
        db.annotationDao().deleteAll()
        db.sessionDao().deleteAll()
        db.audioClipDao().deleteAll()
        db.gridCellReadingDao().deleteAll()
        db.gridSurveyDao().deleteAll()
        db.experimentRunDao().deleteAll()
        db.customExperimentDao().deleteAll()
    }

    private fun CustomExperimentEntity.toDomain() = CustomExperimentConfig(
        id = id,
        name = name,
        description = description,
        categoryLabel = categoryLabel,
        channelAName = channelAName,
        channelBName = channelBName,
        analysisMode = runCatching { ExperimentAnalysisMode.valueOf(analysisModeName) }
            .getOrDefault(ExperimentAnalysisMode.RAW_TIME_SERIES),
        unitLabel = unitLabel,
        gain = gain,
        offset = offset,
        startDelaySec = startDelaySec,
        durationSec = durationSec,
        threshold = threshold,
        toneEnabled = toneEnabled,
        toneFreqHz = toneFreqHz,
        toneWaveform = runCatching { WaveformType.valueOf(toneWaveformName) }.getOrDefault(WaveformType.SINE),
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs
    )

    private fun ExperimentRunEntity.toDomain() = ExperimentRunSummary(
        id = id,
        experimentKey = experimentKey,
        experimentName = experimentName,
        isCustom = isCustom,
        startedAtMs = startedAtMs,
        durationSec = durationSec,
        sampleCount = sampleCount,
        summaryHeadline = summaryHeadline,
        metricsPipe = metricsPipe,
        csvData = csvData
    )

    private fun GridSurveyEntity.toDomain() = GridSurveyConfig(
        id = id,
        name = name,
        rows = rows,
        cols = cols,
        cellSpacingMeters = cellSpacingMeters,
        activeMetric = runCatching { GridPlotMetric.valueOf(activeMetricName) }.getOrDefault(GridPlotMetric.COMPOSITE_ANOMALY),
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        notes = notes
    )

    private fun GridCellReadingEntity.toDomain() = GridCellReading(
        id = id,
        surveyId = surveyId,
        row = row,
        col = col,
        capturedAtMs = capturedAtMs,
        sampleCount = sampleCount,
        vibrationMmS = vibrationMmS,
        microVibrationAcMs2 = microVibrationAcMs2,
        vibrationDomHz = vibrationDomHz,
        vibrationState = runCatching { VibrationStateLevel.valueOf(vibrationStateName) }.getOrDefault(VibrationStateLevel.QUIET),
        originClass = runCatching { VibrationOriginClass.valueOf(originClassName) }.getOrDefault(VibrationOriginClass.NONE),
        mechanicalScore = mechanicalScore,
        acousticScore = acousticScore,
        acousticDbFs = acousticDbFs,
        acousticDomHz = acousticDomHz,
        magTotalUt = magTotalUt,
        magDeltaUt = magDeltaUt,
        lux = lux,
        pressureHpa = pressureHpa,
        compositeAnomalyScore = compositeAnomalyScore,
        note = note
    )

    private fun AnomalyEntity.toDomain() = AnomalyRecord(
        id = id,
        sessionId = sessionId,
        sensorName = sensorName,
        sensorCategory = runCatching { SensorCategory.valueOf(sensorCategoryName) }.getOrDefault(SensorCategory.OTHER),
        severity = runCatching { AnomalySeverity.valueOf(severityName) }.getOrDefault(AnomalySeverity.NOTICE),
        startTimeMs = startTimeMs,
        endTimeMs = endTimeMs,
        peakValue = peakValue,
        baselineValue = baselineValue,
        deviationScore = deviationScore,
        unit = unit,
        algorithm = algorithm,
        confidence = confidence,
        correlatedSensors = correlatedSensorsPipe.split("||").filter { it.isNotBlank() },
        possibleExplanations = explanationsPipe.split("||").filter { it.isNotBlank() },
        suggestedFollowUp = suggestedFollowUp
    )

    private fun CorrelationEntity.toDomain() = CorrelationRecord(
        id = id,
        timestampMs = timestampMs,
        sensorA = sensorA,
        sensorB = sensorB,
        pearsonR = pearsonR,
        crossCorrPeak = crossCorrPeak,
        lagSamples = lagSamples,
        spectralOverlapHz = spectralOverlapHz,
        confidence = confidence,
        summary = summary,
        alternativeExplanations = alternativesPipe.split("||").filter { it.isNotBlank() }
    )
}
