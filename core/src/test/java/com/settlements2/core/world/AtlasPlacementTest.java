/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The 36th list's 1h.11 (the user: "biggest first, like capital, 1 of each type, then city ... once one of each is done
 * then fill in the rest with the appropriate numbers"; picks in docs/picks/list36-doubts-2026-11-12.json): every tier
 * gets a site where there is room, even one whose usual number rounds to none in a small area; each tier's first sites
 * go to the kinds of place its land offers (here a small cold corner gets its share before the rest fill up), within
 * the usual numbers; the same land and seed give the same atlas.
 */
class AtlasPlacementTest {
   @Test
   void oneOfEachTierThenEachKindThenTheRest() {
      double half = 2000.0;
      TerrainSource hills = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 3, half + 200.0);
      // (Cold in the far corner only, a ninth of the area or so; temperate elsewhere.)
      TerrainSource land = new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return hills.height(x, z);
         }

         @Override
         public int seaLevel() {
            return hills.seaLevel();
         }

         @Override
         public double waterSurface(double x, double z) {
            return hills.waterSurface(x, z);
         }

         @Override
         public boolean forest(double x, double z) {
            return hills.forest(x, z);
         }

         @Override
         public int climate(double x, double z) {
            return x > COLD * half && z > COLD * half ? Style.Climate.COLD.ordinal() : Style.Climate.TEMPERATE.ordinal();
         }
      };

      Atlas.Options o = new Atlas.Options();
      o.half = half;
      Atlas atlas = Atlas.plan(land, 11L, o);
      Map<Tier, Integer> count = new EnumMap<>(Tier.class);
      Map<Tier, Integer> cold = this.inCorner(atlas, half, count);
      // (The same land with no climate known: every place one kind for it, the sites by their land's score alone.)
      Map<Tier, Integer> blind = this.inCorner(Atlas.plan(hills, 11L, o), half, new EnumMap<>(Tier.class));
      System.out.println("AtlasPlacementTest: " + atlas.sites.size() + " sites " + count + ", in the cold corner " + cold + "; with no climate known " + blind);
      double area = 4.0 * half * half;
      // The citadel's usual number rounds to none here (one per 6000 square): now one where it finds room. (A city finds
      // none beside the capital in so small a square: "spawned or not".)
      assertTrue(Math.round(area / (6000.0 * 6000.0)) == 0, "a citadel would round to none");
      assertTrue(count.getOrDefault(Tier.CITADEL, 0) >= 1, "a citadel all the same: " + count);
      assertEquals(1, count.getOrDefault(Tier.CAPITAL, 0), "one capital, its usual number");
      for (Tier t : new Tier[]{Tier.TOWN, Tier.MARKET_TOWN, Tier.VILLAGE, Tier.HAMLET, Tier.FORTRESS, Tier.WAR_CAMP, Tier.OUTPOST, Tier.SCOUT_CAMP}) {
         assertTrue(count.getOrDefault(t, 0) >= 1, "at least one " + t + ": " + count);
      }

      // The small cold corner: more tiers send a site there when its climate is known (each tier's first of that kind).
      assertTrue(cold.size() > blind.size(), "more tiers in the cold corner with the climate known: " + cold + " against " + blind);
      // No tier past its usual number (at least one): the user's "Keep the usual counts".
      for (Map.Entry<Tier, Integer> e : count.entrySet()) {
         long usual = Math.max(1L, Math.round(area / areaPer(e.getKey())));
         assertTrue(e.getValue() <= usual, e.getKey() + " " + e.getValue() + " past its usual " + usual);
      }

      assertEquals(atlas.sites, Atlas.plan(land, 11L, o).sites, "the same again");
   }

   /** The cold corner: past this share of the half-size in x and z. */
   private static final double COLD = 0.45;

   /** The sites of each tier in the cold corner; each tier's count into `count`. */
   private Map<Tier, Integer> inCorner(Atlas atlas, double half, Map<Tier, Integer> count) {
      Map<Tier, Integer> cold = new EnumMap<>(Tier.class);
      for (Atlas.Site s : atlas.sites) {
         count.merge(s.tier(), 1, Integer::sum);
         if (s.x() > COLD * half - 32.0 && s.z() > COLD * half - 32.0) {
            cold.merge(s.tier(), 1, Integer::sum);
         }
      }

      return cold;
   }

   /** Atlas.areaPer's (private there) for the tiers this test counts. */
   private static double areaPer(Tier tier) {
      return switch (tier) {
         case HAMLET -> 1300.0 * 1300.0;
         case VILLAGE -> 1100.0 * 1100.0;
         case MARKET_TOWN -> 1200.0 * 1200.0;
         case TOWN -> 2000.0 * 2000.0;
         case CITY -> 6000.0 * 6000.0 / 2.5;
         case CAPITAL, CITADEL -> 6000.0 * 6000.0;
         case SCOUT_CAMP -> 2530.0 * 2530.0;
         case OUTPOST -> 3450.0 * 3450.0;
         case WAR_CAMP -> 3800.0 * 3800.0;
         case FORTRESS -> 4500.0 * 4500.0;
         case HIDEOUT, COVE -> 2400.0 * 2400.0;
      };
   }
}
