/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;

/** S2: quays, warehouses and boatyards where the city meets the sea, a lake or a river: big plain lots. */
public final class DocksWard extends CommonWard {
   public DocksWard(Model model, Patch patch) {
      super(model, patch, 80 + 80 * model.rnd.nextFloat() * model.rnd.nextFloat(), 0.3 + model.rnd.nextFloat() * 0.3, 0.5, 0.1);
   }

   /**
    * The more of its sides face water the better; none at all, never. S2: a side on open water (the sea, a lake) counts
    * OPEN times a river's (the user, 2026-10-14: "settlements with open shore should give priority to water related
    * structures like docks, fisherman's hut, ship yards etc to the open shore area"), so the harbour takes the open shore
    * first and a river's banks only after it.
    */
   public static double rateLocation(Model model, Patch patch) {
      int wet = model.waterSides(patch);
      return wet == 0 ? Double.POSITIVE_INFINITY : -wet - (OPEN - 1) * model.openSides(patch);
   }

   /** S2: what a side on open water weighs against one on a river. */
   private static final int OPEN = 10;

   @Override
   public WardType type() {
      return WardType.DOCKS;
   }

   @Override
   public String getLabel() {
      return "Docks";
   }
}
