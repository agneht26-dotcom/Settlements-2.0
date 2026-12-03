/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * The planning queue (1m.1, the user's logs of 2026-11-19: closing a world hung; 1m.2: opening it again froze the
 * server while its towns were planned from the centre out): a plan waited for runs before those only queued; once
 * closing, a queued plan no one waits for is dropped and never made, one waited for still is, a waiter racing the drop
 * gets its plan and does not spin; shutdown lets every waiter go.
 */
class PlanQueueTest {
   private static PlanQueue<String> queue() {
      return new PlanQueue<>(1, r -> {
         Thread t = new Thread(r, "PlanQueueTest");
         t.setDaemon(true);
         return t;
      });
   }

   /** Work that notes its id in `ran` and completes with "plan id". */
   private static Consumer<CompletableFuture<String>> work(int id, List<Integer> ran) {
      return f -> {
         ran.add(id);
         f.complete("plan " + id);
      };
   }

   /** The queue's one thread held on a first plan until `go` (else it takes the next job straight, past the queue). */
   private static CountDownLatch hold(PlanQueue<String> q, CountDownLatch started) {
      CountDownLatch go = new CountDownLatch(1);
      q.plan(0, f -> {
         started.countDown();
         try {
            go.await(10, TimeUnit.SECONDS);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }

         f.complete("plan 0");
      });
      return go;
   }

   @Test
   void waitedForPlanRunsFirst() throws Exception {
      PlanQueue<String> q = queue();
      List<Integer> ran = new CopyOnWriteArrayList<>();
      CountDownLatch started = new CountDownLatch(1);
      CountDownLatch go = hold(q, started);
      assertTrue(started.await(5, TimeUnit.SECONDS));
      for (int id = 1; id <= 5; id++) {
         q.plan(id, work(id, ran));
      }

      // (Site 5, queued last, waited for by a chunk: made before 1 to 4.)
      CompletableFuture<String> waiter = CompletableFuture.supplyAsync(() -> q.await(5, work(5, ran), 30, null));
      Thread.sleep(200L);
      go.countDown();
      assertEquals("plan 5", waiter.get(10, TimeUnit.SECONDS));
      for (int id = 1; id <= 4; id++) {
         q.get(id).get(10, TimeUnit.SECONDS);
      }

      assertEquals(List.of(5, 1, 2, 3, 4), ran, "the order the plans were made in");
      q.shutdown();
   }

   @Test
   void closingDropsPlansNoOneWaitsFor() throws Exception {
      PlanQueue<String> q = queue();
      List<Integer> ran = new CopyOnWriteArrayList<>();
      CountDownLatch started = new CountDownLatch(1);
      CountDownLatch go = hold(q, started);
      assertTrue(started.await(5, TimeUnit.SECONDS));
      for (int id = 1; id <= 4; id++) {
         q.plan(id, work(id, ran));
      }

      CompletableFuture<String> waiter = CompletableFuture.supplyAsync(() -> q.await(3, work(3, ran), 30, null));
      Thread.sleep(200L);
      assertTrue(q.close());
      go.countDown();
      assertEquals("plan 3", waiter.get(10, TimeUnit.SECONDS));
      // (Looked at without waiting: a wait on a plan is someone waiting for it, and it would be made.)
      long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
      for (int id : new int[]{1, 2, 4}) {
         while (q.get(id) != null && !q.get(id).isDone() && System.nanoTime() < until) {
            Thread.sleep(20L);
         }

         assertTrue(q.get(id) == null || q.get(id).getNow("not done") == null, "plan " + id + " dropped");
      }

      Thread.sleep(200L);
      assertEquals(List.of(3), ran, "only the plan waited for is made once the world closes");
      // (A chunk asking for a dropped plan afterwards gets it.)
      assertEquals("plan 2", CompletableFuture.supplyAsync(() -> q.await(2, work(2, ran), 30, null)).get(10, TimeUnit.SECONDS));
      q.shutdown();
   }

   @Test
   void waiterRacingTheDropDoesNotSpin() throws Exception {
      // (Closing at once, the pool idle: the waiter's job may run before its wait is registered and be dropped; it is then
      // asked again, wanted, and made.)
      for (int round = 0; round < 50; round++) {
         PlanQueue<String> q = queue();
         q.close();
         AtomicInteger made = new AtomicInteger();
         int id = round;
         String plan = CompletableFuture.supplyAsync(() -> q.await(id, f -> {
            made.incrementAndGet();
            f.complete("plan " + id);
         }, 30, null)).get(10, TimeUnit.SECONDS);
         assertEquals("plan " + id, plan);
         assertEquals(1, made.get(), "made once");
         q.shutdown();
      }
   }

   @Test
   void shutdownLetsWaitersGo() throws Exception {
      PlanQueue<String> q = queue();
      CountDownLatch started = new CountDownLatch(1);
      CountDownLatch go = hold(q, started);
      assertTrue(started.await(5, TimeUnit.SECONDS));
      List<Integer> ran = new CopyOnWriteArrayList<>();
      q.plan(1, work(1, ran));
      CompletableFuture<String> waiter = CompletableFuture.supplyAsync(() -> q.await(1, work(1, ran), 30, null));
      Thread.sleep(200L);
      q.shutdown();
      assertEquals(null, waiter.get(10, TimeUnit.SECONDS));
      assertTrue(q.isShutdown());
      go.countDown();
      assertFalse(ran.contains(1) && ran.size() > 1);
   }

   @Test
   void slowWaitToldOnce() throws Exception {
      PlanQueue<String> q = queue();
      CountDownLatch started = new CountDownLatch(1);
      CountDownLatch go = hold(q, started);
      assertTrue(started.await(5, TimeUnit.SECONDS));
      AtomicInteger told = new AtomicInteger();
      CompletableFuture<String> waiter = CompletableFuture.supplyAsync(() -> q.await(0, f -> f.complete("x"), 1, told::incrementAndGet));
      Thread.sleep(1500L);
      go.countDown();
      assertEquals("plan 0", waiter.get(10, TimeUnit.SECONDS));
      assertEquals(1, told.get());
      q.shutdown();
   }
}
