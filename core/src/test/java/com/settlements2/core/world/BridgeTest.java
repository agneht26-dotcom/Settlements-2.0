/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Bridges with room underneath (0t.34, docs/BRIDGES.md; the user's picks of 2026-10-17, BR-1 to BR-10 and BR-12, by the
 * rules Create: Infinite Railways publishes in its settings, written our own way): a stone bridge's underside at least 8
 * blocks over the water and more over wider water ("so ships can pass through"), on arches and piers 3 or more thick, a
 * navigation arch over a wide river, a cornice under the deck's edge, refuges over the cutwaters, parapets. Before that
 * the Pattern Book's T-18 (2026-10-14): stone-wall parapets and piers with pointed cutwaters.
 */
class BridgeTest {
   @Test
   void archViaductsLeaveRoomUnderneath() {
      int bridges = 0;
      int navigation = 0;
      int open = 0;
      int rails = 0;
      int cornice = 0;
      int refuges = 0;
      StringBuilder seen = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, 4, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 4);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         Map<Long, ChunkWork.Block> at = new HashMap<>();
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                  rails += k.material() == Material.BRIDGE_RAIL ? 1 : 0;
                  cornice += k.material() == Material.BRIDGE && k.shape() == Material.Shape.STAIRS_TOP ? 1 : 0;
                  // (A refuge's lantern post or bench: over the water.)
                  refuges += (k.material() == Material.LAMP_POST || k.material() == Material.STAIR_WOOD) && real.water(k.x(), k.z()) ? 1 : 0;
               }
            }
         }

         for (StreetLayout.Bridge bridge : build.streets.bridges) {
            if (bridge.kind() != StreetLayout.STONE) {
               continue;
            }

            bridges++;
            double[] m = bridge.line().get(bridge.line().size() / 2);
            int surface = (int)Math.floor(terrain.waterSurface(m[0], m[1]));
            int under = Math.min(StreetLayout.UNDER_MAX, StreetLayout.UNDER + bridge.water() / StreetLayout.UNDER_PER);
            for (int[] p : bridge.piers()) {
               assertTrue(p[1] - p[0] + 1 >= StreetLayout.PIER_MIN, "a pier " + (p[1] - p[0] + 1) + " thick");
            }

            for (StreetLayout.Arch a : bridge.arches()) {
               double[] c = bridge.line().get((a.from() + a.to()) / 2);
               if (terrain.water(c[0], c[1])) {
                  // Over the water its crown stands the bridge's height over it.
                  assertTrue(a.spring() + a.rise() >= surface + Math.min(under, StreetLayout.UNDER) - 0.01,
                     "an arch's crown " + (a.spring() + a.rise() - surface) + " over the water (" + under + " wanted)");
               }

               navigation += a.span() > StreetLayout.SPAN_MAX || a.rise() < a.span() * 0.3 && a.span() >= StreetLayout.NAV_MIN ? 1 : 0;
               // Open under its crown over the water: no stone in the 8 blocks over the surface (the user's 8 blocks).
               int x = (int)Math.floor(c[0]);
               int z = (int)Math.floor(c[1]);
               boolean clear = true;
               for (int y = surface + 1; y <= surface + StreetLayout.UNDER; y++) {
                  ChunkWork.Block k = at.get(GateStepTest.key(x, y, z));
                  clear &= k == null || k.material() != Material.BRIDGE;
               }

               open += clear && terrain.water(c[0], c[1]) ? 1 : 0;
            }

            seen.append(' ').append(tier).append(": water ").append(bridge.water()).append(", deck ").append(bridge.deck() - surface).append(" over it, ")
               .append(bridge.arches().size()).append(" arches, ").append(bridge.piers().size()).append(" piers;");
         }
      }

      System.out.println("BridgeTest:" + seen + " navigation arches " + navigation + ", open over the water " + open + ", parapet blocks " + rails
         + ", cornice stairs " + cornice + ", refuge lanterns and benches " + refuges);
      assertTrue(bridges >= 2, bridges + " stone bridges");
      assertTrue(navigation >= 1, "no navigation arch over the 28-wide river");
      assertTrue(open >= bridges, open + " arches open over the water");
      // (No cornice needed: since the 35th list's 1g.21 a slantwise stone bridge has none (it zigzagged block by block), and
      // these bridges run slantwise; BridgeParapetTest checks that.)
      assertTrue(rails > 0 && refuges > 0, rails + " parapet blocks, " + cornice + " cornice stairs, " + refuges + " refuge fittings");
   }

   /**
    * M6's "timber over streams": a small settlement's short crossing is a plank deck on beams and posts with fence
    * rails. (The synthetic rivers are 28 wide: the market towns' bridges are taken as short crossings to build them.)
    */
   @Test
   void streamsHaveTimberBridges() {
      int bridges = 0;
      int timber = 0;
      int railed = 0;
      for (int seed = 4; seed <= 8; seed++) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.MARKET_TOWN, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (int i = 0; i < build.streets.bridges.size(); i++) {
            StreetLayout.Bridge b = build.streets.bridges.get(i);
            build.streets.bridges.set(i, new StreetLayout.Bridge(b.line(), b.deck(), b.half(), b.heights(), b.water(), StreetLayout.TIMBER, java.util.List.of(),
               java.util.List.of()));
         }

         for (StreetLayout.Bridge b : build.streets.bridges) {
            // Over the water in its middle: planks on top, nothing of stone; fence rails along its edges.
            double[] m = b.line().get(b.line().size() / 2);
            int x = (int)Math.floor(m[0]);
            int z = (int)Math.floor(m[1]);
            if (!real.water(x, z)) {
               continue;
            }

            bridges++;
            boolean planks = false;
            boolean stone = false;
            for (int cx = Math.floorDiv(x, 16) - 1; cx <= Math.floorDiv(x, 16) + 1; cx++) {
               for (int cz = Math.floorDiv(z, 16) - 1; cz <= Math.floorDiv(z, 16) + 1; cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     if (Math.abs(k.x() - x) + Math.abs(k.z() - z) <= 2 && real.water(k.x(), k.z())) {
                        planks |= k.material() == Material.DOCK;
                        stone |= k.material() == Material.BRIDGE || k.material() == Material.BRIDGE_RAIL;
                        railed += k.material() == Material.TIMBER_RAIL ? 1 : 0;
                     }
                  }
               }
            }

            timber += planks && !stone ? 1 : 0;
         }
      }

      System.out.println("BridgeTest: " + bridges + " market towns' bridges as short crossings, " + timber + " built in timber, " + railed + " rails");
      assertTrue(bridges >= 2, bridges + " bridges");
      assertTrue(timber == bridges, timber + " of " + bridges + " short crossings timber");
      assertTrue(railed > 0, "timber rails");
   }

   /**
    * The user's pick of 2026-10-15 (HANDOFF §3 item 0r): bridges "kinked" mid-river where their street bends there.
    * Over the water each bridge runs straight from bank to bank: every point of its line over water lies within half a
    * block of the line between the first and the last.
    */
   @Test
   void bridgesStraightOverWater() {
      int bridges = 0;
      int bent = 0;
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
         for (int seed : new int[]{2, 4, 6}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            for (StreetLayout.Bridge bridge : build.streets.bridges) {
               java.util.List<double[]> wet = new java.util.ArrayList<>();
               for (double[] p : bridge.line()) {
                  if (terrain.water(p[0], p[1])) {
                     wet.add(p);
                  }
               }

               if (wet.size() < 3) {
                  continue;
               }

               bridges++;
               double[] a = wet.get(0);
               double[] c = wet.get(wet.size() - 1);
               double len = Math.hypot(c[0] - a[0], c[1] - a[1]);
               double off = 0.0;
               for (double[] p : wet) {
                  off = Math.max(off, Math.abs((c[0] - a[0]) * (a[1] - p[1]) - (a[0] - p[0]) * (c[1] - a[1])) / len);
               }

               bent += off > 0.5 ? 1 : 0;
            }
         }
      }

      System.out.println("BridgeTest: " + bridges + " bridges, " + bent + " bent over the water");
      assertTrue(bridges >= 5, bridges + " bridges");
      assertTrue(bent == 0, bent + " of " + bridges + " bridges bent over the water");
   }
}
