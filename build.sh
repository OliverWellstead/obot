#!/usr/bin/env bash
# Build Obot without Maven. Needs a JDK 25 and curl.
#
#   ./build.sh
#
# Result: build/Obot-1.0.0.jar
set -euo pipefail

PAPER_VERSION="${PAPER_VERSION:-26.4.build.67-alpha}"
PAPER_BASE="https://repo.papermc.io/repository/maven-public/io/papermc/paper/paper-api/${PAPER_VERSION}"
LIBS="build/libs"
OUT="build/classes"
JAR="build/Obot-1.0.0.jar"

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  JAVAC="$JAVA_HOME/bin/javac"
  JAR_TOOL="$JAVA_HOME/bin/jar"
else
  JAVAC="$(command -v javac || true)"
  JAR_TOOL="$(command -v jar || true)"
fi
if [ -z "$JAVAC" ]; then
  echo "javac not found. Install JDK 25 (for example: brew install openjdk@25)." >&2
  exit 1
fi

mkdir -p "$LIBS" "$OUT"
if [ ! -f "$LIBS/paper-api.jar" ]; then
  echo "Downloading paper-api $PAPER_VERSION ..."
  curl -sSL -o "$LIBS/paper-api.jar" "$PAPER_BASE/paper-api-${PAPER_VERSION}.jar"
fi

# The Paper API depends on these libraries, so javac needs them on the classpath.
fetch() {
  local path="$1" name
  name="$(basename "$path")"
  [ -f "$LIBS/$name" ] || curl -sSL -o "$LIBS/$name" "https://repo.papermc.io/repository/maven-public/$path"
}
for p in \
  net/kyori/adventure-api/5.2.0/adventure-api-5.2.0.jar \
  net/kyori/adventure-key/5.2.0/adventure-key-5.2.0.jar \
  net/kyori/adventure-text-serializer-legacy/5.2.0/adventure-text-serializer-legacy-5.2.0.jar \
  net/kyori/adventure-text-serializer-plain/5.2.0/adventure-text-serializer-plain-5.2.0.jar \
  net/kyori/adventure-text-minimessage/5.2.0/adventure-text-minimessage-5.2.0.jar \
  net/kyori/examination-api/1.3.0/examination-api-1.3.0.jar \
  com/google/guava/guava/33.8.0-jre/guava-33.8.0-jre.jar \
  com/google/code/gson/gson/2.15.0/gson-2.15.0.jar \
  org/yaml/snakeyaml/2.2/snakeyaml-2.2.jar \
  org/jspecify/jspecify/1.0.0/jspecify-1.0.0.jar \
  org/checkerframework/checker-qual/4.2.3/checker-qual-4.2.3.jar \
  com/mojang/brigadier/1.3.11/brigadier-1.3.11.jar \
  org/joml/joml/1.10.9/joml-1.10.9.jar \
  it/unimi/dsi/fastutil/8.5.19/fastutil-8.5.19.jar \
  org/apache/logging/log4j/log4j-api/2.26.0/log4j-api-2.26.0.jar \
  org/slf4j/slf4j-api/2.0.20/slf4j-api-2.0.20.jar \
  net/md-5/bungeecord-chat/1.21-R0.2-deprecated+build.21/bungeecord-chat-1.21-R0.2-deprecated+build.21.jar ; do
  fetch "$p"
done

CP="$LIBS/paper-api.jar"
for j in "$LIBS"/*.jar; do
  [ "$j" = "$LIBS/paper-api.jar" ] || CP="$CP:$j"
done

rm -rf "$OUT" && mkdir -p "$OUT"
find src/main/java -name '*.java' > build/sources.txt
"$JAVAC" --release 25 -encoding UTF-8 -nowarn -Xlint:-options -cp "$CP" -d "$OUT" @build/sources.txt

mkdir -p "$OUT"
cp src/main/resources/config.yml "$OUT/"
cp src/main/resources/plugin.yml "$OUT/plugin.yml"

"$JAR_TOOL" --create --file "$JAR" -C "$OUT" .
echo "Built $JAR"
