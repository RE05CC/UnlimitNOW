#!/usr/bin/env python3
"""Run selected Android tests on a host JVM without a device or signing keys."""

import argparse
from pathlib import Path
import hashlib
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET


ANDROID = Path(__file__).resolve().parents[1]
TEST_DIR = ANDROID / "app/src/androidTest/java/com/opencloudgaming/opennow"
SUITES = (
    "StreamStatusLetterbox",
    "StreamStatusDeviceInfo",
    "StreamTimingOverlay",
    "OverlayExperience",
    "PerformanceHistory",
    "PerformanceHistoryUi",
    "PreferenceUpgrade",
    "CatalogFirstPage",
)
EXTENDED_SUITES = SUITES + (
    "AccountSessionActions", "PhoneNavigation", "StreamProfiles",
    "GameDetailsTransitionAnchor", "GoofyScreensaver", "LockedAppearanceControls",
    "OnScreenControlsSettings", "PublishedBugs", "SelectionEffectColors", "SettingsDescription",
    "SpaceThemeMenu", "SpaceUiChrome", "SpaceUi", "SpaceUiPolish", "StreamFirstLaunchGuide",
    # StreamScreenshot requires SurfaceFlinger and PixelCopy on a running device.
    "StreamKeyboardBar", "TouchButtonCustomization", "TouchControlPresets",
    "TouchEditorCompactScreen", "TouchLayoutEditorPanel", "TouchMouseState", "TouchOverlayMode",
)
RUNNER = """@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [35], qualifiers = "w900dp-h416dp-land-xhdpi", application = android.app.Application::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
"""
# Keep host dependencies and generated test copies out of the regular build.
INIT = """
gradle.beforeProject { p ->
    if (p.path != ':app') return
    p.plugins.withId('com.android.application') {
        p.android.testOptions.unitTests.includeAndroidResources = true
        // Keep the host suite independent of the regular JVM tests. Each invocation
        // recompiles this small set so changing suites cannot leave stale classes.
        p.android.sourceSets.test.kotlin.directories.clear()
        p.android.sourceSets.test.kotlin.directories.add(System.getProperty('unlimitnow.hostTests'))
        p.dependencies.add('testImplementation', 'org.robolectric:robolectric:4.18.1')
        p.dependencies.add('testImplementation', 'androidx.compose.ui:ui-test-junit4')
        if (System.getProperty('unlimitnow.espresso')) {
            p.dependencies.add('testImplementation', 'androidx.test.espresso:espresso-core:3.7.0')
        }
        def previews = System.getProperty('unlimitnow.previews')
        if (previews) p.dependencies.add('testImplementation', 'org.mockito:mockito-core:5.20.0')
        p.tasks.withType(Test).configureEach {
            maxHeapSize = '4g'
            if (previews) {
                systemProperty 'unlimitnow.previews', previews
                outputs.upToDateWhen { false }
            }
            systemProperty 'user.home', new File(p.gradle.gradleUserHomeDir, 'robolectric').absolutePath
            systemProperty 'robolectric.dependency.repo.url', 'https://repo.maven.apache.org/maven2'
            ['https.proxyHost', 'https.proxyPort', 'javax.net.ssl.trustStore'].each { key ->
                if (System.getProperty(key)) systemProperty key, System.getProperty(key)
            }
            testLogging { events 'skipped', 'failed'; exceptionFormat 'full' }
        }
    }
}
gradle.projectsEvaluated {
    def app = gradle.rootProject.findProject(':app')
    if (!app) return
    app.tasks.named('testDebugUnitTest').configure {
        reports.junitXml.outputLocation.set(app.layout.buildDirectory.dir('test-results/streamUiHost'))
        reports.html.outputLocation.set(app.layout.buildDirectory.dir('reports/tests/streamUiHost'))
    }
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--previews", type=Path, help="Render offline Compose fixtures into this folder")
    mode.add_argument("--extended", action="store_true", help="Include catalog, Space, controls and menu tests")
    mode.add_argument("--suite", action="append", choices=EXTENDED_SUITES, help="Run one or more host suites")
    options, gradle_args = parser.parse_known_args()
    with tempfile.TemporaryDirectory(prefix="stream-ui-") as tmp:
        init = Path(tmp) / "host.gradle"
        init.write_text(INIT)
        suites = options.suite or (EXTENDED_SUITES if options.extended else SUITES)
        # Keep source identity stable across incremental compiler runs. Deleting
        # identical temporary .kt files can make Gradle remove their classes.
        key = hashlib.sha256(",".join(sorted(suites)).encode()).hexdigest()[:16]
        folder = ANDROID / "app/build/generated/streamUiHost" / key
        if options.previews:
            options.previews.mkdir(parents=True, exist_ok=True)
            gradle_args.append(f"-Dunlimitnow.previews={options.previews.resolve()}")
            folder = ANDROID / "scripts/host"
        else:
            folder.mkdir(parents=True, exist_ok=True)
            if set(suites) & {"OnScreenControlsSettings", "TouchEditorCompactScreen"}:
                gradle_args.append("-Dunlimitnow.espresso=true")
        for suite in (() if options.previews else suites):
            name = suite + "InstrumentedTest"
            source = (TEST_DIR / f"{name}.kt").read_text()
            declaration = f"class {name} "
            if source.count(declaration) != 1 or "@RunWith(" in source:
                raise ValueError(f"Check host runner compatibility for {name}")
            if suite == "TouchOverlayMode":
                # This one scenario creates a real WebRTC client. The other tests use
                # recorded input and can run under the native Robolectric renderer.
                source = source.replace(
                    "@Test fun freshInstallRendersGamepadAndKeyboardRequiresExplicitSelection()",
                    '@org.junit.Ignore("Real WebRTC client needs Android JNI")\n'
                    '    @Test fun freshInstallRendersGamepadAndKeyboardRequiresExplicitSelection()',
                )
            if suite == "GoofyScreensaver":
                # SDK 35 Robolectric does not implement android.graphics.Movie.
                # Report the GIF scene as skipped, while running attribution.
                source = source.replace(
                    "fun sceneShowsDialogueAndCountsCatches()",
                    '@org.junit.Ignore("GIF Movie decoding requires a device")\n'
                    '    fun sceneShowsDialogueAndCountsCatches()',
                )
            # requestedOrientation does not rotate a Robolectric display. Start
            # these methods at the requested size, keeping their own assertions.
            for test in ("portraitSessionReportSurvivesCanceledExport",
                         "portraitCatalogControlsKeepTheirTouchTargets", "portraitFavoriteDoesNotLaunch",
                         "portraitSettingsKeepLargeTextAndCustomizationReachable",
                         "portraitOutsideVideoAndTouchThrough", "portraitIndividualChoicesPersistAndDoNotEnableWifiIdentity",
                         "portraitSaveAndChooseCurrentSettings", "portraitProfileAssignmentFollowsNewSessionsAndReset"):
                source = source.replace(
                    f"@Test fun {test}(",
                    '@org.robolectric.annotation.Config(qualifiers = "w416dp-h900dp-port-xhdpi")\n'
                    f"    @Test fun {test}(",
                )
            (folder / f"{name}.kt").write_text(source.replace(declaration, RUNNER + declaration))
        names = (["PortraitPhonePreviewTest", "LandscapePhonePreviewTest"] if options.previews
                 else [f"{suite}InstrumentedTest" for suite in suites])
        filters = [arg for name in names for arg in ("--tests", f"com.opencloudgaming.opennow.{name}")]
        result = subprocess.run(
            ["./gradlew", "--no-configuration-cache", "--console=plain", "-PunlimitnowAbi=x86_64",
             f"-Dunlimitnow.hostTests={folder}", "-I", str(init), *gradle_args,
             ":app:compileDebugUnitTestKotlin", "--rerun", ":app:testDebugUnitTest", *filters],
            cwd=ANDROID,
        )
        if result.returncode:
            return result.returncode
        results = ANDROID / "app/build/test-results/streamUiHost"
        passed = skipped = 0
        for name in names:
            path = results / f"TEST-com.opencloudgaming.opennow.{name}.xml"
            if not path.is_file() or int((suite := ET.parse(path).getroot()).get("tests", "0")) == 0:
                raise RuntimeError(f"Missing host results for {name}. Rerun :app:compileDebugUnitTestKotlin --rerun")
            skipped += int(suite.get("skipped", "0"))
            passed += int(suite.get("tests")) - int(suite.get("skipped", "0"))
        print(f"Host verification completed with {passed} passes and {skipped} skips in {len(names)} suites")
        return 0


if __name__ == "__main__":
    sys.exit(main())
