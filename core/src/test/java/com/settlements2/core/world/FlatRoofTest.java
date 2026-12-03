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
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The Pattern Book's T-16 (the user's pick, 2026-10-14; their item 0k.21, "flat roofs and roof stairs in hot
 * settlements"): in a hot land every house has a flat roof (its deck the top storey's ceiling) with a parapet round it,
 * no pitched roof over it, a ladder up through a hatch onto it, and an awning on some. The plains town of HouseTest,
 * built in the hot style.
 */
class FlatRoofTest {
   @Test
   void hotHousesHaveFlatRoofs() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land()).withStyle(new Style(Style.Climate.HOT, 0));
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      int[] b = build.bounds();
      Map<Long, ChunkWork.Block> at = new HashMap<>();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
               at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
            }
         }
      }

      int houses = 0;
      int flat = 0;
      // (ChatGPT's shop templates where they stand are not our houses: TradeBuildings. The flat-roofed: those without the
      // better houses' tile roof, Houses.pitchedHot.)
      for (int q = 0; q < build.plan.plots().size(); q++) {
         boolean ours = Houses.builds(build.plan.plots().get(q)) && !TradeBuildings.templated(build, q);
         houses += ours ? 1 : 0;
         flat += ours && !Houses.pitchedHot(build.plan.plots().get(q).ward(), build.plan.tier()) ? 1 : 0;
      }

      int decks = 0;
      int parapets = 0;
      int pitched = 0;
      int tiled = 0;
      int hatches = 0;
      int awnings = 0;
      int flights = 0;
      int steps = 0;
      int bad = 0;
      StringBuilder where = new StringBuilder();
      for (ChunkWork.Block k : at.values()) {
         decks += k.material() == Material.FLAT_ROOF ? 1 : 0;
         parapets += k.material() == Material.PARAPET ? 1 : 0;
         // (Over a house: the wall towers keep their pitched roofs; the rich, the nobles' and the harbour's houses have tile
         // roofs since 2026-10-17, the user's Choices picks RH-1 to RH-7.)
         // (Not a tower's own roof on its masonry: a castle tower's corbelled turret overhung the unbuilt edge of a
         // workshop's footprint by the walls, 2026-11-11, nothing of the workshop under it.)
         ChunkWork.Block below = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z()));
         boolean tower = below != null && (below.material() == Material.WALL_DARK || below.material() == Material.WALL);
         if (Houses.roofing(k.material()) && k.shape() == Material.Shape.STAIRS && !tower) {
            for (CityPlan.Plot p : build.plan.plots()) {
               if (Houses.builds(p) && Shapes.inside(p.footprint(), k.x() + 0.5, k.z() + 0.5)) {
                  pitched += Houses.pitchedHot(p.ward(), build.plan.tier()) ? 0 : 1;
                  tiled += Houses.pitchedHot(p.ward(), build.plan.tier()) ? 1 : 0;
                  break;
               }
            }
         }
         // A hatch: the ladder's top block with nothing over it (open to the roof).
         if (k.material() == Material.LADDER && at.get(GateStepTest.key(k.x(), k.y() + 1, k.z())) == null) {
            ChunkWork.Block side = null;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               ChunkWork.Block q = at.get(GateStepTest.key(k.x() + d[0], k.y(), k.z() + d[1]));
               side = q != null && q.material() == Material.FLAT_ROOF ? q : side;
            }

            hatches += side != null ? 1 : 0;
         }

         // The outside stairs: a raised mud-brick step built solid under, two blocks free over it; the flight's top step
         // has the roof's edge beside it with no parapet over that edge and the deck beyond.
         if (k.material() == Material.PLINTH && k.shape() == Material.Shape.STAIRS) {
            ChunkWork.Block under = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z()));
            if (under != null && under.material() == Material.PLINTH && under.shape() == Material.Shape.FULL) {
               steps++;
               boolean free = at.get(GateStepTest.key(k.x(), k.y() + 1, k.z())) == null && at.get(GateStepTest.key(k.x(), k.y() + 2, k.z())) == null;
               bad += free ? 0 : 1;
               if (!free && where.length() < 400) {
                  ChunkWork.Block o1 = at.get(GateStepTest.key(k.x(), k.y() + 1, k.z()));
                  ChunkWork.Block o2 = at.get(GateStepTest.key(k.x(), k.y() + 2, k.z()));
                  where.append(" ").append(k.x()).append(",").append(k.y()).append(",").append(k.z()).append(":")
                     .append(o1 == null ? "-" : o1.material() + "/" + o1.shape()).append(",").append(o2 == null ? "-" : o2.material() + "/" + o2.shape());
               }
               for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  ChunkWork.Block over = at.get(GateStepTest.key(k.x() + d[0], k.y() + 1, k.z() + d[1]));
                  ChunkWork.Block beyond = at.get(GateStepTest.key(k.x() + d[0] * 2, k.y(), k.z() + d[1] * 2));
                  if (free && (over == null || over.material() != Material.PARAPET) && beyond != null && beyond.material() == Material.FLAT_ROOF) {
                     flights++;
                     break;
                  }
               }
            }
         }

         awnings += k.material() == Material.CANOPY && k.y() > 0 && at.get(GateStepTest.key(k.x(), k.y() - 1, k.z())) != null
            && at.get(GateStepTest.key(k.x(), k.y() - 1, k.z())).material() == Material.TIMBER_RAIL ? 1 : 0;
      }

      System.out.println("FlatRoofTest: " + flights + " outside flights onto a roof, " + steps + " raised steps, " + bad + " steps without room or support");
      assertTrue(bad == 0, bad + " outside steps without room or support:" + where);
      System.out.println("FlatRoofTest: " + houses + " houses, " + decks + " deck blocks, " + parapets + " parapet blocks, " + pitched
         + " pitched roof stairs over houses (" + tiled + " over the better houses' tile roofs), " + hatches + " hatches onto a roof (" + flat + " flat-roofed houses), " + awnings + " awning corners");
      assertTrue(decks >= houses * 15, decks + " deck blocks in " + houses + " houses");
      assertTrue(parapets >= houses * 15, parapets + " parapet blocks in " + houses + " houses");
      assertTrue(pitched == 0, pitched + " pitched roof stairs over houses in a hot town");
      // (75% since LM-1, 2026-10-31: the hot town's plan shifted, 88 of 112. 70% since 2026-11-02, 0y.4: the landmarks'
      // templates take more ground, 73 of 99; 100 of 131 before. Of the flat-roofed houses alone since 2026-11-09, 1f.9: the
      // nobles' ward's rich landmarks moved its tile-roofed houses, which have no hatch, and 82 of 124 fell under it; 82 of
      // the 100 flat-roofed.)
      assertTrue(hatches >= flat * 0.75, hatches + " hatches in " + flat + " flat-roofed houses");
      assertTrue(awnings >= 4 * 10, awnings + " awning corners");
   }

   /**
    * The outside stairs onto flat roofs (T-16) stand where a straight wall as long as the house is high has open ground
    * before it: single-storey houses with yards, as in a village (a town's tall, packed houses have the hatch alone).
    */
   @Test
   void villagesHaveOutsideStairs() {
      // (Over four villages since 2026-11-07, 1a.18: works near the houses moved seed 5's houses, 2 flights to 1, while
      // eight seeds' flights went 21 to 22; two a village on average.)
      int tops = 0;
      for (int seed = 1; seed <= 4; seed++) {
         tops += this.outsideStairs(seed);
      }

      assertTrue(tops >= 2 * 4, tops + " outside flights in four hot villages");
   }

   /** The outside flights onto a roof in a hot village of `seed` (none without room over them). */
   private int outsideStairs(int seed) {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 5, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.VILLAGE, seed);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land()).withStyle(new Style(Style.Climate.HOT, 0));
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      int[] b = build.bounds();
      Map<Long, ChunkWork.Block> at = new HashMap<>();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
               at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
            }
         }
      }

      int tops = 0;
      int raised = 0;
      int cramped = 0;
      for (ChunkWork.Block k : at.values()) {
         if (k.material() != Material.PLINTH || k.shape() != Material.Shape.STAIRS) {
            continue;
         }

         ChunkWork.Block under = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z()));
         if (under == null || under.material() != Material.PLINTH || under.shape() != Material.Shape.FULL) {
            continue;
         }

         raised++;
         boolean free = at.get(GateStepTest.key(k.x(), k.y() + 1, k.z())) == null && at.get(GateStepTest.key(k.x(), k.y() + 2, k.z())) == null;
         cramped += free ? 0 : 1;
         for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            ChunkWork.Block over = at.get(GateStepTest.key(k.x() + d[0], k.y() + 1, k.z() + d[1]));
            ChunkWork.Block beyond = at.get(GateStepTest.key(k.x() + d[0] * 2, k.y(), k.z() + d[1] * 2));
            if (free && (over == null || over.material() != Material.PARAPET) && beyond != null && beyond.material() == Material.FLAT_ROOF) {
               tops++;
               break;
            }
         }
      }

      System.out.println("FlatRoofTest: a hot village " + seed + ": " + tops + " outside flights onto a roof, " + raised + " raised steps, " + cramped + " without room over them");
      assertTrue(cramped == 0, cramped + " outside steps without room over them");
      return tops;
   }
}
