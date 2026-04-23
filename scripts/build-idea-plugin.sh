#!/usr/bin/env zsh

set -euo pipefail

ROOT_DIR="$(
  cd "$(/usr/bin/dirname "$0")/.." && /bin/pwd
)"
IDEA_HOME="${IDEA_HOME:-/Applications/IntelliJ IDEA.app/Contents}"
IDEA_LIB="$IDEA_HOME/lib"
JAVA_PLUGIN_LIB="$IDEA_HOME/plugins/java/lib"
PLUGIN_JAVA_HOME="${PLUGIN_JAVA_HOME:-$HOME/.sdkman/candidates/java/21.0.6-amzn}"
HELPER_JAVA_HOME="${HELPER_JAVA_HOME:-$HOME/.sdkman/candidates/java/17.0.14-amzn}"

APP_CLIENT_JAR="$IDEA_LIB/app-client.jar"
UTIL_8_JAR="$IDEA_LIB/util-8.jar"
UTIL_JAR="$IDEA_LIB/util.jar"
ANNOTATIONS_JAR="$IDEA_LIB/annotations.jar"
FORMS_RT_JAR="$IDEA_LIB/forms_rt.jar"
JAVA_PLUGIN_JARS=("$JAVA_PLUGIN_LIB"/*.jar)

POSTGRES_JAR="${POSTGRES_JAR:-$HOME/.m2/repository/org/postgresql/postgresql/42.7.8/postgresql-42.7.8.jar}"
MYSQL_JAR="${MYSQL_JAR:-$HOME/.m2/repository/mysql/mysql-connector-java/8.0.30/mysql-connector-java-8.0.30.jar}"

for path in \
  "$HELPER_JAVA_HOME/bin/javac" \
  "$HELPER_JAVA_HOME/bin/jar" \
  "$PLUGIN_JAVA_HOME/bin/javac" \
  "$PLUGIN_JAVA_HOME/bin/jar" \
  "$APP_CLIENT_JAR" \
  "$UTIL_8_JAR" \
  "$UTIL_JAR" \
  "$ANNOTATIONS_JAR" \
  "$FORMS_RT_JAR" \
  "$POSTGRES_JAR" \
  "$MYSQL_JAR"; do
  if [[ ! -f "$path" ]]; then
    echo "Missing required file: $path" >&2
    exit 1
  fi
done

if [[ ${#JAVA_PLUGIN_JARS[@]} -eq 0 || ! -f "${JAVA_PLUGIN_JARS[1]}" ]]; then
  echo "Missing Java plugin libraries under: $JAVA_PLUGIN_LIB" >&2
  exit 1
fi

BUILD_DIR="$ROOT_DIR/build/idea-plugin"
CLASSES_DIR="$BUILD_DIR/classes"
HELPER_CLASSES_DIR="$BUILD_DIR/helper-classes"
PLUGIN_DIR="$BUILD_DIR/AI-Test-Plugin"
LIB_DIR="$PLUGIN_DIR/lib"
DIST_DIR="$ROOT_DIR/build/distributions"
SOURCES_FILE="$BUILD_DIR/sources.list"
VERSION_FILE="$ROOT_DIR/idea-plugin/version.txt"
PLUGIN_XML_SOURCE="$ROOT_DIR/idea-plugin/src/main/resources/META-INF/plugin.xml"

if [[ ! -f "$VERSION_FILE" ]]; then
  echo "Missing version file: $VERSION_FILE" >&2
  exit 1
fi

CURRENT_VERSION="$(/usr/bin/tr -d '[:space:]' < "$VERSION_FILE")"
VERSION_PARTS=(${(s:.:)CURRENT_VERSION})
if [[ ${#VERSION_PARTS[@]} -ne 3 ]]; then
  echo "Invalid version in $VERSION_FILE: $CURRENT_VERSION" >&2
  exit 1
fi

NEXT_VERSION="${VERSION_PARTS[1]}.${VERSION_PARTS[2]}.$((VERSION_PARTS[3] + 1))"

/bin/rm -rf "$BUILD_DIR"
/bin/mkdir -p "$CLASSES_DIR" "$HELPER_CLASSES_DIR" "$LIB_DIR" "$DIST_DIR"

IDEA_CLASSPATH="$APP_CLIENT_JAR:$UTIL_8_JAR:$UTIL_JAR:$ANNOTATIONS_JAR:$FORMS_RT_JAR"
for jar in "${JAVA_PLUGIN_JARS[@]}"; do
  IDEA_CLASSPATH="$IDEA_CLASSPATH:$jar"
done

/usr/bin/find "$ROOT_DIR/ai-test-core/src/main/java" "$ROOT_DIR/idea-plugin/src/main/java" -name "*.java" | \
  /usr/bin/sort > "$SOURCES_FILE"

"$HELPER_JAVA_HOME/bin/javac" -encoding UTF-8 -d "$HELPER_CLASSES_DIR" $(/usr/bin/find "$ROOT_DIR/ai-test-core/src/main/java" -name "*.java" | /usr/bin/sort)
"$PLUGIN_JAVA_HOME/bin/javac" -encoding UTF-8 -cp "$IDEA_CLASSPATH" -d "$CLASSES_DIR" @"$SOURCES_FILE"

/bin/cp -R "$ROOT_DIR/idea-plugin/src/main/resources/." "$CLASSES_DIR/"
/usr/bin/sed "s/__PLUGIN_VERSION__/$NEXT_VERSION/g" "$PLUGIN_XML_SOURCE" > "$CLASSES_DIR/META-INF/plugin.xml"

"$PLUGIN_JAVA_HOME/bin/jar" cf "$LIB_DIR/ai-test-plugin.jar" -C "$CLASSES_DIR" .
"$HELPER_JAVA_HOME/bin/jar" cf "$LIB_DIR/ai-test-core-helper.jar" -C "$HELPER_CLASSES_DIR" .
/bin/cp "$POSTGRES_JAR" "$LIB_DIR/"
/bin/cp "$MYSQL_JAR" "$LIB_DIR/"

ZIP_FILE="$DIST_DIR/ai-test-plugin.zip"
TMP_VERSION_FILE="$BUILD_DIR/version.txt"
(
  cd "$BUILD_DIR"
  /usr/bin/zip -qr "$ZIP_FILE" "AI-Test-Plugin"
)

/usr/bin/printf '%s\n' "$NEXT_VERSION" > "$TMP_VERSION_FILE"
/bin/mv "$TMP_VERSION_FILE" "$VERSION_FILE"

echo "Built plugin ZIP: $ZIP_FILE"
