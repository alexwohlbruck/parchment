#!/usr/bin/env bash
# Downloads the MapLibre Native fork's prebuilt engine from its GitHub release into <dest>/dist-parchment, the layout
# ios/project.yml and android/settings.gradle.kts expect from a local fork build. See docs/native/release.md.
#
# Usage: scripts/native/fetch-maplibre-native.sh <ios|android|all> <dest>
# The release is the fork tag `parchment-v<version>`, where <version> is `maplibre` in android/gradle/libs.versions.toml.
set -euo pipefail

platform="${1:-}"
dest="${2:-}"
case "$platform" in ios|android|all) ;; *) echo "usage: $0 <ios|android|all> <dest>" >&2; exit 1 ;; esac
[[ -n "$dest" ]] || { echo "usage: $0 <ios|android|all> <dest>" >&2; exit 1; }

root="$(cd "$(dirname "$0")/../.." && pwd)"
repo="${MAPLIBRE_NATIVE_REPO:-alexwohlbruck/maplibre-native}"
version="$(sed -n 's/^maplibre *= *"\(.*\)"/\1/p' "$root/android/gradle/libs.versions.toml")"
tag="parchment-v$version"
base="${MAPLIBRE_NATIVE_RELEASE_URL:-https://github.com/$repo/releases/download/$tag}"

if [[ "$version" == *.dev ]]; then
  echo "android/gradle/libs.versions.toml pins the local fork build ($version)." >&2
  echo "Publish a fork release and pin its version; see docs/native/release.md." >&2
  exit 1
fi

scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT
download() { curl --fail --location --silent --show-error --retry 3 -o "$scratch/$1" "$base/$1"; }

if [[ "$platform" == ios || "$platform" == all ]]; then
  download MapLibre.xcframework.zip
  download MapLibre.xcframework.zip.checksum
  actual="$(shasum -a 256 "$scratch/MapLibre.xcframework.zip" | cut -d' ' -f1)"
  if [[ "$actual" != "$(tr -d '[:space:]' < "$scratch/MapLibre.xcframework.zip.checksum")" ]]; then
    echo "MapLibre.xcframework.zip from $tag does not match its checksum" >&2
    exit 1
  fi
  rm -rf "$dest/dist-parchment/ios" && mkdir -p "$dest/dist-parchment/ios"
  unzip -q "$scratch/MapLibre.xcframework.zip" -d "$dest/dist-parchment/ios"
  echo "iOS: $dest/dist-parchment/ios/MapLibre.xcframework ($tag)"
fi

if [[ "$platform" == android || "$platform" == all ]]; then
  download maplibre-android-maven.zip
  rm -rf "$dest/dist-parchment/android/maven" && mkdir -p "$dest/dist-parchment/android/maven"
  unzip -q "$scratch/maplibre-android-maven.zip" -d "$dest/dist-parchment/android/maven"
  if [[ ! -d "$dest/dist-parchment/android/maven/org/maplibre/gl/android-sdk-opengl/$version" ]]; then
    echo "maplibre-android-maven.zip from $tag has no android-sdk-opengl $version" >&2
    exit 1
  fi
  echo "Android: $dest/dist-parchment/android/maven ($tag)"
fi
