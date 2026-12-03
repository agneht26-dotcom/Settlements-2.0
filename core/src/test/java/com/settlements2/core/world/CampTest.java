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
 * M8's first step (docs/PILLAGERS.md; the user's picks of 2026-10-15): the pillagers' scout camps (P1), placed by the
 * atlas (P-1) away from the villagers' towns, and built: dark wool tents round a fire, a lookout on posts, the leader's
 * chest of loot.
 */
class CampTest {
   @Test
   void scoutCampsPlacedAndBuilt() {
      // Placed: in the atlas, CAMP_APART from the towns' walls and up.
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 3, 3200.0);
      Atlas.Options o = new Atlas.Options();
      o.half = 3000.0;
      Atlas atlas = Atlas.plan(land, 42L, o);
      int camps = 0;
      int outposts = 0;
      int near = 0;
      int overlaps = 0;
      int hideouts = 0;
      int woods = 0;
      for (Atlas.Site c : atlas.sites) {
         // (The bandits' hideouts apart: outside the pillagers' one in four.)
         if (c.tier() == Tier.HIDEOUT) {
            hideouts++;
            woods += land.forest(c.x(), c.z()) ? 1 : 0;
            continue;
         }

         if (!c.tier().pillager) {
            continue;
         }

         camps++;
         outposts += c.tier() == Tier.OUTPOST ? 1 : 0;
         for (Atlas.Site t : atlas.sites) {
            if (!t.tier().pillager && t.tier().ordinal() >= Tier.TOWN.ordinal() && Math.hypot(t.x() - c.x(), t.z() - c.z()) < t.reach() * 0.5 + Atlas.CAMP_APART - 1) {
               near++;
            }

            // (No pillagers' land on a villagers' settlement's, of any size: the 29th list's 1a.6, "pillager settlements
            // further away from the villager settlements, right now they are overlaping"; an outpost's reach as the
            // atlas spaces it, Atlas.closer.)
            if (!t.tier().pillager && c.tier() != Tier.HIDEOUT && c.tier() != Tier.COVE && Math.hypot(t.x() - c.x(), t.z() - c.z()) < t.reach() + c.reach() * (c.tier() == Tier.OUTPOST ? 0.8 : 1.0) - 1) {
               overlaps++;
            }
         }
      }

      Map<Tier, Integer> kinds = new java.util.TreeMap<>();
      for (Atlas.Site c : atlas.sites) {
         kinds.merge(c.tier(), 1, Integer::sum);
      }

      System.out.println("CampTest: the atlas's sites by tier: " + kinds);

      // Built: a few camps on plains.
      Map<Material, Integer> n = new HashMap<>();
      int built = 0;
      int tents = 0;
      Map<String, Integer> scoutLots = new java.util.TreeMap<>();
      int scoutSet = 0;
      for (int seed = 1; seed <= 4; seed++) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.SCOUT_CAMP, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         int[] b = build.bounds();
         int before = n.getOrDefault(Material.TENT_CLOTH, 0);
         tents += (int)build.plan.plots().stream().filter(q -> "tent".equals(q.use())).count();
         lots(settled.blocks(), scoutLots);
         java.util.Set<String> set = new java.util.HashSet<>();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Block k : work.blocks) {
                  n.merge(k.material(), 1, Integer::sum);
               }

               set(work, set);
            }
         }

         scoutSet += set.size();
         built += n.getOrDefault(Material.TENT_CLOTH, 0) > before ? 1 : 0;
      }

      System.out.println("CampTest: " + camps + " pillager sites in the atlas (" + near + " too near a town, " + overlaps + " on a villagers' settlement's land); built " + built + " of 4 (" + tents + " tents): cloth "
         + n.getOrDefault(Material.TENT_CLOTH, 0) + ", poles " + n.getOrDefault(Material.TENT_POLE, 0) + ", fires " + n.getOrDefault(Material.FIRE_BASKET, 0)
         + ", seats " + n.getOrDefault(Material.LOG_STACK, 0) + ", chests " + n.getOrDefault(Material.LOOT_CHEST, 0) + "; Gemini's lots " + scoutLots + ", "
         + scoutSet + " templates set");
      assertTrue(camps >= 3, camps + " scout camps");
      assertTrue(near == 0, near + " camps too near a town");
      assertTrue(overlaps == 0, overlaps + " pillagers' sites on a villagers' settlement's land");
      assertTrue(built == 4 && tents >= 12, built + " of 4 camps built, " + tents + " tents");
      assertTrue(n.getOrDefault(Material.FIRE_BASKET, 0) == 4 && n.getOrDefault(Material.LOOT_CHEST, 0) == 4, "a fire and a leader's chest each");
      // (Since Gemini's merge, 2026-11-04: the lookout is his bastion watchtower, beside the command tent; each lot gets its template.)
      assertTrue(scoutLots.getOrDefault("pillager_watchtower_bastion_small", 0) == 4 && scoutLots.getOrDefault("pillager_command_tent_small", 0) == 4,
         "a bastion and a command tent each: " + scoutLots);
      assertTrue(scoutSet == sum(scoutLots), scoutSet + " templates set on " + sum(scoutLots) + " lots");
      assertTrue(n.getOrDefault(Material.LANTERN_HANGING, 0) + n.getOrDefault(Material.LAMP_PILLAR, 0) == 0, "no street lamps in a camp");
      // (Outposts after the villages, in the room left: none on some maps, the user's pick "Big sites, then villages" of
      // 2026-11-03; war camps, fortresses and the citadel before them.)
      assertTrue(kinds.getOrDefault(Tier.WAR_CAMP, 0) >= 1 && kinds.getOrDefault(Tier.FORTRESS, 0) >= 1, kinds + " in the atlas");
      assertTrue(kinds.getOrDefault(Tier.CITADEL, 0) >= 1, "a citadel in the atlas");
      assertTrue(hideouts >= 2 && woods * 2 >= hideouts, hideouts + " hideouts in the atlas, " + woods + " of them in the woods");
      // About one pillagers' site for every six settlements (the user's pick "1 in 6", 2026-11-03; it was one in four).
      int villagers = (int)atlas.sites.stream().filter(q -> !q.tier().pillager).count();
      assertTrue(camps * 5 <= villagers && camps * 8 >= villagers, camps + " pillager sites for " + villagers + " settlements");
      // P2 outposts: the watchtower's template in each chunk it reaches, tents, a palisade; since the redesign (2026-11-03)
      // a village's plan round its green, Gemini's five buildings' lots (PillagerKinds) in place of the cage and targets.
      Map<Material, Integer> m = new HashMap<>();
      int towers = 0;
      int towerChunks = 0;
      Map<String, Integer> gemini = new java.util.TreeMap<>();
      int outpostSet = 0;
      Map<String, Integer> outpostKinds = new java.util.TreeMap<>();
      for (int seed = 1; seed <= 3; seed++) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.OUTPOST, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         lots(settled.blocks(), gemini);
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         int[] b = build.bounds();
         java.util.Set<String> origins = new java.util.HashSet<>();
         java.util.Set<String> set = new java.util.HashSet<>();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Block k : work.blocks) {
                  m.merge(k.material(), 1, Integer::sum);
               }

               for (ChunkWork.Template t : work.templates) {
                  if (!t.prebuilt()) {
                     towerChunks++;
                     origins.add(t.id() + " " + t.x() + " " + t.y() + " " + t.z() + " " + t.rotation());
                  }
               }

               set(work, set);
            }
         }

         towers += origins.size();
         outpostSet += set.size();
         for (String t : set) {
            outpostKinds.merge(t.split(" ")[0].replaceAll("^.*:", "").replaceAll("_(cold|hot|normal)$", ""), -1, Integer::sum);
         }
      }

      Map<String, Integer> outpostUnset = new java.util.TreeMap<>(gemini);
      outpostKinds.forEach((k, v) -> outpostUnset.merge(k, v, Integer::sum));
      outpostUnset.values().removeIf(v -> v == 0);
      System.out.println("CampTest: OUTPOST lots without their template: " + outpostUnset);
      System.out.println("CampTest: " + outposts + " outposts in the atlas; built 3: " + towers + " watchtowers over " + towerChunks + " chunks, Gemini's lots "
         + gemini + " (" + outpostSet + " templates set), tent cloth " + m.getOrDefault(Material.TENT_CLOTH, 0)
         + ", palisade " + m.getOrDefault(Material.PILLAGER_STAKE, 0) + " stakes, " + m.getOrDefault(Material.PILLAGER_SPIKE, 0) + " spikes, "
         + m.getOrDefault(Material.OMINOUS_BANNER, 0) + " banners, chests " + m.getOrDefault(Material.LOOT_CHEST, 0));
      assertTrue(towers == 3 && towerChunks >= 3, towers + " watchtowers (one each, the same in every chunk), in " + towerChunks + " chunks");
      // (One building may lack room in one of the three: 17 of 18 since the bastion joined them, 2026-11-04.)
      assertTrue(sum(gemini) >= 3 * asked(Tier.OUTPOST) - 1 && outpostSet == sum(gemini) && m.getOrDefault(Material.TENT_CLOTH, 0) > 0
         && m.getOrDefault(Material.PILLAGER_STAKE, 0) > 0 && m.getOrDefault(Material.LOOT_CHEST, 0) == 3, "an outpost's pieces: " + sum(gemini) + " lots of "
         + 3 * asked(Tier.OUTPOST) + " asked, " + outpostSet + " set, cloth " + m.getOrDefault(Material.TENT_CLOTH, 0) + ", chests "
         + m.getOrDefault(Material.LOOT_CHEST, 0) + "; unset " + outpostUnset + "; " + gemini);
      // (1.0's pillager palisade, citadel_4: spiked, a fence and a bar on each outer stake, and its ominous banners.)
      assertTrue(m.getOrDefault(Material.PILLAGER_SPIKE, 0) > 0 && m.getOrDefault(Material.PILLAGER_SPIKE, 0).equals(m.getOrDefault(Material.PILLAGER_SPIKE_BAR, 0))
         && m.getOrDefault(Material.OMINOUS_BANNER, 0) > 0 && m.getOrDefault(Material.PALISADE_TIP, 0) == 0, "the outposts' palisades 1.0's");
      // P3 war camps, P4 fortresses, P5 citadels since the redesign (docs/PILLAGERS-REDESIGN.md) and Gemini's merge
      // (2026-11-04): a village's, a market town's and a town's plan, tents, the walls by site (PillagerKinds.walls), the
      // buildings each asks for (PillagerKinds.wants, its centre, the citadel's fort) on lots of their own, each lot with
      // its template set (one that fits: none left empty).
      for (Tier tier : new Tier[]{Tier.WAR_CAMP, Tier.FORTRESS, Tier.CITADEL}) {
         Map<Material, Integer> w = new HashMap<>();
         Map<String, Integer> lots = new java.util.TreeMap<>();
         int siteTents = 0;
         int gates = 0;
         int walls = 0;
         int set = 0;
         int coarse = 0;
         int paths = 0;
         java.util.List<String> setKinds = new java.util.ArrayList<>();
         for (int seed = 1; seed <= 2; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            java.util.List<java.util.List<double[]>> fires = build.plan.plots().stream().filter(q -> "campfire".equals(q.use())).map(q -> q.outline()).toList();
            siteTents += (int)build.plan.plots().stream().filter(q -> "tent".equals(q.use())).count();
            gates += build.walls.gates.size();
            walls += build.walls.towers.size();
            lots(settled.blocks(), lots);
            java.util.Set<String> placed = new java.util.HashSet<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  for (ChunkWork.Block k : work.blocks) {
                     w.merge(k.material(), 1, Integer::sum);
                  }

                  for (ChunkWork.Column col : work.columns) {
                     coarse += col.top() == Material.YARD_COARSE ? 1 : 0;
                     paths += col.top() == Material.DIRT_PATH && fires.stream().noneMatch(f -> Shapes.inside(f, col.x() + 0.5, col.z() + 0.5)) ? 1 : 0;
                  }

                  set(work, placed);
               }
            }

            set += placed.size();
            for (String t : placed) {
               setKinds.add(t.split(" ")[0].replaceAll("^.*:", "").replaceAll("_(cold|hot|normal)$", "") + " " + seed + " " + t);
            }
         }

         Map<String, Integer> unset = new java.util.TreeMap<>(lots);
         for (String k : setKinds) {
            unset.merge(k.split(" ")[0], -1, Integer::sum);
         }

         unset.values().removeIf(v -> v == 0);
         System.out.println("CampTest: " + tier + " lots without their template: " + unset);
         System.out.println("CampTest: " + tier + " built 2: " + siteTents + " tents, " + gates + " gates, " + walls + " towers; Gemini's lots " + sum(lots) + " of "
            + 2 * asked(tier) + " asked, " + set + " templates set: " + lots + "; palisade " + w.getOrDefault(Material.PILLAGER_STAKE, 0) + ", wall "
            + w.getOrDefault(Material.WALL, 0) + ", chests " + w.getOrDefault(Material.LOOT_CHEST, 0));
         assertTrue(siteTents >= 30, siteTents + " tents in two " + tier);
         assertTrue(gates >= 2, gates + " gates in two " + tier);
         assertTrue(sum(lots) >= 2 * asked(tier) - 2, sum(lots) + " of " + 2 * asked(tier) + " buildings asked in two " + tier + ": " + lots);
         assertTrue(set == sum(lots), set + " templates set on " + sum(lots) + " lots in two " + tier);
         // (Its paths coarse dirt, the 29th list's 1a.44: dirt path on its ground only round a fire.)
         System.out.println("CampTest: " + tier + " ground: coarse dirt " + coarse + ", dirt path off the fires " + paths + "; ominous banners "
            + w.getOrDefault(Material.OMINOUS_BANNER, 0));
         assertTrue(coarse > 0 && paths == 0, "coarse dirt " + coarse + ", dirt path off the fires " + paths + " in two " + tier);
         if (tier != Tier.WAR_CAMP) {
            assertTrue(w.getOrDefault(Material.WALL, 0) > 0 && walls >= 8, "the town wall round two " + tier);
            // (No flag or banner of a colour on its wall's towers, only the raid captain's banners: the 29th list's 1a.50, "no
            // flags on top of pillager structures, only ominous banner".)
            assertTrue(w.getOrDefault(Material.FLAG_CLOTH, 0) == 0 && w.getOrDefault(Material.WALL_BANNER, 0) == 0 && w.getOrDefault(Material.OMINOUS_BANNER, 0) > 0,
               "flags " + w.getOrDefault(Material.FLAG_CLOTH, 0) + ", banners " + w.getOrDefault(Material.WALL_BANNER, 0) + ", ominous banners "
                  + w.getOrDefault(Material.OMINOUS_BANNER, 0) + " in two " + tier);
         }
      }
      // P-11 bandits' hideouts: tents round a fire (no log shacks, no lookout: 1a.38), the chief's chest with the map to
      // the stash, the stash buried; on a hamlet's plan since the redesign (step 7, 2026-11-04).
      for (boolean early : new boolean[]{true}) {
         try {
            Map<Material, Integer> h = new HashMap<>();
            int shacks = 0;
            int hideTents = 0;
            int hideBuildings = 0;
            int hideTowers = 0;
            double towersApart = Double.MAX_VALUE;
            int lookouts = 0;
            int maps = 0;
            int buried = 0;
            int aimed = 0;
            for (int seed = 1; seed <= 3; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.HIDEOUT, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               // (Or Gemini's pirate buildings in their place, 1a.47.)
               shacks += (int)build.plan.plots().stream().filter(p -> "shack".equals(p.use()) || p.landmark() != null && p.landmark().startsWith("pirate_")).count();
               hideTents += (int)build.plan.plots().stream().filter(p -> "tent".equals(p.use())).count();
               // (Gemini's buildings along the row and its two watchtowers, 1f.12.)
               java.util.List<double[]> ends = build.plan.plots().stream().filter(p -> p.landmark() != null && p.landmark().startsWith("pillager_watchtower_bastion_"))
                  .map(p -> Shapes.centre(p.footprint() != null ? p.footprint() : p.outline())).toList();
               hideBuildings += (int)build.plan.plots().stream().filter(p -> p.landmark() != null && p.landmark().startsWith("pillager_")
                  && !com.settlements2.core.city.PillagerKinds.work(p.landmark())).count();
               hideTowers += ends.size();
               if (ends.size() == 2) {
                  towersApart = Math.min(towersApart, Math.hypot(ends.get(0)[0] - ends.get(1)[0], ends.get(0)[1] - ends.get(1)[1]));
               }
               lookouts += (int)build.plan.plots().stream().filter(p -> "lookout".equals(p.use())).count();
               int[] stash = null;
               for (var p : build.plan.plots()) {
                  if ("stash".equals(p.use())) {
                     double[] box = Shapes.box(p.footprint());
                     stash = new int[]{(int)Math.floor(box[0]), (int)Math.floor(box[1])};
                  }
               }

               int[] b = build.bounds();
               for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
                  for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                     ChunkWork work = build.chunk(cx, cz, real);
                     for (ChunkWork.Block k : work.blocks) {
                        h.merge(k.material(), 1, Integer::sum);
                        buried += k.material() == Material.LOOT_CHEST && stash != null && k.x() == stash[0] && k.z() == stash[1] ? 1 : 0;
                     }

                     for (ChunkWork.TreasureMap map : work.maps) {
                        maps++;
                        aimed += stash != null && map.tx() == stash[0] && map.tz() == stash[1] ? 1 : 0;
                     }
                  }
               }
            }

            System.out.println("CampTest: " + (early ? "redesigned " : "") + "hideouts in the atlas " + hideouts + " (" + woods + " in the woods); built 3: " + hideTents + " tents, " + shacks + " shacks, " + lookouts + " lookouts, maps " + maps
               + " (" + aimed + " to their stash), stashes buried " + buried + ", chests " + h.getOrDefault(Material.LOOT_CHEST, 0));
            System.out.println("CampTest: hideouts' buildings " + hideBuildings + " (watchtowers " + hideTowers + ", the nearest pair " + towersApart + " apart)");
            assertTrue(hideTents >= 3 && shacks == 0 && lookouts == 0, hideTents + " tents, " + shacks + " shacks, " + lookouts + " lookouts in three hideouts");
            assertTrue(hideBuildings >= 12 && hideTowers >= 5 && towersApart >= 30.0 && towersApart <= 110.0, hideBuildings + " buildings, " + hideTowers + " watchtowers (pair "
               + towersApart + " apart) in three hideouts");
            assertTrue(maps == 3 && aimed == 3 && buried == 3, maps + " maps, " + aimed + " to their stash, " + buried + " stashes buried");
            assertTrue(h.getOrDefault(Material.LOOT_CHEST, 0) == 6, "the chief's chest and the stash each");
         } finally {
         }
      }
   }

   @Test
   void pirateCoves() {
      // P-12: placed on the sea coast by the atlas; a beached hull with the chief's chest and the map to the stash,
      // shacks on stilts, a fire, the stash buried inland.
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, 5, 3200.0);
      Atlas.Options o = new Atlas.Options();
      o.half = 3000.0;
      // (Three atlases' coves: since 1m.34 keeps the coves 1000 clear of the towns' lands and the royal roads, one coast
      // holds one to three, and the first atlas's three have no room on their shores for the battery.)
      java.util.List<Atlas.Site> coves = new java.util.ArrayList<>();
      for (long seed : new long[]{42L, 45L, 47L}) {
         coves.addAll(Atlas.plan(land, seed, o).sites.stream().filter(s -> s.tier() == Tier.COVE).toList());
      }
      // (The redesign's: its pieces on the shore as before, a hamlet's shacks inland, step 7b 2026-11-04; the old cove's
      // is no longer planned since Gemini's merge.)
      for (boolean early : new boolean[]{true}) {
         try {
            Map<Material, Integer> m = new HashMap<>();
            int hulls = 0;
            int stilts = 0;
            int maps = 0;
            int aimed = 0;
            int buried = 0;
            int shore = 0;
            Map<String, Integer> pieces = new HashMap<>();
            int boats = 0;
            int shacks = 0;
            int towers = 0;
            int looks = 0;
            for (Atlas.Site site : coves.subList(0, Math.min(5, coves.size()))) {
               var settled = SettlementPlanner.builtIn().plan(land, site.x(), site.z(), Tier.COVE, site.seed());
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
               };
               int[] stash = null;
               for (var p : build.plan.plots()) {
                  // (The cove redone, PC-1 to PC-11, 2026-10-17: the careened ship in the old hull's place, and the rest.)
                  hulls += "careen".equals(p.use()) ? 1 : 0;
                  stilts += "stilts".equals(p.use()) ? 1 : 0;
                  shacks += "shack".equals(p.use()) || p.landmark() != null && p.landmark().startsWith("pirate_") ? 1 : 0;
                  towers += "pillager_watchtower_small".equals(p.landmark()) ? 1 : 0;
                  pieces.merge(p.use(), 1, Integer::sum);
                  // (The treasure buried, or in the cove's cave: stage B.)
                  if (("stash".equals(p.use()) || "cavechest".equals(p.use())) && stash == null) {
                     double[] box = Shapes.box(p.footprint());
                     stash = new int[]{(int)Math.floor(box[0]), (int)Math.floor(box[1])};
                  }

                  // (The careened ship lies near the water: a sea block within 16 of her middle.)
                  if ("careen".equals(p.use())) {
                     double[] c = Shapes.centre(p.footprint());
                     boolean wet = false;
                     for (int k = 0; k < 16 && !wet; k++) {
                        wet = land.water(c[0] + Math.cos(k * Math.PI / 8.0) * 16.0, c[1] + Math.sin(k * Math.PI / 8.0) * 16.0);
                     }

                     shore += wet ? 1 : 0;
                  }
               }

               int[] b = build.bounds();
               for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
                  for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                     ChunkWork work = build.chunk(cx, cz, real);
                     for (ChunkWork.Block k : work.blocks) {
                        m.merge(k.material(), 1, Integer::sum);
                        buried += k.material() == Material.LOOT_CHEST && stash != null && k.x() == stash[0] && k.z() == stash[1] ? 1 : 0;
                     }

                     for (ChunkWork.Thing t : work.things) {
                        boats += t.kind() == ChunkWork.Thing.BOAT ? 1 : 0;
                     }

                     for (ChunkWork.Template t : work.templates) {
                        looks += t.id().contains("pillager_watchtower_small") && t.id().endsWith(Prebuilt.COVE) ? 1 : 0;
                     }

                     for (ChunkWork.TreasureMap map : work.maps) {
                        maps++;
                        aimed += stash != null && map.tx() == stash[0] && map.tz() == stash[1] && "pirates".equals(map.kind()) ? 1 : 0;
                     }
                  }
               }
            }

            System.out.println("CampTest: " + (early ? "redesigned (" + shacks + " shacks inland) " : "") + "coves in three atlases of the coast " + coves.size() + "; built " + Math.min(5, coves.size()) + ": hulls " + hulls + " ("
               + shore + " by the water), shacks on stilts " + stilts + ", maps " + maps + " (" + aimed + " to their stash), stashes buried " + buried
               + ", chests " + m.getOrDefault(Material.LOOT_CHEST, 0) + ", ladders " + m.getOrDefault(Material.LADDER, 0));
            assertTrue(coves.size() >= 2, coves.size() + " coves on the coast");
            System.out.println("CampTest: the coves' pieces " + new java.util.TreeMap<>(pieces) + "; boats " + boats + ", wreck timber "
               + m.getOrDefault(Material.WRECK, 0) + ", docks " + m.getOrDefault(Material.DOCK, 0));
            // Stage B: a pier with its boats and a boardwalk in the coves, a wreck and a cave where the shore allows.
            assertTrue(pieces.getOrDefault("pier", 0) >= 1 && boats >= 1, "no pier with boats in the coves: " + pieces + ", boats " + boats);
            assertTrue(pieces.getOrDefault("walk", 0) >= 2, "boardwalks " + pieces.getOrDefault("walk", 0));
            assertTrue(pieces.getOrDefault("wreck", 0) == 0 || m.getOrDefault(Material.WRECK, 0) > 0, "a wreck planned but not built");
            assertTrue(hulls >= 2 && shore == hulls && stilts >= 3, hulls + " careened ships (" + shore + " by the water), " + stilts + " shacks on stilts");
            for (String use : new String[]{"rumtavern", "store", "battery", "gallows", "captain", "crowsnest"}) {
               assertTrue(pieces.getOrDefault(use, 0) >= 1, "no " + use + " in " + Math.min(5, coves.size()) + " coves: " + pieces);
            }

            int captains = pieces.getOrDefault("captain", 0);
            assertTrue(maps == captains && aimed == maps && buried >= captains, maps + " maps, " + aimed + " to their stash, " + buried + " stashes buried");
            if (early) {
               assertTrue(shacks >= 2, shacks + " shacks or pirate buildings inland in the redesigned coves");
               // (1a.41: one or two of our watchtowers in each, in the pirates' look.)
               System.out.println("CampTest: the coves' towers " + towers + ", their chunks' templates in the pirates' look " + looks);
               assertTrue(towers >= Math.min(5, coves.size()) && looks >= towers, towers + " towers (" + looks + " template parts in the pirates' look) in "
                  + Math.min(5, coves.size()) + " coves");
            }
         } finally {
         }
      }
   }

   /** A site's lots of Gemini's buildings (PillagerKinds.landmark), counted by kind into `into`. */
   private static void lots(com.settlements2.core.city.CityPlan plan, Map<String, Integer> into) {
      for (var p : plan.plots()) {
         if (p.landmark() != null && p.landmark().startsWith(com.settlements2.core.city.fabric.Landmarks.PILLAGER)) {
            into.merge(p.landmark(), 1, Integer::sum);
         }
      }
   }

   /** The prebuilt templates of Gemini's pillager buildings a chunk sets, by origin, into `into`. */
   private static void set(ChunkWork work, java.util.Set<String> into) {
      for (ChunkWork.Template t : work.templates) {
         // (Gemini's buildings on their lots; not the spiked gatehouses on the palisades' gates, GateHousesTest's.)
         if (t.prebuilt() && t.id().contains(":pillager_") && !t.id().contains("spiked_gatehouse")) {
            into.add(t.id() + " " + t.x() + " " + t.y() + " " + t.z());
         }
      }
   }

   private static int sum(Map<String, Integer> counts) {
      return counts.values().stream().mapToInt(Integer::intValue).sum();
   }

   /** How many of Gemini's buildings a site of this tier asks for: its wants, its centre, the citadel's fort and keep. */
   private static int asked(Tier tier) {
      int n = com.settlements2.core.city.PillagerKinds.wants(tier).stream().mapToInt(com.settlements2.core.city.PillagerKinds.Want::count).sum();
      n += com.settlements2.core.city.PillagerKinds.centre(tier) != null ? 1 : 0;
      return tier == Tier.CITADEL ? n + com.settlements2.core.city.PillagerKinds.CITADEL_FORT_INSIDE.size() + 1 : n;
   }
}
