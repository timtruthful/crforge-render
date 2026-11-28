package crforgerender.audio;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Renders cues offline to stereo 16-bit PCM at {@value #RATE} Hz, in plain arithmetic: one tick is
 * exactly {@value #FRAMES_A_TICK} frames, and the same cues and samples give the same bytes.
 *
 * <p>This is not the FMOD mix. It sums each sample at its cue's gain (its instrument's volume and its
 * buses' static faders) and pitch, with no modulator, snapshot, ducking or effect
 * (docs/parity/audio.md, `audio-bus-mix`). It is for listening to a run and for holding the sum to a
 * hash on one machine.
 */
public final class Mixdown {

  /** The output rate, the timelines' rate in the banks. */
  public static final int RATE = 48000;

  /** Frames in a battle tick. */
  public static final int FRAMES_A_TICK = RATE * CueRules.TICK_MS / 1000;

  /** Reads a sample by the file name a cue holds. */
  public interface Samples {
    /** The sample's interleaved 16-bit values. */
    short[] read(String file) throws IOException;
  }

  private Mixdown() {}

  /** Samples on the classpath, as the bake wrote them. */
  public static Samples baked() {
    Map<String, short[]> cache = new HashMap<>();
    return file -> {
      short[] held = cache.get(file);
      if (held != null) {
        return held;
      }
      try (InputStream in =
          Mixdown.class.getClassLoader().getResourceAsStream(AudioManifest.ROOT + file)) {
        if (in == null) {
          throw new IOException("no baked sample " + file);
        }
        short[] read = wavSamples(in.readAllBytes());
        cache.put(file, read);
        return read;
      }
    };
  }

  /** The PCM values of a 16-bit WAV. */
  static short[] wavSamples(byte[] wav) throws IOException {
    ByteBuffer data = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
    int at = 12;
    while (at + 8 <= wav.length) {
      int id = data.getInt(at);
      int size = data.getInt(at + 4);
      if (id == 0x61746164) {
        int count = Math.min(size, wav.length - at - 8) / 2;
        short[] values = new short[count];
        data.position(at + 8);
        data.asShortBuffer().get(values);
        return values;
      }
      at += 8 + size + (size & 1);
    }
    throw new IOException("a WAV with no data chunk");
  }

  /**
   * Mixes cues into interleaved stereo.
   *
   * @param cues the run's cues, in tick order
   * @param firstTick the tick the output starts on
   * @param ticks how many ticks the output covers
   * @param samples where the samples come from
   */
  public static short[] mix(List<Cue> cues, int firstTick, int ticks, Samples samples) throws IOException {
    int frames = ticks * FRAMES_A_TICK;
    float[] sum = new float[frames * 2];
    for (int i = 0; i < cues.size(); i++) {
      Cue cue = cues.get(i);
      if (cue.kind() == Cue.Kind.MUSIC_STOP) {
        continue;
      }
      int begin = (cue.tick() - firstTick) * FRAMES_A_TICK;
      int end = frames;
      if (cue.kind() == Cue.Kind.MUSIC) {
        for (int j = i + 1; j < cues.size(); j++) {
          if (cues.get(j).kind() != Cue.Kind.SOUND) {
            end = Math.min(frames, (cues.get(j).tick() - firstTick) * FRAMES_A_TICK);
            break;
          }
        }
      }
      for (Cue.Placed part : cue.parts()) {
        place(sum, part, begin, end, cue.kind() == Cue.Kind.MUSIC && cue.loops(), samples.read(part.file()));
      }
    }
    short[] out = new short[sum.length];
    for (int i = 0; i < sum.length; i++) {
      out[i] = (short) Math.max(-32768, Math.min(32767, Math.round(sum[i])));
    }
    return out;
  }

  private static void place(
      float[] sum, Cue.Placed part, int begin, int end, boolean loops, short[] pcm) {
    float gain = (float) StrictMath.pow(10, part.gainDb() / 20);
    double step = (double) part.rate() / RATE * StrictMath.pow(2, part.semitones() / 12);
    int channels = part.channels();
    int frames = pcm.length / channels;
    int start = begin + part.start();
    // A timeline's place is in output frames, and the sample's own rate and pitch run inside it.
    int length = part.length() > 0 ? part.length() : frames;
    double loopFrames = Math.min((double) frames, length * step);
    for (int out = Math.max(0, start); out < end; out++) {
      double read = (out - start) * step;
      if (loops) {
        read %= loopFrames;
      } else if (read >= frames - 1) {
        break;
      }
      int whole = (int) read;
      float frac = (float) (read - whole);
      int next = whole + 1 < frames ? whole + 1 : 0;
      for (int side = 0; side < 2; side++) {
        int channel = channels == 1 ? 0 : side;
        float a = pcm[whole * channels + channel];
        float b = pcm[next * channels + channel];
        sum[out * 2 + side] += (a + (b - a) * frac) * gain;
      }
    }
  }

  /** Writes interleaved stereo as a WAV. */
  public static void writeWav(short[] stereo, OutputStream out) throws IOException {
    int bytes = stereo.length * 2;
    ByteBuffer wav = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN);
    wav.putInt(0x46464952).putInt(36 + bytes).putInt(0x45564157);
    wav.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 2);
    wav.putInt(RATE).putInt(RATE * 4).putShort((short) 4).putShort((short) 16);
    wav.putInt(0x61746164).putInt(bytes);
    wav.asShortBuffer().put(stereo);
    out.write(wav.array());
  }
}
