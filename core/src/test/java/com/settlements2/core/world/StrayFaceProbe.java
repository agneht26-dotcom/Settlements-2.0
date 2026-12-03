/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.archetype.Tier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * CastleFacesTest.noFacesOutsideTheTemplates' stray blocks (city seed 2 since the 1a.34 trim): each with the town wall's
 * towers and pieces near it, to tell which pass laid it. A probe (`gradlew :core:castleBench --tests "*StrayFaceProbe"
 * -Ps2.dump=stray`), not a test.
 */
class StrayFaceProbe {
   @Test
   @Tag("bench")
   void stray() {
      if (!"stray".equals(System.getProperty("s2.dump"))) {
         return;
      }

      CastleWalls.prebuiltHere(true);
      try {
         BuildPlan build = CastleTemplateTest.planned(Tier.CITY, null, 2, Style.Climate.TEMPERATE);
         StringBuilder out = new StringBuilder("StrayFaceProbe\n");
         for (Castles castle : build.castles()) {
            if (castle.template == null) {
               continue;
            }
            out.append("castle base ").append(castle.base).append('\n');
            for (ChunkWork work : CastleTemplateTest.works(build, castle)) {
               for (ChunkWork.Block k : work.blocks) {
                  if (castle.owns(k.x(), k.z()) || Shapes.edge(k.x() + 0.5, k.z() + 0.5, castle.line) > 4.5 || k.y() < castle.base + 4) {
                     continue;
                  }
                  Material m = k.material();
                  if (!(m == Material.BEAM || m == Material.SHUTTER || m == Material.TIMBER_POST || m == Material.LANTERN_HANGING || m == Material.TIMBER_RAIL
                     || m == Material.WALL_DARK && k.shape() == Material.Shape.STAIRS_TOP)) {
                     continue;
                  }
                  out.append(k).append(String.format(" edge %.1f", Shapes.edge(k.x() + 0.5, k.z() + 0.5, castle.line)));
                  for (WallLayout.Tower t : build.walls.towers) {
                     double d = Math.hypot(k.x() + 0.5 - t.x(), k.z() + 0.5 - t.z());
                     if (d < t.radius() + 3) {
                        out.append(String.format(" | tower %.0f %.0f r %.1f top %d %s d %.1f", t.x(), t.z(), t.radius(), t.top(), t.kind(), d));
                     }
                  }
                  for (WallLayout.Piece p : build.walls.pieces) {
                     double d = Shapes.segment(k.x() + 0.5, k.z() + 0.5, new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()});
                     if (d < p.half() + 5) {
                        out.append(String.format(" | piece %.0f,%.0f-%.0f,%.0f half %.1f top %d %s d %.1f", p.ax(), p.az(), p.bx(), p.bz(), p.half(), p.top(), p.kind(), d));
                     }
                  }
                  out.append('\n');
               }
            }
         }
         System.out.println(out);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }
}
