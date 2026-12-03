/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.io.IOException;
import java.lang.ref.SoftReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * The tests' plan cache (the user, 2026-11-09: "can we lower it further?", the build's 24 minutes of tests): the test run
 * (`-Ds2.planCache=true`, core/build.gradle's `test` only, never the game) plans each settlement once and hands the same
 * plan to every test class that plans it again (the same synthetic land, site, tier and seed: 175 plans in the tests,
 * many the same town), and the same for the block plan and the build plan made from it. Plans are read by many threads
 * at once in the game too (its chunk builders share one BuildPlan), so sharing them is safe; the switches the tests turn
 * (CastleWalls.prebuilt(), GroundPlan.TERRACES) are in the key, and a thread with one of the planners' test hooks set
 * (CastleWalls.hooked()) gets its own plan. Held softly: the JVM drops them when it needs the room.
 */
public final class PlanCache {
   public static final boolean ON = Boolean.getBoolean("s2.planCache");
   private static final Map<Object, CompletableFuture<SoftReference<Object>>> MAP = new ConcurrentHashMap<>();
   /**
    * The objects the cache made (so a plan made from one can be cached in turn), held weakly: held strongly, as until
    * 2026-11-18, they kept every plan the soft references above should let go, and the test run of core1118a (435 tests)
    * ran out of its 12 GB.
    */
   private static final Set<Weak> MADE = ConcurrentHashMap.newKeySet();
   private static final java.lang.ref.ReferenceQueue<Object> GONE = new java.lang.ref.ReferenceQueue<>();
   private static final Map<String, AtomicLong[]> COUNTS = new ConcurrentHashMap<>();

   static {
      if (ON) {
         Runtime.getRuntime().addShutdownHook(new Thread(PlanCache::report));
      }
   }

   private PlanCache() {
   }

   /**
    * A test's word that this thread makes its own plans (none from the cache, none put in it): a test that builds one plan
    * twice to compare them (DoorPathTest's chunks one way round, then the other) needs two, not the same one twice, whose
    * caches other test classes may have filled meanwhile.
    */
   public static final ThreadLocal<Boolean> OWN = ThreadLocal.withInitial(() -> false);

   /** A key from `parts` and this thread's switches, or null where nothing is cached (off, or a test hook set). */
   public static List<Object> key(Object... parts) {
      if (!ON || OWN.get() || CastleWalls.hooked() || offDefault()) {
         return null;
      }

      List<Object> k = new ArrayList<>(Arrays.asList(parts));
      k.add(CastleWalls.prebuilt());
      k.add(CastleWalls.castles());
      k.add(GroundPlan.TERRACES.get());
      k.add(com.settlements2.core.watabou.wards.Ward.ROAD_KEEP_ON.get());
      return k;
   }

   /**
    * Whether one of the planners' other test switches is off its game setting on this thread (gate roads off, pens off the
    * hubs, smooth walls, gate passages not kept, castle terraces off, caves' mouths not kept, LIST-40 1n.6): such a plan
    * is not the game's, and is not shared.
    */
   private static boolean offDefault() {
      return GateRoads.OFF.get() || com.settlements2.core.city.fabric.Countryside.HUBLESS_PENS.get() || !WallLayout.RUGGED_ON.get()
         || !BuildPlan.GATE_KEPT.get() || !ChunkLayout.CASTLE_TERRACES.get() || !BuildPlan.TO_TIP.get() || !BuildPlan.WALLS_KEPT.get()
         || !com.settlements2.core.road.PlanCost.WALL_KEEP_ON.get()
         || !com.settlements2.core.city.fabric.Countryside.MILL_MIDDLE.get()
         || ChunkLayout.OLD_STALL_PADS.get()
         || ChunkLayout.NO_DREDGE.get()
         || !OutsideLinks.GATES.get()
         || !GateLanes.SMOOTH.get()
         || !BuildPlan.PATH_CLEAR.get()
         || !Atlas.COAST.get()
         || !Atlas.RIVER_MEETS.get()
         || !Caves.ON.get()
         || !GroundPlan.SHORE_RING.get()
         || !GroundPlan.FOLLOW_LAND.get()
         || !GroundPlan.STREET_ENVELOPE.get()
         || !com.settlements2.core.city.fabric.Countryside.ROAD_SITES.get()
         || !com.settlements2.core.road.RoadMerge.SHARE_BRIDGES.get()
         || !com.settlements2.core.road.RoadPlan.ROUGH_ON.get()
         || !com.settlements2.core.road.Route.SPLIT_ON.get();
   }

   /**
    * An object standing for `o` itself in a key (the same object, not an equal one), held weakly. (2026-11-24: held
    * strongly, a key kept its plan and land, a settlement's whole SiteAnalysis among them, after the plan made from them
    * was dropped for room: the run of core1124a, in the user's 4 GB of 2026-11-23, spent 95% of its time collecting.)
    */
   public static Object id(Object o) {
      return new Id(o);
   }

   private static final class Id extends java.lang.ref.WeakReference<Object> {
      private final int hash;

      Id(Object o) {
         super(o);
         this.hash = System.identityHashCode(o);
      }

      @Override
      public boolean equals(Object other) {
         if (this == other) {
            return true;
         }

         Object o = this.get();
         return other instanceof Id i && o != null && o == i.get();
      }

      @Override
      public int hashCode() {
         return this.hash;
      }
   }

   private static final java.util.concurrent.atomic.AtomicInteger CALLS = new java.util.concurrent.atomic.AtomicInteger();

   /** Drops the entries whose plan was let go, or whose key's object (id) is gone: none could be asked for again. */
   private static void sweep() {
      for (Map.Entry<Object, CompletableFuture<SoftReference<Object>>> e : MAP.entrySet()) {
         CompletableFuture<SoftReference<Object>> f = e.getValue();
         SoftReference<Object> v = f.getNow(null);
         boolean dead = v != null && v.get() == null;
         if (!dead && e.getKey() instanceof List<?> k) {
            for (Object part : k) {
               dead |= part instanceof Id i && i.get() == null;
            }
         }

         if (dead) {
            MAP.remove(e.getKey(), f);
         }
      }
   }

   /** Marks `o` as the cache's (a part of a cached plan that plans are made from in turn: a settlement's land). */
   public static void mark(Object o) {
      if (ON && o != null) {
         add(o);
      }
   }

   /** Whether the cache made `o`. */
   public static boolean made(Object o) {
      return ON && o != null && MADE.contains(new Weak(o, null));
   }

   /** The value for `key` (null: made at once, not cached), made once by `make` (others asking meanwhile wait for it). */
   @SuppressWarnings("unchecked")
   public static <T> T get(String kind, List<Object> key, Supplier<T> make) {
      if (key == null) {
         return make.get();
      }

      AtomicLong[] n = COUNTS.computeIfAbsent(kind, k -> new AtomicLong[]{new AtomicLong(), new AtomicLong(), new AtomicLong()});
      if ((CALLS.incrementAndGet() & 31) == 0) {
         sweep();
      }

      while (true) {
         CompletableFuture<SoftReference<Object>> mine = new CompletableFuture<>();
         CompletableFuture<SoftReference<Object>> f = MAP.putIfAbsent(key, mine);
         if (f != null) {
            Object v = f.join().get();
            if (v != null) {
               n[0].incrementAndGet();
               return (T)v;
            }

            // (Dropped for room: made again.)
            MAP.remove(key, f);
            continue;
         }

         long t0 = System.nanoTime();
         try {
            T v = make.get();
            add(v);
            mine.complete(new SoftReference<>(v));
            n[1].incrementAndGet();
            n[2].addAndGet(System.nanoTime() - t0);
            return v;
         } catch (RuntimeException | Error e) {
            MAP.remove(key, mine);
            mine.complete(new SoftReference<>(null));
            throw e;
         }
      }
   }

   private static void add(Object o) {
      for (java.lang.ref.Reference<?> r; (r = GONE.poll()) != null; ) {
         MADE.remove(r);
      }

      MADE.add(new Weak(o, GONE));
   }

   /** An object held weakly, the same object (not an equal one) being the same key. */
   private static final class Weak extends java.lang.ref.WeakReference<Object> {
      private final int hash;

      Weak(Object o, java.lang.ref.ReferenceQueue<Object> queue) {
         super(o, queue);
         this.hash = System.identityHashCode(o);
      }

      @Override
      public int hashCode() {
         return this.hash;
      }

      @Override
      public boolean equals(Object other) {
         if (this == other) {
            return true;
         }

         Object o = this.get();
         return other instanceof Weak w && o != null && o == w.get();
      }
   }

   /** The counts, into build/claude/plan-cache.txt (core's build folder) at the end of the run. */
   private static void report() {
      StringBuilder sb = new StringBuilder("PlanCache: kind, plans shared, plans made, seconds making them\n");
      for (Map.Entry<String, AtomicLong[]> e : new TreeMap<>(COUNTS).entrySet()) {
         AtomicLong[] n = e.getValue();
         sb.append(e.getKey()).append(' ').append(n[0].get()).append(' ').append(n[1].get()).append(' ').append(n[2].get() / 1_000_000_000L).append('\n');
      }

      try {
         Path p = Path.of("build", "claude", "plan-cache.txt");
         Files.createDirectories(p.getParent());
         Files.writeString(p, sb.toString(), StandardCharsets.UTF_8);
      } catch (IOException e) {
         System.err.println(sb);
      }
   }
}
