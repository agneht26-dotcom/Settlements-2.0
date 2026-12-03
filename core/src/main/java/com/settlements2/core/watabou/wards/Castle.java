/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.CurtainWall;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The citadel: its own wall (its gates only where it faces the city), a keep and its buildings. */
public final class Castle extends Ward {
   public final CurtainWall wall;

   public Castle(Model model, Patch patch) {
      super(model, patch);
      List<Point> reserved = new ArrayList<>();
      for (Point v : patch.shape) {
         for (Patch p : model.patchByVertex(v)) {
            if (!p.withinCity) {
               reserved.add(v);
               break;
            }
         }
      }

      if (reserved.size() >= patch.shape.size()) {
         // S2: no corner has only the city round it; a gate where city and country meet, then.
         reserved.clear();
         for (Point v : patch.shape) {
            boolean faces = false;
            for (Patch p : model.patchByVertex(v)) {
               faces |= p != patch && p.withinCity && !p.water;
            }

            if (!faces) {
               reserved.add(v);
            }
         }
      }

      this.wall = new CurtainWall(true, model, List.of(patch), reserved);
   }

   @Override
   public WardType type() {
      return WardType.CASTLE;
   }

   @Override
   public void createGeometry() {
      Polygon block = this.patch.shape.shrinkEq(MAIN_STREET * 2.0);
      this.geometry = Ward.createOrthoBuilding(this.model.rnd, block, Math.sqrt(block.square()) * 4.0, 0.6);
   }

   @Override
   public String getLabel() {
      return "Castle";
   }
}
