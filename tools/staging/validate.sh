#!/usr/bin/env bash
# The staging validation (docs/staging.md). no-mistakes runs it as a command gate on every run,
# because every run reads .no-mistakes.yaml from main; it does its work only when the branch under
# validation is `staging`, and exits 0 at once on any other branch.
#
# On staging, one Gradle job at a time: each scene gate regenerates its hash, then runs again in a
# fresh JVM without -Pcrforge.updateGolden to confirm it; then the simulation traces twice, held
# equal; then the sound cue gate. A failure is
# written as a finding naming the trace to $NO_MISTAKES_FINDINGS_FILE when that is set.
set -u

branch() {
  # A run worktree may be on the branch or detached at its tip, so check both.
  local b
  b=$(git rev-parse --abbrev-ref HEAD 2>/dev/null || :)
  if [ "$b" != HEAD ] && [ -n "$b" ]; then printf '%s\n' "$b"; return; fi
  [ -n "${NO_MISTAKES_BRANCH:-}" ] && { printf '%s\n' "$NO_MISTAKES_BRANCH"; return; }
  local head; head=$(git rev-parse HEAD 2>/dev/null || :)
  for ref in refs/heads/staging refs/remotes/origin/staging; do
    [ -n "$head" ] && [ "$(git rev-parse -q --verify "$ref" 2>/dev/null)" = "$head" ] && { echo staging; return; }
  done
  printf '%s\n' "$b"
}

if [ "${CRFORGE_STAGING_FORCE:-}" != 1 ] && [ "$(branch)" != staging ]; then
  echo "staging validation: not the staging branch; nothing to do"
  exit 0
fi

export JAVA_HOME="${JAVA_HOME:-/home/user/tools/jdk-21.0.12.1+1}"
export CRFORGE_FORK="${CRFORGE_FORK:-/home/user/firstmate/projects/crforge-fork}"
out="${CRFORGE_STAGING_OUT:-$(mktemp -d)}"
CRFORGE_PYTHON="${CRFORGE_PYTHON:-/home/user/firstmate/data/crv-staging-1/bake-venv/bin/python}"
CRFORGE_XAPK="${CRFORGE_XAPK:-/home/user/firstmate/projects/crforge-render/assets-src/Clash Royale_160635007.xapk}"
if [ ! -x "$CRFORGE_PYTHON" ] || ! "$CRFORGE_PYTHON" -I -c 'import texture2ddecoder, PIL, zstandard' >/dev/null 2>&1; then
  echo "staging validation: CRFORGE_PYTHON ($CRFORGE_PYTHON) must be an executable Python that imports texture2ddecoder, PIL and zstandard (a venv with tools/bake/requirements.txt); set CRFORGE_PYTHON to one" >&2
  exit 1
fi
if [ ! -f "$CRFORGE_XAPK" ]; then
  echo "staging validation: CRFORGE_XAPK ($CRFORGE_XAPK) is not a file; set CRFORGE_XAPK to the raw game package (.xapk)" >&2
  exit 1
fi
gradle=(./gradlew --no-daemon --console=plain "-Pcrforge.python=$CRFORGE_PYTHON" "-Pcrforge.xapk=$CRFORGE_XAPK")
findings=()

finding() { # id, file, description
  findings+=("$(python3 -I -c 'import json,sys; print(json.dumps({"id":sys.argv[1],"severity":"error","file":sys.argv[2],"description":sys.argv[3]}))' "$1" "$2" "$3")")
  echo "staging validation: FAIL [$1] $2: $3" >&2
}

run() { # id, file, what failed, gradle args...
  local id=$1 file=$2 what=$3; shift 3
  echo "staging validation: ${gradle[*]} $*"
  "${gradle[@]}" "$@" || finding "$id" "$file" "$what (${gradle[*]} $* failed; see the gate log)"
}

for gate in renderSlice:traces/archer-duel.json renderBattle:traces/roster-battle.json rosterSweep:traces/sweep renderActor:traces/minion-giant.json; do
  task=${gate%%:*} trace=${gate#*:}
  name=$(basename "${trace%.json}")
  run "staging-$name-$task-update" "$trace" "$task: regenerating the scene hash of $trace failed" ":harness:$task" -Pcrforge.renderOut="$out/$task" -Pcrforge.updateGolden
  run "staging-$name-$task-confirm" "$trace" "$task: the regenerated scene hash of $trace does not hold in a fresh JVM" ":harness:$task" -Pcrforge.renderOut="$out/$task"
done
# W-20 gate 2 on the simulation, across fresh JVMs: every committed trace's simulation-trace hash,
# the battle gate on, twice; the two runs must agree. No hash is committed.
rm -f "$out/sim-1.txt" "$out/sim-2.txt"
run staging-sim-simTraces-first traces "simTraces: the first run failed" :harness:simTraces -Pcrforge.simOut="$out/sim-1.txt"
run staging-sim-simTraces-second traces "simTraces: the second run failed" :harness:simTraces -Pcrforge.simOut="$out/sim-2.txt"
if [ -f "$out/sim-1.txt" ] && [ -f "$out/sim-2.txt" ] && ! cmp -s "$out/sim-1.txt" "$out/sim-2.txt"; then
  finding staging-sim-simTraces-repeat traces "simTraces: the same traces gave different simulation traces in two fresh JVMs ($(diff "$out/sim-1.txt" "$out/sim-2.txt" | head -c 400))"
fi
# A trace with no cue log yet gets its first one; every other log is held as committed.
run staging-cues-audioReplay traces "audioReplay: the sound cues no longer match traces/*.cues.*" :harness:audioReplay -Pcrforge.writeMissingCues

if [ -n "${NO_MISTAKES_FINDINGS_FILE:-}" ] && [ ${#findings[@]} -gt 0 ]; then
  printf '%s\n' "${findings[@]}" | python3 -I -c 'import json,sys; json.dump({"findings":[json.loads(l) for l in sys.stdin]}, open(sys.argv[1],"w"), indent=2)' "$NO_MISTAKES_FINDINGS_FILE"
fi
[ ${#findings[@]} -eq 0 ] && echo "staging validation: green; commit any changed traces/*.scenes.sha256 and new traces/*.cues.txt on staging"
[ ${#findings[@]} -eq 0 ]
