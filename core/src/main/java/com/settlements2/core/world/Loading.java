/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * What a new world's loading screen waits for (ROADS.md §11.7, R17, the user: "both settlements and roads should show a
 * loading bar at world gen", "wait for everything"): one stage per mod (Settlements 2's planning first, then Settlements
 * 2.0: Roads'), each with its count of things done, shown as a bar while any stage is still working. The mods hold the
 * world's loading on the server thread ({@link #hold}); the client's loading screen draws the stages. Shared by the mods
 * in one game (single player); a dedicated server only logs them.
 */
public final class Loading {
   private static final List<Stage> STAGES = new CopyOnWriteArrayList<>();

   private Loading() {
   }

   /** One mod's stage: its name ("Settlements"), what it counts ("planned"), how many of how many, and whether it is over. */
   public static final class Stage {
      public final String name;
      public final String unit;
      private final AtomicInteger done = new AtomicInteger();
      private final AtomicInteger total = new AtomicInteger();
      private final long started = System.nanoTime();
      private volatile String note = "";
      private volatile boolean finished;

      Stage(String name, String unit) {
         this.name = name;
         this.unit = unit;
      }

      /** How many things this stage has to do (0 while it does not know yet: the bar sweeps). */
      public Stage total(int n) {
         this.total.set(Math.max(0, n));
         return this;
      }

      /** How many are done so far. */
      public Stage done(int n) {
         this.done.set(Math.max(0, n));
         return this;
      }

      /** One more done. */
      public Stage step() {
         this.done.incrementAndGet();
         return this;
      }

      /** What it is doing while it has no count ("choosing the sites", "waiting for the settlements"); "" for none. */
      public Stage note(String text) {
         this.note = text == null ? "" : text;
         return this;
      }

      /** It is over: its bar is shown full until every stage is. */
      public Stage finish() {
         this.finished = true;
         return this;
      }

      public boolean finished() {
         return this.finished;
      }

      public int done() {
         return this.done.get();
      }

      public int total() {
         return this.total.get();
      }

      /** Its share done, 0 to 1 (1 once finished), or -1 while it has nothing counted yet (the bar sweeps). */
      public double fraction() {
         if (this.finished) {
            return 1.0;
         }

         int t = this.total.get();
         return t <= 0 ? -1.0 : Math.min(1.0, this.done.get() / (double)t);
      }

      /** Seconds since it began. */
      public long seconds() {
         return (System.nanoTime() - this.started) / 1_000_000_000L;
      }

      /** Its line on the loading screen and in the log: "Settlements: 120 of 264 planned (45%)", or its note. */
      public String line() {
         int t = this.total.get();
         if (this.finished) {
            return this.name + ": done" + (t > 0 ? ", " + t + " " + this.unit : "");
         }

         if (t <= 0) {
            return this.name + ": " + (this.note.isEmpty() ? "starting" : this.note);
         }

         int d = Math.min(this.done.get(), t);
         return this.name + ": " + d + " of " + t + " " + this.unit + " (" + (int)Math.floor(100.0 * d / t) + "%)"
            + (this.note.isEmpty() ? "" : ", " + this.note);
      }
   }

   /** A stage by name, made the first time it is asked for (in the order the mods ask: Settlements before Roads). */
   public static synchronized Stage stage(String name, String unit) {
      for (Stage s : STAGES) {
         if (s.name.equals(name)) {
            return s;
         }
      }

      Stage fresh = new Stage(name, unit);
      STAGES.add(fresh);
      return fresh;
   }

   /** The stages so far, in order. */
   public static List<Stage> stages() {
      return new ArrayList<>(STAGES);
   }

   /** Whether the loading screen should show the stages: some stage is still working. */
   public static boolean active() {
      for (Stage s : STAGES) {
         if (!s.finished()) {
            return true;
         }
      }

      return false;
   }

   /** Forgets every stage (a new world begins, or the server stops). */
   public static synchronized void clear() {
      STAGES.clear();
   }

   /**
    * Holds the calling thread (the server's, while the world loads) until {@code over} says so, looking every 100 ms,
    * calling {@code update} each time (to bring the stage's count up to date) and logging the stage's line every
    * {@code logEvery} ms. Gives up when the stage's count has not moved for {@code stall} ms (logged; the world then goes
    * on loading and its chunks wait for what they need, as before): a long plan is waited for, a stuck one is not. Returns whether it ended in time. The stage is finished either way.
    */
   public static boolean hold(Stage stage, BooleanSupplier over, Runnable update, long stall, long logEvery, Consumer<String> log) {
      long t0 = System.nanoTime();
      long lastLog = t0;
      long lastMove = t0;
      int seen = stage.done();
      try {
         while (true) {
            if (update != null) {
               update.run();
            }

            if (over.getAsBoolean()) {
               return true;
            }

            long now = System.nanoTime();
            if (stage.done() != seen) {
               seen = stage.done();
               lastMove = now;
            }

            if ((now - lastMove) / 1_000_000L >= stall) {
               log.accept(stage.line() + "; stopped waiting after " + (now - lastMove) / 1_000_000_000L + " s with nothing done, the rest goes on in the background");
               return false;
            }

            if ((now - lastLog) / 1_000_000L >= logEvery) {
               lastLog = now;
               log.accept(stage.line());
            }

            try {
               Thread.sleep(100L);
            } catch (InterruptedException e) {
               Thread.currentThread().interrupt();
               return false;
            }
         }
      } finally {
         stage.finish();
      }
   }
}
