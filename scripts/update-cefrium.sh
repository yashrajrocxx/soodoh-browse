#!/usr/bin/env bash
# scripts/update-cefrium.sh — Upstream Cefrium Chromium engine bump helper for soodoh-browse.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PROPS="$REPO_ROOT/gradle.properties"
TOML="$REPO_ROOT/gradle/libs.versions.toml"

CURRENT="$(grep '^cefriumVersion=' "$PROPS" | cut -d= -f2)"
echo "Current pinned Cefrium version: $CURRENT"

if [ "${1:-check}" = "check" ]; then
  LATEST="$(curl -sfL https://maven.cefrium.com/com/cefrium/cefrium-sdk-core/maven-metadata.xml | grep -o '<release>[^<]*</release>' | sed 's|<[^>]*>||g')"
  echo "Latest on maven.cefrium.com:    $LATEST"
  if [ "$CURRENT" != "$LATEST" ]; then
    echo "Update available. Run: ./scripts/update-cefrium.sh $LATEST"
  else
    echo "Engine is up to date."
  fi
  exit 0
fi

TARGET="$1"
echo "Updating Cefrium engine $CURRENT -> $TARGET ..."
sed -i "s|^cefriumVersion=.*|cefriumVersion=$TARGET|" "$PROPS"
sed -i "s|^cefrium = \".*\"|cefrium = \"$TARGET\"|" "$TOML"
echo "Updated. Run JAVA_HOME=~/.local/jdk-25 ./gradlew :app:assembleRelease to verify."
