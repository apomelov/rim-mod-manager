#!/usr/bin/env bash
# Demo environment for recording the presentation video (demo/script.md).
# The app runs on a config folder of its own, so the real settings and library stay untouched;
# the game, its mods and ModsConfig.xml are the real ones.
#
#   demo/demo.sh start <state>   restore a saved state and start the app on http://localhost:8790
#   demo/demo.sh save <state>    save the current demo state under a name (to retake a scene from there)
#   demo/demo.sh list            list saved states
#
# A state is settings.yaml and library.yaml (either may be absent: no settings.yaml = the welcome page).
# Backups of ModsConfig.xml made by activation stay in the demo config folder across restores.
set -euo pipefail
cd "$(dirname "$0")/.."

DEMO_DIR="${RMM_DEMO_DIR:-$HOME/.local/share/rimmodmanager-demo}"
CONFIG="$DEMO_DIR/config"
STATES="$DEMO_DIR/states"
PORT="${RMM_DEMO_PORT:-8790}"
JAR=server/build/libs/rimworld-mod-manager.jar
FILES=(settings.yaml library.yaml)

usage() { sed -n '5,8p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }

case "${1:-}" in
  start)
    state="${2:-}"; [[ -n "$state" ]] || usage
    [[ -d "$STATES/$state" ]] || { echo "No state '$state' in $STATES"; exit 1; }
    mkdir -p "$CONFIG"
    for f in "${FILES[@]}"; do
      if [[ -f "$STATES/$state/$f" ]]; then cp "$STATES/$state/$f" "$CONFIG/$f"; else rm -f "$CONFIG/$f"; fi
    done
    [[ -f "$JAR" ]] || ./gradlew :server:shadowJar -q
    echo "State '$state' restored. Open http://localhost:$PORT (Ctrl+C stops the app)."
    exec java -Drmm.configDir="$CONFIG" -Drmm.port="$PORT" -jar "$JAR"
    ;;
  save)
    state="${2:-}"; [[ -n "$state" ]] || usage
    mkdir -p "$STATES/$state"
    for f in "${FILES[@]}"; do
      if [[ -f "$CONFIG/$f" ]]; then cp "$CONFIG/$f" "$STATES/$state/$f"; else rm -f "$STATES/$state/$f"; fi
    done
    echo "Saved state '$state'."
    ;;
  list)
    ls -1 "$STATES" 2>/dev/null || echo "No states yet in $STATES"
    ;;
  *) usage ;;
esac
