#!/bin/sh
# Builds with the toolchain installed by Homebrew; pass any Gradle tasks, e.g. ./build.sh assembleDebug
export JAVA_HOME=${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}
export ANDROID_HOME=${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}
cd "$(dirname "$0")" && ./gradlew --console=plain "$@" 2>&1 | grep -E "^e: |^w: .*(Deprecat|deprecat)|BUILD|What went wrong|FAILED" | sed 's|file:///.*/org/biskup/amble/||'
