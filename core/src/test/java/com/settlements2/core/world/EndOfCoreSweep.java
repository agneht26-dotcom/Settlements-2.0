/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The end-of-Core fixes' sweep (docs/END-OF-CORE-FIXES.md, 2026-11-04): the old screenshot faults counted over many
 * plans, so each row is known to still happen or not. Not a guard: it prints numbers and the worst places.
 * {@code ./gradlew :core:castleBench --tests "*EndOfCoreSweep"}.
 * <ul>
 * <li>F1 a stair ramp beside a gate's opening: the ground beside the opening (not on its way), 2 to 6 out each side,
 * more than 2 off the gate's floor;</li>
 * <li>F2 a steep way through a gate: straight in and out, within 12 blocks, more than 6 off the floor;</li>
 * <li>F3 a wall's flight of stairs one lane wide at some step;</li>
 * <li>F5/F6 a wall piece's end joined to nothing (no tower, gate, span or other piece);</li>
 * <li>F8 a thin building: a footprint whose short side is under 5, or 3 times as long as wide and under 7;</li>
 * <li>F9 doubled field edges: 2 x 2 squares all fence, hedge or field wall;</li>
 * <li>F12 a door into something solid: ground or a full block before or behind its foot, or before its head.</li>
 * </ul>
 */
@Tag("bench")
class EndOfCoreSweep {
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   record Case(SyntheticTerrain.Kind kind, Tier tier, int seed) {
   }

   @Test
   void sweep() throws Exception {
      List<Case> cases = new ArrayList<>();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER,
         SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.HILLTOP, SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.LAKESIDE}) {
         for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (int seed = 1; seed <= 2; seed++) {
               cases.add(new Case(kind, tier, seed));
            }
         }
      }

      List<String> lines = new ForkJoinPool(14).submit(() -> cases.parallelStream().map(EndOfCoreSweep::one).toList()).get();
      Map<String, int[]> totals = new TreeMap<>();
      for (String l : lines) {
         System.out.println(l);
         for (String part : l.split("\\|")) {
            String[] kv = part.trim().split(" ", 3);
            if (kv.length >= 2 && kv[0].startsWith("F") && kv[1].contains("/")) {
               String[] nm = kv[1].split("/");
               int[] t = totals.computeIfAbsent(kv[0], k -> new int[2]);
               t[0] += Integer.parseInt(nm[0]);
               t[1] += Integer.parseInt(nm[1]);
            }
         }
      }

      StringBuilder sum = new StringBuilder("EndOfCoreSweep totals:");
      totals.forEach((k, v) -> sum.append(' ').append(k).append(' ').append(v[0]).append('/').append(v[1]));
      System.out.println(sum);
   }

   private static String one(Case c) {
      try {
         return c + " | " + check(c);
      } catch (RuntimeException e) {
         return c + " | ERROR " + e;
      }
   }

   private static String check(Case c) {
      SyntheticTerrain terrain = new SyntheticTerrain(c.kind, c.seed, 1000.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, c.tier, c.seed);
      CityPlan plan = settled.blocks();
      BuildPlan build = BuildPlan.of(plan, settled.land(), true);
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };

      Map<Long, Integer> ground = new HashMap<>();
      Map<Long, Byte> blocks = new HashMap<>(); // 1 solid full block, 2 anything else
      Set<Long> edges = new HashSet<>();
      List<ChunkWork.Block> doors = new ArrayList<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Column col : work.columns) {
               ground.put(col(col.x(), col.z()), col.y());
            }

            for (ChunkWork.Block k : work.blocks) {
               Material m = k.material();
               if (m == Material.DOOR_LOWER && k.facing() >= 0) {
                  doors.add(k);
               }

               if (m == Material.FIELD_FENCE || m == Material.FIELD_HEDGE || m == Material.FIELD_WALL) {
                  edges.add(col(k.x(), k.z()));
               }

               blocks.put(key(k.x(), k.y(), k.z()), solid(k) ? (byte)1 : (byte)2);
            }
         }
      }

      StringBuilder out = new StringBuilder();
      // F1, F2: the ground round each gate.
      int f1 = 0;
      int f2 = 0;
      StringBuilder f1w = new StringBuilder();
      StringBuilder f2w = new StringBuilder();
      for (WallLayout.Gate g : build.walls.gates) {
         double len = Math.hypot(g.dx(), g.dz());
         if (len < 1e-6) {
            continue;
         }
         double ux = g.dx() / len;
         double uz = g.dz() / len;
         double nx = -uz;
         double nz = ux;
         int side = 0;
         for (double t = -(g.half() + 3); t <= g.half() + 3; t += 1) {
            if (Math.abs(t) <= g.half() + 0.5) {
               continue;
            }
            for (int s : new int[]{1, -1}) {
               for (double d = 2; d <= 6; d += 1) {
                  int x = (int)Math.floor(g.x() + ux * t + nx * d * s);
                  int z = (int)Math.floor(g.z() + uz * t + nz * d * s);
                  side = Math.max(side, Math.abs(height(ground, real, x, z) - g.floor()));
               }
            }
         }
         int way = 0;
         for (int s : new int[]{1, -1}) {
            for (double d = 2; d <= 12; d += 1) {
               int x = (int)Math.floor(g.x() + nx * d * s);
               int z = (int)Math.floor(g.z() + nz * d * s);
               way = Math.max(way, Math.abs(height(ground, real, x, z) - g.floor()));
            }
         }
         if (side > 2) {
            f1++;
            if (f1w.length() < 160) {
               f1w.append(' ').append((int)g.x()).append(',').append(g.floor()).append(',').append((int)g.z()).append(" by ").append(side);
            }
         }
         if (way > 6) {
            f2++;
            if (f2w.length() < 160) {
               f2w.append(' ').append((int)g.x()).append(',').append(g.floor()).append(',').append((int)g.z()).append(" by ").append(way);
            }
         }
      }
      int gates = build.walls.gates.size();
      out.append("F1 ").append(f1).append('/').append(gates).append(f1w).append(" | ");
      out.append("F2 ").append(f2).append('/').append(gates).append(f2w).append(" | ");

      // F3: one-lane steps.
      int thin = 0;
      for (WallStairs.Flight f : build.walls.flights) {
         Map<Integer, Set<Integer>> lanes = new HashMap<>();
         for (int[] s : f.steps()) {
            lanes.computeIfAbsent(s[4], k -> new HashSet<>()).add(s[3]);
         }
         if (lanes.values().stream().anyMatch(l -> l.size() < 2)) {
            thin++;
         }
      }
      out.append("F3 ").append(thin).append('/').append(build.walls.flights.size()).append(" | ");

      // F5, F6: wall pieces' loose ends.
      List<double[]> ends = new ArrayList<>();
      for (WallLayout.Piece p : build.walls.pieces) {
         ends.add(new double[]{p.ax(), p.az()});
         ends.add(new double[]{p.bx(), p.bz()});
      }
      int loose = 0;
      StringBuilder loosew = new StringBuilder();
      for (double[] e : ends) {
         int touching = 0;
         for (double[] o : ends) {
            if (o != e && Math.hypot(o[0] - e[0], o[1] - e[1]) <= 1.5) {
               touching++;
            }
         }
         boolean held = touching > 0;
         for (WallLayout.Tower t : build.walls.towers) {
            held |= Math.hypot(t.x() - e[0], t.z() - e[1]) <= t.radius() + 1.5;
         }
         for (WallLayout.Gate g : build.walls.gates) {
            held |= Math.hypot(g.x() - e[0], g.z() - e[1]) <= g.half() + 2.5;
         }
         for (WallLayout.Span s : build.walls.spans) {
            held |= Math.hypot(s.ax() - e[0], s.az() - e[1]) <= 2.5 || Math.hypot(s.bx() - e[0], s.bz() - e[1]) <= 2.5;
         }
         if (!held) {
            loose++;
            if (loosew.length() < 200) {
               loosew.append(' ').append((int)e[0]).append(',').append((int)e[1]);
            }
         }
      }
      out.append("F5 ").append(loose).append('/').append(ends.size()).append(loosew).append(" | ");

      // F8: thin buildings.
      int thinPlots = 0;
      int plots = 0;
      Map<String, Integer> thinUses = new TreeMap<>();
      StringBuilder thinw = new StringBuilder();
      for (CityPlan.Plot p : plan.plots()) {
         List<double[]> o = p.footprint() != null && p.footprint().size() >= 3 ? p.footprint() : null;
         if (o == null) {
            continue;
         }
         plots++;
         double[] r = rect(o);
         if (r[0] < 5 || r[1] > 3 * r[0] && r[0] < 7) {
            thinPlots++;
            String what = p.landmark() != null ? p.landmark() : p.use();
            thinUses.merge(what, 1, Integer::sum);
            if (thinw.length() < 200) {
               double mx = o.stream().mapToDouble(v -> v[0]).average().orElse(0);
               double mz = o.stream().mapToDouble(v -> v[1]).average().orElse(0);
               thinw.append(' ').append(what).append('@').append((int)mx).append(',').append((int)mz)
                  .append(String.format(" %.1fx%.1f", r[0], r[1]));
            }
         }
      }
      out.append("F8 ").append(thinPlots).append('/').append(plots).append(' ').append(thinUses).append(thinw).append(" | ");

      // F9: doubled field edges.
      int squares = 0;
      StringBuilder sqw = new StringBuilder();
      for (long e : edges) {
         int x = (int)(e >> 32);
         int z = (int)e;
         if (edges.contains(col(x + 1, z)) && edges.contains(col(x, z + 1)) && edges.contains(col(x + 1, z + 1))) {
            squares++;
            if (sqw.length() < 120) {
               sqw.append(' ').append(x).append(',').append(z);
            }
         }
      }
      out.append("F9 ").append(squares).append('/').append(edges.size()).append(sqw).append(" | ");

      // F12: doors into something solid.
      int shut = 0;
      Map<String, Integer> why = new TreeMap<>();
      StringBuilder shutw = new StringBuilder();
      for (ChunkWork.Block d : doors) {
         int f = d.facing() & 3;
         String bad = null;
         for (int s : new int[]{1, -1}) {
            int x = d.x() + WAYS[f][0] * s;
            int z = d.z() + WAYS[f][1] * s;
            Byte foot = blocks.get(key(x, d.y(), z));
            Byte head = blocks.get(key(x, d.y() + 1, z));
            if (foot != null && foot == 1) {
               bad = s > 0 ? "block before" : "block behind";
            } else if (head != null && head == 1) {
               bad = s > 0 ? "block before head" : "block behind head";
            } else if (foot == null && height(ground, real, x, z) >= d.y()) {
               bad = s > 0 ? "ground before" : "ground behind";
            }
         }
         if (bad != null) {
            shut++;
            why.merge(bad, 1, Integer::sum);
            if (shutw.length() < 200) {
               shutw.append(' ').append(d.x()).append(',').append(d.y()).append(',').append(d.z()).append(" f").append(f);
            }
         }
      }
      out.append("F12 ").append(shut).append('/').append(doors.size()).append(' ').append(why).append(shutw);
      return out.toString();
   }

   /** A block that fills its whole cell and stops a walker. */
   private static boolean solid(ChunkWork.Block k) {
      if (k.shape() != Material.Shape.FULL) {
         return false;
      }
      String n = k.material().name();
      for (String open : new String[]{"AIR", "DOOR", "CARPET", "RUG", "TORCH", "LANTERN", "SIGN", "BANNER", "CROP", "FLOWER", "SNOW", "LADDER",
         "VINE", "WATER", "RAIL", "BUTTON", "PLATE", "CANDLE", "FRAME", "PAINTING", "BED", "CHAIN"}) {
         if (n.contains(open)) {
            return false;
         }
      }
      return true;
   }

   private static int height(Map<Long, Integer> ground, RealGround real, int x, int z) {
      Integer g = ground.get(col(x, z));
      return g != null ? g : real.ground(x, z);
   }

   /** The smallest rectangle round a polygon, by its edges' directions: {short side, long side}. */
   static double[] rect(List<double[]> poly) {
      double best = Double.MAX_VALUE;
      double[] r = {0, 0};
      int n = poly.size();
      for (int i = 0; i < n; i++) {
         double[] a = poly.get(i);
         double[] c = poly.get((i + 1) % n);
         double len = Math.hypot(c[0] - a[0], c[1] - a[1]);
         if (len < 1e-6) {
            continue;
         }
         double ux = (c[0] - a[0]) / len;
         double uz = (c[1] - a[1]) / len;
         double minU = Double.MAX_VALUE, maxU = -Double.MAX_VALUE, minV = Double.MAX_VALUE, maxV = -Double.MAX_VALUE;
         for (double[] v : poly) {
            double u = v[0] * ux + v[1] * uz;
            double w = -v[0] * uz + v[1] * ux;
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
            minV = Math.min(minV, w);
            maxV = Math.max(maxV, w);
         }
         double area = (maxU - minU) * (maxV - minV);
         if (area < best) {
            best = area;
            r = new double[]{Math.min(maxU - minU, maxV - minV), Math.max(maxU - minU, maxV - minV)};
         }
      }
      return r;
   }

   private static long key(int x, int y, int z) {
      return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF);
   }

   private static long col(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
