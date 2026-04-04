#!/bin/sh

#
# Qyik Client - Gradle Wrapper Stub
#
# This is a simplified wrapper script. For a full project setup, generate the
# real wrapper with:  gradle wrapper --gradle-version 8.10
#

set -e

# Resolve the project root directory
APP_HOME="$(cd "$(dirname "$0")" && pwd -P)"

# Default Gradle version if not overridden
GRADLE_VERSION="${GRADLE_VERSION:-8.10}"

# Check for a local Gradle distribution first
GRADLE_DIST="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
GRADLE_PROPS="$APP_HOME/gradle/wrapper/gradle-wrapper.properties"

if [ -f "$GRADLE_DIST" ] && [ -f "$GRADLE_PROPS" ]; then
    # Use the wrapper jar (standard Gradle wrapper behavior)
    JAVA_CMD="java"
    if [ -n "$JAVA_HOME" ]; then
        JAVA_CMD="$JAVA_HOME/bin/java"
    fi
    exec "$JAVA_CMD" \
        $JAVA_OPTS \
        $GRADLE_OPTS \
        -Dorg.gradle.appname="$(basename "$0")" \
        -classpath "$GRADLE_DIST" \
        org.gradle.wrapper.GradleWrapperMain \
        "$@"
else
    # Fall back to system-installed Gradle
    if command -v gradle >/dev/null 2>&1; then
        exec gradle "$@"
    else
        echo "ERROR: Gradle wrapper jar not found and 'gradle' is not on PATH." >&2
        echo "Run 'gradle wrapper --gradle-version ${GRADLE_VERSION}' to generate the wrapper." >&2
        exit 1
    fi
fi
