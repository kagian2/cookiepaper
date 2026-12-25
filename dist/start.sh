#!/usr/bin/env sh
# Starts CookiePaper. Usage: ./start.sh   or   RAM=2G JAR=cookiepaper.jar ./start.sh
# CookiePaper needs Java 25 or newer.
cd "$(dirname "$0")" || exit 1

# RAM = the Java heap. The whole process needs about 1 GB more, so on a host with a fixed limit use
# limit minus 1 GB: 3 GB plan -> 2G, 4 GB plan -> 3G, 5 GB plan -> 4G.
# 3G is the comfortable size: with 24 players 2G works, but pauses for about 0.7 s now and then.
RAM="${RAM:-3G}"
JAR="${JAR:-cookiepaper.jar}"
JAVA="${JAVA:-java}"

if ! command -v "$JAVA" >/dev/null 2>&1; then
  echo "Java was not found. Install Java 25 or set JAVA=/path/to/java."; exit 1
fi
VERSION=$("$JAVA" -version 2>&1 | sed -n 's/.*version "\([0-9][0-9]*\).*/\1/p' | head -n 1)
if [ -z "$VERSION" ] || [ "$VERSION" -lt 25 ]; then
  echo "CookiePaper needs Java 25, this is Java ${VERSION:-unknown}. Set JAVA=/path/to/java25/bin/java."; exit 1
fi
if [ ! -f "$JAR" ]; then echo "$JAR is not in $(pwd)."; exit 1; fi

# The first run of a new server only writes config/leaf-loader.yml and would stop there. Let it do that and
# unpack its files now, without starting a server, so the real start below runs once and a crash is never retried.
if [ ! -f config/leaf-loader.yml ]; then
  echo "First start: preparing the server files."
  "$JAVA" -Dpaperclip.patchonly=true -jar "$JAR" || exit 1
fi

# Compact object headers (needs Java 25): smaller objects, about 9% less live heap, no cost seen in mspt.
# G1, the default collector, is right for 2-4 GB: ZGC needs much more memory and stalled at 3 GB.
# With 8 GB or more free, try FLAGS="-XX:+UseCompactObjectHeaders -XX:+UseZGC" RAM=4G for near-zero pauses.
# Do not set -Xms as high as RAM and do not add AlwaysPreTouch: the server would take all of it at once.
FLAGS="${FLAGS:--XX:+UseCompactObjectHeaders}"

# shellcheck disable=SC2086
exec "$JAVA" -Xms1G "-Xmx$RAM" $FLAGS -jar "$JAR" --nogui
