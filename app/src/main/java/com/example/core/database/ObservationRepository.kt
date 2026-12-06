package com.example.core.database

import com.example.core.model.AnomalyRecord
import com.example.core.model.AnomalySeverity
import com.example.core.model.CorrelationRecord
import com.example.core.model.EnvironmentalProfile
import com.example.core.model.EvidenceCategory
import com.example.core.model.NarrativeItem
import com.example.core.model.ObservationSessionSummary
import com.example.core.model.SamplingMode
import com.example.core.model.SavedAudioClip
import com.example.core.model.SensorCategory
import com.example.core.model.TimelineEvent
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

    suspend fun wipeAllLocalData() {
        db.samplePointDao().deleteAll()
        db.anomalyDao().deleteAll()
        db.correlationDao().deleteAll()
        db.timelineDao().deleteAll()
        db.narrativeDao().deleteAll()
        db.annotationDao().deleteAll()
        db.sessionDao().deleteAll()
        db.audioClipDao().deleteAll()
    }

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
