/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Cutter;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;

public final class Cathedral extends Ward {
   public Cathedral(Model model, Patch patch) {
      super(model, patch);
   }

   @Override
   public WardType type() {
      return WardType.CATHEDRAL;
   }

   @Override
   public void createGeometry() {
      this.geometry = this.model.rnd.bool(0.4)
         ? Cutter.ring(this.getCityBlock(), 2.0 + this.model.rnd.nextFloat() * 4.0)
         : Ward.createOrthoBuilding(this.model.rnd, this.getCityBlock(), 50.0, 0.8);
   }

   /**
    * S2: the patches where a great cathedral fits first (the user, 2026-10-15, "big cathedrals ... in big settlements";
    * 0s.8: its footprint is an axis-aligned rectangle in its block, Landmarks.wardLandmarks, and in skewed blocks only a
    * small one fitted, so most capitals got a little oratory): those with room for its twin towers, then for its aisles
    * and transepts (Landmarks.cathedralRoom, in from the patch's edge by its streets and the close), then the rest. Among
    * them, as before: overlooking the plaza, or else as near it as it can be.
    */
   public static double rateLocation(Model model, Patch patch) {
      // (In cities and capitals: a town's church is no great cathedral, and its plan stays as it was.)
      double room = model.nPatches >= GREAT ? com.settlements2.core.city.fabric.Landmarks.cathedralRoom(patch.shape, ROOM_MARGIN) * ROOM_RANK : 0.0;
      if (model.plaza != null && patch.shape.borders(model.plaza.shape)) {
         return room - 1.0 / patch.shape.square();
      }

      return room + patch.shape.distance(model.plaza != null ? model.plaza.shape.center() : model.center) * patch.shape.square();
   }

   /** S2: the size of plan (patches) from which the cathedral is a great one: cities (a town may reach 14). */
   private static final int GREAT = 15;
   /** S2: the close round a great cathedral and its block's streets (blocks in from the patch's edge). */
   private static final double ROOM_MARGIN = 7.0;
   /** S2: what a step less room weighs against the distance from the plaza (far more than any distance). */
   private static final double ROOM_RANK = 1e12;

   @Override
   public String getLabel() {
      return "Temple";
   }
}
