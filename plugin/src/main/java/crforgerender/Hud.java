package crforgerender;

import crforgerender.audio.UiSound;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import org.crforge.presentation.CardForm;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.SideFrame;
import org.crforge.presentation.TickFrame;

/**
 * What the HUD shows at a tick, from the frame's read-only values and nothing else: no graphics
 * object, so it can be tested without a display (docs/findings/hud.md).
 *
 * @param tick the frame's tick
 * @param secondsLeft the clock, in whole seconds rounded up
 * @param overtime whether the match is in overtime
 * @param elixirRate the elixir rate, a multiple of the opening rate
 * @param rateAgeTicks how many ticks ago the rate last changed, from which its clip's frame follows
 * @param overtimeAgeTicks how many ticks ago overtime began, from which the clock's move between its
 *     clips follows
 * @param banner the screen banner playing, or null
 * @param panels the side at the bottom of the view, then the other
 * @param subTick how far the refresh is from this tick to the next, 0 to 1: the client runs the
 *     elixir bar's motion on its frame time, not the battle's ticks
 */
record Hud(
    int tick,
    int secondsLeft,
    boolean overtime,
    int elixirRate,
    int rateAgeTicks,
    int overtimeAgeTicks,
    Banner banner,
    List<Panel> panels,
    float subTick) {

  /** The most elixir a bar holds, in the frame's ten-thousandths. */
  static final int FULL_ELIXIR = 100_000;

  /** The most whole elixir a bar holds. */
  static final int MAX_WHOLE = FULL_ELIXIR / 10_000;

  /** The ten-thousandths in the client's elixir bar unit, a hundredth of an elixir. */
  private static final int HUNDREDTH = 100;

  /** A battle tick in seconds. */
  static final float TICK_SECONDS = ClipClock.TICK_MS / 1000f;

  /**
   * How long the bar's fill and number move after the whole elixir changes, in seconds (a code read
   * of 16.402.20: the constant 0.255).
   */
  static final float SETTLE_SECONDS = 0.255f;

  /** The share of the move spent reaching past the new whole number. */
  private static final float SETTLE_REACH = 0.25f;

  /** The share of the move spent swinging back to it. */
  private static final float SETTLE_SWING = 0.75f;

  /** How far past the new whole number the fill reaches, as a share of one whole number's step. */
  private static final float SETTLE_OVERSHOOT = 0.2f;

  /** How much the number stretches while the fill moves. */
  private static final float PULSE = 0.08f;

  /** Not full: the bar has no age as full. */
  static final int NOT_FULL = -1;

  /** The client's HUD clips run at 30 frames a second, against 50 ms a tick. */
  static final float CLIP_FRAMES_A_TICK = 1.5f;

  /**
   * How long a card that arrives in a hand slot takes to move there from the next card's place, in
   * seconds (16.402.20: the hand's set-up gives each card item 0.375, {@code FUN_009e0a80}).
   */
  static final float ARRIVAL_SECONDS = 0.375f;

  /** The arrival's sound, a global of the audio manifest (16.402.20: the tables' root {@code +0xa80}). */
  static final String ARRIVAL_SOUND = "card_fly_in";

  /** Settled: as if a change happened long before the first frame this run saw. */
  static final int LONG_AGO = Integer.MAX_VALUE / 4;

  /** The banner at 60 seconds left (a code read of 16.402.20). */
  static final String BANNER_60 = "print_60secondsLeft_overtime";

  /** The banner at 30 seconds left. */
  static final String BANNER_30 = "print_30secondsLeft";

  /** The banner of a new elixir rate. */
  static final String BANNER_RATE = "print_elixir_speed";

  /**
   * A screen banner, played once from its first frame.
   *
   * @param clip its export in sc/ui.sc
   * @param ageTicks how many ticks ago it started
   * @param rate the elixir rate it announces, for the rate's banner; 0 otherwise
   */
  record Banner(String clip, int ageTicks, int rate) {

    /** The clip's frame now. */
    int frame() {
      return (int) (ageTicks * CLIP_FRAMES_A_TICK);
    }
  }

  /**
   * One side's panel.
   *
   * @param side the battle's side
   * @param elixir the elixir in ten-thousandths
   * @param wholeElixir the whole elixir
   * @param crowns the crowns the side has taken
   * @param hand the hand's slots, {@link CardFrame#NONE} for an empty one
   * @param next the card that refills the hand next
   * @param wholeAgeTicks how many ticks ago the whole elixir last changed, {@link #LONG_AGO} when
   *     this run has seen no change
   * @param fullAgeTicks how many ticks ago the bar became full, or {@link #NOT_FULL}
   * @param arrivalAgeTicks for each hand slot, how many ticks ago its card arrived in it, {@link
   *     #LONG_AGO} when this run has seen it arrive at no tick
   */
  record Panel(
      int side,
      int elixir,
      int wholeElixir,
      int crowns,
      List<CardFrame> hand,
      CardFrame next,
      int wholeAgeTicks,
      int fullAgeTicks,
      List<Integer> arrivalAgeTicks) {

    /** A panel whose cards have all been in their slots since before this run's first frame. */
    Panel(
        int side,
        int elixir,
        int wholeElixir,
        int crowns,
        List<CardFrame> hand,
        CardFrame next,
        int wholeAgeTicks,
        int fullAgeTicks) {
      this(side, elixir, wholeElixir, crowns, hand, next, wholeAgeTicks, fullAgeTicks, List.of());
    }

    /**
     * How far a slot's card is through its arrival ({@link #ARRIVAL_SECONDS}), in seconds, or -1 once
     * it is over or when the card has been there since before this run's first frame.
     *
     * @param slot the hand slot
     * @param subTick how far the refresh is towards the next tick, 0 to 1
     */
    float arrival(int slot, float subTick) {
      if (slot < 0 || slot >= arrivalAgeTicks.size() || arrivalAgeTicks.get(slot) >= LONG_AGO) {
        return -1;
      }
      float seconds = (arrivalAgeTicks.get(slot) + subTick) * TICK_SECONDS;
      return seconds < ARRIVAL_SECONDS ? seconds : -1;
    }

    /**
     * How long ago a slot's card came into it, in seconds, or -1 when the card has been there since before
     * this run's first frame.
     *
     * @param slot the hand slot
     * @param subTick how far the refresh is towards the next tick, 0 to 1
     */
    float sinceArrival(int slot, float subTick) {
      if (slot < 0 || slot >= arrivalAgeTicks.size() || arrivalAgeTicks.get(slot) >= LONG_AGO) {
        return -1;
      }
      return (arrivalAgeTicks.get(slot) + subTick) * TICK_SECONDS;
    }

    /**
     * The share of the bar the `ghost` covers: the elixir in whole hundredths over the bar's (a code
     * read of 16.402.20), 0 to 1. It moves with the elixir.
     */
    float ghostShare() {
      return (float) (Math.clamp(elixir, 0, FULL_ELIXIR) / HUNDREDTH) / (FULL_ELIXIR / HUNDREDTH);
    }

    /**
     * The share of the bar the body covers. The client moves it only when the whole elixir changes:
     * for {@link #SETTLE_SECONDS} it runs from one whole number below the new one, past the new one
     * by a fifth of a step, and swings back to settle on it (a code read of 16.402.20, {@link
     * #settle}). It is not clamped, so the move to 0 starts below the bar's left end.
     *
     * @param subTick how far the refresh is towards the next tick, 0 to 1
     */
    float bodyShare(float subTick) {
      int whole = Math.clamp(wholeElixir, 0, MAX_WHOLE);
      float to = (float) whole / MAX_WHOLE;
      float from = (float) (whole - 1) / MAX_WHOLE;
      return settle(from, to, Math.min(1f, settled(subTick) / SETTLE_SECONDS));
    }

    /**
     * The number's stretch while the body moves: its x scale is 1 plus this and its y scale 1 minus
     * it, a sine over one and a half turns of the time left (a code read of 16.402.20).
     *
     * @param subTick how far the refresh is towards the next tick, 0 to 1
     */
    float pulse(float subTick) {
      float left = Math.max(0f, SETTLE_SECONDS - settled(subTick)) / SETTLE_SECONDS;
      return (float) Math.sin(left * 3 * Math.PI) * PULSE;
    }

    /** Whether the bar is full. */
    boolean full() {
      return isFull(elixir);
    }

    /** Seconds since the whole elixir changed, capped past the move's end. */
    private float settled(float subTick) {
      return wholeAgeTicks >= LONG_AGO ? SETTLE_SECONDS : Math.min(SETTLE_SECONDS, (wholeAgeTicks + subTick) * TICK_SECONDS);
    }
  }

  /**
   * The client's move between two values (16.402.20): over the first quarter of the way it runs
   * linearly to past {@code to} by {@code |to - from|} times {@link #SETTLE_OVERSHOOT}, then over the
   * other three quarters swings back about {@code to} on a cosine of a quarter turn per quarter of the
   * way, its reach falling linearly to nothing, and rests on {@code to}.
   *
   * @param from where it starts
   * @param to where it settles
   * @param progress how far along, 0 to 1
   */
  static float settle(float from, float to, float progress) {
    return move(from, to, progress, SETTLE_REACH, Math.abs(to - from) * SETTLE_OVERSHOOT, SETTLE_SWING);
  }

  /**
   * The client's move between two values, {@code FUN_01533fb0} of 16.402.20: {@code from} before the
   * start; over the first {@code reach} of the way it runs linearly to past {@code to} by {@code
   * overshoot}, signed as {@code to - from}; over the next {@code swing} it swings back about {@code
   * to} on a sine of a quarter turn per {@code reach} of the way, its reach falling linearly to
   * nothing; then it rests on {@code to}.
   *
   * @param from where it starts
   * @param to where it settles
   * @param progress how far along, 0 to 1
   * @param reach the share of the way spent reaching past {@code to}
   * @param overshoot how far past {@code to} it reaches, unsigned
   * @param swing the share of the way spent swinging back
   */
  static float move(float from, float to, float progress, float reach, float overshoot, float swing) {
    if (progress < 0) {
      return from;
    }
    float over = to - from >= 0 ? overshoot : -overshoot;
    if (progress < reach) {
      return from + (to - from + over) * progress / reach;
    }
    if (progress < reach + swing) {
      float past = progress - reach;
      float wave = (float) Math.sin(past * (Math.PI / 2) / reach + Math.PI / 2);
      return to + wave * (1 - past / swing) * over;
    }
    return to;
  }

  /**
   * The form of a card's next play as the fork tells it: evolved, hero (never both), else basic. The
   * client's card display and deploy-area overlay take the form the hand card's descriptor holds
   * (docs/findings/hud.md, "The card's form").
   */
  static CardForm form(CardFrame card) {
    return card.evolved() ? CardForm.EVOLVED : card.hero() ? CardForm.HERO : CardForm.BASIC;
  }

  /** Whether elixir in ten-thousandths fills the bar, in the client's hundredths (16.402.20). */
  static boolean isFull(int elixir) {
    return elixir / HUNDREDTH >= FULL_ELIXIR / HUNDREDTH;
  }

  /** This HUD at a refresh between this tick and the next. */
  Hud at(float subTickShare) {
    return new Hud(tick, secondsLeft, overtime, elixirRate, rateAgeTicks, overtimeAgeTicks, banner, panels, subTickShare);
  }

  /** A clock as the client prints it: minutes, then seconds in two digits. */
  String clock() {
    return secondsLeft / 60 + ":" + (secondsLeft % 60 < 10 ? "0" : "") + secondsLeft % 60;
  }

  /**
   * How many ticks ago the multiplier's clip started. Moving into overtime, the client hides the
   * clock's old clip and shows the new one's, which plays from its first frame (a code read of
   * 16.402.20).
   */
  int multiplierAgeTicks() {
    return overtime ? Math.min(rateAgeTicks, overtimeAgeTicks) : rateAgeTicks;
  }

  /** The multiplier's text, or null at the opening rate, where the client hides its clip. */
  String multiplier() {
    return elixirRate > 1 ? "x" + elixirRate : null;
  }

  /** The state, for the determinism gate. */
  String text() {
    StringBuilder out =
        new StringBuilder("hud ")
            .append(clock())
            .append(overtime ? " overtime" : "")
            .append(" rate ")
            .append(elixirRate)
            .append(" age ")
            .append(rateAgeTicks)
            .append(" overtime-age ")
            .append(overtimeAgeTicks);
    if (banner != null) {
      out.append(" banner ").append(banner.clip).append(' ').append(banner.ageTicks).append(' ').append(banner.rate);
    }
    for (Panel panel : panels) {
      out.append(" | ")
          .append(panel.side)
          .append(' ')
          .append(panel.elixir)
          .append(' ')
          .append(panel.wholeElixir)
          .append(' ')
          .append(panel.crowns)
          .append(" age ")
          .append(panel.wholeAgeTicks)
          .append(' ')
          .append(panel.fullAgeTicks)
          .append(' ')
          .append(panel.next.name());
      for (CardFrame card : panel.hand) {
        out.append(',').append(card.name());
      }
      // A card moving into its slot, so the hash gate holds its arrival; nothing once it is over.
      for (int slot = 0; slot < panel.arrivalAgeTicks.size(); slot++) {
        if (panel.arrivalAgeTicks.get(slot) * TICK_SECONDS < ARRIVAL_SECONDS) {
          out.append(" arrive ").append(slot).append(' ').append(panel.arrivalAgeTicks.get(slot));
        }
      }
    }
    return out.append('\n').toString();
  }

  /**
   * Follows a battle's frames, for what a single frame does not tell: when the rate changed, when
   * overtime began, and which banner plays. The banners follow the client's HUD update (a code read
   * of 16.402.20, docs/findings/hud.md): crossing 60 or 30 seconds left within a section starts its
   * banner, and a new rate's banner waits until the banner before it has played out. One banner plays
   * at a time, and a new one replaces the one before.
   */
  static final class Tracker {

    private final ToIntFunction<String> clipFrames;

    private int lastTick = Integer.MIN_VALUE;

    private int rate = -1;

    private int changedAt;

    private boolean overtime;

    private int overtimeAt;

    private int secondsLeft;

    private String banner;

    private int bannerAt;

    private int bannerRate;

    private boolean ratePending;

    /** Each side's whole elixir, the tick it last changed, and the tick its bar became full. */
    private final Map<Integer, int[]> bars = new HashMap<>();

    private static final int WHOLE = 0;

    private static final int WHOLE_AT = 1;

    private static final int FULL_AT = 2;

    /** Each side's hand as last followed: each slot's card's name. */
    private final Map<Integer, String[]> hands = new HashMap<>();

    /** Each side's hand slots' arrival ticks, {@link Integer#MIN_VALUE} for none seen. */
    private final Map<Integer, int[]> arrivedAt = new HashMap<>();

    /** The arrivals that started on the last tick followed, one for each card. */
    private final List<UiSound> arrivals = new ArrayList<>();

    /** @param clipFrames a banner clip's frame count, from which it is known to have played out */
    Tracker(ToIntFunction<String> clipFrames) {
      this.clipFrames = clipFrames;
    }

    /**
     * The HUD of a frame, or null outside a match.
     *
     * @param frame the frame
     * @param bottomSide the side at the bottom of the view
     */
    Hud of(TickFrame frame, int bottomSide) {
      if (frame.sides().isEmpty()) {
        return null;
      }
      int seconds = Math.ceilDiv(frame.sectionLeftMs(), 1000);
      if (frame.tick() != lastTick) {
        follow(frame, seconds);
        arrivals.clear();
        for (SideFrame side : frame.sides()) {
          followBar(side, frame.tick());
          followHand(side, frame.tick());
        }
        lastTick = frame.tick();
      }
      List<Panel> panels = new ArrayList<>(frame.sides().size());
      for (int want : new int[] {bottomSide, 1 - bottomSide}) {
        for (SideFrame side : frame.sides()) {
          if (side.side() == want) {
            int[] bar = bars.get(side.side());
            panels.add(
                new Panel(
                    side.side(),
                    side.elixir(),
                    side.wholeElixir(),
                    side.crowns(),
                    side.hand(),
                    side.next(),
                    bar == null ? LONG_AGO : age(frame.tick(), bar[WHOLE_AT]),
                    bar == null || bar[FULL_AT] == NOT_FULL ? NOT_FULL : age(frame.tick(), bar[FULL_AT]),
                    arrivalAges(side.side(), frame.tick())));
          }
        }
      }
      Banner playing =
          banner == null || playedOut(frame.tick()) ? null : new Banner(banner, frame.tick() - bannerAt, bannerRate);
      return new Hud(
          frame.tick(),
          seconds,
          frame.overtime(),
          frame.elixirRate(),
          age(frame.tick(), changedAt),
          age(frame.tick(), overtimeAt),
          playing,
          List.copyOf(panels),
          0f);
    }

    /**
     * Follows a side's bar. A change of the whole elixir starts the body's move and the tip's play,
     * and the bar becoming full starts the flow (a code read of 16.402.20). The first frame is no
     * change: what it shows is settled, not arriving. A step back to before a change settles it too.
     */
    private void followBar(SideFrame side, int tick) {
      boolean full = isFull(side.elixir());
      int[] bar = bars.get(side.side());
      if (bar == null) {
        bars.put(side.side(), new int[] {side.wholeElixir(), Integer.MIN_VALUE, full ? Integer.MIN_VALUE : NOT_FULL});
        return;
      }
      if (tick < bar[WHOLE_AT]) {
        bar[WHOLE_AT] = Integer.MIN_VALUE;
      }
      if (bar[FULL_AT] != NOT_FULL && tick < bar[FULL_AT]) {
        bar[FULL_AT] = Integer.MIN_VALUE;
      }
      if (side.wholeElixir() != bar[WHOLE]) {
        bar[WHOLE] = side.wholeElixir();
        bar[WHOLE_AT] = tick;
      }
      if (!full) {
        bar[FULL_AT] = NOT_FULL;
      } else if (bar[FULL_AT] == NOT_FULL) {
        bar[FULL_AT] = tick;
      }
    }

    /**
     * The arrivals' sounds the last tick followed started: one {@link #ARRIVAL_SOUND} for each card
     * that came into a hand slot, either side's, as the client's card item plays it once its arrival
     * starts (16.402.20, {@code FUN_009e1408}).
     */
    List<UiSound> arrivalSounds() {
      return List.copyOf(arrivals);
    }

    /**
     * Follows a side's hand. A card that comes into a slot, in place of another or of none, starts
     * its arrival from the next card's place (16.402.20: the card item's {@code FUN_009e0b84} restarts
     * the move whenever the slot's card changes to one). The first frame is no change, and a step back
     * to before an arrival settles it.
     */
    private void followHand(SideFrame side, int tick) {
      List<CardFrame> hand = side.hand();
      String[] cards = hands.get(side.side());
      int[] at = arrivedAt.get(side.side());
      if (cards == null || cards.length != hand.size()) {
        cards = new String[hand.size()];
        at = new int[hand.size()];
        Arrays.fill(at, Integer.MIN_VALUE);
        for (int slot = 0; slot < hand.size(); slot++) {
          cards[slot] = hand.get(slot).name();
        }
        hands.put(side.side(), cards);
        arrivedAt.put(side.side(), at);
        return;
      }
      for (int slot = 0; slot < hand.size(); slot++) {
        if (tick < at[slot]) {
          at[slot] = Integer.MIN_VALUE;
        }
        String name = hand.get(slot).name();
        if (!name.equals(cards[slot])) {
          cards[slot] = name;
          if (!name.isEmpty()) {
            at[slot] = tick;
            arrivals.add(new UiSound(ARRIVAL_SOUND, side.side()));
          }
        }
      }
    }

    private List<Integer> arrivalAges(int side, int tick) {
      int[] at = arrivedAt.get(side);
      if (at == null) {
        return List.of();
      }
      List<Integer> ages = new ArrayList<>(at.length);
      for (int slotAt : at) {
        ages.add(age(tick, slotAt));
      }
      return List.copyOf(ages);
    }

    private void follow(TickFrame frame, int seconds) {
      int tick = frame.tick();
      if (rate < 0) {
        // The first frame is no change: what it shows is settled, not arriving.
        rate = frame.elixirRate();
        changedAt = Integer.MIN_VALUE;
        overtime = frame.overtime();
        overtimeAt = Integer.MIN_VALUE;
        secondsLeft = seconds;
        return;
      }
      boolean sameSection = frame.overtime() == overtime;
      if (frame.overtime() && !overtime) {
        overtimeAt = tick;
      }
      if (sameSection && seconds <= 30 && secondsLeft > 30) {
        start(BANNER_30, tick, 0);
      } else if (sameSection && seconds <= 60 && secondsLeft > 60) {
        start(BANNER_60, tick, 0);
      }
      if (frame.elixirRate() != rate) {
        changedAt = tick;
        ratePending = frame.elixirRate() > 0;
      }
      if (ratePending && (banner == null || playedOut(tick))) {
        start(BANNER_RATE, tick, frame.elixirRate());
        ratePending = false;
      }
      rate = frame.elixirRate();
      overtime = frame.overtime();
      secondsLeft = seconds;
    }

    private void start(String clip, int tick, int announced) {
      banner = clip;
      bannerAt = tick;
      bannerRate = announced;
    }

    private boolean playedOut(int tick) {
      return (int) ((tick - bannerAt) * CLIP_FRAMES_A_TICK) >= clipFrames.applyAsInt(banner);
    }

    private static int age(int tick, int at) {
      return at == Integer.MIN_VALUE ? LONG_AGO : tick - at;
    }
  }
}
