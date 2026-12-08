package com.opencloudgaming.opennow

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GfnGameSettingsPersistenceTest {
    private val nvidia = LoginProvider("nvidia", "NVIDIA", "NVIDIA", "https://prod.cloudmatch.nvidiagrid.net")

    @Test fun onlyDirectNvidiaUltimateFromSubscriptionCanOptIn() {
        val ultimate = SubscriptionInfo(membershipTier = "ULTIMATE", isGamePlayAllowed = true)
        assertTrue(canRequestInGameSettingsPersistence(nvidia, ultimate))
        assertFalse(canRequestInGameSettingsPersistence(nvidia, ultimate.copy(isGamePlayAllowed = false)))
        assertFalse(canRequestInGameSettingsPersistence(nvidia, ultimate.copy(isGamePlayAllowed = null)))
        assertFalse(canRequestInGameSettingsPersistence(nvidia, ultimate.copy(membershipTier = "FREE")))
        assertFalse(canRequestInGameSettingsPersistence(nvidia, ultimate.copy(membershipTier = "PERFORMANCE")))
        assertFalse(canRequestInGameSettingsPersistence(nvidia, null))
        assertFalse(canRequestInGameSettingsPersistence(nvidia.copy(code = "PARTNER"), ultimate))
        assertFalse(canRequestInGameSettingsPersistence(null, ultimate))
    }

    @Test fun repeatingTheExistingSeatFlagDoesNotAlterWebRtcOrNvstIdentity() {
        val key = "enablePersistingInGameSettings"
        for (settings in listOf(StreamSettings(), StreamSettings(experimentalNvst = true))) {
            fun request(persistence: Boolean?) = buildMinimalClaimRequestBody(
                appId = "123", deviceId = "device", settings = settings,
                streamingBaseUrl = nvidia.streamingServiceUrl, gameSettingsPersistence = persistence,
            ).getValue("sessionRequestData").jsonObject

            val legacy = request(null)
            for (enabled in listOf(true, false)) {
                val update = request(enabled)
                assertEquals(enabled, update.getValue(key).jsonPrimitive.boolean)
                assertEquals(legacy - setOf(key, "metaData"), update - setOf(key, "metaData"))
                fun stableMetadata(request: kotlinx.serialization.json.JsonObject) = request.getValue("metaData").jsonArray
                    .filterNot { it.jsonObject.getValue("key").jsonPrimitive.content == "SubSessionId" }
                assertEquals(stableMetadata(legacy), stableMetadata(update))
            }
        }
    }
}
