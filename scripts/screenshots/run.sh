#!/usr/bin/env bash
# Takes the README pictures: a real dedicated server with MineColonies and Colony Caretaker, and a real client.
# Usage: scripts/screenshots/run.sh <output folder>. CI only: it accepts the Minecraft EULA for a throwaway server.
set -euo pipefail
cd "$(dirname "$0")/../.."
out="$(realpath -m "${1:-docs/images}")"
gradle=(./gradlew -Pscreenshots --no-daemon --console=plain)
rm -rf run run-client
mkdir -p run/config run/world/serverconfig run-client/config "$out"

echo 'eula=true' > run/eula.txt
cat > run/server.properties <<'P'
online-mode=false
spawn-protection=0
view-distance=12
simulation-distance=10
max-tick-time=-1
level-type=minecraft\:flat
generator-settings={"biome"\:"minecraft\:forest","features"\:true,"lakes"\:false,"layers"\:[{"block"\:"minecraft\:bedrock","height"\:1},{"block"\:"minecraft\:stone","height"\:123},{"block"\:"minecraft\:dirt","height"\:3},{"block"\:"minecraft\:grass_block","height"\:1}]}
level-seed=colony-caretaker
motd=Colony Caretaker test world
P
for folder in run/config run/world/serverconfig; do
  cat > "$folder/colonycaretaker-server.toml" <<'P'
[keepAlive]
keepActiveColonies = [1]
[commands]
playerAccess = "OWNER"
P
  # Builders receive their materials, so building work goes on without a stocked warehouse.
  printf '[requestSystem]\ncreativeresolve = true\n' > "$folder/minecolonies-server.toml"
done
cat > run-client/options.txt <<'P'
version:3955
onboardAccessibility:false
skipMultiplayerWarning:true
joinedFirstServer:true
tutorialStep:none
pauseOnLostFocus:false
narrator:0
guiScale:3
renderDistance:12
graphicsMode:1
maxFps:30
enableVsync:false
soundCategory_master:0.0
P
printf 'earlyWindowControl = false\n' > run-client/config/fml.toml

"${gradle[@]}" studioClasses classes
"${gradle[@]}" runStudioServer > server.log 2>&1 < /dev/null &
server=$!
trap 'kill $server 2>/dev/null || true' EXIT
for _ in $(seq 180); do
  grep -Eq 'Done \([0-9.]+s\)!' server.log && break
  kill -0 $server || { tail -50 server.log; exit 1; }
  sleep 5
done
grep -Eq 'Done \([0-9.]+s\)!' server.log

export LIBGL_ALWAYS_SOFTWARE=1
timeout 1800 xvfb-run -a -s '-screen 0 1920x1080x24' "${gradle[@]}" runStudioClient > client.log 2>&1 < /dev/null \
  || { tail -80 client.log; exit 1; }
wait $server || true
trap - EXIT
if grep -q 'REFUSED' server.log; then grep 'REFUSED' server.log; exit 1; fi
cp run-client/screenshots/*.png "$out/"
file "$out"/*.png
