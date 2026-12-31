#!/bin/sh
# Re-export rigs/poses, repaint assets and render previews.  usage: tools/preview.sh [preview dir]
set -e
cd "$(dirname "$0")/.."
T=$(mktemp -d)
javac -d "$T" src/main/java/dev/understudy/core/*.java src/coretest/java/Export.java
java -cp "$T" Export "$T/export.json"
python3 tools/assets.py "$T/export.json" src/main/resources ${1:+"$1"}
