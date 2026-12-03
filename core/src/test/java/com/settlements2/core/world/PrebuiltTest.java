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
import org.junit.jupiter.api.Test;

/**
 * ChatGPT's prebuilt landmarks (Prebuilt; picks of 2026-10-29): the catalogue holds every template of the pack, and the
 * towns' small public works (wells, latrines, middens about every 100 blocks, washhouses every 200) are given lots their template fits, set inside the lot, turned to its street.
 */
class PrebuiltTest {
   @Test
   void catalogue() {
      // (198 of ChatGPT's, 153 of ours since 0y.4, 6 nobles' mansions since 2026-11-03; Gemini's 182 since 2026-11-04:
      // 132 pillager buildings incl. both watchtowers, 6 pillager captain's, 44 pirate; 12 pillager public works of ours
      // since 2026-11-07, 1a.23; the small works' 18 rich copies since 2026-11-09, 1a.18; 183 rich copies of 26 landmark and
      // trade kinds since 2026-11-10, set in the rich wards only; 84 market stalls of ours since 2026-11-10 night, 1g.2: the
      // canopy and the booth for 14 trades in 3 climates, tools/claude/market_stalls.py; the other 17 trades' 102 templates
      // and their 102 rich copies since 2026-11-12, ChatGPT's with Gemini's interiors where they passed; less the five big
      // workshops' "works" forms, 15 and their 15 rich copies, backed up in docs/backup/works-forms-2026-11-12/ the same night;
      // our two dock houses since 2026-11-13, dock_town and dock_village in 3 climates, set by DockSlips at the main dock;
      // the market square's 8 pieces in 3 climates since 2026-11-16, tools/claude/market_square.py: fountain, cart,
      // weighing beam, bench, lamp post and three heaps of goods (the well-house and the pens dropped the same day, the
      // user's word), and a hitching post (a rail, a trough and hay) in 3 climates; the village green's 19 trees and ponds and the
      // farmland's barn, hay stack and scarecrow in 3 climates, tools/claude/green_trees.py and farm_templates.py.)
      // (The roadside dock hamlets' drying rack in 3 climates since 2026-11-18, tools/claude/drying_rack.py.)
      assertEquals(1074, Prebuilt.ALL.size());
      // (Every plain form of a kind with rich copies has its copy: Prebuilt.forms takes only the copies in a rich ward, so a
      // missing one would leave a rich ward's lot of that form empty; the user, 2026-11-10, calcite by the ward.)
      java.util.Set<String> ids = new java.util.HashSet<>();
      java.util.Set<String> withCopies = new java.util.HashSet<>();
      for (Prebuilt.Entry e : Prebuilt.ALL) {
         ids.add(e.id());
         if (e.id().contains(Prebuilt.RICH_FORM)) {
            withCopies.add(e.kind());
         }
      }

      assertEquals(46, withCopies.size(), "kinds with rich copies " + withCopies);
      for (Prebuilt.Entry e : Prebuilt.ALL) {
         if (withCopies.contains(e.kind()) && !e.id().contains(Prebuilt.RICH_FORM)) {
            String copy = e.id().replaceAll("_(cold|hot|normal)$", "_rich_$1");
            assertTrue(ids.contains(copy), e.id() + " has no rich copy");
         }
      }
      for (String kind : new String[]{"well", "latrine", "midden", "washhouse", "village_pavilion", "stable", "ropewalk", "drying_rack"}) {
         for (Style.Climate c : Style.Climate.values()) {
            assertTrue(!Prebuilt.of(kind, c).isEmpty(), kind + " " + c);
         }
      }
   }

   /**
    * A landmark's look by the place round it (the user, 2026-11-10): its rich copy in the rich wards only, the town's look
    * (Prebuilt.TOWN) inside a town's walls only, neither in a village.
    */
   @Test
   void lookByWard() {
      int[] n = new int[4];
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.VILLAGE}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 2, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 2);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         int[] b = build.bounds();
         int town = 0;
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Template t : build.chunk(cx, cz, real).templates) {
                  town += t.prebuilt() && t.id().endsWith(Prebuilt.TOWN) ? 1 : 0;
               }
            }
         }

         for (var e : build.prebuilt.entrySet()) {
            if (e.getValue().isEmpty()) {
               continue;
            }

            // (A wizard tower in a mage tower's place is kept under -1 - its lot: LandmarkLayout.placed.)
            CityPlan.Plot plot = build.plan.plots().get(e.getKey() >= 0 ? e.getKey() : -1 - e.getKey());
            boolean copy = e.getValue().get().entry().id().contains(Prebuilt.RICH_FORM);
            boolean rich = Houses.RICH.contains(plot.ward());
            assertTrue(!copy || rich, tier + ": a rich copy " + e.getValue().get().entry().id() + " in the " + plot.ward() + " ward");
            n[copy ? 0 : 1]++;
         }

         if (tier == Tier.VILLAGE) {
            assertEquals(0, town, "village templates in the town's look");
         } else {
            assertTrue(town > 0, tier + ": no template in the town's look");
            n[2] += town;
         }
      }

      System.out.println("PrebuiltTest lookByWard: rich copies " + n[0] + ", plain " + n[1] + ", town-look template parts " + n[2]);
      assertTrue(n[0] > 0, "no rich copy placed in a town's or city's rich wards");
   }

   @Test
   void townSmallWorksFit() {
      java.util.Map<String, int[]> n = new java.util.TreeMap<>();
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER};
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed - 1], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (!Prebuilt.has(plot.landmark()) || plot.footprint() == null || build.moatPlots.contains(p)) {
                  continue;
               }
               int[] k = n.computeIfAbsent(plot.landmark(), x -> new int[2]);
               k[0]++;
               // (The chunk under the lot's middle made first: making a chunk places the templates of the lots it touches.)
               double[] c = Shapes.centre(plot.footprint());
               build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
               var placed = build.prebuilt.get(p);
               if (placed == null || placed.isEmpty()) {
                  double[] b = Shapes.box(plot.footprint());
                  System.out.println("PrebuiltTest unfit " + plot.landmark() + " " + tier + " " + Math.round(b[2] - b[0]) + "x" + Math.round(b[3] - b[1]));
                  continue;
               }
               k[1]++;
               Prebuilt.Placed w = placed.get();
               // Inside its lot, the right size for its turn, and handed to the chunk as a template.
               assertEquals(w.turns() % 2 == 0 ? w.entry().sx() : w.entry().sz(), w.w());
               assertTrue(Shapes.inside(plot.footprint(), w.x() + w.w() / 2.0, w.z() + w.d() / 2.0));
               assertEquals(build.ground.terrace(p) - w.entry().ground(), w.y());
               // (The chunk under the template's middle, as in the villages: a trimmed template, smaller than its lot, need not
               // reach the lot's middle; the user's trims of 2026-11-07.)
               ChunkWork under = build.chunk(Math.floorDiv(w.x() + w.w() / 2, 16), Math.floorDiv(w.z() + w.d() / 2, 16), real);
               assertTrue(under.templates.stream().anyMatch(t -> t.prebuilt() && t.id().replace(Prebuilt.TOWN, "").replace(Prebuilt.VILLAGE, "").replace(Prebuilt.WALLED, "").replace(Prebuilt.RICH, "").equals(w.entry().id())),
                  w.entry().id() + " not handed to its chunk");
               // (The patricians' own well in the rich palette, the user's pick "Grander"; the others plain.)
               boolean rich = Prebuilt.rich(plot);
               n.computeIfAbsent("rich well", x -> new int[2])[0] += rich ? 1 : 0;
               assertTrue(under.templates.stream().anyMatch(t -> t.id().replace(Prebuilt.TOWN, "").replace(Prebuilt.VILLAGE, "").replace(Prebuilt.WALLED, "").equals(w.entry().id() + (rich ? Prebuilt.RICH : ""))));
            }
         }
      }
      // (Every kind's count first, so a failure shows them all.)
      n.forEach((kind, k) -> System.out.println("PrebuiltTest count " + kind + " " + k[1] + " of " + k[0]));
      System.out.println("PrebuiltTest rich wells " + n.getOrDefault("rich well", new int[2])[0]);
      assertTrue(n.getOrDefault("rich well", new int[2])[0] >= 1, "no rich well");
      for (String kind : new String[]{"stable", "building_site", "mine_entrance"}) {
         int[] k = n.getOrDefault(kind, new int[2]);
         System.out.println("PrebuiltTest " + kind + " " + k[1] + " of " + k[0]);
         // (Stables and building sites inside or outside the walls, mine entrances outside, picks of 2026-10-30/31.)
         assertTrue(k[0] >= 9 && k[1] >= k[0] * 0.8, k[1] + " of " + k[0] + " " + kind + " set");
      }
      int[] trees = n.getOrDefault("tree_farm", new int[2]);
      System.out.println("PrebuiltTest tree_farm " + trees[1] + " of " + trees[0]);
      // (Tree farms in some of the woodlots round the towns, the pick of 2026-10-31.)
      assertTrue(trees[0] >= 3 && trees[1] >= trees[0] * 0.8, trees[1] + " of " + trees[0] + " tree farms set");
      for (String kind : new String[]{"well", "latrine", "midden", "washhouse"}) {
         int[] k = n.getOrDefault(kind, new int[2]);
         System.out.println("PrebuiltTest " + kind + " " + k[1] + " of " + k[0]);
         assertTrue(k[0] >= (kind.equals("washhouse") ? 3 : 9), kind + " planned: " + k[0]);
         // (One unset allowed where few are planned: the washhouses, four in twelve towns; two for them since 2026-10-31,
         // when the taverns kept from the inns (LM-2) took other lots and two of the four washhouse lots fit no template.)
         // (Middens 75% since LM-1, 2026-10-31: with fewer taverns and halls more were planned, 29, and 7 of them on squares big
         // enough but not level enough for the template, like the unset wells.)
         assertTrue(k[1] >= k[0] * (kind.equals("midden") ? 0.75 : 0.8) || k[0] - k[1] <= (kind.equals("washhouse") ? 2 : 1), k[1] + " of " + k[0] + " " + kind + " set");
      }
      // (The farmer's and the shepherd's farmsteads outside every town, a library in the cities and capitals, the mage
      // towers' squares: the picks of 2026-10-31.)
      for (String kind : new String[]{"farmer", "shepherd", "librarian", "mage_tower"}) {
         int[] k = n.getOrDefault(kind, new int[2]);
         System.out.println("PrebuiltTest " + kind + " " + k[1] + " of " + k[0]);
         assertTrue(k[0] >= (kind.equals("farmer") || kind.equals("shepherd") ? 6 : 1), kind + " planned: " + k[0]);
         if (!kind.equals("mage_tower")) {
            // (Libraries 60% since 2026-10-31: with the streets between wards six wide (0y.24) the blocks are smaller, and 3
            // of 8 library squares near a city's middle hold no level site for the template; 7 of 8 before.)
            assertTrue(k[1] >= k[0] * (kind.equals("librarian") ? 0.6 : 0.8) || k[0] - k[1] <= 1, k[1] + " of " + k[0] + " " + kind + " set");
         }
      }
   }

   /**
    * The carpenters' shops from ChatGPT's templates (TradeBuildings.PREBUILT, 2026-10-31): set inside their lots where one
    * fits, handed to the chunk, and no house of ours built on those lots; the others keep our own shop.
    */
   @Test
   void carpentersFromTemplates() {
      int planned = 0, set = 0, leftovers = 0;
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER};
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed - 1], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (!"carpenter".equals(TradeBuildings.kind(plot)) || build.moatPlots.contains(p) || build.ground.terrace(p) == Integer.MIN_VALUE) {
                  continue;
               }
               planned++;
               double[] c = Shapes.centre(plot.footprint());
               ChunkWork work = build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
               var placed = build.prebuilt.get(p);
               if (placed == null || placed.isEmpty()) {
                  continue;
               }
               set++;
               Prebuilt.Placed w = placed.get();
               assertEquals("carpenter", w.entry().kind());
               assertTrue(Shapes.inside(plot.outline(), w.x() + w.w() / 2.0, w.z() + w.d() / 2.0));
               ChunkWork at = build.chunk(Math.floorDiv(w.x() + w.w() / 2, 16), Math.floorDiv(w.z() + w.d() / 2, 16), real);
               assertTrue(at.templates.stream().anyMatch(t -> t.prebuilt() && t.id().replace(Prebuilt.TOWN, "").replace(Prebuilt.VILLAGE, "").replace(Prebuilt.WALLED, "").equals(w.entry().id())));
               // Nothing of ours inside its box above the ground (no house, shed, fence or decoration left in its rooms).
               int base = build.ground.terrace(p);
               java.util.function.IntPredicate inX = x -> x >= w.x() && x < w.x() + w.w();
               java.util.function.IntPredicate inZ = z -> z >= w.z() && z < w.z() + w.d();
               var left = at.blocks.stream().filter(k -> inX.test(k.x()) && inZ.test(k.z()) && k.y() > base).map(k -> k.material().name()).distinct().toList();
               var things = at.things.stream().filter(k -> inX.test(k.x()) && inZ.test(k.z())).count();
               if (!left.isEmpty() || things > 0) {
                  System.out.println("PrebuiltTest carpenter leftovers " + left + " things " + things);
                  leftovers++;
               }
            }
         }
      }
      System.out.println("PrebuiltTest carpenter " + set + " of " + planned);
      // (A fifth at least: the lots are narrow, the template a block and a half off the neighbours, 2026-10-31.)
      assertTrue(planned >= 10 && set >= planned / 5, set + " of " + planned + " carpenters set");
      assertEquals(0, leftovers, "carpenters with our blocks in their box");
   }

   @Test
   void villageSmallWorksFit() {
      java.util.Map<String, int[]> n = new java.util.TreeMap<>();
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER};
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed - 1], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            // (Each small work's middle so far in this village: two of a kind WORKS_APART apart, the 29th list's 1a.11.)
            java.util.Map<String, java.util.List<double[]>> works = new java.util.HashMap<>();
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (!Prebuilt.has(plot.landmark()) || plot.footprint() == null || build.moatPlots.contains(p)) {
                  continue;
               }
               int[] k = n.computeIfAbsent(plot.landmark(), x -> new int[2]);
               k[0]++;
               double[] c = Shapes.centre(plot.footprint());
               if (java.util.Set.of("well", "latrine", "midden", "washhouse", "village_pavilion").contains(plot.landmark())) {
                  for (double[] o : works.computeIfAbsent(plot.landmark(), x -> new java.util.ArrayList<>())) {
                     double d = Math.hypot(o[0] - c[0], o[1] - c[1]);
                     System.out.println("PrebuiltTest village two " + plot.landmark() + " " + tier + " seed " + seed + " " + Math.round(d) + " apart");
                     // (The lots' middles are kept apart; a footprint stands a few blocks off its lot's middle.)
                     assertTrue(d >= com.settlements2.core.city.village.VillagePlanner.WORKS_APART - 10.0,
                        "two " + plot.landmark() + "s " + Math.round(d) + " apart in " + tier + " seed " + seed);
                  }

                  works.get(plot.landmark()).add(c);
               }

               ChunkWork work = build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
               var placed = build.prebuilt.get(p);
               if (placed == null || placed.isEmpty()) {
                  double[] b = Shapes.box(plot.footprint());
                  System.out.println("PrebuiltTest unfit " + plot.landmark() + " " + tier + " " + Math.round(b[2] - b[0]) + "x" + Math.round(b[3] - b[1]));
                  continue;
               }
               k[1]++;
               Prebuilt.Placed w = placed.get();
               // Inside its lot, the right size for its turn, and handed to the chunk as a template.
               assertEquals(w.turns() % 2 == 0 ? w.entry().sx() : w.entry().sz(), w.w());
               assertTrue(Shapes.inside(plot.footprint(), w.x() + w.w() / 2.0, w.z() + w.d() / 2.0));
               assertEquals(build.ground.terrace(p) - w.entry().ground(), w.y());
               // (The chunk under the template's middle: on an odd-shaped lot it may stand off the lot's middle.)
               ChunkWork under = build.chunk(Math.floorDiv(w.x() + w.w() / 2, 16), Math.floorDiv(w.z() + w.d() / 2, 16), real);
               assertTrue(under.templates.stream().anyMatch(t -> t.prebuilt() && t.id().replace(Prebuilt.TOWN, "").replace(Prebuilt.VILLAGE, "").replace(Prebuilt.WALLED, "").replace(Prebuilt.RICH, "").equals(w.entry().id())));
            }
         }
      }
      // (Villages one of each they picked, hamlets their well: VillagePlanner.smallWorks.)
      String[] works = {"well", "latrine", "village_pavilion", "washhouse", "midden", "stable", "farmer", "shepherd"};
      for (String kind : works) {
         int[] k = n.getOrDefault(kind, new int[2]);
         System.out.println("PrebuiltTest village " + kind + " " + k[1] + " of " + k[0]);
      }
      int[] trees = n.getOrDefault("tree_farm", new int[2]);
      System.out.println("PrebuiltTest village tree_farm " + trees[1] + " of " + trees[0]);
      // (Towns only, the pick of 2026-10-31 ~09:25.)
      assertEquals(0, trees[0], "village tree farms");
      // (Wells and latrines in every village and hamlet that has the room; pavilions, washhouses and middens in the three
      // villages, on square sites cut beside a road where no lot holds one: VillagePlanner.carve.)
      // (Since the 35th list's 1g.34, at most 5 landmarks a village and 2 a hamlet: a well always, the other works picked by
      // each village's seed, so a kind may be missing from these six; VillagePlanner.keep.)
      int others = 0;
      for (String kind : works) {
         int[] k = n.getOrDefault(kind, new int[2]);
         others += kind.equals("well") ? 0 : k[0];
         assertTrue(!kind.equals("well") || k[0] >= 3, kind + " planned: " + k[0]);
         assertTrue(k[1] >= k[0] * 0.6, k[1] + " of " + k[0] + " " + kind + " set");
      }
      assertTrue(others >= 2, others + " small works besides the wells");
   }
}
