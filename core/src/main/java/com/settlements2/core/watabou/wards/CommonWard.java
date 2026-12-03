/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Polygon;

/** A ward of ordinary buildings cut from its block: how big they are, how regular, how many lots stay empty. */
public abstract class CommonWard extends Ward {
   protected final double minSq;
   protected final double gridChaos;
   protected final double sizeChaos;
   protected final double emptyProb;

   protected CommonWard(Model model, Patch patch, double minSq, double gridChaos, double sizeChaos, double emptyProb) {
      super(model, patch);
      this.minSq = minSq;
      this.gridChaos = gridChaos;
      this.sizeChaos = sizeChaos;
      this.emptyProb = emptyProb;
   }

   @Override
   public void createGeometry() {
      Polygon block = this.getCityBlock();
      this.geometry = Ward.createAlleys(this.model.rnd, block, this.minSq, this.gridChaos, this.sizeChaos, this.emptyProb, true);
      if (!this.model.isEnclosed(this.patch)) {
         this.filterOutskirts();
      }
   }
}
