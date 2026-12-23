package com.vibevault.app.ui.preview

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class AgentScreenshotTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun capture(name: String, content: @Composable () -> Unit) {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent(content)
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    fun agentOrb() {
        capture("agent_orb") { PreviewAgentOrb() }
    }

    @Test
    fun guestChat() {
        capture("guest_chat") { PreviewGuestChat() }
    }

    @Test
    fun conversation() {
        capture("conversation") { PreviewConversation() }
    }

    @Test
    fun runningTasks() {
        capture("running_tasks") { PreviewRunningTasks() }
    }

    @Test
    fun board() {
        capture("board") { PreviewBoard() }
    }

    @Test
    fun emptyBoard() {
        capture("empty_board") { PreviewEmptyBoard() }
    }
}
