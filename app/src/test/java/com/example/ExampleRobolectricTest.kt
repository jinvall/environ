package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.EnvironDatabase
import com.example.core.database.ObservationRepository
import com.example.core.model.SamplingMode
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
    fun `environ root app renders overview and navigates primary tabs`() {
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
        composeRule.onNodeWithTag("nav_magnetic").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("• Magnetic Lab").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_anomalies").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("• Anomalies").assertIsDisplayed()
    }
}
