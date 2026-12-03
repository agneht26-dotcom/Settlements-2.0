/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.25 ("floating blocks near wall near water": stone-brick pieces of a wall hanging in the air over a
 * river) and 1g.30 ("wied wall generation, i think its trying to turn into bridge but failing to connect to the other
 * side": a town wall running out into a river and ending in it): the walls by water built as the game builds them, and
 * (a) their blocks with nothing under them (clumps of blocks joined to nothing standing on the ground), by material, with
 * where; (b) the wall pieces that end over water with no other piece going on from there. Towns, cities and capitals by
 * rivers, coasts and lakes, seeds 1 to 4; `core/build/wall-water.txt`.
 */
@Tag("probe") // (a probe of many cities on 12 threads: `castleProbe`, not the tests; it ran the tests' JVM out of memory)
class WallWaterProbe {
   @Test
   void wallsByWater() throws Exception {
      List<String> names = new ArrayList<>();
      List<Future<String>> lines = new ArrayList<>();
      ExecutorService pool = Executors.newFixedThreadPool(12);
      try {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.RIVER_BEND, SyntheticTerrain.Kind.COAST,
               SyntheticTerrain.Kind.LAKESIDE}) {
               for (int seed = 1; seed <= 4; seed++) {
                  int s = seed;
                  names.add(tier.id + " " + kind + " " + seed);
                  lines.add(pool.submit(() -> {
                     CastleWalls.prebuiltHere(true);
                     try {
                        SyntheticTerrain terrain = new SyntheticTerrain(kind, s, 1000.0);
                        var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, s);
                        // (Free TerraForged's rivers are read as rivers in the game (RealGround.river: the wall stays open over
                        // them); the land's rivers here likewise.)
                        RealGround base = CastleTemplateTest.real(terrain);
                        boolean rivers = kind == SyntheticTerrain.Kind.RIVER || kind == SyntheticTerrain.Kind.RIVER_BEND;
                        RealGround real = new RealGround() {
                           @Override
                           public int ground(int x, int z) {
                              return base.ground(x, z);
                           }

                           @Override
                           public boolean water(int x, int z) {
                              return base.water(x, z);
                           }

                           @Override
                           public boolean river(int x, int z) {
                              return rivers && base.water(x, z);
                           }
                        };
                        return check(BuildPlan.of(settled.blocks(), settled.land()), real);
                     } finally {
                        CastleWalls.prebuiltHere(false);
                     }
                  }));
               }
            }
         }

         StringBuilder report = new StringBuilder();
         int floating = 0;
         int wetEnds = 0;
         for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).get();
            report.append(names.get(i)).append(": ").append(line).append('\n');
            floating += line.startsWith("0 floating") ? 0 : 1;
            wetEnds += line.contains(", 0 ends in water") ? 0 : 1;
         }

         report.append(floating).append(" of ").append(lines.size()).append(" with floating wall blocks, ").append(wetEnds).append(" with wall ends in water\n");
         java.nio.file.Files.writeString(java.nio.file.Path.of("build", "wall-water.txt"), report);
         System.out.print(report);
         assertTrue(!lines.isEmpty());
      } finally {
         pool.shutdownNow();
      }
   }

   /**
    * As the game reads it: a river the planner did not see (it reads the land coarsely), twelve blocks wide and seven deep
    * across the town on x = 0, flat land; as a river (RealGround.river) or not. `core/build/wall-water-unseen.txt`.
    */
   @Test
   void wallsOverUnseenWater() throws Exception {
      List<String> names = new ArrayList<>();
      List<Future<String>> lines = new ArrayList<>();
      ExecutorService pool = Executors.newFixedThreadPool(12);
      try {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (boolean river : new boolean[]{true, false}) {
               for (int seed = 1; seed <= 4; seed++) {
                  int s = seed;
                  names.add(tier.id + (river ? " river " : " lake ") + seed);
                  lines.add(pool.submit(() -> {
                     CastleWalls.prebuiltHere(true);
                     try {
                        SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, s, 1000.0);
                        var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, s);
                        RealGround base = CastleTemplateTest.real(terrain);
                        RealGround real = new RealGround() {
                           @Override
                           public int ground(int x, int z) {
                              return base.ground(x, z) - (Math.abs(x) <= 6 ? 7 : 0);
                           }

                           @Override
                           public boolean water(int x, int z) {
                              return Math.abs(x) <= 6 || base.water(x, z);
                           }

                           @Override
                           public boolean river(int x, int z) {
                              return river && Math.abs(x) <= 6;
                           }
                        };
                        return check(BuildPlan.of(settled.blocks(), settled.land()), real);
                     } finally {
                        CastleWalls.prebuiltHere(false);
                     }
                  }));
               }
            }
         }

         StringBuilder report = new StringBuilder();
         int floating = 0;
         int wetEnds = 0;
         for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).get();
            report.append(names.get(i)).append(": ").append(line).append('\n');
            floating += line.startsWith("0 floating") ? 0 : 1;
            wetEnds += line.contains(", 0 ends in water") ? 0 : 1;
         }

         report.append(floating).append(" of ").append(lines.size()).append(" with floating wall blocks, ").append(wetEnds).append(" with wall ends in water\n");
         java.nio.file.Files.writeString(java.nio.file.Path.of("build", "wall-water-unseen.txt"), report);
         System.out.print(report);
         assertTrue(floating == 0, report.toString());
      } finally {
         pool.shutdownNow();
      }
   }

   static String check(BuildPlan build, RealGround real) {
      // (The chunks round the wall pieces within 8 blocks of water.)
      List<WallLayout.Piece> wet = new ArrayList<>();
      Set<Long> chunks = new HashSet<>();
      for (WallLayout.Piece p : build.walls.pieces) {
         double len = Math.hypot(p.bx() - p.ax(), p.bz() - p.az());
         boolean near = false;
         for (int k = 0; k <= Math.max(1, (int)len); k++) {
            double x = p.ax() + (p.bx() - p.ax()) * k / Math.max(1.0, len);
            double z = p.az() + (p.bz() - p.az()) * k / Math.max(1.0, len);
            for (int d = -8; d <= 8 && !near; d += 4) {
               near |= real.water((int)Math.floor(x + d), (int)Math.floor(z)) || real.water((int)Math.floor(x), (int)Math.floor(z + d));
            }

            if (near) {
               chunks.add(key(Math.floorDiv((int)Math.floor(x), 16), Math.floorDiv((int)Math.floor(z), 16)));
            }
         }

         if (near) {
            wet.add(p);
         }
      }

      // (b) Ends over water with no other piece's end or body within 2 blocks.
      int ends = 0;
      StringBuilder endAt = new StringBuilder();
      for (WallLayout.Piece p : wet) {
         for (double[] e : new double[][]{{p.ax(), p.az()}, {p.bx(), p.bz()}}) {
            if (!real.water((int)Math.floor(e[0]), (int)Math.floor(e[1]))) {
               continue;
            }

            boolean joined = false;
            for (WallLayout.Piece q : build.walls.pieces) {
               joined |= q != p && Shapes.segment(e[0], e[1], new double[]{q.ax(), q.az()}, new double[]{q.bx(), q.bz()}) < 2.0;
            }

            for (WallLayout.Tower t : build.walls.towers) {
               joined |= Math.hypot(t.x() - e[0], t.z() - e[1]) < t.radius() + 1.0;
            }

            if (!joined) {
               ends++;
               if (endAt.length() < 200) {
                  endAt.append(String.format(" %.0f,%.0f", e[0], e[1]));
               }
            }
         }
      }

      // (a) Floating blocks in those chunks, near a wall piece.
      Map<Long, Integer> blocks = new HashMap<>();
      Map<Long, Integer> ground = new HashMap<>();
      List<ChunkWork.Block> all = new ArrayList<>();
      for (long c : chunks) {
         ChunkWork work = build.chunk((int)(c >> 32), (int)c, real);
         for (ChunkWork.Column col : work.columns) {
            ground.put(key(col.x(), col.z()), col.y());
         }

         for (ChunkWork.Block b : work.blocks) {
            blocks.merge(key3(b.x(), b.y(), b.z()), 1, Integer::sum);
            all.add(b);
         }
      }

      Set<Long> blockSet = new HashSet<>(blocks.keySet());
      Map<Long, ChunkWork.Block> byKey = new HashMap<>();
      for (ChunkWork.Block b : all) {
         byKey.put(key3(b.x(), b.y(), b.z()), b);
      }

      // (Clumps of blocks joined face to face; a clump is grounded where one of its blocks stands on the ground, or at the
      // edge of the chunks read (it may go on there). The rest float.)
      Set<Long> seen = new HashSet<>();
      Map<String, Integer> byMaterial = new TreeMap<>();
      StringBuilder at = new StringBuilder();
      int floating = 0;
      int clumps = 0;
      for (ChunkWork.Block start : all) {
         long k0 = key3(start.x(), start.y(), start.z());
         if (!seen.add(k0)) {
            continue;
         }

         List<ChunkWork.Block> clump = new ArrayList<>();
         java.util.ArrayDeque<ChunkWork.Block> todo = new java.util.ArrayDeque<>(List.of(start));
         boolean grounded = false;
         while (!todo.isEmpty()) {
            ChunkWork.Block b = todo.pop();
            clump.add(b);
            Integer g = ground.get(key(b.x(), b.z()));
            grounded |= g == null || b.y() - 1 <= (g != null ? g : real.ground(b.x(), b.z()));
            // (At the edge of the chunks read: it may go on in the next.)
            for (int dx = -1; dx <= 1 && !grounded; dx++) {
               for (int dz = -1; dz <= 1 && !grounded; dz++) {
                  grounded |= !chunks.contains(key(Math.floorDiv(b.x() + dx, 16), Math.floorDiv(b.z() + dz, 16)));
               }
            }
            // (Joined at faces, edges or corners: a roof's stairs step diagonally.)
            for (int dx = -1; dx <= 1; dx++) {
               for (int dy = -1; dy <= 1; dy++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     long k = key3(b.x() + dx, b.y() + dy, b.z() + dz);
                     if (blockSet.contains(k) && seen.add(k)) {
                        todo.add(byKey.get(k));
                     }
                  }
               }
            }
         }

         if (grounded) {
            continue;
         }

         clumps++;
         floating += clump.size();
         for (ChunkWork.Block b : clump) {
            byMaterial.merge(b.material().name(), 1, Integer::sum);
         }

         if (at.length() < 900) {
            ChunkWork.Block b = clump.get(0);
            at.append(String.format(" [%d blocks at %d,%d,%d, %s, %s", clump.size(), b.x(), b.y(), b.z(), b.material().name() + "/" + b.shape(), real.water(b.x(), b.z()) ? "over water" : "dry"));
            for (WallLayout.Tower t : build.walls.towers) {
               if (Math.hypot(t.x() - b.x() - 0.5, t.z() - b.z() - 0.5) < t.radius() + 3.0) {
                  at.append(String.format(" tower r%.1f top %d at %.0f,%.0f", t.radius(), t.top(), t.x(), t.z()));
               }
            }

            for (WallLayout.Piece q : build.walls.pieces) {
               if (Shapes.segment(b.x() + 0.5, b.z() + 0.5, new double[]{q.ax(), q.az()}, new double[]{q.bx(), q.bz()}) < q.half() + 2.0) {
                  at.append(String.format(" piece %s top %d", q.kind(), q.top()));
               }
            }

            at.append(']');
         }
      }

      return floating + " floating blocks in " + clumps + " clumps " + byMaterial + at + "; " + wet.size() + " pieces by water, " + ends + " ends in water" + endAt;
   }

   private static long key(int x, int z) {
      return ((long)x << 32) | (z & 0xffffffffL);
   }

   private static long key3(int x, int y, int z) {
      return ((long)(x & 0x3ffffff) << 38) | ((long)(z & 0x3ffffff) << 12) | (y & 0xfff);
   }
}
