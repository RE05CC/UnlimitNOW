#!/usr/bin/env bash
# Run from android/ after compiling the app with Gradle. Uses only the local dependency cache.
set -eo pipefail
cache=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
src=app/src/main/java/com/opencloudgaming/opennow
out=docs/measurements/3.2
# Both wrappers use the same WebRTC EncodedImage contract, with no platform decoder.
{
  printf '%s\n' 'package com.opencloudgaming.opennow' 'import java.nio.ByteBuffer' \
    'import java.util.concurrent.ArrayBlockingQueue' 'import org.webrtc.EncodedImage'
  sed -n '/^internal fun nvstEncodedImage(/,/^    .createEncodedImage()/p' "$src/NvstTransport.kt"
  git show "b898bf042b1139b7799755142677c53234daa5f7:android/$src/NvstDecoderInput.kt" |
    sed -n '/^internal class NvstDecoderInput/,$p' | sed 's/NvstDecoderInput/BaselineNvstDecoderInput/g'
  sed -n '/^internal class NvstDecoderInput/,$p' "$src/NvstDecoderInput.kt"
} > "$tmp/Inputs.kt"
unzip -p "$cache"/io.github.webrtc-sdk/android/144.7559.14/*/android-144.7559.14.aar classes.jar > "$tmp/webrtc.jar"
kotlinc -jvm-target 17 -language-version 1.9 -include-runtime -classpath "$tmp/webrtc.jar" \
  "$src/EncodedFrameBufferPool.kt" "$tmp/Inputs.kt" "$out/FramePoolComparison.kt" -d "$tmp/pool.jar"
java -Xmx384m -cp "$tmp/pool.jar:$tmp/webrtc.jar" com.opencloudgaming.opennow.FramePoolComparisonKt
