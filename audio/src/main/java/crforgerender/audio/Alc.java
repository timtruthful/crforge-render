package crforgerender.audio;

import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTDisconnect;

/**
 * The LWJGL calls that ask OpenAL which device its current context runs on. Apart from {@link
 * AudioOutput} so that a host without LWJGL's OpenAL fails only here, where it is caught.
 */
final class Alc {

  private Alc() {}

  static AudioOutput ask() {
    long context = ALC10.alcGetCurrentContext();
    if (context == 0) {
      return AudioOutput.judge(null, null, null, AudioOutput.linux());
    }
    long device = ALC10.alcGetContextsDevice(context);
    String specifier = ALC10.alcGetString(device, ALC10.ALC_DEVICE_SPECIFIER);
    Boolean connected =
        ALC10.alcIsExtensionPresent(device, "ALC_EXT_disconnect")
            ? ALC10.alcGetInteger(device, EXTDisconnect.ALC_CONNECTED) != 0
            : null;
    return AudioOutput.judge(specifier, connected, renderer(), AudioOutput.linux());
  }

  /** "OpenAL Soft 1.23.1", say, from the AL strings; null when they cannot be read here. */
  private static String renderer() {
    try {
      String name = AL10.alGetString(AL10.AL_RENDERER);
      String version = AL10.alGetString(AL10.AL_VERSION);
      if (name == null) {
        return null;
      }
      return version == null ? name : name + " " + version;
    } catch (RuntimeException e) {
      // No AL capabilities on this thread: the device is still named, only not the renderer.
      return null;
    }
  }
}
