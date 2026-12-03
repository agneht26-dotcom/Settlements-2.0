/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The plan castles' court garden (0z.19) and bailey garden (1d.6): laid, their doors still reached, their trees in the open; the wells. */
class PlanGardenTest {
   @Test
   void cityAndCapitalGardens() {
      for (String key : new String[]{"city", "capital"}) {
         PlanBuilder b = new PlanBuilder(CastlePlan.load(key), 0).climate(Style.Climate.HOT).build();
         PlanGarden g = b.garden;
         assertTrue(b.faults.stream().noneMatch(f -> f.startsWith("the court garden")), key + ": " + b.faults);
         // (The walk from the arcade must reach the court's doors at all, or the check checks nothing.)
         assertTrue(g.doors >= 4, key + ": only " + g.doors + " doors reached from the arcade");
         assertTrue(g.fountains.size() >= 2 && g.trees.size() >= 6, key + ": " + g.fountains.size() + " fountains, " + g.trees.size() + " trees");
         // (The yards: the city court's well (water under the ground); no farmland in any castle, the capital's kitchen
         // garden now the bailey's garden's ground, the 32nd list's 1d.5.)
         long farmland = b.blocks.values().stream().filter(k -> k.material() == Material.FARMLAND).count();
         long wells = b.blocks.values().stream().filter(k -> k.material() == Material.WATER && k.y() == b.base - 1).count();
         assertTrue((key.equals("capital") || wells >= 1) && farmland == 0, key + ": " + wells + " wells, " + farmland + " farmland");
         // (The bailey's garden, 1d.6: laid, its doors still reached from the front gate, a fountain and its trees.)
         PlanGarden w = b.wardGarden;
         System.out.println("PlanGardenTest " + key + ": ward garden " + w.doors + " doors reached, " + w.fountains.size() + " fountains, " + w.trees.size() + " trees");
         assertTrue(b.faults.stream().noneMatch(f -> f.startsWith("the ward garden")), key + ": " + b.faults);
         // (The city has no bailey: its curtain is its ranges' outer wall, nothing open between.)
         assertTrue(key.equals("city") || w.fountains.size() >= 1 && w.trees.size() >= 6 && w.doors >= 1, key + ": the ward garden has " + w.fountains.size() + " fountains, " + w.trees.size() + " trees, " + w.doors + " doors reached");
         assertTrue(b.faults.stream().noneMatch(f -> f.contains("yard") || f.contains("well")), key + ": " + b.faults);
         // (Nothing over a tree's crown: open from its top to the sky's working height.)
         for (int[] t : java.util.stream.Stream.concat(g.trees.stream(), w.trees.stream()).toList()) {
            for (int dx = -2; dx <= 2; dx++) {
               for (int dz = -2; dz <= 2; dz++) {
                  for (int y = b.base + 7; y <= b.base + PlanGarden.HEADROOM; y++) {
                     assertTrue(b.open(t[0] + dx, y, t[1] + dz), key + ": something over the tree at " + t[0] + " " + t[1]);
                  }
               }
            }
         }
      }
   }
}
