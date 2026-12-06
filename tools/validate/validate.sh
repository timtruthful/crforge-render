#!/usr/bin/env bash
# The render, sound and bake gates, run for what a change touches (docs/validation.md).
#
#   tools/validate/validate.sh [--update] [--out DIR] [--frames SPEC] ITEM...
#
# ITEM is one of:
#   a render gate's name: any of SCENE_GATES below (listed in docs/parity/gates.md,
#   "The render gates")
#                       a scene gate: the battle gate on every tick, and the scenes held to the
#                       committed traces/<trace>.scenes.sha256, in a fresh JVM
#   rosterSweep:<battle>[,...]
#                       the sweep gate on only those battles of traces/sweep/ (sweep-03,sweep-11),
#                       each held to its own file, traces/sweep.scenes/<battle>.sha256; not with
#                       --update, which writes every battle's file and so plays every battle
#   cues:<name>[,...]   the sound cue gate (audioReplay) for those traces (traces/<name>.json) or
#                       sweep folders (traces/<name>/), held to their committed cue logs, or for a
#                       sweep to one hash file a battle (traces/<name>.cues/<battle>.sha256)
#   sim                 every committed trace's simulation trace, twice, in fresh JVMs, held equal
#   bake:<bake>[,...]   tools/migration/rehearse.py --only: those bakes (roster, hud, effects, audio)
#                       must reproduce their committed baseline entry; needs the raw package
#   full                the full validation, on demand (issue #175): the version pins, every bake
#                       held with rehearse.py --refresh, the committed assets, every scene gate,
#                       sim, the cue gate on every trace, then the status report
#
# Without --update each scene and cue gate runs once and holds the committed value: one fresh JVM
# that must give what was committed. With --update each writes its value (-Pcrforge.updateGolden;
# a scene gate's <task>Update), then runs again in a fresh JVM without the flag, so the new value is
# held twice: the same output twice. A scene gate's two runs share one Gradle invocation, each in
# its own JVM. Review and commit what --update rewrote; a PR rewrites only what it touches.
#
# A scene gate paints, reads back and hashes every refresh, but writes as PNG only the refreshes
# --frames names (-Pcrforge.frames): by default every:10, each tenth tick at its last refresh, and
# `all` (every refresh, what tools/render/make_*.py read) under `full`. SPEC is `all`, `none`, or a
# comma list of every:N and tick numbers, for example every:10,215,216.
#
# One Gradle job at a time. Each gate's frames, scenes and summary land in DIR/<task>/ (a new
# temporary folder unless --out or CRFORGE_VALIDATE_OUT names one): look at the stills there. Every
# failure is printed as `validate: FAIL [<id>] <file>: <what>`, and the script exits 1 if any gate
# failed, after running the rest.
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd -P)"
cd "$ROOT" || exit 1

SCENE_GATES=(
  renderSlice:traces/archer-duel.json
  renderBattle:traces/roster-battle.json
  rosterSweep:traces/sweep
  renderActor:traces/minion-giant.json
  renderForms3d:traces/3d-forms.json
  renderRandom3d:traces/3d-random.json
  renderSequences3d:traces/3d-sequences.json
  renderWings3d:traces/3d-wings.json
  renderShield3d:traces/3d-shield.json
  renderProps3d:traces/3d-props.json
  renderHeroes3d:traces/3d-heroes.json
  renderDarkPrince3d:traces/3d-darkprince.json
  renderCardPlays:traces/card-plays.json
)

usage() { sed -n '2,40p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//' >&2; exit 2; }

update=0
out="${CRFORGE_VALIDATE_OUT:-}"
frames=
items=()
while [ $# -gt 0 ]; do
  case $1 in
    --update) update=1 ;;
    --out) [ $# -ge 2 ] || usage; out=$2; shift ;;
    --frames) [ $# -ge 2 ] || usage; frames=$2; shift ;;
    -h|--help) usage ;;
    -*) echo "validate: unknown option $1" >&2; usage ;;
    *) items+=("$1") ;;
  esac
  shift
done
[ ${#items[@]} -gt 0 ] || usage

scene_trace() { # task -> trace, or nothing
  local g
  for g in "${SCENE_GATES[@]}"; do [ "${g%%:*}" = "$1" ] && { printf '%s\n' "${g#*:}"; return; }; done
}

# Expand `full` and refuse unknown items before anything runs.
full=0 needs_bake=0 plan=()
for item in "${items[@]}"; do
  case $item in
    full)
      full=1 needs_bake=1
      for g in "${SCENE_GATES[@]}"; do plan+=("${g%%:*}"); done
      plan+=(sim cues:) ;;
    sim|cues:?*) plan+=("$item") ;;
    bake:?*) needs_bake=1; plan+=("$item") ;;
    rosterSweep:?*)
      [ $update = 0 ] || { echo "validate: --update writes every battle's file in traces/sweep.scenes/, so it takes rosterSweep, not $item" >&2; exit 2; }
      plan+=("$item") ;;
    *)
      [ -n "$(scene_trace "$item")" ] || { echo "validate: unknown item $item" >&2; usage; }
      plan+=("$item") ;;
  esac
done

if [ -z "$frames" ]; then
  frames=every:10
  [ $full = 1 ] && frames=all
fi
case $frames in
  all|none|every:[1-9]*|[0-9]*) ;;
  *) echo "validate: --frames takes all, none, or a comma list of every:N and ticks, not $frames" >&2; usage ;;
esac

[ -n "$out" ] || out=$(mktemp -d)
mkdir -p "$out"
echo "validate: output under $out"

# Only the bakes need the raw package and the bake's Python. Run worktrees are disposable and hold
# no raw package, so both live in a per-user home that outlives them (docs/validation.md, "The bake's
# Python and the raw package").
CRFORGE_HOME="${CRFORGE_HOME:-${XDG_DATA_HOME:-$HOME/.local/share}/crforge-render}"
# The JDK and the fork default to per-user places too, named from $HOME at run time: the fork is
# $CRFORGE_HOME/fork, a symlink to the fork checkout, because a run worktree has no sibling
# ../crforge-fork (docs/validation.md, "The bake's Python and the raw package").
export JAVA_HOME="${JAVA_HOME:-$HOME/tools/jdk-21.0.12.1+1}"
export CRFORGE_FORK="${CRFORGE_FORK:-$CRFORGE_HOME/fork}"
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
  echo "validate: installing the pinned bake modules into $venv" >&2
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

gradle=(./gradlew --no-daemon --console=plain)
if [ $needs_bake = 1 ]; then
  if [ -z "${CRFORGE_XAPK:-}" ]; then
    for candidate in "$ROOT/assets-src/$XAPK_NAME" "$CRFORGE_HOME/assets-src/$XAPK_NAME"; do
      [ -f "$candidate" ] && { CRFORGE_XAPK=$candidate; break; }
    done
    if [ -z "${CRFORGE_XAPK:-}" ]; then
      echo "validate: the raw game package $XAPK_NAME is in neither $ROOT/assets-src/ nor $CRFORGE_HOME/assets-src/; put it (or a symlink to it) in $CRFORGE_HOME/assets-src/, or set CRFORGE_XAPK to it" >&2
      exit 1
    fi
  elif [ ! -f "$CRFORGE_XAPK" ]; then
    echo "validate: CRFORGE_XAPK ($CRFORGE_XAPK) is not a file; set CRFORGE_XAPK to the raw game package (.xapk), or unset it to use $CRFORGE_HOME/assets-src/$XAPK_NAME" >&2
    exit 1
  fi
  if [ -n "${CRFORGE_PYTHON:-}" ]; then
    if ! has_bake_modules "$CRFORGE_PYTHON"; then
      echo "validate: CRFORGE_PYTHON ($CRFORGE_PYTHON) must be an executable Python that imports texture2ddecoder, PIL, zstandard, flatbuffers, numpy and orjson (a venv with tools/bake/requirements.txt and requirements-3d.txt); fix it, or unset it to let the script make one under $CRFORGE_HOME/bake-venv" >&2
      exit 1
    fi
  elif ! CRFORGE_PYTHON=$(bake_venv); then
    echo "validate: could not make the bake's Python under $CRFORGE_HOME/bake-venv from tools/bake/requirements.txt and requirements-3d.txt; it needs uv (or python3 with venv and pip), and the network unless their cache already holds the pins. Get uv, or set CRFORGE_PYTHON to a Python with tools/bake/requirements.txt and requirements-3d.txt" >&2
    exit 1
  fi
  echo "validate: bake Python $CRFORGE_PYTHON, package $CRFORGE_XAPK"
  gradle+=("-Pcrforge.python=$CRFORGE_PYTHON" "-Pcrforge.xapk=$CRFORGE_XAPK")
fi

failed=0
finding() { # id, file, description
  failed=1
  echo "validate: FAIL [$1] $2: $3" >&2
}

run() { # id, file, what failed, gradle args...
  local id=$1 file=$2 what=$3; shift 3
  echo "validate: ${gradle[*]} $*"
  "${gradle[@]}" "$@" || finding "$id" "$file" "$what (${gradle[*]} $* failed; see the log above)"
}

if [ $full = 1 ]; then
  # The package is the content version.properties names, its client-bound files are the lock's, and
  # the tables and the fork are for that version (docs/migration.md, "What pins a version").
  tables="${CRFORGE_TABLES:-$ROOT/tables/$(sed -n 's/^dataVersion=//p' version.properties)}"
  echo "validate: tools/migration/pins.py check --xapk $CRFORGE_XAPK --tables $tables --fork $CRFORGE_FORK"
  python3 -I tools/migration/pins.py check --xapk "$CRFORGE_XAPK" --tables "$tables" --fork "$CRFORGE_FORK" \
    || finding full-pins version.properties "pins: the package, the tables or the fork is not the version version.properties names"
  # Every bake's output, file by file, against the committed baseline. A bake whose scripts or lock
  # changed has its entry rewritten here; review the diff of tools/migration/outputs/ and commit it.
  echo "validate: tools/migration/rehearse.py --refresh"
  python3 -I tools/migration/rehearse.py --xapk "$CRFORGE_XAPK" --python "$CRFORGE_PYTHON" --scratch "$out/rehearse" --refresh \
    || finding full-bake-outputs tools/migration/outputs "rehearse: a bake refused, or its output moved with its scripts, lock and modules unchanged (see $out/rehearse/<bake>.log)"
  rm -rf "$out/rehearse/work"
  # What the renders and a clone load is the committed art and sound: each held bake's committed
  # folder must be its baseline entry, file by file.
  echo "validate: tools/migration/committed.py check"
  python3 -I tools/migration/committed.py check \
    || finding full-committed-assets tools/migration/outputs "committed: the baked assets under plugin/baked or audio/baked are not what the bakes produce"
fi

flag=()
[ $update = 1 ] && flag=(-Pcrforge.updateGolden)
for item in "${plan[@]}"; do
  case $item in
    sim)
      # W-20 gate 2 on the simulation, across fresh JVMs; no hash is committed.
      rm -f "$out/sim-1.txt" "$out/sim-2.txt"
      run sim-first traces "simTraces: the first run failed" :harness:simTraces -Pcrforge.simOut="$out/sim-1.txt"
      run sim-second traces "simTraces: the second run failed" :harness:simTraces -Pcrforge.simOut="$out/sim-2.txt"
      if [ -f "$out/sim-1.txt" ] && [ -f "$out/sim-2.txt" ] && ! cmp -s "$out/sim-1.txt" "$out/sim-2.txt"; then
        finding sim-repeat traces "simTraces: the same traces gave different simulation traces in two fresh JVMs ($(diff "$out/sim-1.txt" "$out/sim-2.txt" | head -c 400))"
      fi ;;
    cues:*)
      names=${item#cues:} only=()
      [ -n "$names" ] && only=(-Pcrforge.only="$names")
      id="cues-${names:-all}"
      if [ $update = 1 ]; then
        run "$id-update" traces "audioReplay: writing the cue logs of ${names:-every trace} failed" :harness:audioReplay "${only[@]}" "${flag[@]}"
      fi
      run "$id" traces "audioReplay: the cues of ${names:-every trace} do not match their committed logs" :harness:audioReplay "${only[@]}" ;;
    bake:*)
      bakes=${item#bake:}
      echo "validate: tools/migration/rehearse.py --only $bakes"
      python3 -I tools/migration/rehearse.py --xapk "$CRFORGE_XAPK" --python "$CRFORGE_PYTHON" --scratch "$out/rehearse-${bakes//,/-}" --only "$bakes" \
        || finding "bake-${bakes//,/-}" tools/migration/outputs "rehearse: $bakes did not reproduce its committed baseline entry (see $out/rehearse-${bakes//,/-}/<bake>.log)"
      rm -rf "$out/rehearse-${bakes//,/-}/work" ;;
    rosterSweep:*)
      battles=${item#rosterSweep:}
      run "sweep-rosterSweep-${battles//,/-}" traces/sweep "rosterSweep: the scenes of $battles do not hold their files in traces/sweep.scenes/ in a fresh JVM" :harness:rosterSweep -Pcrforge.battles="$battles" -Pcrforge.renderOut="$out/rosterSweep" -Pcrforge.frames="$frames" ;;
    *)
      trace=$(scene_trace "$item")
      name=$(basename "${trace%.json}")
      if [ $update = 1 ]; then
        # <task>Update writes the hash, then <task> holds it in a second fresh JVM, in one invocation.
        run "$name-$item-update" "$trace" "$item: writing the scene hash of $trace, or holding it in a fresh JVM after, failed" ":harness:${item}Update" ":harness:$item" -Pcrforge.renderOut="$out/$item" -Pcrforge.frames="$frames"
      else
        run "$name-$item" "$trace" "$item: the scenes of $trace do not hold their committed hash in a fresh JVM" ":harness:$item" -Pcrforge.renderOut="$out/$item" -Pcrforge.frames="$frames"
      fi ;;
  esac
done

if [ $full = 1 ]; then
  # Where the renderer stands (docs/map.md): a report, not a gate.
  echo "validate: tools/status/status.py, to $out/status.md"
  if python3 -I tools/status/status.py > "$out/status.md"; then
    cat "$out/status.md"
  else
    echo "validate: tools/status/status.py failed; run it again" >&2
  fi
fi

if [ $failed = 0 ]; then
  echo "validate: green (${plan[*]}); stills and scenes are under $out"
  [ $update = 1 ] && echo "validate: review and commit what was rewritten: git status traces/ tools/migration/outputs/"
  exit 0
fi
echo "validate: failed; see the FAIL lines above" >&2
exit 1
