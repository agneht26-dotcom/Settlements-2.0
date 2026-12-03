/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SiteAnalysis;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.Test;

/**
 * The main dock's finger quay (DockSlips, the user's picks of 2026-11-13): which dock house each settlement gets, the
 * fingers' spacing, width and length, two slips a side packed from the house out without overlaps, the wide slips, and
 * every tier's ships in slips as wide as their boxes.
 */
class DockSlipsTest {
   /** A ship template's box across (its width before turning), as the world lays it. */
   private static final ToIntFunction<String> WIDTH = kind -> Prebuilt.of(kind, Style.Climate.TEMPERATE).get(0).sx();

   @Test
   void whichDock() {
      assertNull(DockSlips.of("hamlet", "", 30));
      assertNull(DockSlips.of("village", "", 0), "a village by a lake or the sea keeps its landing stage");
      DockSlips village = DockSlips.of("village", "", 30);
      assertEquals(DockSlips.House.VILLAGE, village.house);
      assertTrue(village.boats);
      // (The Roads mod's roadside dock, 1h.5: the village dock with boats on the sea or a wide river.)
      for (int river : new int[]{0, 40, 80}) {
         DockSlips roadside = DockSlips.of("hamlet", DockSlips.ROADSIDE, river);
         assertEquals(DockSlips.House.VILLAGE, roadside.house, "roadside dock on water " + river);
         assertTrue(roadside.boats && !roadside.stone, "roadside dock: boats, timber");
         assertEquals(river > 0 && river < DockSlips.RIVER_SHIPS ? 2 : 4, roadside.slips.size(), "roadside dock's slips on water " + river);
      }

      for (String tier : new String[]{"market_town", "town", "city", "capital"}) {
         assertEquals(DockSlips.House.TOWN, DockSlips.of(tier, "harbour", 0).house, tier + " harbour");
         assertEquals(DockSlips.House.TOWN, DockSlips.of(tier, "harbour", 30).house, tier + " harbour on a river");
         assertEquals(DockSlips.House.TOWN, DockSlips.of(tier, "river_bend", 0).house, tier + " on a wide river");
         assertEquals(DockSlips.House.TOWN, DockSlips.of(tier, "river_split", 60).house, tier + " on a 60 river");
         assertEquals(DockSlips.House.VILLAGE, DockSlips.of(tier, "river_split", 59).house, tier + " on a 59 river");
         assertEquals(DockSlips.House.VILLAGE, DockSlips.of(tier, "high_street", 0).house, tier + " of another layout");
         assertTrue(DockSlips.of(tier, "river_bend", 40).boats, "boats on a river under 60");
         assertTrue(!DockSlips.of(tier, "river_bend", 0).boats && !DockSlips.of(tier, "high_street", 0).boats, "ships on wide water");
      }

      assertTrue(DockSlips.of("city", "harbour", 0).stone && DockSlips.of("capital", "harbour", 0).stone);
      assertTrue(!DockSlips.of("town", "harbour", 0).stone && !DockSlips.of("city", "high_street", 0).stone);
   }

   @Test
   void slipsAndFingers() {
      // tier, layout, river: finger spacing, finger width, finger length, the wide slip (0: none).
      Object[][] cases = {
         {"village", "", 30, 12, 2, 6, 0},
         {"market_town", "high_street", 0, 16, 2, 6, 20},
         {"town", "river_bend", 40, 16, 2, 6, 20},
         {"town", "harbour", 0, 18, 3, 18, 0},
         {"city", "river_split", 0, 18, 3, 18, 0},
         {"capital", "harbour", 0, 18, 3, 18, 21},
      };
      for (Object[] c : cases) {
         DockSlips d = DockSlips.of((String)c[0], (String)c[1], (int)c[2]);
         String name = c[0] + " " + c[1] + " " + c[2];
         assertNotNull(d, name);
         int apart = (int)c[3];
         int wide = (int)c[6];
         assertEquals(2 * DockSlips.SLIPS, d.slips.size(), name);
         assertEquals(2 * DockSlips.SLIPS, d.fingers.size(), name);
         for (int side : new int[]{1, -1}) {
            // From the house's side edge out: slip, finger, slip, finger, with no gap and no overlap.
            int next = d.house.half() + 1;
            int lastFinger = Integer.MIN_VALUE;
            for (int rank = 0; rank < DockSlips.SLIPS; rank++) {
               DockSlips.Slip s = slip(d, side, rank);
               DockSlips.Finger f = d.fingers.get(d.slips.indexOf(s));
               int near = side > 0 ? s.lo() : -s.hi();
               int far = side > 0 ? s.hi() : -s.lo();
               assertEquals(next, near, name + " side " + side + " rank " + rank);
               boolean isWide = rank == 0 && side > 0 && wide > 0;
               assertEquals(isWide ? wide : apart - (int)c[4], s.width(), name + " slip width");
               assertEquals(far + 1, side > 0 ? f.lo() : -f.hi(), name + " finger next to its slip");
               assertEquals((int)c[4], f.hi() - f.lo() + 1, name + " finger width");
               assertEquals((int)c[5], f.length(), name + " finger length");
               assertEquals(d.stone, f.stone());
               int fingerAt = side > 0 ? f.lo() : -f.hi();
               if (lastFinger != Integer.MIN_VALUE) {
                  assertEquals(apart, fingerAt - lastFinger, name + " fingers every " + apart);
               }

               lastFinger = fingerAt;
               next = (side > 0 ? f.hi() : -f.lo()) + 1;
            }

            assertEquals(next - 1, d.reach(side), name + " reach");
         }
      }
   }

   @Test
   void shipsInTheSlips() {
      // Every tier with ships on wide water: all its ships berthed, each in a slip as wide as its box, at most one a slip.
      for (String tier : new String[]{"market_town", "town", "city", "capital"}) {
         for (String layout : new String[]{"harbour", "river_bend", "high_street"}) {
            DockSlips d = DockSlips.of(tier, layout, 0);
            List<DockSlips.Berth> berths = d.berths(Ships.kinds(tier), WIDTH);
            assertEquals(Ships.kinds(tier).size(), berths.size(), tier + " " + layout + " " + berths);
            for (DockSlips.Berth b : berths) {
               assertTrue(WIDTH.applyAsInt(b.kind()) <= b.slip().width(), tier + " " + layout + " " + b);
               assertEquals(1, berths.stream().filter(o -> o.slip() == b.slip()).count(), "one ship a slip");
            }
         }
      }

      // The capital's galleon in its wide slip; a town's brigantine by the town dock in a common slip; a city on the
      // village dock its first brigantine in the wide slip.
      List<DockSlips.Berth> capital = DockSlips.of("capital", "harbour", 0).berths(Ships.kinds("capital"), WIDTH);
      assertEquals(Ships.GALLEON, capital.get(0).kind());
      assertEquals(21, capital.get(0).slip().width());
      List<DockSlips.Berth> town = DockSlips.of("town", "harbour", 0).berths(Ships.kinds("town"), WIDTH);
      assertEquals(List.of(Ships.BRIGANTINE, Ships.SLOOP), town.stream().map(DockSlips.Berth::kind).toList());
      List<DockSlips.Berth> city = DockSlips.of("city", "high_street", 0).berths(Ships.kinds("city"), WIDTH);
      assertEquals(Ships.BRIGANTINE, city.get(0).kind());
      assertEquals(20, city.get(0).slip().width());
      // Boats: no ships.
      assertTrue(DockSlips.of("town", "river_bend", 40).berths(Ships.kinds("town"), WIDTH).isEmpty());
   }

   private static DockSlips.Slip slip(DockSlips d, int side, int rank) {
      return d.slips.stream().filter(s -> s.side() == side && s.rank() == rank).findFirst().orElseThrow();
   }

   /** Water where `wet` holds (58 deep under a sea level of 63), land at 66 elsewhere. */
   @Test
   void wingsFollowTheShore() {
      // (The user's sketch of 2026-11-13: each wing along its own shore.) A straight shore: both wings run straight across
      // the quay's whole width, every slip open.
      WallLayout.Dock main = new WallLayout.Dock(100.5, 0.0, 0.0, 1.0, 10, 40, 64, 1.5, 66, 0, true);
      DockSlips s = DockSlips.of("town", "harbour", 0);
      int first = main.start() - s.landRows();
      var straight = DockWings.of(s, main, first, land((x, z) -> z >= 10.0));
      for (DockWings.Wing w : straight) {
         assertEquals(2, w.slips().size(), "side " + w.side());
         assertTrue(w.slips().stream().allMatch(DockWings.Piece::ok));
         int rows = w.quay().stream().mapToInt(c -> c.to()).max().getAsInt() - w.quay().stream().mapToInt(c -> c.to()).min().getAsInt();
         assertTrue(rows <= 1, "a straight shore, a straight wing: its water edge over " + rows + " rows");
      }

      // A slanting shore: each wing runs along it, its water edge further out (or in) the further from the house.
      var slant = DockWings.of(s, main, first, land((x, z) -> z >= 10.0 + 0.4 * (x - 100.5)));
      for (DockWings.Wing w : slant) {
         List<DockWings.Column> q = w.quay();
         assertTrue(q.size() > 20, "a wing along the slanting shore on side " + w.side() + ": " + q.size() + " columns");
         assertTrue(Math.abs(q.get(q.size() - 1).to() - q.get(0).to()) >= 8, "side " + w.side() + " follows the slant: " + q.get(0).to() + " -> "
            + q.get(q.size() - 1).to());
         // (Under about 25 degrees: straight fingers, ships; the user's pick "(3) Mixed".)
         assertTrue(!w.slanted() && !w.slips().isEmpty(), "side " + w.side() + " straight");
      }

      // A steep shore (45 degrees): the fingers square to it, the slips for rowing boats.
      var steep = DockWings.of(s, main, first, land((x, z) -> z >= 10.0 + (x - 100.5)));
      for (DockWings.Wing w : steep) {
         assertTrue(w.slanted() && w.slips().isEmpty(), "side " + w.side() + " slanted");
         assertTrue(!w.slantSlips().isEmpty() && w.slantSlips().stream().allMatch(DockWings.Slant::ok), "side " + w.side() + " has open slanting slips");
         assertEquals(w.slantSlips().size(), w.slantFingers().size());
      }
   }

   private static com.settlements2.core.terrain.TerrainSource land(java.util.function.BiPredicate<Double, Double> wet) {
      return new com.settlements2.core.terrain.TerrainSource() {
         @Override
         public double height(double x, double z) {
            return wet.test(x, z) ? 58.0 : 66.0;
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return wet.test(x, z) ? 63.0 : Double.NaN;
         }
      };
   }

   /**
    * Where the finger quay stands (DockSlips.place): at a harbour town's main dock on a straight shore the town house,
    * its three land rows on the bank, turned to face the water; nothing where the slips would run aground; on a river
    * too wide for Dock.river to measure (70) the river told from a lake by its shape, and the share of it the quay takes
    * (a river's jetties reach a quarter across at most, 1g.24: the town quay takes a third of a 60-wide river).
    */
   @Test
   void placeAtTheDock() {
      var sea = land((x, z) -> z >= 10.0);
      WallLayout.Dock main = new WallLayout.Dock(100.5, 0.0, 0.0, 1.0, 10, 40, 64, 1.5, 66, 0, true);
      DockSlips.Place p = DockSlips.place("town", "harbour", List.of(main), sea);
      assertNotNull(p);
      assertEquals(DockSlips.House.TOWN, p.slips().house);
      assertEquals(0, p.turns());
      assertEquals(89, p.x());
      assertEquals(7, p.z());
      assertEquals(63, p.y());
      assertEquals(23, p.w());
      assertEquals(23, p.d());
      assertTrue(!p.river());
      // (Turned: the way out west, a quarter turn.)
      var west = land((x, z) -> x < -10.0);
      DockSlips.Place q = DockSlips.place("city", "harbour", List.of(new WallLayout.Dock(0.0, 100.5, -1.0, 0.0, 10, 40, 64, 1.5, 66, 0, true)), west);
      assertNotNull(q);
      assertEquals(1, q.turns());
      assertTrue(q.slips().stone);
      // (A shore too short for the slips: the old dock stays.)
      var shoal = land((x, z) -> z >= 10.0 && z < 20.0);
      assertNull(DockSlips.place("town", "harbour", List.of(main), shoal));

      // (On a river at most a quarter of its width, the user's pick of 2026-11-13: the town house and quay reach 20 out,
      // too much for a 70-wide river, right for a 90-wide one; the village's 9 for a 36-wide one, not a 30-wide one.)
      WallLayout.Dock bank = new WallLayout.Dock(100.5, 0.0, 0.0, 1.0, 10, 13, 64, 1.5, 66, 0, false);
      var river = land((x, z) -> z >= 10.0 && z < 80.0);
      assertNull(DockSlips.place("town", "river_bend", List.of(bank), river));
      var wide = land((x, z) -> z >= 10.0 && z < 100.0);
      DockSlips.Place r = DockSlips.place("town", "river_bend", List.of(bank), wide);
      assertNotNull(r);
      assertTrue(r.river());
      assertEquals(90, r.width());
      assertEquals(DockSlips.House.TOWN, r.slips().house);
      assertEquals(20, r.reach());
      assertTrue(r.across() <= 0.25, "the town quay takes " + r.across() + " of a wide river");
      assertNotNull(DockSlips.place("village", "village", List.of(bank), river));
      assertNotNull(DockSlips.place("village", "village", List.of(bank), land((x, z) -> z >= 10.0 && z < 46.0)));
      assertNull(DockSlips.place("village", "village", List.of(bank), land((x, z) -> z >= 10.0 && z < 40.0)));
      // (A lake: a village keeps its landing stage.)
      var lake = land((x, z) -> Math.hypot(x - 100.5, z - 60.0) < 50.0);
      assertNull(DockSlips.place("village", "village", List.of(bank), lake));
   }

   @Test
   void plannedTownsGetTheirQuay() {
      // Settled once per settlement in WallLayout.of: on the sea a town's or city's main dock gets its finger quay where
      // the water is open enough; on a river (the user's picks of 2026-11-13) a town's or a village's dock may get one.
      int mains = 0;
      int sea = 0;
      int river = 0;
      Object[][] runs = {
         {SyntheticTerrain.Kind.COAST, Tier.TOWN}, {SyntheticTerrain.Kind.COAST, Tier.CITY},
         {SyntheticTerrain.Kind.RIVER, Tier.TOWN}, {SyntheticTerrain.Kind.RIVER, Tier.VILLAGE}
      };
      for (Object[] run : runs) {
         for (int seed : new int[]{1, 2, 3, 4}) {
            SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)run[0], seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, (Tier)run[1], seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            WallLayout walls = build.walls;
            boolean main = walls.docks.stream().anyMatch(WallLayout.Dock::main);
            DockSlips.Place p = walls.finger;
            System.out.println("finger quay " + run[0] + " " + run[1] + " seed " + seed + ": " + walls.docks.size() + " docks"
               + (main ? " (a main one)" : "") + " -> " + (p == null ? "none"
                  : p.slips().house + " at " + p.x() + "," + p.y() + "," + p.z() + " turns " + p.turns() + " pushed " + p.push() + (p.river()
                     ? " river " + p.width() + " wide, reach " + p.reach() + " (" + Math.round(p.across() * 100.0) + "%)" : " sea")));
            if (main) {
               mains++;
            }

            for (int i = 0; i < walls.docks.size(); i++) {
               System.out.println("   " + why(settled.blocks().tier(), settled.blocks().archetype(), walls.docks.get(i), i, terrain));
            }

            if (p != null) {
               assertTrue(p.dock() >= 0 && p.dock() < walls.docks.size());
               // (Its bottom layer at the water's top, so its deck stands a block over the water.)
               WallLayout.Dock d = walls.docks.get(p.dock());
               double w = terrain.waterSurface(DockSlips.cellX(d, d.start() + p.push() + 1, 0) + 0.5, DockSlips.cellZ(d, d.start() + p.push() + 1, 0) + 0.5);
               assertEquals((int)Math.round(w), p.y(), "the house's bottom layer at the water's top");
               // (Clear of the wall, room for the jetty to step down from the gate.)
               System.out.println("   wall face " + d.face() + ", start " + d.start() + ", jetty deck " + d.deck() + ", house land row " + p.first()
                  + ", house deck " + (p.y() + 1));
               assertTrue(p.first() >= DockSlips.clear(d, p.y()), "the house clear of the wall");
               assertEquals(walls.docks.get(p.dock()).main() || p.river(), true, "only a main dock or a river's gets one");
               drawn(build, p, d, terrain);
               if (p.river()) {
                  river++;
               } else {
                  sea++;
               }
            }
         }
      }

      System.out.println("finger quay: " + mains + " main docks, " + sea + " sea quays, " + river + " river quays");
      assertTrue(mains == 0 || sea * 2 >= mains, "most main docks get their finger quay: " + sea + " of " + mains);
   }

   /**
    * The finger quay as the chunks draw it (ChunkLayout.dockHouse, docks): the house's template in every chunk its box
    * meets, the jetty arriving at the house's floor on the row before it, none of the old jetty under the house, no ship
    * on the house or its wings.
    */
   private static void drawn(BuildPlan build, DockSlips.Place p, WallLayout.Dock d, SyntheticTerrain terrain) {
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      java.util.Map<Long, ChunkWork.Block> at = new java.util.HashMap<>();
      java.util.Map<Long, ChunkWork.Column> ground = new java.util.HashMap<>();
      // (The house's and its wings' box, and the dock's start.)
      int[] all = p.box(d);
      int x0 = Math.min(all[0], (int)Math.floor(d.x())) - 4;
      int z0 = Math.min(all[1], (int)Math.floor(d.z())) - 4;
      int x1 = Math.max(all[2], (int)Math.ceil(d.x())) + 4;
      int z1 = Math.max(all[3], (int)Math.ceil(d.z())) + 4;
      for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
         for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            boolean meets = p.x() <= cx * 16 + 15 && p.x() + p.w() - 1 >= cx * 16 && p.z() <= cz * 16 + 15 && p.z() + p.d() - 1 >= cz * 16;
            long houses = work.templates.stream().filter(t -> t.id().contains(DockSlips.MARK) && t.x() == p.x() && t.y() == p.y() && t.z() == p.z()).count();
            assertEquals(meets ? 1L : 0L, houses, "the house's template in chunk " + cx + " " + cz);
            for (ChunkWork.Block k : work.blocks) {
               at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
            }

            for (ChunkWork.Column k : work.columns) {
               ground.put(GateStepTest.key(k.x(), 0, k.z()), k);
            }
         }
      }

      // (The jetty's middle on the row before the house: a plank at the house's floor, or the path on the bank.)
      int jx = (int)Math.floor(d.x() + d.ox() * (p.first() - 0.5));
      int jz = (int)Math.floor(d.z() + d.oz() * (p.first() - 0.5));
      ChunkWork.Block plank = at.get(GateStepTest.key(jx, p.y() + 1, jz));
      ChunkWork.Column bank = ground.get(GateStepTest.key(jx, 0, jz));
      assertTrue(plank != null && plank.material() == Material.DOCK || bank != null && bank.top() == Material.DIRT_PATH && bank.y() == p.y() + 1,
         "the jetty reaches the house's floor " + (p.y() + 1) + " at " + jx + " " + jz + ": " + plank + " / " + bank);
      // (None of the old jetty or its head under the house.)
      for (int r = p.first(); r < p.first() + p.slips().house.depth; r++) {
         int x = (int)Math.floor(d.x() + d.ox() * (r + 0.5));
         int z = (int)Math.floor(d.z() + d.oz() * (r + 0.5));
         for (int y = p.y() - 2; y <= p.y() + 8; y++) {
            ChunkWork.Block k = at.get(GateStepTest.key(x, y, z));
            assertTrue(k == null || k.material() != Material.DOCK && k.material() != Material.TIMBER_RAIL, "the old jetty under the house at " + x + " " + y + " " + z);
         }
      }

      // The wings (dockWings): a plank at the house's floor on every kept quay and finger block over the water, none of
      // them, nor the house, on the walls or a tower.
      for (int r = p.first(); r < p.first() + p.slips().house.depth; r++) {
         for (int a = -p.slips().house.half(); a <= p.slips().house.half(); a++) {
            assertTrue(!ChunkLayout.onWall(build.walls, DockSlips.cellX(d, r, a) + 0.5, DockSlips.cellZ(d, r, a) + 0.5),
               "the house on the walls at row " + r + " across " + a);
         }
      }

      for (DockWings.Wing w : p.wings()) {
         int n = ChunkLayout.wingColumns(build.walls, d, w);
         int reach = p.slips().house.half() + n;
         System.out.println("   wing " + w.side() + (w.slanted() ? " slanted" : " straight") + ": " + n + " of " + w.quay().size() + " quay columns kept");
         java.util.List<int[]> cells = new java.util.ArrayList<>();
         for (int i = 0; i < n; i++) {
            DockWings.Column c = w.quay().get(i);
            for (int r = c.from(); r <= c.to(); r++) {
               cells.add(new int[]{r, c.across()});
            }
         }

         for (DockWings.Piece f : w.fingers()) {
            if (Math.max(Math.abs(f.lo()), Math.abs(f.hi())) <= reach) {
               for (int r = f.from(); r < f.from() + f.length(); r++) {
                  for (int a = f.lo(); a <= f.hi(); a++) {
                     cells.add(new int[]{r, a});
                  }
               }
            }
         }

         for (int[] rc : cells) {
            int x = DockSlips.cellX(d, rc[0], rc[1]);
            int z = DockSlips.cellZ(d, rc[0], rc[1]);
            if (ChunkLayout.onWall(build.walls, x + 0.5, z + 0.5)) {
               ChunkWork.Block k = at.get(GateStepTest.key(x, p.y() + 1, z));
               assertTrue(k == null || k.material() != Material.DOCK, "a wing's plank on the walls at " + x + " " + z);
            } else if (terrain.water(x + 0.5, z + 0.5)) {
               ChunkWork.Block k = at.get(GateStepTest.key(x, p.y() + 1, z));
               assertTrue(k != null && k.material() == Material.DOCK, "the wing's plank at " + x + " " + (p.y() + 1) + " " + z + ": " + k);
            }
         }
      }

      // The user's "Crane on a wing" (a city or capital at the village dock house): the post's top at the deck + 5.
      int[] crane = ChunkLayout.craneAt(build.plan.tier(), p, d, build.walls);
      System.out.println("   crane on a wing: " + (crane == null ? "none" : "wing " + crane[0] + " row " + crane[1] + " across " + crane[2]));
      if (crane != null) {
         ChunkWork.Block top = at.get(GateStepTest.key(DockSlips.cellX(d, crane[1], crane[2]), p.y() + 6, DockSlips.cellZ(d, crane[1], crane[2])));
         assertTrue(top != null && top.material() == Material.DOCK_POST, "the wing crane's post: " + top);
      }

      // (Ships in the slips (step 4); none on the house, its quay or its fingers.)
      long inSlips = build.ships.stream().filter(s -> !hullClear(s, p, d) || overlaps(s, p.box(d))).count();
      System.out.println("   ships: " + build.ships.size() + ", in the slips " + inSlips);
      for (Ships.Ship s : build.ships) {
         assertTrue(hullClear(s, p, d), "a ship on the house, its quay or its fingers: " + s);
      }
   }

   private static boolean overlaps(Ships.Ship s, int[] box) {
      return !(s.x() > box[2] || s.x() + s.w() - 1 < box[0] || s.z() > box[3] || s.z() + s.d() - 1 < box[1]);
   }

   /** Whether ship s's box holds none of the finger quay's house, quay columns or fingers (all of them, kept or not). */
   private static boolean hullClear(Ships.Ship s, DockSlips.Place p, WallLayout.Dock d) {
      java.util.List<int[]> cells = new java.util.ArrayList<>();
      for (int r = p.first(); r < p.first() + p.slips().house.depth; r++) {
         for (int a = -p.slips().house.half(); a <= p.slips().house.half(); a++) {
            cells.add(new int[]{r, a});
         }
      }

      for (DockWings.Wing w : p.wings()) {
         for (DockWings.Column c : w.quay()) {
            for (int r = c.from(); r <= c.to(); r++) {
               cells.add(new int[]{r, c.across()});
            }
         }

         for (DockWings.Piece f : w.fingers()) {
            for (int r = f.from(); r < f.from() + f.length(); r++) {
               for (int a = f.lo(); a <= f.hi(); a++) {
                  cells.add(new int[]{r, a});
               }
            }
         }
      }

      for (int[] rc : cells) {
         int x = DockSlips.cellX(d, rc[0], rc[1]);
         int z = DockSlips.cellZ(d, rc[0], rc[1]);
         if (x >= s.x() && x < s.x() + s.w() && z >= s.z() && z < s.z() + s.d()) {
            return false;
         }
      }

      return true;
   }

   /**
    * Step 4 of the dock wiring: a harbour city's ships in its town dock house's straight slips, facing out to sea with
    * the dock in all four ways, each hull clear of the house, the quay and the fingers and within its slip.
    */
   @Test
   void shipsLieInTheirSlips() {
      Object[][] ways = {
         {new WallLayout.Dock(100.5, 0.0, 0.0, 1.0, 10, 40, 64, 1.5, 66, 0, true), land((x, z) -> z >= 10.0)},
         {new WallLayout.Dock(100.5, 0.0, 0.0, -1.0, 10, 40, 64, 1.5, 66, 0, true), land((x, z) -> z < -10.0)},
         {new WallLayout.Dock(0.0, 100.5, 1.0, 0.0, 10, 40, 64, 1.5, 66, 0, true), land((x, z) -> x >= 10.0)},
         {new WallLayout.Dock(0.0, 100.5, -1.0, 0.0, 10, 40, 64, 1.5, 66, 0, true), land((x, z) -> x < -10.0)},
      };
      for (Object[] way : ways) {
         WallLayout.Dock d = (WallLayout.Dock)way[0];
         var sea = (com.settlements2.core.terrain.TerrainSource)way[1];
         DockSlips.Place p = DockSlips.place("city", "harbour", List.of(d), sea);
         assertNotNull(p, "a quay facing " + d.ox() + "," + d.oz());
         List<String> left = new java.util.ArrayList<>();
         List<Ships.Ship> ships = Ships.inSlips(Ships.kinds("city"), p, d, null, sea, left);
         System.out.println("slips facing " + d.ox() + "," + d.oz() + ": " + ships + ", left " + left);
         assertTrue(!ships.isEmpty(), "ships in the slips facing " + d.ox() + "," + d.oz());
         int turns = d.oz() > 0 ? 0 : d.ox() < 0 ? 1 : d.oz() < 0 ? 2 : 3;
         for (Ships.Ship s : ships) {
            assertEquals(turns, s.turns(), "bow out to sea");
            assertTrue(hullClear(s, p, d), "the hull clear of the house, quay and fingers: " + s);
            // (Within its slip across: every block of the hull's middle row across lies in one slip.)
            boolean inOne = false;
            for (DockWings.Wing w : p.wings()) {
               for (DockWings.Piece sl : w.slips()) {
                  boolean all = true;
                  for (int x = s.x(); x < s.x() + s.w(); x++) {
                     for (int z = s.z(); z < s.z() + s.d(); z++) {
                        double rx = x + 0.5 - d.x();
                        double rz = z + 0.5 - d.z();
                        double across = -rx * d.oz() + rz * d.ox();
                        int a = (int)Math.floor(across + (d.oz() != 0 ? 0.5 : 0.0));
                        all &= Math.abs(across) >= Math.min(Math.abs(sl.lo()), Math.abs(sl.hi())) - 1.0
                           && Math.abs(across) <= Math.max(Math.abs(sl.lo()), Math.abs(sl.hi())) + 1.0 && Math.signum(across) == Math.signum(sl.lo());
                     }
                  }

                  inOne |= all;
               }
            }

            assertTrue(inOne, "the hull within one slip: " + s);
         }
      }
   }

   /** Why dock d gets its finger quay or not: its way, its water, the shares of water and of 3-deep water at the shore. */
   private static String why(String tier, String archetype, WallLayout.Dock d, int i, SyntheticTerrain terrain) {
      String head = (d.main() ? "main " : "") + "dock " + i + " way " + d.ox() + "," + d.oz() + " start " + d.start() + " length " + d.length()
         + " river " + d.river() + ": ";
      if (Math.abs(d.ox()) + Math.abs(d.oz()) != 1.0 || d.ox() != Math.rint(d.ox()) || d.oz() != Math.rint(d.oz())) {
         return head + "angled";
      }

      double wx = d.x() + d.ox() * (d.start() + 1.5);
      double wz = d.z() + d.oz() * (d.start() + 1.5);
      String kind = terrain.ocean(wx, wz) ? "ocean" : String.valueOf(SiteAnalysis.of(terrain, wx, wz, DockSlips.KIND_REACH, DockSlips.KIND_STEP).waterAt(wx, wz));
      boolean river = d.river() > 0 || "RIVER".equals(kind);
      DockSlips s = DockSlips.of(tier, archetype, river ? (d.river() > 0 ? d.river() : DockSlips.RIVER_SHIPS) : 0);
      if (s == null) {
         return head + kind + ", no quay for " + tier + "/" + archetype;
      }

      int first = d.start() - s.landRows();
      int[] house = new int[3];
      for (int r = s.landRows(); r < s.house.depth; r++) {
         for (int c = -s.house.half(); c <= s.house.half(); c++) {
            house[0]++;
            house[1] += terrain.water(DockSlips.cellX(d, first + r, c) + 0.5, DockSlips.cellZ(d, first + r, c) + 0.5) ? 1 : 0;
            house[2] += terrain.waterDepth(DockSlips.cellX(d, first + r, c) + 0.5, DockSlips.cellZ(d, first + r, c) + 0.5) >= 3.0 ? 1 : 0;
         }
      }

      StringBuilder slips = new StringBuilder();
      int edge = first + s.house.quayTo + 1;
      for (DockSlips.Slip slip : s.slips) {
         int[] n = new int[3];
         for (int r = edge; r < edge + s.fingerLength(); r++) {
            for (int c = slip.lo(); c <= slip.hi(); c++) {
               n[0]++;
               n[1] += terrain.water(DockSlips.cellX(d, r, c) + 0.5, DockSlips.cellZ(d, r, c) + 0.5) ? 1 : 0;
               n[2] += terrain.waterDepth(DockSlips.cellX(d, r, c) + 0.5, DockSlips.cellZ(d, r, c) + 0.5) >= 3.0 ? 1 : 0;
            }
         }

         slips.append(' ').append(100 * n[1] / n[0]).append('/').append(100 * n[2] / n[0]);
      }

      int fit = -1;
      for (int push = 0; push <= DockSlips.MAX_PUSH && fit < 0; push++) {
         if (!Double.isNaN(s.fits(d, terrain, first + push))) {
            fit = push;
         }
      }

      return head + kind + ", " + s.house + " at the shore: house water/3-deep " + 100 * house[1] / house[0] + "/" + 100 * house[2] / house[0]
         + "%, slips" + slips + " %; fits " + (fit < 0 ? "nowhere" : "pushed " + fit);
   }
}
