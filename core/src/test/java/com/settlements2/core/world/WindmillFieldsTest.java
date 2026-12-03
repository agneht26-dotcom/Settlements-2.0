/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * 1m.80 (the user's screenshot of 2026-11-20 at -202137, 545968: "widnmills are still taking alot of space around them, i
 * told u to add fields around them"): a windmill's lot is the mill, a yard of ChunkLayout.FARM_YARD round it and fields to
 * the lot's edge, as a farmstead's (1m.79, FarmsteadFieldsTest.check): its open ground mostly sown, nothing a block off
 * the mill; and the fields come up to the lot: of the land 8 blocks round it at most a fifth bare grass on no plot (the
 * planners kept fields off 4 blocks more round the lot, a village's a unit more again). Since the user's pick of 2026-12-01
 * (docs/picks/windmill-fields-2026-12-01.json, "Crops up to the mill") the crops run right up to a 1-block grass edge round the
 * mill's walls (nothing sown on that edge), the 2-block farm yard no longer applies to windmills.
 */
class WindmillFieldsTest {
   @Test
   void windmillsStandAmongFields() {
      FarmsteadFieldsTest.check(java.util.Set.of("windmill"), new Object[][]{{Tier.VILLAGE, SyntheticTerrain.Kind.PLAINS, 1},
         {Tier.VILLAGE, SyntheticTerrain.Kind.HILLS, 2}, {Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 1}, {Tier.CITY, SyntheticTerrain.Kind.HILLS, 1}},
         "WindmillFieldsTest", 8, 0.2);
   }
}
