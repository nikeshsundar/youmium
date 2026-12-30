#!/bin/bash
# Makes the code that version: set-version.sh <version> <build number>. What is new in it shows by itself (Stages.kt).
set -euo pipefail
cd "$(dirname "$0")/.."
sed -i "s/^const val APP_VERSION = \".*\"/const val APP_VERSION = \"$1\"/" common/src/app/tubehaus/ui/YouLook.kt
sed -i "s/^app\.versionName=.*/app.versionName=$1/; s/^app\.versionCode=.*/app.versionCode=$2/" gradle.properties
grep -qx "const val APP_VERSION = \"$1\"" common/src/app/tubehaus/ui/YouLook.kt
grep -qx "app.versionName=$1" gradle.properties
grep -qx "app.versionCode=$2" gradle.properties
