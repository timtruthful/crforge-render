# Watching the build on Windows

The launcher opens a real window: crforge's replay viewer, drawn by the plugin, playing a bundled replay with its sound. It draws however much of the renderer is built. Closing the window ends the run. It reads the art, sound and tables committed in this repository, so it needs no game package, no Python and no sound decoder.

There are two ways: natively on Windows with `run.bat`, or in WSL with `./run.sh`.

This page is for a clone of this repository. To run the released plugin file in a clone of crforge alone, with nothing from this repository, see the README, "Run with a downloaded plugin".

## Native Windows: run.bat

Needs Git for Windows (it includes git-lfs) and a Java 17 or later for Gradle to start on; Gradle finds a JDK 21 on the machine for the build itself, or downloads one into `%USERPROFILE%\.gradle\jdks` the first time (toolchain auto-provisioning through the foojay resolver, in `settings.gradle.kts` here and in the fork). With no Java at all: `winget install Microsoft.OpenJDK.21`.

Clone both repositories side by side, with git-lfs installed, and run it from the clone:

```
git lfs install
git clone https://github.com/timtruthful/crforge-render.git
git clone https://github.com/timtruthful/crforge.git crforge-fork
cd crforge-render
.\run.bat
```

`run.bat` runs `run.ps1` through Windows PowerShell, whatever the machine's script policy. `.\run.bat --check` does everything except open the window; `.\run.bat --test` runs the unit tests; `.\run.bat --help` lists the options. A clone made before git-lfs was installed holds pointer files where the art is: the launcher says so, and `git lfs pull` downloads them.

The viewer plays its sound on Windows' own audio device through OpenAL; the libGDX desktop backend brings the Windows natives, so nothing else is installed.

What has been run natively on Windows (2026-11-12, Windows PowerShell 5.1, Git for Windows 2.48 with git-lfs 3.6.1, only a JDK 17 installed; a clone of this change beside a clone of the fork at `7239fbc2`, no `assets-src`; that clone held the 3D bake of one actor, before the 3D bake grew to six): `.\run.bat --check` and `.\run.bat --test` (284 unit tests, 0 failures), `:harness:renderStills` (three ticks of the roster battle drawn with the committed art on the machine's Intel GPU, the battle gate on), and `:harness:audioReplay` (every trace's cues held to its committed log with the committed sound, the battle unchanged). Gradle compiled and ran on the JDK 21 it had provisioned into `%USERPROFILE%\.gradle\jdks` on an earlier run; a first download on a machine with none has not been watched here. The window itself (`.\run.bat` with no option) and sound from the speakers were not opened by that run: those two are still to be seen by eye on Windows (`window-pixels` in [`parity/README.md`](parity/README.md)). Git for Windows converts line ends by default (`core.autocrlf`), so `.gitattributes` keeps every file a check compares byte for byte at `\n`.

## WSL2 with WSLg (the normal case)

GUI apps started in WSL appear on the Windows desktop by themselves. No X server is needed. WSLg ships with current WSL on Windows 11 and on Windows 10 from build 19044.

From a WSL shell, at the root of this repository:

```
./run.sh
```

Or from PowerShell or `cmd`, without opening a WSL shell first:

```
wsl --cd /path/to/crforge-render ./run.sh
```

In PowerShell, quote any option with a dot in it, or PowerShell splits it at the dot: `wsl --cd /path/to/crforge-render ./run.sh '-Pcrforge.fork=/path/to/crforge-fork'`.

To check that you have WSLg, run `ls /mnt/wslg` and `echo $DISPLAY` in WSL. The folder should exist and `DISPLAY` should be set, normally to `:0`. If not, run `wsl --update` and then `wsl --shutdown` in Windows, and open WSL again.

For sound, WSLg offers PulseAudio, but the viewer's OpenAL reaches it only through the PulseAudio client library: `sudo apt install libpulse0`. Without it the viewer logs `crforge-render: sound is off, and the battle plays on silent:` and why, and plays the battle silent. `./gradlew :harness:audioDeviceCheck` names the device that opened, or fails saying why none did.

Run it when no heavy build is running. It starts Gradle and a JVM, and WSL's memory is shared. Gradle runs with `--no-daemon`, so nothing stays behind afterwards.

`./run.sh --check` does every step except opening the window, and needs no display.

## An older WSL, without WSLg

Install an X server on Windows, such as VcXsrv, and start it with access control disabled. Then point WSL at it before running the script:

```
export DISPLAY="$(ip route show default | awk '{print $3}'):0"
./run.sh
```

Windows Firewall has to allow the X server on WSL's network. The viewer asks for software GL, so it needs no GPU passthrough. It does need Mesa in WSL, which `run.sh` asks for by name if it is missing.
