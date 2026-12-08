package com.example.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "environmental_profiles")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String,
    val isBuiltIn: Boolean,
    val createdAtMs: Long
)

@Entity(tableName = "baselines")
data class BaselineEntity(
    @PrimaryKey val key: String, // "$profileName|$sensorKey"
    val profileName: String,
    val sensorKey: String,
    val longTermMean: Float,
    val longTermStd: Float,
    val shortTermMean: Float,
    val sampleCount: Long,
    val isFrozen: Boolean,
    val updatedAtMs: Long
)

@Entity(tableName = "observation_sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val profileName: String,
    val notes: String,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val isPaused: Boolean,
    val samplingModeName: String,
    val sampleCount: Int,
    val anomalyCount: Int,
    val correlationCount: Int
)

@Entity(tableName = "sample_points")
data class SamplePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val timestampMs: Long,
    val qw: Float,
    val qx: Float,
    val qy: Float,
    val qz: Float,
    val pitchDeg: Float,
    val rollDeg: Float,
    val yawDeg: Float,
    val accelMag: Float,
    val gyroMag: Float,
    val magBx: Float,
    val magBy: Float,
    val magBz: Float,
    val magTotalUt: Float,
    val pressureHpa: Float?,
    val lux: Float?,
    val dominantHz: Float,
    val audioDbFs: Float?
)

@Entity(tableName = "anomalies")
data class AnomalyEntity(
    @PrimaryKey val id: String,
    val sessionId: Long?,
    val sensorName: String,
    val sensorCategoryName: String,
    val severityName: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val peakValue: Float,
    val baselineValue: Float,
    val deviationScore: Float,
    val unit: String,
    val algorithm: String,
    val confidence: Float,
    val correlatedSensorsPipe: String,
    val explanationsPipe: String,
    val suggestedFollowUp: String
)

@Entity(tableName = "correlations")
data class CorrelationEntity(
    @PrimaryKey val id: String,
    val sessionId: Long?,
    val timestampMs: Long,
    val sensorA: String,
    val sensorB: String,
    val pearsonR: Float,
    val crossCorrPeak: Float,
    val lagSamples: Int,
    val spectralOverlapHz: Float?,
    val confidence: Float,
    val summary: String,
    val alternativesPipe: String
)

@Entity(tableName = "timeline_events")
data class TimelineEntity(
    @PrimaryKey val id: String,
    val sessionId: Long?,
    val timestampMs: Long,
    val type: String,
    val sensorName: String,
    val severityName: String,
    val title: String,
    val detail: String,
    val evidenceName: String
)

@Entity(tableName = "narratives")
data class NarrativeEntity(
    @PrimaryKey val id: String,
    val timestampMs: Long,
    val headline: String,
    val observation: String,
    val evidence: String,
    val interpretation: String,
    val confidence: Float,
    val alternativesPipe: String,
    val limitationsPipe: String,
    val evidenceName: String
)

@Entity(tableName = "user_annotations")
data class AnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long?,
    val timestampMs: Long,
    val text: String
)

@Entity(tableName = "audio_clips")
data class AudioClipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fileName: String,
    val filePath: String,
    val durationMs: Long,
    val sampleRateHz: Int,
    val createdAtMs: Long,
    val sessionId: Long?
)

@Entity(tableName = "grid_surveys")
data class GridSurveyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val rows: Int,
    val cols: Int,
    val cellSpacingMeters: Float,
    val activeMetricName: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val notes: String
)

@Entity(
    tableName = "grid_cell_readings",
    indices = [Index(value = ["surveyId", "row", "col"], unique = true)]
)
data class GridCellReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val surveyId: Long,
    val row: Int,
    val col: Int,
    val capturedAtMs: Long,
    val sampleCount: Int,
    val vibrationMmS: Float,
    val microVibrationAcMs2: Float,
    val vibrationDomHz: Float,
    val vibrationStateName: String,
    val originClassName: String,
    val mechanicalScore: Float,
    val acousticScore: Float,
    val acousticDbFs: Float?,
    val acousticDomHz: Float,
    val magTotalUt: Float,
    val magDeltaUt: Float,
    val lux: Float?,
    val pressureHpa: Float?,
    val compositeAnomalyScore: Float,
    val note: String
)

@Entity(tableName = "custom_experiments")
data class CustomExperimentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String,
    val categoryLabel: String,
    val channelAName: String,
    val channelBName: String?,
    val analysisModeName: String,
    val unitLabel: String,
    val gain: Float,
    val offset: Float,
    val startDelaySec: Int,
    val durationSec: Int,
    val threshold: Float,
    val toneEnabled: Boolean,
    val toneFreqHz: Float,
    val toneWaveformName: String,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(tableName = "experiment_runs")
data class ExperimentRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val experimentKey: String,
    val experimentName: String,
    val isCustom: Boolean,
    val startedAtMs: Long,
    val durationSec: Float,
    val sampleCount: Int,
    val summaryHeadline: String,
    val metricsPipe: String,
    val csvData: String
)

@Dao
interface ProfileDao {
    @Query("SELECT * FROM environmental_profiles ORDER BY isBuiltIn DESC, name ASC")
    fun observeAll(): Flow<List<ProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: ProfileEntity): Long

    @Update
    suspend fun update(profile: ProfileEntity)

    @Query("DELETE FROM environmental_profiles WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustom(id: Long)

    @Query("SELECT COUNT(*) FROM environmental_profiles")
    suspend fun count(): Int
}

@Dao
interface BaselineDao {
    @Query("SELECT * FROM baselines WHERE profileName = :profileName")
    fun observeForProfile(profileName: String): Flow<List<BaselineEntity>>

    @Query("SELECT * FROM baselines WHERE profileName = :profileName")
    suspend fun getForProfile(profileName: String): List<BaselineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(baseline: BaselineEntity)

    @Query("DELETE FROM baselines WHERE profileName = :profileName")
    suspend fun resetProfile(profileName: String)

    @Query("UPDATE baselines SET isFrozen = :frozen WHERE profileName = :profileName")
    suspend fun setFrozenForProfile(profileName: String, frozen: Boolean)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM observation_sessions ORDER BY startedAtMs DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM observation_sessions WHERE id = :id")
    suspend fun getById(id: Long): SessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: SessionEntity): Long

    @Update
    suspend fun update(session: SessionEntity)

    @Query("DELETE FROM observation_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM observation_sessions")
    suspend fun deleteAll()
}

@Dao
interface SamplePointDao {
    @Query("SELECT * FROM sample_points WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getForSession(sessionId: Long): List<SamplePointEntity>

    @Insert
    suspend fun insertBatch(samples: List<SamplePointEntity>)

    @Query("DELETE FROM sample_points WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: Long)

    @Query("DELETE FROM sample_points WHERE timestampMs < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long)

    @Query("DELETE FROM sample_points")
    suspend fun deleteAll()
}

@Dao
interface AnomalyDao {
    @Query("SELECT * FROM anomalies ORDER BY startTimeMs DESC LIMIT 200")
    fun observeRecent(): Flow<List<AnomalyEntity>>

    @Query("SELECT * FROM anomalies WHERE sessionId = :sessionId ORDER BY startTimeMs ASC")
    suspend fun getForSession(sessionId: Long): List<AnomalyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(anomaly: AnomalyEntity)

    @Query("DELETE FROM anomalies WHERE startTimeMs < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long)

    @Query("DELETE FROM anomalies")
    suspend fun deleteAll()
}

@Dao
interface CorrelationDao {
    @Query("SELECT * FROM correlations ORDER BY timestampMs DESC LIMIT 150")
    fun observeRecent(): Flow<List<CorrelationEntity>>

    @Query("SELECT * FROM correlations WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getForSession(sessionId: Long): List<CorrelationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(correlation: CorrelationEntity)

    @Query("DELETE FROM correlations")
    suspend fun deleteAll()
}

@Dao
interface TimelineDao {
    @Query("SELECT * FROM timeline_events ORDER BY timestampMs DESC LIMIT 300")
    fun observeRecent(): Flow<List<TimelineEntity>>

    @Query("SELECT * FROM timeline_events WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getForSession(sessionId: Long): List<TimelineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: TimelineEntity)

    @Query("DELETE FROM timeline_events WHERE timestampMs < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long)

    @Query("DELETE FROM timeline_events")
    suspend fun deleteAll()
}

@Dao
interface NarrativeDao {
    @Query("SELECT * FROM narratives ORDER BY timestampMs DESC LIMIT 100")
    fun observeRecent(): Flow<List<NarrativeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(narrative: NarrativeEntity)

    @Query("DELETE FROM narratives")
    suspend fun deleteAll()
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM user_annotations ORDER BY timestampMs DESC LIMIT 100")
    fun observeRecent(): Flow<List<AnnotationEntity>>

    @Insert
    suspend fun insert(annotation: AnnotationEntity): Long

    @Query("DELETE FROM user_annotations")
    suspend fun deleteAll()
}

@Dao
interface AudioClipDao {
    @Query("SELECT * FROM audio_clips ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<AudioClipEntity>>

    @Insert
    suspend fun insert(clip: AudioClipEntity): Long

    @Query("DELETE FROM audio_clips WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM audio_clips")
    suspend fun deleteAll()
}

@Dao
interface GridSurveyDao {
    @Query("SELECT * FROM grid_surveys ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<GridSurveyEntity>>

    @Query("SELECT * FROM grid_surveys WHERE id = :id")
    suspend fun getById(id: Long): GridSurveyEntity?

    @Query("SELECT COUNT(*) FROM grid_surveys")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(survey: GridSurveyEntity): Long

    @Update
    suspend fun update(survey: GridSurveyEntity)

    @Query("DELETE FROM grid_surveys WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM grid_surveys")
    suspend fun deleteAll()
}

@Dao
interface GridCellReadingDao {
    @Query("SELECT * FROM grid_cell_readings WHERE surveyId = :surveyId ORDER BY row ASC, col ASC")
    fun observeForSurvey(surveyId: Long): Flow<List<GridCellReadingEntity>>

    @Query("SELECT * FROM grid_cell_readings WHERE surveyId = :surveyId ORDER BY row ASC, col ASC")
    suspend fun getForSurvey(surveyId: Long): List<GridCellReadingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(cell: GridCellReadingEntity): Long

    @Query("DELETE FROM grid_cell_readings WHERE surveyId = :surveyId AND row = :row AND col = :col")
    suspend fun deleteCell(surveyId: Long, row: Int, col: Int)

    @Query("DELETE FROM grid_cell_readings WHERE surveyId = :surveyId")
    suspend fun deleteForSurvey(surveyId: Long)

    @Query("DELETE FROM grid_cell_readings")
    suspend fun deleteAll()
}

@Dao
interface CustomExperimentDao {
    @Query("SELECT * FROM custom_experiments ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<CustomExperimentEntity>>

    @Query("SELECT * FROM custom_experiments WHERE id = :id")
    suspend fun getById(id: Long): CustomExperimentEntity?

    @Query("SELECT COUNT(*) FROM custom_experiments")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CustomExperimentEntity): Long

    @Query("DELETE FROM custom_experiments WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM custom_experiments")
    suspend fun deleteAll()
}

@Dao
interface ExperimentRunDao {
    @Query("SELECT * FROM experiment_runs ORDER BY startedAtMs DESC LIMIT 100")
    fun observeRecent(): Flow<List<ExperimentRunEntity>>

    @Query("SELECT * FROM experiment_runs WHERE id = :id")
    suspend fun getById(id: Long): ExperimentRunEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ExperimentRunEntity): Long

    @Query("DELETE FROM experiment_runs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM experiment_runs")
    suspend fun deleteAll()
}

@Database(
    entities = [
        ProfileEntity::class,
        BaselineEntity::class,
        SessionEntity::class,
        SamplePointEntity::class,
        AnomalyEntity::class,
        CorrelationEntity::class,
        TimelineEntity::class,
        NarrativeEntity::class,
        AnnotationEntity::class,
        AudioClipEntity::class,
        GridSurveyEntity::class,
        GridCellReadingEntity::class,
        CustomExperimentEntity::class,
        ExperimentRunEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class EnvironDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun baselineDao(): BaselineDao
    abstract fun sessionDao(): SessionDao
    abstract fun samplePointDao(): SamplePointDao
    abstract fun anomalyDao(): AnomalyDao
    abstract fun correlationDao(): CorrelationDao
    abstract fun timelineDao(): TimelineDao
    abstract fun narrativeDao(): NarrativeDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun audioClipDao(): AudioClipDao
    abstract fun gridSurveyDao(): GridSurveyDao
    abstract fun gridCellReadingDao(): GridCellReadingDao
    abstract fun customExperimentDao(): CustomExperimentDao
    abstract fun experimentRunDao(): ExperimentRunDao

    companion object {
        @Volatile
        private var INSTANCE: EnvironDatabase? = null

        fun getInstance(context: Context): EnvironDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    EnvironDatabase::class.java,
                    "environ_observatory.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
