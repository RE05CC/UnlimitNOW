#!/usr/bin/env bash
# From android/ with the pinned dependencies cached by Gradle and a local Kotlin compiler.
set -eo pipefail
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
cache=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
coroutines=("$cache"/org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.11.0/*/kotlinx-coroutines-core-jvm-1.11.0.jar)
test -f "${coroutines[0]}"
kotlinc -jvm-target 17 -language-version 1.9 -include-runtime -classpath "${coroutines[0]}" \
    app/src/main/java/com/opencloudgaming/opennow/WebRtcInputSendQueue.kt \
    docs/measurements/3.2/InputQueueComparison.kt -d "$tmp/queue.jar"
java -Xms256m -Xmx256m -cp "$tmp/queue.jar:${coroutines[0]}" com.opencloudgaming.opennow.InputQueueComparisonKt
