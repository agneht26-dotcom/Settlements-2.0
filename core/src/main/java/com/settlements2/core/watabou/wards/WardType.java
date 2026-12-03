/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;

/** The kinds of ward, how each is made, and where each prefers to be (lower is better; unrated: anywhere). */
public enum WardType {
   CRAFTSMEN,
   MERCHANT,
   CATHEDRAL,
   ADMINISTRATION,
   SLUM,
   PATRICIATE,
   MARKET,
   MILITARY,
   PARK,
   GATE,
   CASTLE,
   FARM,
   COUNTRYSIDE,
   /** S2: sea, lake or wide river. */
   WATER,
   /** S2: quays and warehouses on the water. */
   DOCKS,
   /** S2: a village's or hamlet's houses (planned by the village planner, not as a ward). */
   VILLAGE;

   public Ward create(Model model, Patch patch) {
      return switch (this) {
         case CRAFTSMEN -> new CraftsmenWard(model, patch);
         case MERCHANT -> new MerchantWard(model, patch);
         case CATHEDRAL -> new Cathedral(model, patch);
         case ADMINISTRATION -> new AdministrationWard(model, patch);
         case SLUM -> new Slum(model, patch);
         case PATRICIATE -> new PatriciateWard(model, patch);
         case MARKET -> new Market(model, patch);
         case MILITARY -> new MilitaryWard(model, patch);
         case PARK -> new Park(model, patch);
         case GATE -> new GateWard(model, patch);
         case CASTLE -> new Castle(model, patch);
         case FARM -> new Farm(model, patch);
         case COUNTRYSIDE -> new Ward(model, patch);
         case WATER -> new WaterWard(model, patch);
         case DOCKS -> new DocksWard(model, patch);
         case VILLAGE -> new Ward(model, patch);
      };
   }

   public boolean rated() {
      return switch (this) {
         case MERCHANT, CATHEDRAL, ADMINISTRATION, SLUM, PATRICIATE, MARKET, MILITARY, DOCKS -> true;
         default -> false;
      };
   }

   public double rate(Model model, Patch patch) {
      return switch (this) {
         // As close to the centre as possible.
         case MERCHANT -> patch.shape.distance(model.plaza != null ? model.plaza.shape.center() : model.center);
         case CATHEDRAL -> Cathedral.rateLocation(model, patch);
         // Overlooking the plaza, or else as close to it as possible.
         case ADMINISTRATION -> model.plaza != null
            ? (patch.shape.borders(model.plaza.shape) ? 0.0 : patch.shape.distance(model.plaza.shape.center()))
            : patch.shape.distance(model.center);
         // As far from the centre as possible.
         case SLUM -> -patch.shape.distance(model.plaza != null ? model.plaza.shape.center() : model.center);
         // Next to a park, not next to slums.
         case PATRICIATE -> {
            int rate = 0;
            for (Patch p : model.patches) {
               if (p.ward != null && p.shape.borders(patch.shape)) {
                  if (p.ward instanceof Park) {
                     rate--;
                  } else if (p.ward instanceof Slum) {
                     rate++;
                  }
               }
            }

            yield rate;
         }
         case MARKET -> Market.rateLocation(model, patch);
         case MILITARY -> MilitaryWard.rateLocation(model, patch);
         case DOCKS -> DocksWard.rateLocation(model, patch);
         default -> 0.0;
      };
   }
}
