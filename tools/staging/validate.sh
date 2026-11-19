#!/usr/bin/env bash
# The staging validation (docs/staging.md). no-mistakes runs it as a command gate on every run,
# because every run reads .no-mistakes.yaml from main; it does its work only when the branch under
# validation is `staging`, and exits 0 at once on any other branch.
#
# On staging, one job at a time: first the version pins (the package, the tables and the fork held
# to version.properties) and the bakes' output held to tools/migration/outputs.json (rehearse.py
# --refresh, which rewrites the entries of bakes whose scripts or lock changed, for review), and the
# committed baked assets held to that same baseline (committed.py check); then each scene gate regenerates its hash, then runs again in a fresh JVM without
# -Pcrforge.updateGolden to confirm it; then the simulation traces twice, held equal; then the sound
# cue gate; last, the status summary (tools/status/status.py), which is not a gate. A failure is
# written as a finding naming the trace to $NO_MISTAKES_FINDINGS_FILE when that is set.
set -u

# Everything below (the branch check, ./gradlew, the requirements) is relative to the repo root.
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd -P)"
cd "$ROOT" || exit 1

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

# Run worktrees are disposable and hold no raw package, so the inputs the bake needs live in a
# per-user home that outlives them (docs/staging.md, "The bake's Python and the raw package").
CRFORGE_HOME="${CRFORGE_HOME:-${XDG_DATA_HOME:-$HOME/.local/share}/crforge-render}"
# The raw game package the bake defaults to (plugin/build.gradle.kts) and its lock is for, named in
# version.properties, the one place that names the version under work.
XAPK_NAME="$(sed -n 's/^package=//p' "$ROOT/version.properties")"
requirements="$ROOT/tools/bake/requirements.txt"
requirements3d="$ROOT/tools/bake/requirements-3d.txt"

has_bake_modules() { [ -x "$1" ] && "$1" -I -c 'import texture2ddecoder, PIL, zstandard, flatbuffers, numpy, orjson' >/dev/null 2>&1; }

# Makes the bake's environment from the pinned requirements, once per set of pins: the directory is
# named by the requirements' hash, so a pin change makes a new one rather than reusing a stale one.
# `.complete` is written last, so an interrupted install is redone, not trusted.
bake_venv() {
  local pins venv uv
  pins=$(cat "$requirements" "$requirements3d" | sha256sum | cut -c1-12) || return 1
  venv="$CRFORGE_HOME/bake-venv/$pins"
  if [ -f "$venv/.complete" ] && has_bake_modules "$venv/bin/python"; then
    printf '%s\n' "$venv/bin/python"; return 0
  fi
  echo "staging validation: installing the pinned bake modules into $venv" >&2
  mkdir -p "$CRFORGE_HOME/bake-venv" || return 1
  rm -f "$venv/.complete"
  uv="$(command -v uv || echo "$HOME/.local/bin/uv")"
  if [ -x "$uv" ]; then
    "$uv" venv --quiet --clear "$venv" >&2 &&
      "$uv" pip install --quiet --python "$venv/bin/python" -r "$requirements" -r "$requirements3d" >&2 || return 1
  else
    python3 -m venv --clear "$venv" >&2 &&
      "$venv/bin/python" -m pip install --quiet -r "$requirements" -r "$requirements3d" >&2 || return 1
  fi
  has_bake_modules "$venv/bin/python" || return 1
  : > "$venv/.complete"
  printf '%s\n' "$venv/bin/python"
}

if [ -z "${CRFORGE_XAPK:-}" ]; then
  for candidate in "$ROOT/assets-src/$XAPK_NAME" "$CRFORGE_HOME/assets-src/$XAPK_NAME"; do
    [ -f "$candidate" ] && { CRFORGE_XAPK=$candidate; break; }
  done
  if [ -z "${CRFORGE_XAPK:-}" ]; then
    echo "staging validation: the raw game package $XAPK_NAME is in neither $ROOT/assets-src/ nor $CRFORGE_HOME/assets-src/; put it (or a symlink to it) in $CRFORGE_HOME/assets-src/, or set CRFORGE_XAPK to it" >&2
    exit 1
  fi
elif [ ! -f "$CRFORGE_XAPK" ]; then
  echo "staging validation: CRFORGE_XAPK ($CRFORGE_XAPK) is not a file; set CRFORGE_XAPK to the raw game package (.xapk), or unset it to use $CRFORGE_HOME/assets-src/$XAPK_NAME" >&2
  exit 1
fi
if [ -n "${CRFORGE_PYTHON:-}" ]; then
  if ! has_bake_modules "$CRFORGE_PYTHON"; then
    echo "staging validation: CRFORGE_PYTHON ($CRFORGE_PYTHON) must be an executable Python that imports texture2ddecoder, PIL, zstandard, flatbuffers, numpy and orjson (a venv with tools/bake/requirements.txt and requirements-3d.txt); fix it, or unset it to let the script make one under $CRFORGE_HOME/bake-venv" >&2
    exit 1
  fi
elif ! CRFORGE_PYTHON=$(bake_venv); then
  echo "staging validation: could not make the bake's Python under $CRFORGE_HOME/bake-venv from tools/bake/requirements.txt and requirements-3d.txt; it needs uv (or python3 with venv and pip), and the network unless their cache already holds the pins. Get uv, or set CRFORGE_PYTHON to a Python with tools/bake/requirements.txt and requirements-3d.txt" >&2
  exit 1
fi

echo "staging validation: bake Python $CRFORGE_PYTHON, package $CRFORGE_XAPK"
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

# The package is the content version.properties names, its client-bound files are the lock's, and
# the tables and the fork are for that version (docs/migration.md, "What pins a version").
tables="${CRFORGE_TABLES:-$ROOT/tables/$(sed -n 's/^dataVersion=//p' version.properties)}"
echo "staging validation: tools/migration/pins.py check --xapk $CRFORGE_XAPK --tables $tables --fork $CRFORGE_FORK"
python3 -I tools/migration/pins.py check --xapk "$CRFORGE_XAPK" --tables "$tables" --fork "$CRFORGE_FORK" \
  || finding staging-pins version.properties "pins: the package, the tables or the fork is not the version version.properties names (see the gate log)"
# Every bake's output, file by file, against the committed baseline. A bake whose scripts or lock
# changed has its entry rewritten here; review outputs.json's diff and commit it with the hashes.
echo "staging validation: tools/migration/rehearse.py --refresh"
python3 -I tools/migration/rehearse.py --xapk "$CRFORGE_XAPK" --python "$CRFORGE_PYTHON" --scratch "$out/rehearse" --refresh \
  || finding staging-bake-outputs tools/migration/outputs.json "rehearse: a bake refused, or its output moved with its scripts, lock and modules unchanged (see the gate log and $out/rehearse/<bake>.log)"
rm -rf "$out/rehearse/work"
# What the renders below and a clone load is the committed art and sound: each held bake's committed
# folder must be its baseline entry, file by file, so what was just reproduced is what is committed.
echo "staging validation: tools/migration/committed.py check"
python3 -I tools/migration/committed.py check \
  || finding staging-committed-assets tools/migration/outputs.json "committed: the baked assets committed under plugin/baked or audio/baked are not what the bakes produce (see the gate log)"

for gate in renderSlice:traces/archer-duel.json renderBattle:traces/roster-battle.json rosterSweep:traces/sweep renderActor:traces/minion-giant.json renderForms3d:traces/3d-forms.json renderRandom3d:traces/3d-random.json renderSequences3d:traces/3d-sequences.json renderWings3d:traces/3d-wings.json renderShield3d:traces/3d-shield.json renderProps3d:traces/3d-props.json; do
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
run staging-cues-audioReplay traces "audioReplay: the sound cues no longer match traces/*.cues.*" :harness:audioReplay

# Where the renderer stands (docs/map.md): the parity rows by state, the open issues by milestone and
# label, the open issues a commit here closes, and the link checks. Not a gate: the pull request
# from staging into main carries it in its body (docs/staging.md).
echo "staging validation: tools/status/status.py, to $out/status.md"
if python3 -I tools/status/status.py > "$out/status.md"; then
  cat "$out/status.md"
else
  echo "staging validation: tools/status/status.py failed; run it again before the pull request into main" >&2
fi

if [ -n "${NO_MISTAKES_FINDINGS_FILE:-}" ] && [ ${#findings[@]} -gt 0 ]; then
  printf '%s\n' "${findings[@]}" | python3 -I -c 'import json,sys; json.dump({"findings":[json.loads(l) for l in sys.stdin]}, open(sys.argv[1],"w"), indent=2)' "$NO_MISTAKES_FINDINGS_FILE"
fi
[ ${#findings[@]} -eq 0 ] && echo "staging validation: green; commit any changed traces/*.scenes.sha256, new traces/*.cues.txt and a refreshed tools/migration/outputs.json on staging, and put $out/status.md in the pull request into main"
[ ${#findings[@]} -eq 0 ]
