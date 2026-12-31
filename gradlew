#!/bin/sh
# Bootstrap-safe Gradle wrapper launcher. CI creates the official wrapper JAR
# with the installed Gradle distribution before invoking this script.
APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
if [ ! -f "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" ]; then
  if command -v gradle >/dev/null 2>&1; then
    (cd "$APP_HOME" && gradle wrapper --gradle-version 8.7) || exit 1
  else
    echo "Gradle wrapper JAR is missing and Gradle is not installed. Run the GitHub Actions workflow to bootstrap it." >&2
    exit 1
  fi
fi
exec java -classpath "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain "$@"
