/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.village.VillagePlan;
import com.settlements2.core.city.village.VillagePlanner;
import com.settlements2.core.terrain.PondFill;
import com.settlements2.core.terrain.TerrainSource;
import java.util.List;

/**
 * Any villager settlement, by tier (PLAN §4.1): hamlets and villages from the village planner, market towns to
 * capitals from the archetype planner. What the world builder (M4) and the realm layer (M7) call.
 */
public final class SettlementPlanner {
   /**
    * A planned settlement at its site (x, z): exactly one of city and village is set. `land` is the terrain it was
    * planned on (the world's, with its small ponds filled in): build it on the same.
    */
   public record Settlement(Tier tier, double x, double z, TerrainSource land, CityPlanner.Planned city, VillagePlan village, CityPlan camp) {
      /** The plan in block coordinates, cut to the tier's reach round the site (no neighbours). */
      public CityPlan blocks() {
         return this.blocks(Territory.alone(this.x, this.z, this.tier.reach * this.tier.landFactor()));
      }

      /** The plan in block coordinates, cut to its territory (see {@link com.settlements2.core.world.Atlas#territory}). */
      public CityPlan blocks(Territory territory) {
         if (com.settlements2.core.world.PlanCache.made(this)) {
            List<Object> others = new java.util.ArrayList<>();
            for (double[] o : territory.others() == null ? List.<double[]>of() : territory.others()) {
               others.add(java.util.Arrays.toString(o));
            }

            List<Object> key = com.settlements2.core.world.PlanCache.key("blocks", com.settlements2.core.world.PlanCache.id(this), territory.x(),
               territory.z(), territory.reach(), others);
            return com.settlements2.core.world.PlanCache.get("blocks", key, () -> this.cut(territory));
         }

         return this.cut(territory);
      }

      private CityPlan cut(Territory territory) {
         CityPlan plan = this.camp != null ? this.camp : this.city != null ? this.city.blocks() : CityPlan.ofVillage(this.village, this.tier);
         return plan.within(territory);
      }
   }

   private final CityPlanner cities;

   public SettlementPlanner(CityPlanner cities) {
      this.cities = cities;
   }

   public static SettlementPlanner builtIn() {
      return new SettlementPlanner(CityPlanner.builtIn());
   }

   /**
    * The planner for an atlas site: a sea site's (Atlas.Site.sea, LIST-40 1n.14) plans its town as a harbour where the
    * harbour fits (CityPlanner.harbours).
    */
   public static SettlementPlanner builtIn(boolean sea) {
      return new SettlementPlanner(CityPlanner.builtIn().harbours(sea));
   }

   public Settlement plan(TerrainSource terrain, double x, double z, Tier tier, long seed) {
      // (The tests plan the same towns again and again: PlanCache, never in the game.)
      if (com.settlements2.core.world.PlanCache.ON && terrain != null && terrain.getClass() == com.settlements2.core.terrain.SyntheticTerrain.class) {
         List<Object> recipes = new java.util.ArrayList<>();
         for (com.settlements2.core.city.archetype.Recipe r : this.cities.recipes()) {
            recipes.add(r.id);
         }

         // (A sea site's planner plans another town where the harbour fits: LIST-40 1n.14.)
         recipes.add(this.cities.harbour());

         List<Object> key = com.settlements2.core.world.PlanCache.key("settlement", ((com.settlements2.core.terrain.SyntheticTerrain)terrain).key(), x, z,
            tier, seed, recipes);
         return com.settlements2.core.world.PlanCache.get("settlement", key, () -> {
            Settlement s = this.planNow(terrain, x, z, tier, seed);
            com.settlements2.core.world.PlanCache.mark(s.land());
            return s;
         });
      }

      return this.planNow(terrain, x, z, tier, seed);
   }

   private Settlement planNow(TerrainSource terrain, double x, double z, Tier tier, long seed) {
      // Small ponds and lakes near the settlement are filled in, not planned round (user, 2026-10-13).
      TerrainSource land = PondFill.of(terrain, x, z, tier.reach * Territory.CORE, tier.pondArea);
      // The pillagers' sites (M8): since the redesign (2026-11-03) the villagers' plans reused, PillagerPlanner, every kind
      // (the old camps CampPlanner laid out were taken out: the user's 34th list, 1f.11).
      if (tier.pillager) {
         // (No tent on a spiked gatehouse's ground, GateHouses.)
         CityPlan camp = com.settlements2.core.world.GateHouses.clear(PillagerPlanner.plan(land, x, z, tier, seed, this.cities));
         return new Settlement(tier, x, z, land, null, null, camp);
      }

      if (!tier.walled()) {
         return new Settlement(tier, x, z, land, null, VillagePlanner.plan(land, x, z, tier == Tier.HAMLET, seed), null);
      }

      try {
         return new Settlement(tier, x, z, land, this.cities.plan(land, x, z, tier, seed), null, null);
      } catch (com.settlements2.core.watabou.building.Model.NoCity first) {
         // (Two more seeds before a smaller size or none: on marginal land a seed's 200 shapes all failed where another's
         // planned, smoke core1114e's market_town at 975, 3, planned as number 145 and not as 142 after 1j.29 renumbered
         // the sites. A site that plans keeps its first seed, so its plan is as before.)
         for (long again = 1; again <= 2; again++) {
            try {
               return new Settlement(tier, x, z, land, this.cities.plan(land, x, z, tier, seed * 31 + again * 0x9E3779B97F4A7C15L), null, null);
            } catch (com.settlements2.core.watabou.building.Model.NoCity e) {
               // (the next seed)
            }
         }

         com.settlements2.core.watabou.building.Model.NoCity e = first;
         // A capital or a city its land cannot hold is planned a size smaller, a city, then a town, so the roads to it
         // lead somewhere (capital 1 of the roads' 4096 world at -1222, -63, 2026-11-11: "Too little land" 142 times, no
         // city; the user's pick of 2026-11-12, "Both", with the atlas's drier spots for them, Atlas.BIG_WET). The
         // settlement's tier is the smaller one; PlanService logs it.
         Tier smaller = smaller(tier);
         if (smaller == null) {
            throw e;
         }

         return this.planNow(terrain, x, z, smaller, seed);
      }
   }

   /**
    * The size a walled settlement is planned at when its land cannot hold it (planNow): a capital a city, a city a town, a
    * town a market town and (1m.3, the user's logs of 2026-11-19: market_town 97 "No city after 200 attempts", its site
    * left empty; "Yes, fix both") a market town a village; null for the others.
    */
   public static Tier smaller(Tier tier) {
      return switch (tier) {
         case CAPITAL -> Tier.CITY;
         case CITY -> Tier.TOWN;
         case TOWN -> Tier.MARKET_TOWN;
         case MARKET_TOWN -> Tier.VILLAGE;
         default -> null;
      };
   }
}
