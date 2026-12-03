/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.RealGround;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.4 (the user: "light house should have block underneath them matched to watever block was there, not grass",
 * a lighthouse's grass pad on a sand beach): a lighthouse's plot lays none of its ground as grass, but as the land's own
 * (NATURAL: the land's top block, sand on sand), as the roadside inns' hamlets do (InnGroundTest).
 */
class LighthouseGroundTest {
   private static final RealGround GROUND = new RealGround() {
      @Override
      public int ground(int x, int z) {
         return 63;
      }

      @Override
      public boolean water(int x, int z) {
         return false;
      }
   };

   @Test
   void aLighthouseOnTheLandsGround() {
      for (int way = 0; way < 4; way++) {
         Lighthouses.Site site = new Lighthouses.Site(0, 0, way, 7L);
         BuildPlan build = BuildPlan.of(Lighthouses.plan(site), RoadMergeTest.FLAT);
         int[] b = site.box();
         int grass = 0;
         int own = 0;
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Column c : build.chunk(cx, cz, GROUND).columns) {
                  grass += c.top() == Material.GRASS ? 1 : 0;
                  own += c.top() == Material.NATURAL ? 1 : 0;
               }
            }
         }

         System.out.println("LighthouseGroundTest: way " + way + ": " + grass + " grass columns, " + own + " of the land's own ground");
         assertTrue(grass == 0, grass + " grass columns in a lighthouse's plot (way " + way + ")");
         assertTrue(own > 100, "only " + own + " columns of the land's own ground (way " + way + ")");
      }
   }
}
