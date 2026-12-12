#!/usr/bin/env bash
# Build Sori for desktop: build/sori-desktop.jar (Java 21+, plays through mpv).
# The YouTube Music, WARP and JSON code in shared/ is a copy of sori-plus's java/com/sori/plus/{yt,net}
# (scripts/sync-shared.sh updates it).
set -euo pipefail
cd "$(dirname "$0")"
find_java() { # a Java 21+ home: $SORI_JAVA_HOME, $JAVA_HOME if new enough, else the newest installed
    for j in "${SORI_JAVA_HOME:-}" "${JAVA_HOME:-}" $(ls -d /usr/lib/jvm/* 2>/dev/null | sort -rV); do
        [ -n "$j" ] && [ -x "$j/bin/java" ] || continue
        v=$("$j/bin/java" -version 2>&1 | head -1 | sed -E 's/.*version "([0-9]+).*/\1/')
        [ "${v:-0}" -ge 21 ] 2>/dev/null && { echo "$j"; return; }
    done
}
JAVA_HOME=$(find_java)
[ -x "${JAVA_HOME:-}/bin/javac" ] || { echo "Java 21+ JDK not found (set SORI_JAVA_HOME)" >&2; exit 1; }
SHARED=shared/com/sori/plus
rm -rf build/classes && mkdir -p build/classes
"$JAVA_HOME/bin/javac" --release 21 -encoding UTF-8 -Xlint:-options -nowarn -d build/classes \
    $(find src -name '*.java') $SHARED/net/*.java $SHARED/yt/*.java
# The phone app's images (res/, taken from sori-plus's app/res) go into the jar.
mkdir -p build/classes/com/sori/desktop/res
cp res/*.png build/classes/com/sori/desktop/res/
printf 'Main-Class: com.sori.desktop.Main\n' > build/manifest.txt
"$JAVA_HOME/bin/jar" --create --file build/sori-desktop.jar --manifest build/manifest.txt -C build/classes .
echo "Built build/sori-desktop.jar"
