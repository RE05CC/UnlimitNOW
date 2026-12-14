package com.opencloudgaming.opennow

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** The artwork stands in for the game. Never start a codec, account, service or network. */
@Composable
internal fun PreviewSessionPanel(settings: AppSettings, game: GameInfo) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        UrlImage(game.tvBannerUrl, Modifier.fillMaxSize())
        StreamControlsPanel(
            gameTitle = game.title, status = null, settings = settings, tvProfile = false,
            touchControlsVisible = false, builtInGameTouchSupported = false, nativeTouchActive = false,
            keyboardOverlayActive = false, gyroscopeAvailable = false, controllerMouseAssistEnabled = false,
            controllerMouseEmulationEnabled = false, showSessionTimer = true,
            sessionTimerLimit = SmartSessionLimit("Ultimate", 8, SessionTimerMode.Stopwatch),
            sessionStartedAtMs = 1L, sessionNowMs = 181_001L, audioMuted = false,
            microphoneRequested = false, microphonePermissionGranted = false, microphoneEnabled = false,
            statsVisible = true, statusBarDragging = false, receivedBitrateKbps = null,
            recordingPhase = null, screenshotEnabled = true, screenshotBusy = false, onScreenshot = {},
            touchLayoutEditing = false, bugReportSubmission = BugReportSubmissionState(),
            bugReportVersionCheck = AndroidBugReportVersionCheckState(), update = AndroidUpdateState(),
            bugReportPreflightProvider = { error("No bug reports from previews") },
            onAudioToggle = {}, onMicrophoneToggle = {}, onStatsToggle = {}, onStatusBarDraggingToggle = {},
            onStatsStyleCycle = {}, onStatsPositionCycle = {}, onStatsPositionReset = {},
            onStatusBarItemChange = { _, _ -> }, onStatsBackgroundEnabledChange = {},
            onStatsBackgroundOpacityChange = {}, onVibrationToggle = {}, onTouchLayoutEditingToggle = {},
            onKeyboardOpen = {}, onRecordingToggle = {}, onEsc = {}, onEnter = {}, onBackspace = {},
            onSteamMenuOpen = {}, onControllerMouseAssistToggle = {}, onControllerMouseEmulationToggle = {},
            onExit = {}, onKeyboardModeToggle = {}, onTouchControlsToggle = {}, onMousePadToggle = {},
            onMouseDirectClickToggle = {}, onSharpeningToggle = {}, onSharpeningAmountChange = {},
            onMaxBitrateChange = {}, onStretchToFitToggle = {}, onMouseSensitivityChange = {},
            onTouchMouseSensitivityChange = {}, onMouseScrollSensitivityChange = {},
            onPhysicalStickDeadZoneChange = {}, onTouchSettingsChange = {}, onTouchPresetsChange = {},
            onBugReportSubmit = { _, _, _, _, _ -> }, onBugReportReset = {}, onBugReportVersionCheck = {},
            onOpenUpdate = {}, onButtonTone = {}, onClose = {},
        )
    }
}
