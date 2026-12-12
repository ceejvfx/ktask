#!/bin/sh
# Desktop proof for K-Task by CJVFX's core logic. Compiles the pure
# classes (plus HibernateEngine, whose Context-taking methods
# are never called here — android.jar is on the path only so the
# class can load) and runs the checks in TestMain.
set -e
cd "$(dirname "$0")/.."

JDK="$HOME/workspace/toolchain/jdk17/bin"
AJAR="$HOME/workspace/toolchain/android-sdk/platforms/android-34/android.jar"
SRC=app/src/main/java/com/cjd/ktaskzj
OUT=desktop-test/classes
rm -rf "$OUT"
mkdir -p "$OUT"

"$JDK/javac" -encoding UTF-8 -cp "$AJAR" -d "$OUT" \
    $SRC/MiniJson.java \
    $SRC/Catalogue.java \
    $SRC/Friendly.java \
    $SRC/SleepLogic.java \
    $SRC/FeatureLogic.java \
    $SRC/GuideLogic.java \
    $SRC/BackNav.java \
    $SRC/AppClassifier.java \
    $SRC/MemInfo.java \
    $SRC/NoRootLogic.java \
    $SRC/ShellProtocol.java \
    $SRC/ShellServer.java \
    $SRC/ShellClient.java \
    $SRC/PrivBackend.java \
    $SRC/AppState.java \
    $SRC/HibernateEngine.java \
    $SRC/ReportLogic.java \
    desktop-test/TestMain.java

"$JDK/java" -cp "$OUT:$AJAR" TestMain | tee desktop-test.log
