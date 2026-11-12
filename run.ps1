# One command to watch the current build on Windows, without WSL: crforge's replay viewer, drawn by
# the plugin, playing a bundled replay in a real window, with its sound. The Windows counterpart of
# run.sh. Checks each thing it needs and says how to get what is missing.
# See docs/running-on-windows.md, and .\run.bat --help for the options.
#
# Written for Windows PowerShell 5.1, which every Windows 10 and 11 has, and PowerShell 7.
$ErrorActionPreference = 'Stop'

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$CallerDir = (Get-Location).Path

function Step([string]$text) { Write-Host ''; Write-Host "==> $text" }
function Note([string]$text) { Write-Host "    $text" }
function Die([string]$text, [string[]]$lines = @()) {
  [Console]::Error.WriteLine('')
  [Console]::Error.WriteLine("ERROR: $text")
  foreach ($line in $lines) { [Console]::Error.WriteLine("  $line") }
  exit 1
}

function Usage {
  @"
Usage: .\run.bat [--check | --test] [options] [other Gradle arguments]

Opens crforge's replay viewer, drawn by the plugin, on the bundled replay, with its sound.

  --check                       do every step except opening the window
  --test                        run the unit tests (:plugin:test :audio:test :harness:test) instead
  -Pcrforge.fork=<dir>          the crforge fork (or CRFORGE_FORK; default ..\crforge-fork)
  -Pcrforge.gameTables=<dir>    crforge's built tables (default the committed tables\<dataVersion>)

It reads the art, sound and tables committed in this repository: no game package, no Python and no
sound decoder. Gradle needs a Java 17 or later to start; it downloads the JDK 21 the build compiles
and runs with by itself, once, if this machine has none.
"@
}

function Absolute([string]$path) {
  if ([System.IO.Path]::IsPathRooted($path)) { return $path }
  return [System.IO.Path]::GetFullPath((Join-Path $CallerDir $path))
}

# The game version under work, named once in version.properties (docs/migration.md).
$DataVersion = (Select-String -Path (Join-Path $Root 'version.properties') -Pattern '^dataVersion=(.*)$').Matches |
  ForEach-Object { $_.Groups[1].Value } | Select-Object -First 1
if (-not $DataVersion) { Die "$Root\version.properties names no dataVersion" }

# --- Arguments -------------------------------------------------------------------------------

$Mode = 'window'
$Fork = $env:CRFORGE_FORK
$Tables = $null
$PassThrough = @()
for ($i = 0; $i -lt $args.Count; $i++) {
  $arg = [string]$args[$i]
  # PowerShell splits an unquoted -Pcrforge.fork=x at its dot; join the two halves again.
  if ($arg -eq '-Pcrforge' -and $i + 1 -lt $args.Count -and ([string]$args[$i + 1]).StartsWith('.')) {
    $i++
    $arg = $arg + [string]$args[$i]
  }
  switch -Regex ($arg) {
    '^(-h|--help|/\?)$' { Usage; exit 0 }
    '^--check$' { $Mode = 'check'; continue }
    '^--test$' { $Mode = 'test'; continue }
    '^-Pcrforge\.fork=(.*)$' { $Fork = $Matches[1]; continue }
    '^-Pcrforge\.gameTables=(.*)$' { $Tables = Absolute $Matches[1]; continue }
    default { $PassThrough += $arg }
  }
}

# --- 1. A Java for Gradle ----------------------------------------------------------------------

function Java-Major([string]$java) {
  # `java -version` writes to stderr; read it whatever the error preference.
  $text = & cmd /c "`"$java`" -version 2>&1"
  if ($LASTEXITCODE -ne 0) { return 0 }
  $match = [regex]::Match(($text -join "`n"), 'version "(\d+)')
  if ($match.Success) { return [int]$match.Groups[1].Value }
  return 0
}

Step '1/5 Java'
$java = $null
if ($env:JAVA_HOME) {
  $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
  if (-not (Test-Path $java)) { Die "JAVA_HOME=$env:JAVA_HOME holds no bin\java.exe." @('Point JAVA_HOME at a JDK 17 or later, or unset it to use the java on PATH.') }
} else {
  $found = Get-Command java.exe -ErrorAction SilentlyContinue
  if ($found) { $java = $found.Source }
}
if (-not $java) {
  Die 'no Java: JAVA_HOME is not set and there is no java on PATH.' @(
    'Gradle needs a JDK 17 or later to start. Install one, for example:',
    '  winget install Microsoft.OpenJDK.21',
    'then open a new terminal and run .\run.bat again.')
}
$major = Java-Major $java
if ($major -lt 17) {
  Die "$java is Java $major; Gradle needs 17 or later to start." @('Install one: winget install Microsoft.OpenJDK.21')
}
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent $java) }
Note "Gradle runs on Java $major at $env:JAVA_HOME"
if ($major -ne 21) {
  Note 'the build compiles and runs with JDK 21: Gradle uses one on this machine, or downloads one once'
}

# --- 2. The crforge fork ----------------------------------------------------------------------

Step '2/5 crforge fork'
if (-not $Fork) { $Fork = Join-Path $Root '..\crforge-fork' }
$Fork = Absolute $Fork
if (-not (Test-Path (Join-Path $Fork 'presentation-api') -PathType Container)) {
  Die "no crforge fork with a presentation-api at $Fork." @(
    'The fork goes beside this checkout as crforge-fork (git lfs install first):',
    '  git clone https://github.com/timtruthful/crforge-render.git',
    '  git clone https://github.com/timtruthful/crforge.git crforge-fork',
    'or name it: .\run.bat -Pcrforge.fork=<dir>   or   $env:CRFORGE_FORK = ''<dir>''')
}
$Fork = (Resolve-Path $Fork).Path
Note "$Fork (Gradle writes its build output into that checkout)"

# --- 3. The committed art and sound -----------------------------------------------------------

Step '3/5 baked art and sound'
$pointer = [System.Text.Encoding]::ASCII.GetBytes('version https://git-lfs.github.com/spec/v1')
$pointers = 0
foreach ($folder in @('plugin\baked\roster', 'plugin\baked\hud', 'plugin\baked\effects', 'plugin\baked\3d', 'audio\baked')) {
  $path = Join-Path $Root $folder
  if (-not (Test-Path $path -PathType Container)) {
    Die "no committed baked assets at $folder." @('This checkout is missing them; a full clone of the repository has them.')
  }
  foreach ($file in Get-ChildItem -Path $path -Recurse -File | Where-Object { $_.Length -lt 1024 }) {
    $head = New-Object byte[] $pointer.Length
    $stream = [System.IO.File]::OpenRead($file.FullName)
    try { $read = $stream.Read($head, 0, $head.Length) } finally { $stream.Close() }
    if ($read -eq $head.Length -and [System.Linq.Enumerable]::SequenceEqual($head, $pointer)) { $pointers++ }
  }
}
if ($pointers -gt 0) {
  Die "$pointers committed art and sound files are git-lfs pointers, not the files themselves." @(
    'Download them, once: git lfs install; git lfs pull',
    '(Git for Windows includes git-lfs.)')
}
Note 'committed under plugin\baked and audio\baked'

# --- 4. crforge's game tables -----------------------------------------------------------------

Step '4/5 game tables'
if (-not $Tables) { $Tables = Join-Path $Root "tables\$DataVersion" }
if (-not ((Test-Path (Join-Path $Tables 'build.properties')) -and (Test-Path (Join-Path $Tables 'characters.json')))) {
  Die "no built tables at $Tables." @('The committed ones are at tables\<dataVersion>; name others with -Pcrforge.gameTables=<dir>.')
}
Note $Tables

# --- 5. The window ----------------------------------------------------------------------------

$gradle = @(
  '--no-daemon',
  '--console=plain',
  '-Dorg.gradle.jvmargs=-Xmx1g -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8',
  "-Pcrforge.fork=$Fork",
  "-Pcrforge.gameTables=$Tables"
) + $PassThrough

function Gradle([string[]]$tasks) {
  # Out-Host keeps Gradle's output on the console and out of this function's return value.
  & (Join-Path $Root 'gradlew.bat') -p $Root @gradle @tasks | Out-Host
  return $LASTEXITCODE -eq 0
}

if ($Mode -eq 'test') {
  Step '5/5 unit tests'
  if (-not (Gradle @(':plugin:test', ':audio:test', ':harness:test'))) { Die 'the unit tests failed; see the output above.' }
  Note ''
  Note 'The unit tests passed.'
  exit 0
}

if ($Mode -eq 'check') {
  Step '5/5 build and task wiring (--check: no window is opened)'
  if (-not (Gradle @(':harness:classes', ':plugin:jar'))) { Die 'the build failed; see the output above.' }
  if (-not (Gradle @('--dry-run', ':harness:runWindow'))) { Die 'the window task did not resolve; see the output above.' }
  Note ''
  Note 'Everything but the window is ready. .\run.bat opens it.'
  exit 0
}

Step '5/5 opening the replay viewer (close the window to finish)'
if (-not (Gradle @(':harness:runWindow'))) {
  Die 'the viewer did not run to completion; see the output above.' @('docs/running-on-windows.md covers what it needs.')
}
