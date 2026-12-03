/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Stairs where a way meets a terrace bank (the user's screenshot "needs a propper ramp wen the eleveation changes",
 * 2026-11-06, and their picks of 2026-11-19, docs/picks/terrace-stairs-2026-11-19.json): every way's surface (streets,
 * lanes, paths, door paths, castle ways) built in the test towns, and each place where it runs into ground two or more
 * blocks higher counted, by the step's height, the way's surface and what the bank is.
 */
class TerraceStairsTest {
   private static final Set<Material> WAYS = Set.of(Material.DIRT_PATH, Material.GRAVEL, Material.COBBLE, Material.PAVING);
   private static final Set<Material> BUILT = Set.of(Material.FOUNDATION, Material.FOUNDATION_LANDMARK, Material.MARKER, Material.MARKER_LANDMARK,
      Material.MARKER_SHED, Material.WALL, Material.WALL_DARK, Material.WALL_MOSSY);

   // (A measurement, 9 minutes: run on request only, with S2_TERRACE_COUNT=1 in the environment.)
   @Test
   @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "S2_TERRACE_COUNT", matches = "1")
   void waysIntoBanks() {
      Map<String, Integer> n = new TreeMap<>();
      StringBuilder where = new StringBuilder();
      CastleWalls.prebuiltHere(true);
      try {
         for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER}) {
               for (int seed = 1; seed <= 2; seed++) {
                  SyntheticTerrain land = new SyntheticTerrain(kind, seed, 1200.0);
                  var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
                  BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
                  RealGround real = new RealGround() {
                     public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
                     public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
                  };
                  Map<Long, ChunkWork.Column> cols = new HashMap<>();
                  Map<Long, Material> stairs = new HashMap<>();
                  java.util.List<ChunkWork.Block> all = new java.util.ArrayList<>();
                  int[] b = build.bounds();
                  for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
                     for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                        ChunkWork work = build.chunk(cx, cz, real);
                        for (ChunkWork.Column c : work.columns) {
                           cols.put(key(c.x(), c.z()), c);
                        }

                        all.addAll(work.blocks);
                        for (ChunkWork.Block k : work.blocks) {
                           if (k.shape() == Material.Shape.STAIRS || k.shape() == Material.Shape.SLAB) {
                              stairs.put(key(k.x(), k.z()), k.material());
                           }
                        }
                     }
                  }

                  String town = tier.id + "-" + kind.name().toLowerCase() + "-" + seed;
                  // (Not by the town walls and their gates: a gatehouse's own steps and ramps are not terrace banks.)
                  java.util.Set<Long> nearWall = new java.util.HashSet<>();
                  for (ChunkWork.Block k : all) {
                     String m = k.material().name();
                     if (m.startsWith("WALL") || m.startsWith("GATE") || m.equals("PORTCULLIS") || m.equals("WALKWAY") || m.equals("PALISADE")) {
                        for (int dx = -WALL_GAP; dx <= WALL_GAP; dx++) {
                           for (int dz = -WALL_GAP; dz <= WALL_GAP; dz++) {
                              nearWall.add(key(k.x() + dx, k.z() + dz));
                           }
                        }
                     }
                  }

                  int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                  for (ChunkWork.Column w : cols.values()) {
                     // (Not a river's bed under a bridge, nor a quay's foot: the way's own ground above the sea.)
                     if (!WAYS.contains(w.top()) || w.y() < land.seaLevel() || nearWall.contains(key(w.x(), w.z()))) {
                        continue;
                     }

                     for (int[] d : dirs) {
                        ChunkWork.Column next = cols.get(key(w.x() + d[0], w.z() + d[1]));
                        if (next == null || next.y() - w.y() < 2 || BUILT.contains(next.top())) {
                           continue;
                        }

                        // Inside a way: the next block of the same way two or more up with no step on this one, or three or more.
                        boolean stepHere = stairs.containsKey(key(w.x(), w.z()));
                        int rise = next.y() - w.y();
                        if (WAYS.contains(next.top())) {
                           if (rise >= 3 || !stepHere) {
                              count(n, where, "inside a way", town, w, next, rise);
                              if (rise >= 3) {
                                 dump("inside-" + town, w, cols, all);
                              }
                           }

                           continue;
                        }

                        // A bank between ways: the way below runs on toward it (the block behind is way) and a way goes on
                        // up beyond it within 10 blocks, the bank's ground between.
                        ChunkWork.Column back = cols.get(key(w.x() - d[0], w.z() - d[1]));
                        if (back == null || !WAYS.contains(back.top())) {
                           continue;
                        }

                        ChunkWork.Column beyond = null;
                        for (int k = 2; k <= 10; k++) {
                           ChunkWork.Column c = cols.get(key(w.x() + d[0] * k, w.z() + d[1] * k));
                           if (c == null || BUILT.contains(c.top())) {
                              break;
                           }

                           if (WAYS.contains(c.top())) {
                              beyond = c;
                              break;
                           }
                        }

                        String what = beyond != null && beyond.y() - w.y() >= 2 ? "bank between ways" : "way ends at a bank";
                        count(n, where, what, town, w, next, rise);
                        if (rise >= 3) {
                           dump((what.startsWith("bank") ? "bank-" : "end-") + town + "-" + next.top(), w, cols, all);
                        }
                     }
                  }
               }
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      System.out.println("TerraceStairsTest: " + n);
      System.out.println("TerraceStairsTest where: " + where);
   }

   private static void count(Map<String, Integer> n, StringBuilder where, String what, String town, ChunkWork.Column w, ChunkWork.Column next, int rise) {
      String step = rise == 2 ? "2" : rise <= 4 ? "3-4" : "5+";
      n.merge(what + " " + step, 1, Integer::sum);
      n.merge(what + " " + step + " " + w.top() + "->" + next.top(), 1, Integer::sum);
      n.merge(what + " in " + town, 1, Integer::sum);
      if (!what.startsWith("way ends") && where.length() < 2500) {
         where.append(what).append(' ').append(town).append(' ').append(w.x()).append(' ').append(w.y()).append(' ').append(w.z()).append(' ')
            .append(w.top()).append("->").append(next.top()).append(" +").append(rise).append("; ");
      }
   }

   private static final int WALL_GAP = 8;

   private static final Set<String> DUMPED = java.util.concurrent.ConcurrentHashMap.newKeySet();

   /** A window of 32 x 32 round a sample, its columns and blocks, for tools/claude/terrace_sample.py to render. */
   private static void dump(String name, ChunkWork.Column w, Map<Long, ChunkWork.Column> cols, java.util.List<ChunkWork.Block> all) {
      if (!DUMPED.add(name)) {
         return;
      }

      StringBuilder b = new StringBuilder("# sample " + w.x() + " " + w.y() + " " + w.z() + "\n");
      for (ChunkWork.Column c : cols.values()) {
         if (Math.abs(c.x() - w.x()) <= 16 && Math.abs(c.z() - w.z()) <= 16) {
            b.append("C ").append(c.x()).append(' ').append(c.y()).append(' ').append(c.z()).append(' ').append(c.top()).append('\n');
         }
      }

      for (ChunkWork.Block k : all) {
         if (Math.abs(k.x() - w.x()) <= 16 && Math.abs(k.z() - w.z()) <= 16) {
            b.append("B ").append(k.x()).append(' ').append(k.y()).append(' ').append(k.z()).append(' ').append(k.material()).append(' ').append(k.shape())
               .append(' ').append(k.facing()).append('\n');
         }
      }

      try {
         java.nio.file.Files.createDirectories(java.nio.file.Path.of("build", "terrace-samples"));
         java.nio.file.Files.writeString(java.nio.file.Path.of("build", "terrace-samples", name + ".txt"), b.toString());
      } catch (java.io.IOException e) {
         throw new RuntimeException(e);
      }
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
