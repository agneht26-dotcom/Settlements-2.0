/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.world.Material;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.11 (the user, 2026-11-14: "there shouldnt be any snow layer on top of roads and settlements paths"):
 * which tops the builders mark kept off snow (NoSnow, BiomeSnowMixin): a settlement's squares, streets, lanes and paths,
 * and a road's paved width; not its verges and banks, the land's own grass, the gardens and the fields.
 */
class NoSnowTopsTest {
   @Test
   void streetsPathsAndRoadPavingKeptOffSnow() {
      for (Material m : new Material[] {Material.PAVING, Material.COBBLE, Material.DIRT_PATH, Material.GRAVEL}) {
         assertTrue(m.snowFree(), m + " kept off snow");
      }

      for (Material m : new Material[] {Material.NATURAL, Material.GRASS, Material.FILL, Material.FOUNDATION, Material.YARD_MUD}) {
         assertFalse(m.snowFree(), m + " left to the snow");
      }

      RoadChunk.Column paved = new RoadChunk.Column(0, 0, 64, RoadChunk.Top.STONE_BRICKS, false, RoadChunk.Top.LAND, 64, 67, RoadChunk.PAVED, RoadClass.ROYAL);
      RoadChunk.Column path = new RoadChunk.Column(0, 0, 64, RoadChunk.Top.DIRT_PATH, false, RoadChunk.Top.LAND, 64, 67, RoadChunk.PAVED, RoadClass.LANE, true);
      RoadChunk.Column rutGrass = new RoadChunk.Column(0, 0, 64, RoadChunk.Top.LAND, false, RoadChunk.Top.LAND, 64, 67, RoadChunk.PAVED, RoadClass.TRACK);
      RoadChunk.Column verge = new RoadChunk.Column(0, 0, 64, RoadChunk.Top.DIRT_PATH, false, RoadChunk.Top.LAND, 64, 67, RoadChunk.VERGE, RoadClass.ROYAL);
      RoadChunk.Column bank = new RoadChunk.Column(0, 0, 64, RoadChunk.Top.LAND, false, RoadChunk.Top.LAND, 64, 67, RoadChunk.BANK, RoadClass.TRADE);
      assertTrue(paved.snowFree(), "a royal road's paving");
      assertTrue(path.snowFree(), "a lane's path (re-topped in a town)");
      assertFalse(rutGrass.snowFree(), "a track's grass between its ruts");
      assertFalse(verge.snowFree(), "a verge");
      assertFalse(bank.snowFree(), "a bank");
   }
}
