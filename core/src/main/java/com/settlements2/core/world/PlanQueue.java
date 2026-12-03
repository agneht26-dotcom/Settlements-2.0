/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * The settlements' planning queue (the mod's PlanService), one a world: each site's plan made once on a pool of threads,
 * its future kept by the site's id.
 * <ul>
 * <li>1m.2, the user's logs of 2026-11-19 ("wen i join back, the internal server is frozen", 170 s while 92 towns were
 * planned again from the world's centre out, the player's own among the last): the queue runs the sites in the order
 * asked; a plan someone waits for (await) is put in again ahead of them all. Whichever copy runs first makes it.</li>
 * <li>1m.1 ("its taking too long to close the world": the pool shut while the server stopped, its queued plans never made,
 * chunks waiting for them for ever): once `close`d, a queued plan no one waits for is dropped instead of made, and made
 * after all if someone then waits (and never dropped again, so a waiter arriving as it is dropped cannot spin);
 * `shutdown`, once the world is saved, lets every waiter go.</li>
 * </ul>
 */
public final class PlanQueue<V> {
   /** A site's work in the pool's queue, lowest `order` first. */
   private static final class Job implements Runnable, Comparable<Job> {
      final long order;
      final Runnable body;
      final AtomicBoolean claimed;
      final AtomicBoolean hurried;

      Job(long order, Runnable body, AtomicBoolean claimed, AtomicBoolean hurried) {
         this.order = order;
         this.body = body;
         this.claimed = claimed;
         this.hurried = hurried;
      }

      @Override
      public void run() {
         if (this.claimed.compareAndSet(false, true)) {
            this.body.run();
         }
      }

      @Override
      public int compareTo(Job o) {
         return Long.compare(this.order, o.order);
      }
   }

   private final ThreadPoolExecutor pool;
   private final ConcurrentHashMap<Integer, CompletableFuture<V>> plans = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<Integer, Job> queued = new ConcurrentHashMap<>();
   private final Set<CompletableFuture<V>> skipped = ConcurrentHashMap.newKeySet();
   private final Set<Integer> wanted = ConcurrentHashMap.newKeySet();
   private final Set<Integer> slow = ConcurrentHashMap.newKeySet();
   private final AtomicBoolean closing = new AtomicBoolean();
   private final AtomicLong order = new AtomicLong();
   private final AtomicLong hurry = new AtomicLong(Long.MIN_VALUE);

   public PlanQueue(int threads, ThreadFactory threadFactory) {
      this.pool = new ThreadPoolExecutor(threads, threads, 0L, TimeUnit.MILLISECONDS, new PriorityBlockingQueue<>(), threadFactory);
   }

   /** The plan of site `id`, if asked already (null otherwise). */
   public CompletableFuture<V> get(int id) {
      return this.plans.get(id);
   }

   /** Every plan asked so far. */
   public java.util.Collection<CompletableFuture<V>> all() {
      return this.plans.values();
   }

   /** The plans asked but not made yet. */
   public long left() {
      return this.plans.values().stream().filter(f -> !f.isDone()).count();
   }

   /**
    * Site `id`'s plan, queued behind those asked before it if not asked yet: `work` makes it and completes the future it
    * is given (with null where there is none), on one of the pool's threads.
    */
   public CompletableFuture<V> plan(int id, Consumer<CompletableFuture<V>> work) {
      CompletableFuture<V> f = this.plans.get(id);
      if (f != null) {
         return f;
      }

      CompletableFuture<V> fresh = new CompletableFuture<>();
      f = this.plans.putIfAbsent(id, fresh);
      if (f != null) {
         return f;
      }

      Runnable body = () -> {
         this.queued.remove(id);
         // (The world closing and no one waiting: dropped, made again if someone asks, 1m.1.)
         if (this.closing.get() && fresh.getNumberOfDependents() == 0 && !this.wanted.contains(id)) {
            this.skipped.add(fresh);
            this.plans.remove(id, fresh);
            fresh.complete(null);
            return;
         }

         try {
            work.accept(fresh);
         } catch (Throwable e) {
            fresh.complete(null);
            throw e;
         }
      };
      Job job = new Job(this.order.getAndIncrement(), body, new AtomicBoolean(), new AtomicBoolean());
      this.queued.put(id, job);
      try {
         this.pool.execute(job);
      } catch (RejectedExecutionException e) {
         this.queued.remove(id);
         fresh.complete(null);
      }

      return fresh;
   }

   /**
    * Site `id`'s plan, waited for: ahead of the queue if not begun (1m.2), asked again where it was dropped as the world
    * closed (1m.1). A wait of `slowSeconds` or more calls `onSlow` once for the site.
    */
   public V await(int id, Consumer<CompletableFuture<V>> work, long slowSeconds, Runnable onSlow) {
      while (true) {
         CompletableFuture<V> f = this.plan(id, work);
         if (!f.isDone()) {
            this.hurry(id);
         }

         V v = this.wait(id, f, slowSeconds, onSlow);
         if (!this.skipped.contains(f)) {
            return v;
         }

         this.wanted.add(id);
      }
   }

   /** Site `id`'s queued plan put in again ahead of every plan not hurried (once). */
   private void hurry(int id) {
      Job j = this.queued.get(id);
      if (j != null && !j.claimed.get() && j.hurried.compareAndSet(false, true) && !this.pool.isShutdown()) {
         try {
            this.pool.execute(new Job(this.hurry.getAndIncrement(), j.body, j.claimed, j.hurried));
         } catch (RejectedExecutionException e) {
            // (The pool shut meanwhile: shutdown lets every waiter go.)
         }
      }
   }

   private V wait(int id, CompletableFuture<V> f, long slowSeconds, Runnable onSlow) {
      try {
         return f.get(slowSeconds, TimeUnit.SECONDS);
      } catch (TimeoutException e) {
         if (onSlow != null && this.slow.add(id)) {
            onSlow.run();
         }

         return f.join();
      } catch (ExecutionException e) {
         return f.join();
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         return f.join();
      }
   }

   /** Whether a waiter is waiting on site `id`'s plan now. */
   public boolean waited(CompletableFuture<V> f) {
      return f.getNumberOfDependents() > 0;
   }

   /** The world closing (the server stopping, its chunks to be saved): plans no one waits for are dropped from now on. */
   public boolean close() {
      return !this.closing.getAndSet(true);
   }

   /** Whether the world is closing. */
   public boolean closing() {
      return this.closing.get();
   }

   /** Whether the pool is shut. */
   public boolean isShutdown() {
      return this.pool.isShutdown();
   }

   /** The world saved: the pool shut, every plan not made completed with null (its waiters let go). */
   public void shutdown() {
      this.closing.set(true);
      this.pool.shutdownNow();
      for (CompletableFuture<V> f : this.plans.values()) {
         f.complete(null);
      }
   }
}
