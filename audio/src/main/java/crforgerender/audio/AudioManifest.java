package crforgerender.audio;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the bake found (tools/audio/bake_audio.py): each row's clip timing and moment sounds, the
 * match clock's sounds, and what each event plays. Tab-separated lines, read with no dependency.
 */
public final class AudioManifest {

  /** Where the bake's output sits on the classpath. */
  public static final String ROOT = "crforge-render-audio/" + GameVersion.DATA_VERSION + "/";

  /**
   * A row's numbers. Clip fields are -1 when the row has no such clip. {@code projectile} is the
   * row's `Projectile`, or null.
   */
  public record Row(
      String name,
      int hitSpeedMs,
      int loadTimeMs,
      int attackFrames,
      int attackLabel,
      int attackFps,
      int runFrames,
      int runLabel1,
      int runLabel2,
      int runFps,
      boolean loopMove,
      String projectile) {}

  /**
   * A sound a row's moment starts, for one viewing side, how long after the moment, and every how
   * many milliseconds it comes again while its owner keeps the effect, or 0 for once.
   */
  public record MomentSound(int side, int delayMs, String event, int repeatMs) {

    /** A sound that plays once. */
    public MomentSound(int side, int delayMs, String event) {
      this(side, delayMs, event, 0);
    }
  }

  /** One sample an instrument can play. */
  public record Choice(
      double weight, double gainDb, double semitones, String file, int channels, int rate, int frames) {}

  /**
   * An instrument on the event's timeline, at a sample offset at 48 kHz, with the static gain of the
   * buses it plays through and the mixer group its event feeds: the sum of each fader from its track
   * to the master bus, read from the banks (docs/findings/audio-bake.md, "The mixer"). Only faders:
   * the buses' effects, sends, modulators, snapshots and VCAs are not run (`audio-bus-mix`).
   */
  public record Part(int start, int length, List<Choice> choices, double busDb, String group) {}

  /**
   * The numbers that time a buff's hits, for a buff whose `HitEffect` has a sound: `HitFrequency`,
   * `DamagePerSecond`, `CrownTowerDamagePerHit` and `HitTickFromSource`, 0 where the row has none.
   * From client 17.456 a row without the two damage columns gives its `Damage` table's `BaseDamage`
   * and `TowerDamage` in their places (the bake's `BUFF_DAMAGE`).
   */
  public record BuffHit(int frequency, int damagePerSecond, int towerDamagePerHit, int tickFromSource) {}

  /** An event: its path, whether its timeline loops, and what it places. */
  public record Event(String path, boolean loops, List<Part> parts) {}

  private final String version;

  private final Map<String, Row> rows;

  private final Map<String, List<MomentSound>> moments;

  private final Map<String, String> globals;

  private final Map<String, Event> events;

  private final Set<String> overrides;

  private final Set<String> kamikazes;

  private final Set<String> pathfindVisible;

  private final Map<String, BuffHit> hits;

  private final Map<String, String> plays;

  private final Set<String> mirrors;
  /** Each row's first-step VisualHitSpeed and whether its mode is set, by name (attackTiming). */
  private final Map<String, int[]> attackTimings = new HashMap<>();

  /** Each dashing row's DashCooldown, its wind-up's length, by name. */
  private final Map<String, int[]> beamTimes = new HashMap<>();

  private AudioManifest(
      String version,
      Map<String, Row> rows,
      Map<String, List<MomentSound>> moments,
      Map<String, String> globals,
      Map<String, Event> events,
      Set<String> overrides,
      Set<String> kamikazes,
      Set<String> pathfindVisible,
      Map<String, BuffHit> hits,
      Map<String, String> plays,
      Set<String> mirrors) {
    this.version = version;
    this.rows = rows;
    this.moments = moments;
    this.globals = globals;
    this.events = events;
    this.overrides = overrides;
    this.kamikazes = kamikazes;
    this.pathfindVisible = pathfindVisible;
    this.hits = hits;
    this.plays = plays;
    this.mirrors = mirrors;
  }

  /** The baked manifest, or null when no bake has run. */
  public static AudioManifest baked() throws IOException {
    try (InputStream in =
        AudioManifest.class.getClassLoader().getResourceAsStream(ROOT + "audio-manifest.tsv")) {
      if (in == null) {
        return null;
      }
      return read(new InputStreamReader(in, StandardCharsets.UTF_8));
    }
  }

  /** Reads a manifest. */
  public static AudioManifest read(Reader text) throws IOException {
    String version = "";
    Map<String, Row> rows = new HashMap<>();
    Map<String, List<MomentSound>> moments = new HashMap<>();
    Map<String, String> globals = new HashMap<>();
    Map<String, String> paths = new HashMap<>();
    Map<String, Boolean> loops = new HashMap<>();
    Map<String, List<List<Object>>> parts = new HashMap<>();
    Map<String, double[]> mixes = new HashMap<>();
    Map<String, String> groups = new HashMap<>();
    Set<String> overrides = new HashSet<>();
    Set<String> kamikazes = new HashSet<>();
    Set<String> pathfindVisible = new HashSet<>();
    Map<String, BuffHit> hits = new HashMap<>();
    Map<String, String> plays = new HashMap<>();
    Set<String> mirrors = new HashSet<>();
    Map<String, int[]> attackTimings = new HashMap<>();
    Map<String, int[]> beamTimes = new HashMap<>();
    try (BufferedReader lines = new BufferedReader(text)) {
      String line;
      while ((line = lines.readLine()) != null) {
        String[] f = line.split("\t", -1);
        switch (f[0]) {
          case "version" -> version = f[1];
          case "row" -> rows.put(f[1], row(f));
          case "moment" ->
              moments
                  .computeIfAbsent(f[1] + "\t" + f[2], k -> new ArrayList<>())
                  .add(
                      new MomentSound(
                          Integer.parseInt(f[3]),
                          Integer.parseInt(f[4]),
                          f[5],
                          f.length > 6 ? Integer.parseInt(f[6]) : 0));
          case "override" -> overrides.add(f[1]);
          case "kamikaze" -> kamikazes.add(f[1]);
          case "pathfindvisible" -> pathfindVisible.add(f[1]);
          case "attacktiming" ->
              attackTimings.put(f[1], new int[] {Integer.parseInt(f[2]), Integer.parseInt(f[3])});
          case "beam" -> beamTimes.put(f[1], new int[] {Integer.parseInt(f[2]), Integer.parseInt(f[3])});
          case "hit" ->
              hits.put(
                  f[1],
                  new BuffHit(
                      Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]), Integer.parseInt(f[5])));
          case "play" -> plays.put(f[1] + "\t" + f[2], f[3]);
          case "mirror" -> mirrors.add(f[1]);
          case "global" -> globals.put(f[1], f[2]);
          case "event" -> {
            loops.put(f[1], f[2].equals("1"));
            paths.put(f[1], f[3]);
            parts.put(f[1], new ArrayList<>());
          }
          case "choice" -> {
            List<List<Object>> list = parts.get(f[1]);
            int index = Integer.parseInt(f[2]);
            if (index == list.size()) {
              List<Object> part = new ArrayList<>();
              part.add(Integer.parseInt(f[3]));
              part.add(Integer.parseInt(f[4]));
              list.add(part);
            }
            list.get(index)
                .add(
                    new Choice(
                        Double.parseDouble(f[5]),
                        Double.parseDouble(f[6]),
                        Double.parseDouble(f[7]),
                        f[8],
                        Integer.parseInt(f[9]),
                        Integer.parseInt(f[10]),
                        Integer.parseInt(f[11])));
          }
          case "mix" -> {
            mixes.put(f[1] + "\t" + f[2], new double[] {Double.parseDouble(f[3])});
            groups.put(f[1] + "\t" + f[2], f[4]);
          }
          default -> throw new IOException("unknown manifest line: " + f[0]);
        }
      }
    }
    Map<String, Event> events = new HashMap<>();
    for (Map.Entry<String, String> event : paths.entrySet()) {
      List<Part> built = new ArrayList<>();
      for (List<Object> part : parts.get(event.getKey())) {
        List<Choice> choices = new ArrayList<>();
        for (Object choice : part.subList(2, part.size())) {
          choices.add((Choice) choice);
        }
        String at = event.getKey() + "\t" + built.size();
        double[] mix = mixes.get(at);
        if (mix == null) {
          throw new IOException("no mix line for " + event.getKey() + " part " + built.size());
        }
        built.add(
            new Part((Integer) part.get(0), (Integer) part.get(1), List.copyOf(choices), mix[0], groups.get(at)));
      }
      events.put(event.getKey(), new Event(event.getValue(), loops.get(event.getKey()), List.copyOf(built)));
    }
    AudioManifest manifest =
        new AudioManifest(
            version, rows, moments, globals, events, Set.copyOf(overrides), Set.copyOf(kamikazes),
            Set.copyOf(pathfindVisible), Map.copyOf(hits), Map.copyOf(plays),
            Set.copyOf(mirrors));
    manifest.attackTimings.putAll(attackTimings);
    manifest.beamTimes.putAll(beamTimes);
    return manifest;
  }

  private static Row row(String[] f) {
    int[] attack = numbers(f[6], 3);
    int[] run = numbers(f[7], 4);
    return new Row(
        f[1],
        Integer.parseInt(f[3]),
        Integer.parseInt(f[4]),
        attack[0],
        attack[1],
        attack[2],
        run[0],
        run[1],
        run[2],
        run[3],
        f[8].equals("1"),
        f[9].equals("-") ? null : f[9]);
  }

  private static int[] numbers(String field, int count) {
    int[] values = new int[count];
    if (field.equals("-")) {
      java.util.Arrays.fill(values, -1);
      return values;
    }
    String[] parts = field.split(",");
    for (int i = 0; i < count; i++) {
      values[i] = Integer.parseInt(parts[i]);
    }
    return values;
  }

  /** The game data this manifest was baked from. */
  public String version() {
    return version;
  }

  /** A row, or null. */
  public Row row(String name) {
    return rows.get(name);
  }

  /** The sounds of a row's moment, for one viewing side. */
  public List<MomentSound> moment(String row, String moment, int side) {
    List<MomentSound> all = moments.get(row + "\t" + moment);
    if (all == null) {
      return List.of();
    }
    return all.stream().filter(sound -> sound.side() == side).toList();
  }

  /**
   * Whether a buff replaces its holder's `DeathEffect` with its `DeathEffectOverride`, whose sounds
   * are the buff's `BUFF.DeathEffectOverride` moment: true even when that effect is silent.
   */
  public boolean overridesDeath(String buff) {
    return overrides.contains(buff);
  }

  /**
   * Whether a row's kamikaze attack ends it (`Kamikaze`): its death told with cause KAMIKAZE sounds
   * its `KamikazeEffect` moment and no death effect, true even when that moment is silent.
   */
  public boolean kamikaze(String row) {
    return kamikazes.contains(row);
  }

  /**
   * A row's first attack step's VisualHitSpeed, 0 for none: the period its attack clip, and so its
   * wind-up, is timed on (docs/findings/attack-clips.md, attack-clips-009).
   */
  public int visualHitSpeedMs(String row) {
    int[] timing = attackTimings.get(row);
    return timing == null ? 0 : timing[0];
  }

  /** Whether a row's attack sequence's mode is not None, where its first step has a VisualHitSpeed. */
  public boolean attackModeSet(String row) {
    int[] timing = attackTimings.get(row);
    return timing != null && timing[1] != 0;
  }

  /**
   * A beam row's stage times, its `VariableDamageTime1` and `VariableDamageTime2`, for a row with a
   * `TargettedDamageEffect1` (the inferno beams, audio-beams); null for any other row.
   */
  public int[] beamTimesMs(String row) {
    int[] times = beamTimes.get(row);
    return times == null ? null : times.clone();
  }

  /**
   * Whether a row's run shows while it pathfinds in game (`IngamePathfindVisible`): the client
   * shows idle in INGAME_PATHFIND otherwise (docs/findings/state-clips.md).
   */
  public boolean ingamePathfindVisible(String row) {
    return pathfindVisible.contains(row);
  }

  /** The numbers that time a buff's hits, or null when its `HitEffect` has no sound. */
  public BuffHit buffHit(String buff) {
    return hits.get(buff);
  }

  /**
   * The spell row a card's play puts down in a form (`BASIC`, `EVOLVED`, `HERO`), whose
   * `SPELL.CastSound` and `SPELL.Effect` moments sound as it is played, or null for a card the bake
   * names no row for (a Mirror, {@link #mirror}). A form the bake names no row for puts down the card's
   * own row, as the client's resolver does for a card without that form.
   */
  public String playRow(String card, String form) {
    String row = plays.get(card + "\t" + form);
    return row != null ? row : plays.get(card + "\tBASIC");
  }

  /**
   * Whether a hand card is a Mirror (`Mirror`): its play repeats its side's last card, and then its
   * own row's `SPELL.Effect` moment sounds (audio-036).
   */
  public boolean mirror(String card) {
    return mirrors.contains(card);
  }

  /** The event of a named global, or null. */
  public String global(String name) {
    return globals.get(name);
  }

  /** An event, or null. */
  public Event event(String key) {
    return events.get(key);
  }
}
