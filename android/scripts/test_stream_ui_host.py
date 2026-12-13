#!/usr/bin/env python3
"""Run selected Android tests on a host JVM without a device or signing keys."""

from pathlib import Path
import subprocess
import sys
import tempfile


ANDROID = Path(__file__).resolve().parents[1]
TEST_DIR = ANDROID / "app/src/androidTest/java/com/opencloudgaming/opennow"
SUITES = (
    "StreamStatusLetterbox",
    "StreamStatusDeviceInfo",
    "StreamTimingOverlay",
    "PerformanceHistory",
    "PerformanceHistoryUi",
    "PreferenceUpgrade",
    "CatalogFirstPage",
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
        p.android.sourceSets.test.kotlin.directories.add(System.getProperty('unlimitnow.hostTests'))
        p.dependencies.add('testImplementation', 'org.robolectric:robolectric:4.18.1')
        p.dependencies.add('testImplementation', 'androidx.compose.ui:ui-test-junit4')
        p.tasks.withType(Test).configureEach {
            maxHeapSize = '4g'
            systemProperty 'user.home', new File(p.gradle.gradleUserHomeDir, 'robolectric').absolutePath
            systemProperty 'robolectric.dependency.repo.url', 'https://repo.maven.apache.org/maven2'
            ['https.proxyHost', 'https.proxyPort', 'javax.net.ssl.trustStore'].each { key ->
                if (System.getProperty(key)) systemProperty key, System.getProperty(key)
            }
            testLogging { events 'skipped', 'failed' }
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
    with tempfile.TemporaryDirectory(prefix="stream-ui-") as tmp:
        folder = Path(tmp)
        init = folder / "host.gradle"
        init.write_text(INIT)
        for suite in SUITES:
            name = suite + "InstrumentedTest"
            source = (TEST_DIR / f"{name}.kt").read_text()
            declaration = f"class {name} "
            if source.count(declaration) != 1 or "@RunWith(" in source:
                raise ValueError(f"Check host runner compatibility for {name}")
            (folder / f"{name}.kt").write_text(source.replace(declaration, RUNNER + declaration))
        result = subprocess.run(
            ["./gradlew", "--no-configuration-cache", "--console=plain", "-PunlimitnowAbi=x86_64",
             f"-Dunlimitnow.hostTests={folder}", "-I", str(init), *sys.argv[1:],
             ":app:testDebugUnitTest", "--tests", "*InstrumentedTest"],
            cwd=ANDROID,
        )
        return result.returncode


if __name__ == "__main__":
    sys.exit(main())
