package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import android.content.pm.PackageManager
import com.example.core.database.EnvironDatabase
import com.example.core.database.ObservationRepository
import com.example.core.model.SamplingMode
import com.example.core.model.SensorCategory
import com.example.core.sensor.SensorAcquisitionManager
import com.example.ui.EnvironViewModel
import com.example.ui.theme.EnvironTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Environ", appName)
    }

    @Test
    fun `room database creates built-in profiles and observation sessions`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, EnvironDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ObservationRepository(db)
        repo.ensureBuiltInProfiles()
        assertEquals(6, db.profileDao().count())

        val id = repo.createSession("Test Run", "Indoor Room", "Automated validation", SamplingMode.BALANCED)
        val loaded = repo.getSessionById(id)
        assertNotNull(loaded)
        assertEquals("Test Run", loaded?.name)
        assertTrue((loaded?.startedAtMs ?: 0L) > 0L)
        db.close()
    }

    @Test
    fun `sensor acquisition manager registers hardware microphone in audio category when present`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_MICROPHONE, true)
        val manager = SensorAcquisitionManager(app)
        val audioSensors = manager.sensors.value.filter { it.category == SensorCategory.AUDIO }
        assertTrue("Expected at least 1 microphone descriptor in inventory", audioSensors.isNotEmpty())
        assertTrue(manager.getCapabilitySummary().hasMicrophone)
    }

    @Test
    fun `environ root app renders overview and navigates primary tabs including analytics suite`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = EnvironViewModel(app)
        composeRule.setContent {
            EnvironTheme(darkTheme = true) {
                EnvironRootApp(vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ENVIRON").assertIsDisplayed()
        composeRule.onNodeWithTag("open_drawer_button").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_analytics").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("• Analytics Suite").assertIsDisplayed()
        composeRule.onNodeWithTag("analytics_suite_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_inventory").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("• Sensor Inventory").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_anomalies").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("• Anomalies").assertIsDisplayed()
    }

    @Test
    fun `room database persists configurable grid surveys and spatial cell readings`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, EnvironDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ObservationRepository(db)
        val surveyId = repo.createGridSurvey("Motor Floor Scan", 3, 5, 0.4f)
        repo.upsertGridCellReading(
            com.example.core.model.GridCellReading(
                surveyId = surveyId,
                row = 1,
                col = 2,
                capturedAtMs = 5000L,
                sampleCount = 8,
                vibrationMmS = 1.45f,
                microVibrationAcMs2 = 0.22f,
                vibrationDomHz = 28f,
                vibrationState = com.example.core.model.VibrationStateLevel.VIBRATION,
                originClass = com.example.core.model.VibrationOriginClass.MECHANICAL,
                mechanicalScore = 0.82f,
                acousticScore = 0.14f,
                acousticDbFs = -58f,
                acousticDomHz = 0f,
                magTotalUt = 50f,
                magDeltaUt = 1.2f,
                lux = 180f,
                pressureHpa = 1012f,
                compositeAnomalyScore = 3.6f
            )
        )
        val survey = repo.getGridSurveyById(surveyId)
        val cells = repo.getGridCellsForSurvey(surveyId)
        assertNotNull(survey)
        assertEquals(3, survey?.rows)
        assertEquals(5, survey?.cols)
        assertEquals(1, cells.size)
        assertEquals(com.example.core.model.VibrationOriginClass.MECHANICAL, cells.first().originClass)
        db.close()
    }

    @Test
    fun `grid survey screen opens from drawer and displays canvas and capture controls`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = EnvironViewModel(app)
        composeRule.setContent {
            EnvironTheme(darkTheme = true) {
                EnvironRootApp(vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_drawer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_grid_survey").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("• Grid Survey").assertIsDisplayed()
        composeRule.onNodeWithTag("grid_survey_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("grid_survey_screen")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("grid_heatmap_canvas"))
        composeRule.onNodeWithTag("grid_heatmap_canvas").assertIsDisplayed()
        composeRule.onNodeWithTag("grid_survey_screen")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("capture_cell_dwell_button"))
        composeRule.onNodeWithTag("capture_cell_dwell_button").assertIsDisplayed()
        composeRule.onNodeWithTag("grid_survey_screen")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("vibration_discrimination_card"))
        composeRule.onNodeWithTag("vibration_discrimination_card").assertIsDisplayed()
    }

    @Test
    fun `room database persists custom experiments and experiment run summaries`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, EnvironDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ObservationRepository(db)
        repo.ensureDefaultCustomExperiments()

        val expId = repo.saveCustomExperiment(
            com.example.core.model.CustomExperimentConfig(
                name = "Resonance Pipe",
                description = "Track acoustic level vs frequency",
                channelAName = "MICROPHONE_DBFS",
                analysisMode = com.example.core.model.ExperimentAnalysisMode.FFT_DOMINANT_FREQ,
                unitLabel = "dBFS",
                toneEnabled = true,
                toneFreqHz = 660f
            )
        )
        val loadedExp = repo.getCustomExperimentById(expId)
        assertNotNull(loadedExp)
        assertEquals("Resonance Pipe", loadedExp?.name)
        assertEquals(660f, loadedExp?.toneFreqHz ?: 0f, 0.1f)

        val runId = repo.insertExperimentRun(
            com.example.core.model.ExperimentRunSummary(
                experimentKey = "custom_$expId",
                experimentName = "Resonance Pipe",
                isCustom = true,
                startedAtMs = 10_000L,
                durationSec = 12.5f,
                sampleCount = 240,
                summaryHeadline = "Peak 660.2 Hz",
                metricsPipe = "Dom Freq: 660.2 Hz",
                csvData = "t_sec,channel_a,channel_b,derived\n0.0,-20,, -20\n"
            )
        )
        val loadedRun = repo.getExperimentRunById(runId)
        assertNotNull(loadedRun)
        assertEquals(240, loadedRun?.sampleCount)
        db.close()
    }

    @Test
    fun `experiments screen opens from drawer and displays phyphox presets and custom builder`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = EnvironViewModel(app)
        composeRule.setContent {
            EnvironTheme(darkTheme = true) {
                EnvironRootApp(vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_drawer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_experiments").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("• Experiments").assertIsDisplayed()
        composeRule.onNodeWithTag("experiments_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("create_custom_experiment_button").assertIsDisplayed()

        // Open built-in Pendulum preset into Runner mode
        composeRule.onNodeWithTag("experiments_screen")
            .performScrollToNode(hasTestTag("builtin_exp_pendulum"))
        composeRule.onNodeWithTag("builtin_exp_pendulum").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("experiments_screen")
            .performScrollToNode(hasTestTag("experiment_play_pause_button"))
        composeRule.onNodeWithTag("experiment_play_pause_button").assertIsDisplayed()

        // Open Custom Experiment Builder dialog and verify fields
        composeRule.onNodeWithTag("experiments_screen")
            .performScrollToNode(hasTestTag("create_custom_experiment_button"))
        composeRule.onNodeWithTag("create_custom_experiment_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("custom_exp_name_input").assertIsDisplayed()
        composeRule.onNodeWithTag("save_custom_experiment_button").assertIsDisplayed()
    }
}
