package com.opencloudgaming.opennow

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class StreamProfilesInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val game = GameInfo("game", title = "Nightfall", launchAppId = "34")
    private var saved by mutableStateOf(AppSettings())

    private fun show(forGame: Boolean = false) {
        compose.setContent {
            OpenNowTheme(saved, physicalControllerConnected = false) {
                StreamProfileButton(saved, { saved = it(saved) }, game.takeIf { forGame })
            }
        }
        open()
    }

    private fun open() {
        compose.onNodeWithTag("stream-profiles").assertHeightIsAtLeast(48.dp).performTouchInput { click() }
        compose.onNodeWithTag("profile-picker").assertIsDisplayed()
    }

    private fun reveal(tag: String) {
        compose.onNodeWithTag("profile-list").performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).assertHeightIsAtLeast(48.dp).assertIsDisplayed()
    }

    @Test fun portraitProfileAssignmentFollowsNewSessionsAndReset() = exerciseAssignment()

    @Test fun landscapeProfileAssignmentFollowsNewSessionsAndReset() = exerciseAssignment()

    private fun exerciseAssignment() {
        val defaults = saved
        show(forGame = true)
        reveal("profile-unstable")
        compose.onNodeWithTag("profile-unstable").performClick()
        compose.onNodeWithTag("profile-picker").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(defaults.stream, saved.stream)
            assertEquals(10, saved.selectedStreamFor(game).maxBitrateMbps)
        }
        open()
        reveal("profile-unstable")
        compose.onNodeWithTag("profile-unstable").assertIsSelected()
        reveal("profile-default")
        compose.onNodeWithTag("profile-default").performClick()
        compose.runOnIdle { assertEquals(defaults, saved) }
    }

    @Test fun choosingABuiltInCopiesTargetsAndPreservesCaptureAndRouting() {
        val base = StreamSettings(region = "example", recordingMicrophoneEnabled = true, experimentalNvst = true)
        saved = AppSettings(stream = base)
        show()
        reveal("profile-competitive")
        compose.onNodeWithTag("profile-competitive").performClick()
        compose.runOnIdle {
            assertEquals(StreamGoal.Competitive.target(base), saved.stream)
            assertEquals(StreamPreset.Custom, saved.streamPreset)
            assertTrue(saved.streamProfiles.games.isEmpty())
        }
    }

    @Test fun portraitSaveAndChooseCurrentSettings() {
        val base = StreamSettings(maxBitrateMbps = 29)
        saved = AppSettings(stream = base)
        show()
        compose.onNodeWithTag("profile-save-current").performClick()
        compose.onNodeWithTag("profile-confirm-save").assertIsNotEnabled()
        compose.onNodeWithTag("profile-name").performTextInput("Train")
        compose.onNodeWithTag("profile-confirm-save").performClick()
        val id = compose.runOnIdle { saved.streamProfiles.saved.single().id }
        reveal("profile-" + id)
        compose.runOnIdle { saved = saved.copy(stream = base.copy(maxBitrateMbps = 90)) }
        compose.onNodeWithTag("profile-" + id).performClick()
        compose.runOnIdle { assertEquals(base, saved.stream) }
    }

    @Test fun editingKeepsAssignmentsAndDeletionRequiresConfirmation() {
        val other = GameInfo("game2", title = "Other")
        val profiles = StreamProfiles().save("Train", StreamSettings(maxBitrateMbps = 19))
        val id = profiles.saved.single().id
        saved = AppSettings(streamProfiles = profiles.assign(game, id).assign(other, id))
        show()
        reveal("profile-" + id)
        compose.onNodeWithContentDescription(context.getString(R.string.stream_profile_edit, "Train")).performClick()
        compose.onNodeWithTag("profile-name").performTextReplacement("Commute")
        compose.onNodeWithTag("profile-confirm-save").performClick()
        compose.runOnIdle {
            assertEquals("Commute", saved.streamProfiles.saved.single().name)
            assertEquals(19, saved.selectedStreamFor(game).maxBitrateMbps)
            assertEquals(19, saved.selectedStreamFor(other).maxBitrateMbps)
        }
        reveal("profile-" + id)
        compose.onNodeWithContentDescription(context.getString(R.string.stream_profile_edit, "Commute")).performClick()
        compose.onNodeWithText(context.getString(R.string.stream_profile_remove)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(2, saved.streamProfiles.games.size) }
        compose.onNodeWithTag("profile-confirm-remove").performClick()
        compose.runOnIdle { assertEquals(StreamProfiles(), saved.streamProfiles) }
    }

    @Test fun otherProvidersCannotAccidentallyWriteNvidiaAssignments() {
        compose.setContent {
            OpenNowTheme(saved, physicalControllerConnected = false) {
                StreamProfileButton(saved, { error("unreachable") }, game.copy(id = BOOSTEROID_GAME_PREFIX + "id"))
            }
        }
        compose.onNodeWithTag("stream-profiles").assertDoesNotExist()
    }
}
