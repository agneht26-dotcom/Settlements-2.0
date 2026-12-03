/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 1m.4 (the user's logs of 2026-11-19: city 70 on a narrow coast strip, no castle of any size standing on its castle land,
 * its castle wall empty; the user's pick of 2026-11-19, "Plan it a size smaller"): a walled settlement whose castle has no
 * building is planned again a size smaller (SettlementPlanner.smaller), till its castle stands or it is a village.
 */
public final class CastleFit {
   /** The settlement as planned, its build plan, and why a bigger size was given up (null: planned as asked). */
   public record Made(SettlementPlanner.Settlement settlement, BuildPlan build, String why) {
   }

   private CastleFit() {
   }

   /** `tier` at (x, z), planned and built (`build`); a size smaller while its castle stands empty. */
   public static Made plan(SettlementPlanner planner, TerrainSource terrain, double x, double z, Tier tier, long seed,
      Function<SettlementPlanner.Settlement, BuildPlan> build) {
      return plan(planner, terrain, x, z, tier, seed, build, CastleFit::empty);
   }

   /** As plan, with `emptyOf` saying why a build plan's castle stands empty (the tests' stand-in). */
   static Made plan(SettlementPlanner planner, TerrainSource terrain, double x, double z, Tier tier, long seed,
      Function<SettlementPlanner.Settlement, BuildPlan> build, Function<BuildPlan, List<String>> emptyOf) {
      String why = null;
      Tier asked = tier;
      while (true) {
         // (The last city's castle swap, CastleWalls.smaller, cleared: the mod reads this plan's.)
         CastleWalls.smaller();
         SettlementPlanner.Settlement s = planner.plan(terrain, x, z, asked, seed);
         BuildPlan b = build.apply(s);
         // (Castles turned off: no castle is looked for, the size as asked.)
         List<String> empty = CastleWalls.castles() ? emptyOf.apply(b) : List.of();
         Tier smaller = SettlementPlanner.smaller(s.tier());
         if (empty.isEmpty() || smaller == null) {
            return new Made(s, b, why);
         }

         why = (why == null ? "" : why + "; ") + "as a " + s.tier().id + " its castle " + empty.get(0);
         asked = smaller;
      }
   }

   /** Why each castle of `b` stands with no building in it, or its wall with no castle at all (empty: none). */
   public static List<String> empty(BuildPlan b) {
      List<String> out = new ArrayList<>(CastleWalls.prebuilt() ? b.castlesWithoutBuilding() : List.of());
      out.addAll(b.castleWallsAlone());
      return out;
   }
}
