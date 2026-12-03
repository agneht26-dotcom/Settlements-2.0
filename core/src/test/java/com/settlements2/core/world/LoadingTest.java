/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

/** The loading screen's stages (ROADS.md §11.7, R17): their order, lines and bars, and the hold. */
@ResourceLock("Loading")
class LoadingTest {
   @Test
   void stagesInOrderAndShared() {
      Loading.clear();
      Loading.Stage towns = Loading.stage("Settlements", "planned");
      Loading.Stage roads = Loading.stage("Roads", "routed");
      assertSame(towns, Loading.stage("Settlements", "planned"));
      assertEquals(List.of("Settlements", "Roads"), Loading.stages().stream().map(s -> s.name).toList());
      assertTrue(Loading.active());
      towns.finish();
      assertTrue(Loading.active(), "the roads still work");
      roads.finish();
      assertFalse(Loading.active());
      Loading.clear();
      assertTrue(Loading.stages().isEmpty());
   }

   @Test
   void linesAndBars() {
      Loading.Stage s = new Loading.Stage("Settlements", "planned");
      assertEquals(-1.0, s.fraction(), "no count yet: the bar sweeps");
      assertEquals("Settlements: starting", s.line());
      s.note("choosing the sites");
      assertEquals("Settlements: choosing the sites", s.line());
      s.note("").total(264).done(120);
      assertEquals("Settlements: 120 of 264 planned (45%)", s.line());
      assertEquals(120.0 / 264.0, s.fraction(), 1e-9);
      s.done(300);
      assertEquals(1.0, s.fraction(), "never past full");
      s.finish();
      assertEquals("Settlements: done, 264 planned", s.line());
   }

   @Test
   void holdWaitsUntilOver() {
      Loading.Stage s = new Loading.Stage("Settlements", "planned").total(5);
      AtomicInteger done = new AtomicInteger();
      Thread worker = new Thread(() -> {
         for (int i = 0; i < 5; i++) {
            try {
               Thread.sleep(60L);
            } catch (InterruptedException e) {
               return;
            }

            done.incrementAndGet();
         }
      });
      worker.start();
      List<String> log = new ArrayList<>();
      boolean ended = Loading.hold(s, () -> done.get() >= 5, () -> s.done(done.get()), 10_000L, 100L, log::add);
      assertTrue(ended);
      assertEquals(5, s.done());
      assertTrue(s.finished());
      assertFalse(log.isEmpty(), "progress logged while waiting");
   }

   @Test
   void holdGivesUpAtTheCap() {
      Loading.Stage s = new Loading.Stage("Roads", "routed").total(3);
      List<String> log = new ArrayList<>();
      long t0 = System.nanoTime();
      boolean ended = Loading.hold(s, () -> false, null, 300L, 10_000L, log::add);
      assertFalse(ended);
      assertTrue((System.nanoTime() - t0) / 1_000_000L < 3000L);
      assertTrue(s.finished(), "the screen is let go");
      assertTrue(log.get(log.size() - 1).contains("stopped waiting"));
   }
}
