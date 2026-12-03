/* Settlements 2 - licensed under the GNU General Public License v3.0. */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;

/**
 * Which landmark lots are built (each from its template, Prebuilt, since the old landmark builders were deleted on
 * 2026-11-03, the user's pick "Delete it now"): the test BuildPlan, DoorPaths and LandmarkLayout use.
 */
final class LandmarkBuilder {
   static boolean builds(CityPlan.Plot plot) {
      if("bell_tower".equals(plot.landmark())) return true;
      if("market_hall".equals(plot.landmark())||"capital_market_hall".equals(plot.landmark())) return true;
      if("watermill".equals(plot.landmark())) return true;
      if("windmill".equals(plot.landmark())) return true;
      if("arena".equals(plot.landmark())) return true;
      if("wizard_tower".equals(plot.landmark())) return true;
      if("cooper".equals(plot.landmark())) return true;
      if("smithy".equals(plot.landmark())) return true;
      if("bathhouse".equals(plot.landmark())) return true;
      if("granary".equals(plot.landmark())) return true;
      return "church".equals(plot.landmark()) || "chapel".equals(plot.landmark()) || "cathedral".equals(plot.landmark()) || "town_hall".equals(plot.landmark()) || "guild_hall".equals(plot.landmark()) || "inn".equals(plot.landmark()) || "tavern".equals(plot.landmark()) || "guardhouse".equals(plot.landmark()) || "barracks".equals(plot.landmark());
   }
}
