#!/usr/bin/env bash
# One command to watch the current build: crforge's replay viewer, drawn by the plugin, playing a
# bundled replay in a real window. Checks each thing it needs and says how to get what is missing.
# See docs/running-on-windows.md for the display, and ./run.sh --help for the options.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
CALLER_DIR="$PWD"

# The game version under work, named once in version.properties (docs/migration.md): the data
# version the harness defaults to and the replay is recorded on, and the raw game package the bake
# defaults to and its lock is for.
version_field() { sed -n "s/^$1=//p" "$ROOT/version.properties"; }
DATA_VERSION="$(version_field dataVersion)"
XAPK_NAME="$(version_field package)"
[ -n "$DATA_VERSION" ] && [ -n "$XAPK_NAME" ] || { echo "ERROR: $ROOT/version.properties names no dataVersion or package" >&2; exit 1; }
# Modest on purpose: WSL's memory is shared with whatever else is building.
GRADLE_JVM_ARGS="-Xmx1g -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8"
BAKED_DIR="$ROOT/plugin/build/baked"
BAKED_HUD_DIR="$ROOT/plugin/build/baked-hud"
BAKED_EFFECTS_DIR="$ROOT/plugin/build/baked-effects"
BAKE_VENV="$ROOT/build/bake-venv"

step() { printf '\n==> %s\n' "$*"; }
note() { printf '    %s\n' "$*"; }
warn() { printf 'WARNING: %s\n' "$*" >&2; }
die() {
  printf '\nERROR: %s\n' "$1" >&2
  shift
  local line
  for line in "$@"; do printf '  %s\n' "$line" >&2; done
  exit 1
}

usage() {
  cat <<EOF
Usage: ./run.sh [--check] [options] [other Gradle arguments]

Opens crforge's replay viewer, drawn by the plugin, on the bundled replay.

  --check                       do every step except opening the window; needs no display
  -Pcrforge.fork=<dir>          the crforge fork (or CRFORGE_FORK; default ../crforge-fork)
  -Pcrforge.xapk=<file>         the raw game package (default assets-src/$XAPK_NAME)
  -Pcrforge.python=<python>     a Python with tools/bake/requirements.txt, for the bake
  -Pcrforge.gameTables=<dir>    crforge's built tables (default ~/.crforge/tables/$DATA_VERSION)
  -Pcrforge.assetSource=<src>   where to build absent tables from: cdn, or a file: URI

Do not run it alongside a heavy build: it starts Gradle and a JVM, and WSL's memory is shared.
EOF
}

absolute() {
  case "$1" in
    /*) printf '%s\n' "$1" ;;
    "~/"*) printf '%s\n' "$HOME/${1#"~/"}" ;;
    *) printf '%s\n' "$CALLER_DIR/$1" ;;
  esac
}

# --- Arguments -------------------------------------------------------------------------------

CHECK_ONLY=0
FORK="${CRFORGE_FORK:-}"
XAPK=""
PYTHON=""
TABLES=""
ASSET_SOURCE=""
PASS_THROUGH=()
for arg in "$@"; do
  case "$arg" in
    -h | --help) usage; exit 0 ;;
    --check) CHECK_ONLY=1 ;;
    -Pcrforge.fork=*) FORK="${arg#*=}" ;;
    -Pcrforge.xapk=*) XAPK="$(absolute "${arg#*=}")" ;;
    -Pcrforge.python=*)
      PYTHON="${arg#*=}"
      # A bare name is looked up on PATH; a path is the caller's, and the script changes directory.
      [[ "$PYTHON" == */* ]] && PYTHON="$(absolute "$PYTHON")"
      ;;
    -Pcrforge.gameTables=*) TABLES="$(absolute "${arg#*=}")" ;;
    -Pcrforge.assetSource=*) ASSET_SOURCE="${arg#*=}" ;;
    -Pcrforge)
      die "PowerShell split an option at its dot." \
        "Quote it, as in: '-Pcrforge.assetSource=cdn', or run from a WSL shell."
      ;;
    *) PASS_THROUGH+=("$arg") ;;
  esac
done

# --- Before anything long: the display, and what else is using the machine --------------------

is_wsl() { grep -qi microsoft /proc/version 2>/dev/null; }

check_display() {
  if [[ -z "${DISPLAY:-}" && -z "${WAYLAND_DISPLAY:-}" ]]; then
    if is_wsl; then
      die "no display: neither DISPLAY nor WAYLAND_DISPLAY is set, so no window can open." \
        "This WSL has no WSLg. In Windows, run: wsl --update   then: wsl --shutdown" \
        "On an older WSL, start an X server and set DISPLAY: see docs/running-on-windows.md." \
        "./run.sh --check does everything except open the window."
    fi
    die "no display: neither DISPLAY nor WAYLAND_DISPLAY is set, so no window can open." \
      "Run this from a desktop session. ./run.sh --check does everything except open the window."
  fi
  local cached
  if cached="$(ldconfig -p 2>/dev/null)"; then
    local library missing=()
    for library in libGL.so.1 libX11.so.6; do
      [[ "$cached" == *"$library"* ]] || missing+=("$library")
    done
    if ((${#missing[@]})); then
      die "the window needs ${missing[*]}, which this system does not have." \
        "Debian/Ubuntu: sudo apt install libgl1 libgl1-mesa-dri libx11-6 libxcursor1 libxrandr2 libxi6 libxinerama1"
    fi
  fi
}

warn_about_memory() {
  warn "do not run this alongside a heavy build: it starts Gradle (1 GB) and the viewer (768 MB)."
  local others available
  others="$(pgrep -fc 'org\.gradle\.' 2>/dev/null || true)"
  if [[ "${others:-0}" -gt 0 ]]; then
    warn "$others Gradle process(es) are already running on this machine."
  fi
  available="$(awk '/^MemAvailable:/ { print int($2 / 1024) }' /proc/meminfo 2>/dev/null || true)"
  if [[ -n "$available" && "$available" -lt 2048 ]]; then
    warn "only ${available} MB of memory is available; it may run out."
  fi
}

if ((!CHECK_ONLY)); then
  check_display
fi
warn_about_memory

# --- 1. JDK 21 --------------------------------------------------------------------------------

jdk_major() {
  # Prints the major version of a JDK folder; fails for a folder that is not a JDK (no javac).
  [[ -x "$1/bin/java" && -x "$1/bin/javac" ]] || return 1
  "$1/bin/java" -version 2>&1 | sed -n 's/^[^ ]* version "\([0-9]*\).*/\1/p'
}

jdk_instructions() {
  local arch deb_arch
  case "$(uname -m)" in
    aarch64 | arm64) arch=aarch64 deb_arch=arm64 ;;
    *) arch=x64 deb_arch=amd64 ;;
  esac
  printf '%s\n' \
    "Install one, either way (this script never installs a JDK itself):" \
    "  sudo apt install openjdk-21-jdk" \
    "  export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-$deb_arch" \
    "or, without root:" \
    "  mkdir -p ~/tools" \
    "  curl -fL https://api.adoptium.net/v3/binary/latest/21/ga/linux/$arch/jdk/hotspot/normal/eclipse | tar xz -C ~/tools" \
    "  export JAVA_HOME=\"\$(echo ~/tools/jdk-21*)\"" \
    "then run ./run.sh again."
}

step "1/5 JDK 21"
if [[ -n "${JAVA_HOME:-}" ]]; then
  found="$(jdk_major "$JAVA_HOME" || true)"
  if [[ "$found" != "21" ]]; then
    mapfile -t how < <(jdk_instructions)
    die "JAVA_HOME=$JAVA_HOME is ${found:+JDK }${found:-not a JDK}; this build needs JDK 21." "${how[@]}"
  fi
else
  # A JDK 21 already on this machine is used as it is; nothing is downloaded.
  shopt -s nullglob
  for candidate in \
    "$(dirname "$(dirname "$(readlink -f "$(command -v javac 2>/dev/null || echo /nonexistent/bin/javac)")")")" \
    /usr/lib/jvm/*21* "$HOME"/tools/jdk-21* "$HOME"/.crforge-jdk/jdk-21* \
    "$HOME"/.sdkman/candidates/java/21* "$HOME"/.jdks/*21*; do
    if [[ "$(jdk_major "$candidate" 2>/dev/null || true)" == "21" ]]; then
      JAVA_HOME="$candidate"
      break
    fi
  done
  shopt -u nullglob
  if [[ -z "${JAVA_HOME:-}" ]]; then
    mapfile -t how < <(jdk_instructions)
    die "no JDK 21: JAVA_HOME is not set and none was found on this machine." "${how[@]}"
  fi
  export JAVA_HOME
  note "JAVA_HOME was not set; found one on this machine."
fi
note "JAVA_HOME=$JAVA_HOME"

# --- 2. The crforge fork ----------------------------------------------------------------------

step "2/5 crforge fork"
FORK="$(absolute "${FORK:-$ROOT/../crforge-fork}")"
if [[ ! -d "$FORK/presentation-api" ]]; then
  die "no crforge fork with a presentation-api at $FORK." \
    "Clone it beside this checkout as crforge-fork, or name it:" \
    "  ./run.sh -Pcrforge.fork=<dir>      or      CRFORGE_FORK=<dir> ./run.sh"
fi
FORK="$(cd "$FORK" && pwd -P)"
note "$FORK (Gradle writes its build output into that checkout)"

gradle_common=(
  --no-daemon
  --console=plain
  "-Dorg.gradle.jvmargs=$GRADLE_JVM_ARGS"
)

# --- 3. The baked art -------------------------------------------------------------------------

# All three bakes are done: the plugin refuses to start without any of them.
is_baked() {
  [[ -n "$(find "$BAKED_DIR" -name manifest.json -print -quit 2>/dev/null)" ]] &&
    [[ -n "$(find "$BAKED_HUD_DIR" -name hud-manifest.json -print -quit 2>/dev/null)" ]] &&
    [[ -n "$(find "$BAKED_EFFECTS_DIR" -name effects-manifest.json -print -quit 2>/dev/null)" ]]
}

has_bake_modules() { "$1" -I -c 'import PIL, texture2ddecoder, zstandard' >/dev/null 2>&1; }

# Sets PYTHON to an existing Python with the bake's modules; fails when there is none.
find_bake_python() {
  if [[ -n "$PYTHON" ]]; then
    has_bake_modules "$PYTHON"
    return
  fi
  local candidate
  for candidate in "$BAKE_VENV/bin/python" python3; do
    if command -v "$candidate" >/dev/null 2>&1 && has_bake_modules "$candidate"; then
      PYTHON="$candidate"
      return 0
    fi
  done
  return 1
}

# Makes the local, git-ignored environment the bake runs in, from the pinned requirements.
make_bake_venv() {
  local requirements="$ROOT/tools/bake/requirements.txt" uv
  uv="$(command -v uv || echo "$HOME/.local/bin/uv")"
  note "installing the pinned bake modules into build/bake-venv (local, git-ignored)"
  if [[ -x "$uv" ]]; then
    "$uv" venv --quiet --clear "$BAKE_VENV"
    "$uv" pip install --quiet --python "$BAKE_VENV/bin/python" -r "$requirements"
  elif python3 -m venv --clear "$BAKE_VENV" >/dev/null 2>&1; then
    "$BAKE_VENV/bin/python" -m pip install --quiet -r "$requirements"
  else
    return 1
  fi
  PYTHON="$BAKE_VENV/bin/python"
  has_bake_modules "$PYTHON"
}

step "3/5 unit art"
# Named even when already baked: the path is one of the bake's inputs, so Gradle must see the same one.
XAPK="${XAPK:-$ROOT/assets-src/$XAPK_NAME}"
if is_baked; then
  # Gradle re-bakes on the launch below if the bake's inputs have changed since; give it the Python.
  find_bake_python || true
  note "already baked under plugin/build; skipping the bake"
  if [[ ! -f "$XAPK" ]]; then
    # Nothing to bake from, and the path is a bake input: without this, Gradle would try and fail.
    note "the raw game package is not here, so the baked art and sound are used as they are"
    note "with no sound baked under audio/build, the viewer is silent"
    PASS_THROUGH+=(-x :plugin:bake)
  fi
else
  if [[ ! -f "$XAPK" ]]; then
    die "the art is not baked, and the raw game package $XAPK is not there." \
      "The bake reads it. Put it there (assets-src/ stays git-ignored), or name where it is:" \
      "  ./run.sh -Pcrforge.xapk=<file>"
  fi
  if ! find_bake_python; then
    if [[ -n "$PYTHON" ]]; then
      die "$PYTHON cannot import the bake's modules." \
        "Install them with: $PYTHON -m pip install -r tools/bake/requirements.txt"
    fi
    make_bake_venv || die "could not make a Python environment for the bake." \
      "Get uv (https://docs.astral.sh/uv/) or python3-venv (sudo apt install python3-venv), or make one and name it:" \
      "  python3 -m venv <dir> && <dir>/bin/pip install -r tools/bake/requirements.txt" \
      "  ./run.sh -Pcrforge.python=<dir>/bin/python"
  fi
fi

# --- 4. crforge's game tables -----------------------------------------------------------------

tables_are_built() { [[ -f "$1/build.properties" && -f "$1/characters.json" ]]; }

configured_asset_source() {
  [[ -n "$ASSET_SOURCE" ]] && { printf '%s\n' "$ASSET_SOURCE"; return; }
  local properties="${GRADLE_USER_HOME:-$HOME/.gradle}/gradle.properties"
  [[ -f "$properties" ]] && sed -n 's/^[[:space:]]*crforge\.assetSource[[:space:]]*=[[:space:]]*//p' "$properties" | head -n 1
  return 0
}

step "4/5 game tables"
TABLES="${TABLES:-$HOME/.crforge/tables/$DATA_VERSION}"
if tables_are_built "$TABLES"; then
  note "$TABLES"
else
  # crforge builds a version's tables at <cache>/tables/<version>, so only such a folder can be built.
  version="$(basename "$TABLES")"
  tables_root="$(dirname "$TABLES")"
  if [[ "$(basename "$tables_root")" != "tables" ]]; then
    die "no built tables at $TABLES, and it is not a folder crforge can build (<cache>/tables/<version>)." \
      "Name built tables with -Pcrforge.gameTables=<dir>, or a folder of that shape to build them there."
  fi
  source_setting="$(configured_asset_source)"
  if [[ -z "$source_setting" ]]; then
    # crforge makes fetching from the game's CDN an explicit opt-in, so this script does as well.
    die "no built tables at $TABLES, and nowhere named to build them from." \
      "crforge needs to be told where the game's files come from. Run one of:" \
      "  ./run.sh -Pcrforge.assetSource=cdn                     # fetches from the game's asset CDN" \
      "  ./run.sh -Pcrforge.assetSource=file:///<copy>/cdn/     # a local copy laid out as the CDN"
  fi
  note "building the $version tables from $source_setting into $TABLES"
  "$ROOT/gradlew" -p "$FORK" "${gradle_common[@]}" :tables:dataVersionTables \
    "-Pcrforge.assetSource=$source_setting" \
    "-Pcrforge.dataVersion=$version" \
    "-Pcrforge.cache=$(dirname "$tables_root")" \
    || die "building the tables failed; see the output above." \
      "docs/game-tables.md in the fork explains the build."
  tables_are_built "$TABLES" || die "the tables build finished, but $TABLES still has no built tables."
fi

# --- 5. The window ----------------------------------------------------------------------------

gradle_args=(
  "${gradle_common[@]}"
  "-Pcrforge.fork=$FORK"
  "-Pcrforge.gameTables=$TABLES"
  "-Pcrforge.xapk=$XAPK"
)
[[ -n "$PYTHON" ]] && gradle_args+=("-Pcrforge.python=$PYTHON")
gradle_args+=(${PASS_THROUGH[@]+"${PASS_THROUGH[@]}"})

cd "$ROOT"

if ! is_baked; then
  note ""
  note "baking the unit art from the game package; this runs once"
  ./gradlew "${gradle_args[@]}" :plugin:bake || die "the bake failed; see the output above."
fi

if [[ -f "$XAPK" ]]; then
  note ""
  note "baking the battle's sound from the game package, unless it is baked already"
  ./gradlew "${gradle_args[@]}" :audio:bake \
    || warn "the battle's sound could not be baked (the reason is above): the viewer plays the sound baked before, if any, and is otherwise silent."
fi

if ((CHECK_ONLY)); then
  step "5/5 build and task wiring (--check: no window is opened)"
  ./gradlew "${gradle_args[@]}" :harness:classes :plugin:jar || die "the build failed; see the output above."
  ./gradlew "${gradle_args[@]}" --dry-run :harness:runWindow || die "the window task did not resolve; see the output above."
  note ""
  note "Everything but the window is ready. ./run.sh opens it, given a display."
  exit 0
fi

step "5/5 opening the replay viewer (close the window to finish)"
note "DISPLAY=${DISPLAY:-} WAYLAND_DISPLAY=${WAYLAND_DISPLAY:-}"
./gradlew "${gradle_args[@]}" :harness:runWindow || die "the viewer did not run to completion; see the output above." \
  "If the bake failed after an update, delete plugin/build/baked and run again: its prerequisites are then set up." \
  "If no window could be created: docs/running-on-windows.md."
