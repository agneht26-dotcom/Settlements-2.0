/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Landmarks;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * ChatGPT's waterfront buildings (the user's picks of 2026-10-31): on the sea a town gets the harbour set by its tier, on a
 * river or a lake only the net shop, smokehouse, weigh-house, ropewalk, fish market (and later the shipyard); each on the
 * docks ward by the water or on the shore just outside the walls, and set where planned.
 */
class WaterfrontTest {
   /** The ones a river's or a lake's town never gets. */
   private static final Set<String> SEA_ONLY = Set.of("harbourmaster", "warehouse", "harbour_crane", "ferryhouse", "lighthouse", "customs_house");

   @Test
   void villagesByTheWater() {
      int[] n = new int[2];
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE};
      // (Seeds 1 to 4: since 1g.34 a village's seed picks its landmarks, and one seed may pick none of these.)
      for (int seed = 1; seed <= 4; seed++) {
      for (SyntheticTerrain.Kind kind : kinds) {
         SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.VILLAGE, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (int p = 0; p < build.plan.plots().size(); p++) {
            CityPlan.Plot plot = build.plan.plots().get(p);
            if (plot.landmark() == null || !Landmarks.WATER_VILLAGE.contains(plot.landmark()) || plot.footprint() == null) {
               continue;
            }
            n[0]++;
            double[] c = Shapes.centre(plot.footprint());
            build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
            var placed = build.prebuilt.get(p);
            boolean set = placed != null && placed.isPresent();
            n[1] += set ? 1 : 0;
            System.out.println("WaterfrontTest village " + kind + " " + plot.landmark() + (set ? " set" : " UNSET"));
         }
      }
      }
      // (Net shops and smokehouses by the water in the villages that have room by it; most set. Since the 35th list's
      // 1g.34 they are among the village's 5 landmarks only when its seed picks them: one of these three at least.)
      System.out.println("WaterfrontTest villages " + n[1] + " of " + n[0]);
      assertTrue(n[0] >= 1 && n[1] >= n[0] * 0.6, n[1] + " of " + n[0] + " village net shops and smokehouses set");
   }

   @Test
   void byTheWater() {
      java.util.Map<String, int[]> sea = new java.util.TreeMap<>();
      java.util.Map<String, int[]> fresh = new java.util.TreeMap<>();
      int[] facingWet = new int[2];
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE};
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (SyntheticTerrain.Kind kind : kinds) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, 1, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 1);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            java.util.Map<String, int[]> n = kind == SyntheticTerrain.Kind.COAST ? sea : fresh;
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (plot.landmark() == null || !Landmarks.WATER_ROOM.containsKey(plot.landmark()) || plot.footprint() == null) {
                  continue;
               }
               if (kind != SyntheticTerrain.Kind.COAST) {
                  assertTrue(!SEA_ONLY.contains(plot.landmark()), plot.landmark() + " by a " + kind);
               }
               int[] k = n.computeIfAbsent(plot.landmark(), x -> new int[2]);
               k[0]++;
               double[] c = Shapes.centre(plot.footprint());
               build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
               var placed = build.prebuilt.get(p);
               double[] b = Shapes.box(plot.footprint());
               boolean in = plot.ward() != null && plot.ward().equals("docks");
               System.out.println("WaterfrontTest " + tier + " " + kind + " " + plot.landmark() + (in ? " docks " : " outside ") + Math.round(b[2] - b[0])
                  + "x" + Math.round(b[3] - b[1]) + (placed == null || placed.isEmpty() ? " UNSET" : " set"));
               k[1] += placed == null || placed.isEmpty() ? 0 : 1;
               // (A shipyard's and a ferry house's front to the water: water within 48 blocks straight out from its door.)
               if (placed != null && placed.isPresent() && Landmarks.WATER_FACING.contains(plot.landmark())) {
                  var w = placed.get();
                  int dx = Integer.signum(w.out()[0] - w.door()[0]), dz = Integer.signum(w.out()[1] - w.door()[1]);
                  boolean wet = false;
                  for (int s = 1; s <= 48 && !wet; s++) {
                     wet = terrain.water(w.door()[0] + dx * s + 0.5, w.door()[1] + dz * s + 0.5);
                  }
                  facingWet[wet ? 0 : 1]++;
                  System.out.println("WaterfrontTest  faces the water: " + wet);
               }
            }
         }
      }
      for (var e : sea.entrySet()) {
         System.out.println("WaterfrontTest sea " + e.getKey() + " " + e.getValue()[1] + " of " + e.getValue()[0]);
      }
      for (var e : fresh.entrySet()) {
         System.out.println("WaterfrontTest river/lake " + e.getKey() + " " + e.getValue()[1] + " of " + e.getValue()[0]);
      }
      int planned = sea.values().stream().mapToInt(k -> k[0]).sum() + fresh.values().stream().mapToInt(k -> k[0]).sum();
      int set = sea.values().stream().mapToInt(k -> k[1]).sum() + fresh.values().stream().mapToInt(k -> k[1]).sum();
      // (The sea towns their harbour, the river and lake towns theirs; most set.)
      assertTrue(sea.keySet().stream().anyMatch(SEA_ONLY::contains), "no harbour building by the sea: " + sea.keySet());
      assertTrue(!fresh.isEmpty(), "nothing by the river or the lake");
      assertTrue(set >= planned * 0.7, set + " of " + planned + " set");
      System.out.println("WaterfrontTest facing the water " + facingWet[0] + ", not " + facingWet[1]);
      assertTrue(facingWet[0] >= 2 && facingWet[0] >= 3 * facingWet[1], "shipyards and ferry houses facing the water: " + facingWet[0] + ", not " + facingWet[1]);
   }
   /** How near the water (blocks) a waterfront building stands at most (the user's 29th list, 1a.27). */
   static final double WATER_NEAR = 50.0;

   /**
    * The user's 29th list, 1a.27, "the water related structures in a settlement should be within atleast 50 blocks of
    * water": every waterfront building (WATER_ROOM's, villages' net shops and smokehouses among them) and every water mill,
    * its footprint's nearest block within WATER_NEAR of the water, in villages, towns and cities by the sea, a river and
    * a lake.
    */
   @Test
   void nearTheWater() {
      int[] n = new int[2];
      StringBuilder far = new StringBuilder();
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE};
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
         for (SyntheticTerrain.Kind kind : kinds) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               for (CityPlan.Plot plot : build.plan.plots()) {
                  String l = plot.landmark();
                  if (l == null || plot.footprint() == null || !Landmarks.WATER_ROOM.containsKey(l) && !l.equals("watermill")) {
                     continue;
                  }

                  double[] b = Shapes.box(plot.footprint());
                  double best = Double.MAX_VALUE;
                  int r = (int)WATER_NEAR + 30;
                  for (int x = (int)Math.floor(b[0]) - r; x <= (int)Math.ceil(b[2]) + r; x++) {
                     for (int z = (int)Math.floor(b[1]) - r; z <= (int)Math.ceil(b[3]) + r; z++) {
                        if (terrain.water(x + 0.5, z + 0.5)) {
                           double dx = Math.max(0.0, Math.max(b[0] - x, x - b[2]));
                           double dz = Math.max(0.0, Math.max(b[1] - z, z - b[3]));
                           best = Math.min(best, Math.hypot(dx, dz));
                        }
                     }
                  }

                  n[0]++;
                  boolean near = best <= WATER_NEAR;
                  n[1] += near ? 1 : 0;
                  System.out.println("WaterfrontTest near " + tier + " " + kind + " seed " + seed + " " + l + " " + plot.ward() + ": "
                     + (best == Double.MAX_VALUE ? "no water within " + r : Math.round(best) + " from the water"));
                  if (!near) {
                     far.append(' ').append(tier).append('/').append(kind).append('/').append(seed).append(' ').append(l);
                  }
               }
            }
         }
      }

      System.out.println("WaterfrontTest near the water " + n[1] + " of " + n[0] + (far.length() > 0 ? "; far:" + far : ""));
      assertTrue(n[0] >= 10, "only " + n[0] + " waterfront buildings planned");
      assertTrue(n[1] == n[0], (n[0] - n[1]) + " of " + n[0] + " waterfront buildings over " + WATER_NEAR + " from the water:" + far);
   }
}
