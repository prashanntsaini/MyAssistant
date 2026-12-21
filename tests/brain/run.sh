#!/bin/sh
# Runs the pure-Kotlin brain tests on a computer (no Android needed). Needs kotlinc (https://github.com/JetBrains/kotlin/releases) and Java 17+.
set -e
SRC=../../app/src/main/java/com/myassistant
cd "$(dirname "$0")"
kotlinc Main.kt Main2.kt $SRC/control/WebSites.kt $SRC/control/ScreenBrain.kt $SRC/agent/BrainKnowledge.kt $SRC/agent/YtCommand.kt -include-runtime -d /tmp/mevora-brain-test.jar
java -jar /tmp/mevora-brain-test.jar
