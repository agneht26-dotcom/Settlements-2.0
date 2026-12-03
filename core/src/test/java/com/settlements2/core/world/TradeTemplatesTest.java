/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Every trade's shop or workshop from its template (TradeBuildings.PREBUILT; the user, 2026-11-12: "just integrate wat
 * we previously planned for settlements 2.0"): the seventeen trades taken in then are in the catalogue in all three
 * climates, and in the towns their lots take the template where it fits (counted per trade; a lot it does not fit keeps
 * our own house).
 */
class TradeTemplatesTest {
   /** The trades taken in on 2026-11-12. */
   static final List<String> NEW = List.of("armour_shop", "weapon_shop", "tool_shop", "butcher", "fishmonger", "leather_goods", "ranger",
      "apothecary", "baker", "armourer", "weaponsmith", "toolsmith", "mason", "fletcher", "tannery", "cartographer", "fisherman");

   @Test
   void everyTradeHasItsTemplates() {
      for (String kind : NEW) {
         assertTrue(TradeBuildings.PREBUILT.containsValue(kind), kind + " not in TradeBuildings.PREBUILT");
         assertTrue(Prebuilt.has(kind), kind + " not in the catalogue");
      }
      // (Every trade of a shop and a workshop, and the fisherman, has its template now.)
      for (String t : Houses.SHOPS) {
         assertTrue(TradeBuildings.PREBUILT.containsKey(t), t);
      }
      for (String t : Houses.WORKSHOPS) {
         assertTrue(TradeBuildings.PREBUILT.containsKey(t), t);
      }
      assertTrue(TradeBuildings.PREBUILT.containsKey(Houses.FISHERMAN));
   }

   /**
    * The user's pick of 2026-11-12, "Join lots only": in the towns each big trade stands on a square of joined lots
    * (Landmarks.BIG_TRADES), its template set on it; counted per trade (a town one of each, a city two). The five too
    * wide for a town block (Landmarks.WIDE_TRADES) only in cities and capitals, on a ward's blocks joined.
    */
   @Test
   void townsSetTheTradesOnJoinedLots() {
      Map<String, int[]> n = new TreeMap<>();
      int towns = 0, houses = 0;
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS};
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 2; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed - 1], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            towns++;
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (Houses.builds(plot)) {
                  houses++;
               }
               if (plot.landmark() == null || !com.settlements2.core.city.fabric.Landmarks.BIG_TRADES.contains(plot.landmark())
                  || plot.footprint() == null || build.moatPlots.contains(p)) {
                  continue;
               }
               int[] k = n.computeIfAbsent(plot.landmark(), x -> new int[2]);
               k[0]++;
               boolean wide = com.settlements2.core.city.fabric.Landmarks.WIDE_TRADES.contains(plot.landmark());
               assertTrue(!wide || tier == Tier.CITY || tier == Tier.CAPITAL, plot.landmark() + " in a " + tier);
               double[] c = Shapes.centre(plot.footprint());
               build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
               var placed = build.prebuilt.get(p);
               if (placed != null && placed.isPresent()) {
                  assertEquals(plot.landmark(), placed.get().entry().kind());
                  k[1]++;
               } else {
                  double[] b = Shapes.box(plot.footprint());
                  System.out.println("TradeTemplatesTest unfit " + plot.landmark() + " " + tier + " " + Math.round(b[2] - b[0]) + "x" + Math.round(b[3] - b[1]));
               }
            }
         }
      }
      n.forEach((k, v) -> System.out.println("TradeTemplatesTest " + k + " " + v[1] + " of " + v[0]));
      int squares = n.values().stream().mapToInt(v -> v[0]).sum();
      int set = n.values().stream().mapToInt(v -> v[1]).sum();
      System.out.println("TradeTemplatesTest all " + set + " of " + squares + " squares in " + towns + " towns; houses " + houses);
      assertTrue(n.size() >= 12, "trades with a square: " + n.keySet());
      // (The five too wide for a town block, in the cities and capitals on joined blocks: the user's pick of 2026-11-12,
      // "Join two blocks in cities".)
      long wide = n.entrySet().stream().filter(e -> com.settlements2.core.city.fabric.Landmarks.WIDE_TRADES.contains(e.getKey()) && e.getValue()[1] > 0).count();
      System.out.println("TradeTemplatesTest wide trades set: " + wide + " of 5");
      // (2026-11-12, 2 cities and 2 capitals: placed after the small works, 3 of the five set, none in the cities (a well's,
      // latrine's, midden's or washhouse's lot in nearly every square's way); placed before them (Landmarks.wideTrades, the
      // user's pick "Five before small works"), each of the five in all four.)
      assertTrue(wide == 5, "wide trades set in the cities and capitals: " + wide + " of 5");
      assertTrue(set >= squares * 9 / 10, set + " of " + squares + " squares took their template");
   }
}
