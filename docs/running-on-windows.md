# Watching the build on Windows

`./run.sh` opens a real window: crforge's replay viewer, drawn by the plugin, playing a bundled replay. It draws however much of the renderer is built. Closing the window ends the run.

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

In PowerShell, quote any option with a dot in it, or PowerShell splits it at the dot: `wsl --cd /path/to/crforge-render ./run.sh '-Pcrforge.assetSource=cdn'`.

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

## A native Windows JDK

`run.sh` is for WSL and Linux. Starting the viewer from a native Windows JDK, through `gradlew.bat`, is a path that has not been run. The WSL path above is the supported one.
