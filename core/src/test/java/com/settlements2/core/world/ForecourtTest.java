/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The castles' forecourt gardens in the world (the user's 30th list, 1b.7, `Forecourt`): a capital with a moat, whose
 * castle's lot reached into the moat's band and so was all laid bare (a moat lot), and a market town whose wall goes
 * round the castle's land (1b.6). Each has garden trees and lamps round its castle and a gravel ring round each of its
 * fountains, all on the ground (neither floating nor buried) and clear of the walls, and no garden tree stands on water.
 */
class ForecourtTest {
   @Test
   void links() {
      // (The garden path from the way's top to the nearest street, 1f.22: printed for the towns with the longest ways.)
      CastleWalls.prebuiltHere(true);
      int links = 0;
      try {
         for (String at : new String[]{"market_town-hills-1", "market_town-hills-2", "market_town-mountain_valley-2", "market_town-coast-1",
            "town-plains-3", "market_town-plains-2"}) {
            String[] p = at.split("-");
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(p[1].toUpperCase()), Integer.parseInt(p[2]), 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(p[0]), Integer.parseInt(p[2]));
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            for (Castles c : build.castles()) {
               List<double[]> outer = null;
               for (CityPlan.Wall w : build.plan.walls()) {
                  if ("outer".equals(w.kind())) {
                     outer = w.line();
                  }
               }

               Forecourt court = Forecourt.of(c, build.plan, build.ground, build.walls, outer, build.style.climate());
               links += court.link != null ? 1 : 0;
               System.out.println("ForecourtTest link " + at + ": " + (court.link == null ? "none" : (int)court.link[0][0] + " " + (int)court.link[0][1] + " -> "
                  + (int)court.link[1][0] + " " + (int)court.link[1][1]) + ", ways " + build.ground.ways().size());
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      System.out.println("ForecourtTest links " + links);
   }

   @Test
   void forecourts() {
      CastleWalls.prebuiltHere(true);
      try {
         for (String at : new String[]{"capital-plains-2", "market_town-plains-2"}) {
            String[] p = at.split("-");
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(p[1].toUpperCase()), Integer.parseInt(p[2]), 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(p[0]), Integer.parseInt(p[2]));
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            assertTrue(!build.castles().isEmpty(), at + ": a castle");
            Castles c = build.castles().get(0);
            RealGround real = CastleTemplateTest.real(terrain);
            List<double[]> outer = null;
            for (CityPlan.Wall w : build.plan.walls()) {
               if ("outer".equals(w.kind())) {
                  outer = w.line();
               }
            }

            Forecourt court = Forecourt.of(c, build.plan, build.ground, build.walls, outer, build.style.climate());
            assertTrue(!court.fountains.isEmpty(), at + ": a fountain in the forecourt");
            // (The castle and its way's foot, up to GroundPlan.APPROACH_MAX out, and some; and the fountains by the foot,
            // which since 1d.7 can lie to APPROACH_FAR out.)
            double[] box = Shapes.box(c.line);
            for (double[] f : court.fountains) {
               box = new double[]{Math.min(box[0], f[0] - 8.0), Math.min(box[1], f[1] - 8.0), Math.max(box[2], f[0] + 8.0), Math.max(box[3], f[1] + 8.0)};
            }
            System.out.println("ForecourtTest " + at + ": fountains " + court.fountains.stream().map(f -> (int)f[0] + " " + (int)f[1]).toList()
               + ", castle box " + java.util.Arrays.toString(Shapes.box(c.line)));
            Map<String, Integer> n = new HashMap<>();
            for (int cx = Math.floorDiv((int)box[0] - 80, 16); cx <= Math.floorDiv((int)box[2] + 80, 16); cx++) {
               for (int cz = Math.floorDiv((int)box[1] - 80, 16); cz <= Math.floorDiv((int)box[3] + 80, 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  Map<Long, Material> tops = new HashMap<>();
                  Map<Long, Integer> levels = new HashMap<>();
                  Map<Long, Integer> lowest = new HashMap<>();
                  for (ChunkWork.Column k : work.columns) {
                     tops.put(((long)k.x() << 32) ^ (k.z() & 0xffffffffL), k.top());
                     levels.put(((long)k.x() << 32) ^ (k.z() & 0xffffffffL), k.y());
                     for (double[] f : court.fountains) {
                        if (k.top() == Material.GRAVEL && Math.hypot(k.x() + 0.5 - f[0], k.z() + 0.5 - f[1]) < 5.5) {
                           n.merge("ring", 1, Integer::sum);
                        }
                     }
                  }

                  // (Its trees Minecraft's own since 2026-11-19, grown by the game: their trunks' feet, kept in from the
                  // chunk's sides, and the palms' trunks still built.)
                  for (ChunkWork.Tree t : work.trees) {
                     if (t.kind() == null || Shapes.inside(c.line, t.x() + 0.5, t.z() + 0.5)) {
                        continue;
                     }

                     long key = ((long)t.x() << 32) ^ (t.z() & 0xffffffffL);
                     n.merge("trunks", 5, Integer::sum);
                     n.merge(ChunkWork.treeIn(t.x()) == t.x() && ChunkWork.treeIn(t.z()) == t.z() ? "trees in their chunk" : "trees by its side", 1, Integer::sum);
                     if (tops.get(key) == Material.WATER) {
                        n.merge("on water", 1, Integer::sum);
                     }

                     if (court.land(t.x() + 0.5, t.z() + 0.5)) {
                        lowest.merge(key, t.y(), Math::min);
                     }
                  }

                  for (ChunkWork.Block k : work.blocks) {
                     if (Shapes.inside(c.line, k.x() + 0.5, k.z() + 0.5)) {
                        continue;
                     }

                     if (k.material() == Material.GARDEN_LOG) {
                        n.merge("trunks", 1, Integer::sum);
                        if (tops.get(((long)k.x() << 32) ^ (k.z() & 0xffffffffL)) == Material.WATER) {
                           n.merge("on water", 1, Integer::sum);
                        }
                     }

                     n.merge(k.material() == Material.LAMP_FOOT ? "lamps" : "other", 1, Integer::sum);
                     // (The forecourt's hedges, lamps and trunks: their lowest block on each column of its land.)
                     boolean planted = k.material() == Material.BUSH || k.material() == Material.LAMP_FOOT || k.material() == Material.GARDEN_LOG;
                     if (planted && court.land(k.x() + 0.5, k.z() + 0.5)) {
                        lowest.merge(((long)k.x() << 32) ^ (k.z() & 0xffffffffL), k.y(), Math::min);
                     }
                  }

                  // (Each standing on its column's ground, neither floating nor buried.)
                  for (Map.Entry<Long, Integer> e : lowest.entrySet()) {
                     Integer y = levels.get(e.getKey());
                     n.merge(y == null ? "no ground" : e.getValue() == y + 1 ? "standing" : "off the ground", 1, Integer::sum);
                  }
               }
            }

            // (The fountains and benches kept clear of the walls: the town's wall wraps round the castle's land past the
            // way's foot, 1b.6.)
            double rim = (court.hot ? Garden.POOL_R : Garden.BASIN_R) + 1.0 + Forecourt.RING;
            for (WallLayout.Piece pc : build.walls.pieces) {
               double[] a = {pc.ax(), pc.az()};
               double[] b = {pc.bx(), pc.bz()};
               for (double[] f : court.fountains) {
                  n.merge(Shapes.segment(f[0], f[1], a, b) < pc.half() + rim + Forecourt.WALL_CLEAR - 0.5 ? "fountain by a wall" : "fountain clear", 1, Integer::sum);
               }

               for (int[] k : court.benches) {
                  n.merge(Shapes.segment(k[0] + 0.5, k[1] + 0.5, a, b) < pc.half() + Forecourt.WALL_CLEAR - 0.5 ? "bench by a wall" : "bench clear", 1, Integer::sum);
               }
            }

            // (The hedges joined side to side, none touching another corner to corner only: the user's 31st list, 1c.9, "the
            // castle entrance hedes should connect propperly". A lamp in a hedge counts as hedge.)
            Map<Long, Integer> role = new HashMap<>();
            java.util.function.BiPredicate<Integer, Integer> hedge = (x, z) -> {
               int r = role.computeIfAbsent(((long)x << 32) ^ (z & 0xffffffffL), q -> court.role(x, z));
               return r == Garden.HEDGE || r == Garden.LAMP;
            };
            for (int x = (int)box[0] - 80; x <= (int)box[2] + 80; x++) {
               for (int z = (int)box[1] - 80; z <= (int)box[3] + 80; z++) {
                  if (!hedge.test(x, z)) {
                     continue;
                  }

                  n.merge("hedge", 1, Integer::sum);
                  for (int dx = -1; dx <= 1; dx += 2) {
                     if (hedge.test(x + dx, z + 1) && !hedge.test(x + dx, z) && !hedge.test(x, z + 1)) {
                        n.merge("hedge corner to corner", 1, Integer::sum);
                        if (n.get("hedge corner to corner") <= 5) {
                           System.out.println("ForecourtTest " + at + ": hedge corner to corner at " + x + " " + z + " / " + (x + dx) + " " + (z + 1));
                        }
                     }
                  }
               }
            }

            System.out.println("ForecourtTest " + at + ": " + n);
            assertTrue(n.getOrDefault("hedge corner to corner", 0) == 0, at + ": hedges joined side to side, " + n);
            assertTrue(n.getOrDefault("trunks", 0) >= 20, at + ": garden trees round the castle, " + n);
            assertTrue(n.getOrDefault("lamps", 0) >= 2, at + ": the avenue's lamps, " + n);
            assertTrue(n.getOrDefault("ring", 0) >= 20 * court.fountains.size(), at + ": the fountains' gravel rings, " + n);
            assertTrue(n.getOrDefault("on water", 0) == 0, at + ": garden trees on water, " + n);
            assertTrue(n.getOrDefault("trees by its side", 0) == 0, at + ": garden trees kept in from their chunk's sides, " + n);
            assertTrue(n.getOrDefault("standing", 0) > 0 && n.getOrDefault("off the ground", 0) == 0, at + ": hedges, lamps and trees on the ground, " + n);
            assertTrue(n.getOrDefault("fountain by a wall", 0) == 0 && n.getOrDefault("bench by a wall", 0) == 0, at + ": fountains and benches clear of the walls, " + n);
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }
}
