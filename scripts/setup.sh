#!/bin/sh
# Creates products and adds or removes modules (tools/setup/README.md): scripts/setup.sh <command> [options]
# The tool is a small Gradle build of its own, so it starts without the Android SDK and works from any folder.
set -e
SETUP_ROOT=$(cd "$(dirname "$0")/.." && pwd)
export SETUP_ROOT
[ -d "$SETUP_ROOT/tools/setup/build/install" ] || echo "The first start builds the tool and takes a minute or two..." >&2
"$SETUP_ROOT/gradlew" -q --console=plain -p "$SETUP_ROOT/tools/setup" installDist
exec "$SETUP_ROOT/tools/setup/build/install/setup/bin/setup" "$@"
