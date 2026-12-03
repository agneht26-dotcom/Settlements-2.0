/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.terrain.TerrainSource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** M4: the atlas, and settlements laid out block by block (the test ladder, M4-14: flat, plains, rugged; three sizes). */
class WorldTest {
   /** Flat land at y 70, no water. */
   private static final TerrainSource FLAT = new TerrainSource() {
      @Override
      public double height(double x, double z) {
         return 70.0;
      }

      @Override
      public int seaLevel() {
         return 63;
      }

      @Override
      public double waterSurface(double x, double z) {
         return Double.NaN;
      }
   };

   private static RealGround real(TerrainSource t) {
      return new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.floor(t.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return t.water(x + 0.5, z + 0.5);
         }
      };
   }

   @Test
   void theAtlasSpreadsSitesOverDryLand() {
      SyntheticWorld world = new SyntheticWorld(11);
      Atlas.Options o = new Atlas.Options();
      o.half = 2500.0;
      // (Twice the density since the kingdoms' rates, 1h.3, 2026-11-26: the small settlements half as many for the area, 7
      // hamlets wanted here; at 2 as many as before, so the spacing is still checked on a crowded map.)
      o.density = 2.0;
      Atlas atlas = Atlas.plan(world, 11, o);
      Map<Tier, Integer> count = new HashMap<>();
      for (Atlas.Site s : atlas.sites) {
         count.merge(s.tier(), 1, Integer::sum);
         assertFalse(world.water(s.x(), s.z()), s + " is in water");
         for (Atlas.Site t : atlas.sites) {
            if (t != s) {
               // (An outpost may stand nearer a neighbour of another kind: Atlas.closer, its reach times 0.8.)
               double sr = s.reach() * (s.tier() == t.tier() ? 1.0 : Atlas.closer(s.tier()));
               double tr = t.reach() * (s.tier() == t.tier() ? 1.0 : Atlas.closer(t.tier()));
               assertTrue(Math.hypot(s.x() - t.x(), s.z() - t.z()) >= Atlas.apart(s.tier(), sr, t.tier(), tr) - 1e-6, s + " and " + t + " are too close");
            }
         }
      }

      assertEquals(1, count.getOrDefault(Tier.CAPITAL, 0), count.toString());
      // (Hamlets 8 or more since 1m.69's wider spacing, the user's pick "Looser cap (75%)" of 2026-11-21: 9 on this map.)
      assertTrue(count.getOrDefault(Tier.VILLAGE, 0) >= 5 && count.getOrDefault(Tier.HAMLET, 0) >= 8, count.toString());
      // (5 since LIST-40 1n.14 keeps the settlements 16 blocks back from the sea, the user's "All of it, 16 back": a town
      // and 4 market towns on this map, 6 with Atlas.COAST off.)
      assertTrue(count.getOrDefault(Tier.TOWN, 0) + count.getOrDefault(Tier.MARKET_TOWN, 0) >= 5, count.toString());
      Atlas.Site capital = atlas.sites.get(0);
      assertTrue(Math.hypot(capital.x(), capital.z()) < o.half * 0.6, "the capital is near the middle: " + capital);
      // A chunk lists the sites whose territory reaches it: a site's own middle lists it alone.
      for (Atlas.Site s : atlas.sites) {
         List<Atlas.Site> here = atlas.forChunk(Math.floorDiv((int)Math.floor(s.x()), 16), Math.floorDiv((int)Math.floor(s.z()), 16));
         assertEquals(List.of(s), here, "the chunk at " + s);
      }
   }

   /**
    * Plans stay in their territory (the atlas only consults a plan within its reach, and neighbours share the land
    * between them): the walls well inside, and the cut costs fields, not houses.
    */
   @Test
   void plansStayInTheirTerritory() {
      SyntheticWorld world = new SyntheticWorld(11);
      Atlas.Options o = new Atlas.Options();
      o.half = 2500.0;
      Atlas atlas = Atlas.plan(world, 11, o);
      int checked = 0;
      for (Atlas.Site site : atlas.sites) {
         if (!site.tier().walled() || checked++ >= 4) {
            continue;
         }

         var settlement = SettlementPlanner.builtIn().plan(world, site.x(), site.z(), site.tier(), site.seed());
         var territory = atlas.territory(site);
         CityPlan full = settlement.city().blocks();
         CityPlan plan = settlement.blocks(territory);
         assertTrue(Math.hypot(plan.centreX() - site.x(), plan.centreZ() - site.z()) <= site.tier().maxMove() + 1e-6, site + " moved too far");
         for (CityPlan.Wall w : plan.walls()) {
            for (double[] v : w.line()) {
               assertTrue(territory.owns(v[0], v[1], CityPlan.CLIP_MARGIN), site + ": its " + w.kind() + " wall leaves its territory");
            }
         }

         int houses = 0;
         int all = 0;
         // (Not the hamlets' and the country roads' houses: since 1a.9, 2026-11-10, a work landmark at the territory's
         // edge has its hamlet round it, and the cut takes the two together, as it takes the fields; 40 of 1035 then.)
         for (CityPlan.Plot p : plan.plots()) {
            houses += p.footprint() != null && !country(p) ? 1 : 0;
         }

         for (CityPlan.Plot p : full.plots()) {
            all += p.footprint() != null && !country(p) ? 1 : 0;
         }

         assertTrue(houses >= all * 0.97, site + ": the cut took " + (all - houses) + " of " + all + " buildings");
         int[] b = BuildPlan.of(plan, settlement.land()).bounds();
         for (int[] corner : new int[][]{{b[0], b[1]}, {b[2], b[1]}, {b[0], b[3]}, {b[2], b[3]}}) {
            // The ground plan's box may cross the reach at its corners only: its sides stay within.
            assertTrue(Math.abs(corner[0] - site.x()) <= site.reach() && Math.abs(corner[1] - site.z()) <= site.reach(), site + ": built beyond its reach");
         }
      }
   }

   @Test
   void theTestLadder() {
      Object[][] lands = {{"flat", FLAT}, {"plains", new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 4, 900.0)},
         {"rugged", new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 4, 900.0)}, {"river", new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, 4, 900.0)}};
      for (Object[] land : lands) {
         for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            check((String)land[0], (TerrainSource)land[1], tier, 4);
         }
      }
   }

   /** Whether a block is in a city quay's crane jib: its fences and chain out over the water (ChunkLayout.docks). */
   private static boolean jib(BuildPlan build, ChunkWork.Block bl) {
      for (WallLayout.Dock d : build.walls.docks) {
         double rx = bl.x() + 0.5 - d.x();
         double rz = bl.z() + 0.5 - d.z();
         double along = rx * d.ox() + rz * d.oz();
         double across = Math.abs(-rx * d.oz() + rz * d.ox());
         if (d.main() && (int)Math.floor(across) == ChunkLayout.CRANE_AT && along > d.start() + 2.0 && along <= d.start() + 5.0 && bl.y() >= d.deck() + 3) {
            return true;
         }
      }

      return false;
   }

   private static void check(String name, TerrainSource terrain, Tier tier, long seed) {
      String what = tier.id + " on " + name;
      var settlement = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      CityPlan plan = settlement.blocks();
      BuildPlan build = BuildPlan.of(plan, settlement.land());
      RealGround real = real(terrain);
      int[] b = build.bounds();
      Map<Long, Integer> height = new HashMap<>();
      Map<Long, Material> surface = new HashMap<>();
      int columns = 0;
      int wallBlocks = 0;
      java.util.Set<Long> filled = new java.util.HashSet<>();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Column c : work.columns) {
               assertEquals(cx, Math.floorDiv(c.x(), 16), what + ": a column outside its chunk");
               assertEquals(cz, Math.floorDiv(c.z(), 16), what + ": a column outside its chunk");
               // Water is only ever filled in, and only shallow water under the town (ponds, a shore read coarsely).
               assertTrue(c.fill() || !real.water(c.x(), c.z()), what + ": ground shaped in the water at " + c.x() + ", " + c.z());
               int land = real.ground(c.x(), c.z());
               assertTrue(!c.fill() || c.y() - land <= ChunkLayout.FILL_DEPTH, what + ": deep water filled at " + c.x() + ", " + c.z());
               if (c.fill()) {
                  filled.add(key(c.x(), c.z()));
               }

               assertTrue(Math.abs(c.y() - land) <= 34, what + ": cut or fill of " + (c.y() - land) + " at " + c.x() + ", " + c.z());
               height.put(key(c.x(), c.z()), c.y());
               surface.put(key(c.x(), c.z()), c.top());
               columns++;
            }

            java.util.Set<Long> decks = new java.util.HashSet<>();
            for (ChunkWork.Block bl : work.blocks) {
               if (bl.material() == Material.DOCK) {
                  decks.add(key(bl.x(), bl.z()));
               }
            }

            // (A bridge's parapet, under its lanterns: L-7; and a bridge's stone, under a refuge's lantern post or bench: BR-4.)
            java.util.Set<Long> rails = new java.util.HashSet<>();
            java.util.Set<Long> stone = new java.util.HashSet<>();
            for (ChunkWork.Block bl : work.blocks) {
               if (bl.material() == Material.BRIDGE_RAIL || bl.material() == Material.TIMBER_RAIL) {
                  rails.add(GateStepTest.key(bl.x(), bl.y(), bl.z()));
               }

               if (bl.material() == Material.BRIDGE) {
                  stone.add(GateStepTest.key(bl.x(), bl.y(), bl.z()));
               }
            }

            for (ChunkWork.Block bl : work.blocks) {
               assertEquals(cx, Math.floorDiv(bl.x(), 16), what + ": a block outside its chunk");
               boolean jib = (bl.material() == Material.TIMBER_RAIL || bl.material() == Material.CHAIN) && jib(build, bl);

               // (On and under a dock's deck: its lamp, fences, cargo and beams: M6's docks.)
               boolean onDeck = decks.contains(key(bl.x(), bl.z())) && (bl.material() == Material.LAMP_POST || bl.material() == Material.LANTERN
                  || bl.material() == Material.TIMBER_RAIL || bl.material() == Material.BEAM || DockBuildTest.CARGO.contains(bl.material()));
               onDeck |= (bl.material() == Material.LAMP_POST || bl.material() == Material.LANTERN)
                  && (rails.contains(GateStepTest.key(bl.x(), bl.y() - 1, bl.z())) || rails.contains(GateStepTest.key(bl.x(), bl.y() - 2, bl.z())));
               onDeck |= (bl.material() == Material.LAMP_POST || bl.material() == Material.LANTERN || bl.material() == Material.STAIR_WOOD)
                  && (stone.contains(GateStepTest.key(bl.x(), bl.y() - 1, bl.z())) || stone.contains(GateStepTest.key(bl.x(), bl.y() - 2, bl.z())));
               // (A tower's eaves, corbels and battlements may hang over the water, high above it.)
               String kindName = bl.material().name();
               // (A city wall's walk over a river on its piers and arches, 0w.61.)
               onDeck |= RiverWallTest.span(build, bl.x(), bl.z());
               // (A ladder up a jetty's pile from the water, 1h.25.)
               onDeck |= RiverWallTest.pileLadder(build, bl);
               onDeck |= kindName.startsWith("ROOF") || kindName.contains("FLAG") || kindName.contains("BANNER") || bl.shape() == Material.Shape.STAIRS_TOP
                  || bl.material() == Material.WALL_DARK && bl.y() >= real.ground(bl.x(), bl.z()) + 10 || jib
                  // (A wall's timber high over the water: a castle wall's gallery, 0z.25, its beams, posts, drop hatches and lanterns.)
                  || (bl.material() == Material.TIMBER || bl.material() == Material.TIMBER_RAIL || bl.material() == Material.STAIR_WOOD
                     || bl.material() == Material.BEAM || bl.material() == Material.TIMBER_POST || bl.material() == Material.SHUTTER
                     || bl.material() == Material.LANTERN_HANGING) && bl.y() >= real.ground(bl.x(), bl.z()) + 6
                  // (A torch on the battlements, 0t.11: on a merlon high over the river, or on a timber parapet's rail.)
                  // (Or by a shore tower's door onto its span, 0w.61.)
                  || (bl.material() == Material.TORCH || bl.material() == Material.WALL_TORCH) && (bl.y() >= real.ground(bl.x(), bl.z()) + 10 || rails.contains(GateStepTest.key(bl.x(), bl.y() - 1, bl.z())));
               if (bl.material() != Material.BRIDGE && bl.material() != Material.BRIDGE_RAIL && bl.material() != Material.DOCK
                  && bl.material() != Material.DOCK_POST && !onDeck && !filled.contains(key(bl.x(), bl.z()))) {
                  assertFalse(real.water(bl.x(), bl.z()), what + ": a " + bl.material() + " in the water at " + bl.x() + ", " + bl.z());
               }

               wallBlocks += bl.material() == Material.WALL || bl.material() == Material.PALISADE ? 1 : 0;
            }

            // Laid out again, the chunk is the same.
            ChunkWork again = build.chunk(cx, cz, real);
            assertEquals(work.columns, again.columns, what + ": chunk " + cx + ", " + cz + " differs when laid out again");
            assertEquals(work.blocks, again.blocks, what + ": chunk " + cx + ", " + cz + " differs when laid out again");
         }
      }

      assertTrue(columns > 1000, what + ": only " + columns + " columns shaped");
      if (!plan.walls().isEmpty() && plan.walls().stream().anyMatch(w -> !"palisade".equals(w.kind()))) {
         assertTrue(wallBlocks > 200, what + ": " + wallBlocks + " wall blocks");
      }

      // Streets are walkable: neighbouring street columns differ by at most one block (a slab), almost everywhere.
      int pairs = 0;
      int steep = 0;
      for (var e : height.entrySet()) {
         if (!street(surface.get(e.getKey()))) {
            continue;
         }

         long k = e.getKey();
         int x = (int)(k >> 32);
         int z = (int)k;
         for (long n : new long[]{key(x + 1, z), key(x, z + 1)}) {
            if (height.containsKey(n) && street(surface.get(n))) {
               pairs++;
               steep += Math.abs(height.get(n) - e.getValue()) >= 2 ? 1 : 0;
            }
         }
      }

      assertTrue(steep <= pairs / 100 + 2, what + ": " + steep + " of " + pairs + " street steps are two blocks or more");
      // Every house can be walked into from its street: its terrace within a block of the street just outside its
      // front (user, 2026-10-13: proper paths in every settlement).
      int fronts = 0;
      int level = 0;
      for (int p = 0; p < plan.plots().size(); p++) {
         CityPlan.Plot plot = plan.plots().get(p);
         if (plot.footprint() == null || plot.front() == null || build.ground.terrace(p) == Integer.MIN_VALUE) {
            continue;
         }

         double[] a = plot.front().get(0);
         double[] bb = plot.front().get(1);
         double[] c = Shapes.centre(plot.outline());
         double mx = (a[0] + bb[0]) / 2.0;
         double mz = (a[1] + bb[1]) / 2.0;
         double len = Math.max(1e-9, Math.hypot(mx - c[0], mz - c[1]));
         // Two blocks out from the front, away from the lot's middle: the street.
         double sx = mx + (mx - c[0]) / len * 2.0;
         double sz = mz + (mz - c[1]) / len * 2.0;
         if (!build.ground.covers(sx, sz) || build.ground.kind(sx, sz) != GroundPlan.STREET) {
            continue;
         }

         fronts++;
         level += Math.abs(build.ground.target(sx, sz) - build.ground.terrace(p)) <= 1.5 ? 1 : 0;
      }

      System.out.printf("LEVEL %s: %d of %d houses level with their street%n", what, level, fronts);
      assertTrue(fronts == 0 || level >= fronts * 0.9, what + ": only " + level + " of " + fronts + " houses are level with their street");
      // Every street cell is lit: within reach of a lamp.
      GroundPlan g = build.ground;
      List<StreetLayout.Lamp> lamps = build.streets.lamps;
      for (int i = 0; i < g.nx; i += 3) {
         for (int j = 0; j < g.nz; j += 3) {
            if (g.cellKind(i, j) != GroundPlan.STREET) {
               continue;
            }

            int x = g.minX + i * GroundPlan.STEP;
            int z = g.minZ + j * GroundPlan.STEP;
            boolean lit = false;
            for (StreetLayout.Lamp l : lamps) {
               lit |= Math.abs(l.x() - x) + Math.abs(l.z() - z) <= StreetLayout.LAMP_REACH;
            }

            assertTrue(lit, what + ": a dark street at " + x + ", " + z);
         }
      }
   }

   private static boolean street(Material m) {
      return m == Material.COBBLE || m == Material.GRAVEL || m == Material.PAVING || m == Material.DIRT_PATH;
   }

   /** A house outside the walls, of a hamlet or along a country road. */
   private static boolean country(CityPlan.Plot p) {
      // (And the works out in the country since 2026-11-11: town 3, re-sized since 1g.18, lost 9 of 172 to its cut, all
      // countryside works outside the walls (a net shop, smokehouse, ropewalk, fish market, building site, tree farms and
      // windmills), some 700 blocks out in its neighbour's land; none inside the walls.)
      return ("house".equals(p.use()) || p.landmark() != null) && ("farm".equals(p.ward()) || "countryside".equals(p.ward()));
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
