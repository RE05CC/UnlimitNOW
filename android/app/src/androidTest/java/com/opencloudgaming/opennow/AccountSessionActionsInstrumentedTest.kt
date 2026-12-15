package com.opencloudgaming.opennow

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AccountSessionActionsInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    private val first = SavedAccount("1", "First")
    private val second = SavedAccount("2", "Second")
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val dialog = hasAnyAncestor(isDialog())
    private fun action(label: Int, inside: Boolean = false) = compose.onNode(
        hasText(context.getString(label)) and hasClickAction() and (if (inside) dialog else !dialog),
    )

    @Test fun usageReformatsWhenTheLocaleChangesWithThePanelOpen() {
        var selectedLocale by mutableStateOf(Locale.US)
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply { setLocale(selectedLocale) }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                Column {
                    Text(formatPlayTimeHours(1.5))
                    Text(formatUsagePercent(0.25f))
                }
            }
        }
        compose.onNodeWithText("1.5", substring = true).assertIsDisplayed()
        compose.onNodeWithText("25%").assertIsDisplayed()
        compose.runOnIdle { selectedLocale = Locale.GERMANY }
        compose.onNodeWithText("1,5", substring = true).assertIsDisplayed()
        val germanPercent = java.text.NumberFormat.getPercentInstance(Locale.GERMANY).format(0.25)
        compose.onNodeWithText(germanPercent).assertIsDisplayed()
    }

    @Test fun cancelAndAccountChangesRevokePendingRemoval() {
        var active by mutableStateOf(first)
        var enabled by mutableStateOf(true)
        var single = 0
        var all = 0
        compose.setContent {
            MaterialTheme {
                Column {
                    AccountSessionActions(active, listOf(first, second), enabled,
                        onAdd = {}, onSignOut = { single++ }, onSignOutAll = { all++ })
                }
            }
        }
        action(R.string.account_sign_out).performClick()
        action(R.string.action_cancel, true).performClick()
        action(R.string.account_sign_out).performClick()
        compose.runOnIdle { active = second }
        compose.onNode(isDialog()).assertDoesNotExist()
        action(R.string.account_sign_out_all).performClick()
        compose.runOnIdle { enabled = false }
        compose.onNode(isDialog()).assertDoesNotExist()
        action(R.string.account_sign_out).assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, single + all); enabled = true }
        action(R.string.account_sign_out).performClick()
        action(R.string.account_sign_out, true).performClick()
        compose.runOnIdle { assertEquals(1, single); assertEquals(0, all) }
        action(R.string.account_sign_out_all).performClick()
        action(R.string.account_sign_out_all, true).performClick()
        compose.runOnIdle { assertEquals(1, single); assertEquals(1, all) }
    }

    @Test fun emptyAccountListOffersOnlyAdd() {
        var adds = 0
        compose.setContent {
            MaterialTheme {
                Column {
                    AccountSessionActions(null, emptyList(), true, { adds++ }, { error("sign out") }, { error("sign out all") })
                }
            }
        }
        action(R.string.account_sign_out).assertDoesNotExist()
        action(R.string.account_sign_out_all).assertDoesNotExist()
        action(R.string.account_add).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, adds) }
    }
}
