package dev.civnext.core.time;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;
import java.util.logging.Logger;

public final class GameClock {
   public static final int DEFAULT_MAX_CATCH_UP = 10000;
   private final Logger log;
   private final Map<String, GameClock.GameTimer> timers = new LinkedHashMap<>();
   private long gameTimeMs;
   private double speed = 1.0;
   private boolean paused;
   private int maxCatchUp = 10000;

   public GameClock(long startGameTimeMs, Logger log) {
      this.gameTimeMs = startGameTimeMs;
      this.log = log;
   }

   public GameClock.GameTimer every(String id, long periodMs, LongConsumer action) {
      if (periodMs <= 0L) {
         throw new IllegalArgumentException("period must be > 0");
      }

      GameClock.GameTimer t = new GameClock.GameTimer(id, periodMs, this.gameTimeMs + periodMs, action);
      this.timers.put(id, t);
      return t;
   }

   public void restoreNextDue(String id, long nextDueGameMs) {
      GameClock.GameTimer t = this.timers.get(id);
      if (t != null) {
         t.nextDue = nextDueGameMs;
      }
   }

   public void cancel(String id) {
      this.timers.remove(id);
   }

   public List<GameClock.GameTimer> timers() {
      return Collections.unmodifiableList(new ArrayList<>(this.timers.values()));
   }

   public void advanceReal(long realMs) {
      if (!this.paused && realMs > 0L) {
         this.advanceGame((long)Math.floor(realMs * this.speed));
      }
   }

   public int skip(long gameMs) {
      return gameMs <= 0L ? 0 : this.advanceGame(gameMs);
   }

   public int forceFire(String id, int times) {
      GameClock.GameTimer t = this.timers.get(id);
      if (t == null) {
         return 0;
      }

      for (int i = 0; i < times; i++) {
         t.action.accept(this.gameTimeMs);
      }

      return times;
   }

   private int advanceGame(long deltaGameMs) {
      if (deltaGameMs <= 0L) {
         return 0;
      }

      this.gameTimeMs += deltaGameMs;
      int fired = 0;

      for (GameClock.GameTimer t : new ArrayList<>(this.timers.values())) {
         int count;
         for (count = 0; this.timers.get(t.id) == t && t.nextDue <= this.gameTimeMs; count++) {
            if (count >= this.maxCatchUp) {
               long skipped = (this.gameTimeMs - t.nextDue) / t.periodMs + 1L;
               if (this.log != null) {
                  this.log.warning("[GameClock] timer '" + t.id + "' hit catch-up limit, dropped " + skipped + " executions");
               }

               t.nextDue = t.nextDue + skipped * t.periodMs;
               break;
            }

            long at = t.nextDue;
            t.nextDue = t.nextDue + t.periodMs;

            try {
               t.action.accept(at);
            } catch (RuntimeException e) {
               if (this.log != null) {
                  this.log.severe("[GameClock] timer '" + t.id + "' failed: " + e);
               }
            }
         }

         fired += count;
      }

      return fired;
   }

   public long now() {
      return this.gameTimeMs;
   }

   public double speed() {
      return this.speed;
   }

   public void setSpeed(double speed) {
      if (speed > 0.0 && !(speed > 100000.0)) {
         this.speed = speed;
      } else {
         throw new IllegalArgumentException("speed must be in (0; 100000]");
      }
   }

   public boolean paused() {
      return this.paused;
   }

   public void setPaused(boolean paused) {
      this.paused = paused;
   }

   public void setMaxCatchUp(int maxCatchUp) {
      this.maxCatchUp = Math.max(1, maxCatchUp);
   }

   public static final class GameTimer {
      private final String id;
      private final long periodMs;
      private long nextDue;
      private final LongConsumer action;

      private GameTimer(String id, long periodMs, long nextDue, LongConsumer action) {
         this.id = id;
         this.periodMs = periodMs;
         this.nextDue = nextDue;
         this.action = action;
      }

      public String id() {
         return this.id;
      }

      public long periodMs() {
         return this.periodMs;
      }

      public long nextDue() {
         return this.nextDue;
      }
   }
}
