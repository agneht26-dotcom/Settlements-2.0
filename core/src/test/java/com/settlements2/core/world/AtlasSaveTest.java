/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * Plans saved with the world (PLAN M4): the atlas written as text and read back is the same atlas; one made with other
 * settings is not read (it is planned afresh).
 */
class AtlasSaveTest {
   @Test
   void atlasRoundTrips() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 3, 1600.0);
      Atlas.Options o = new Atlas.Options();
      o.half = 1500.0;
      Atlas atlas = Atlas.plan(terrain, 42L, o);
      assertTrue(atlas.sites.size() >= 3, atlas.sites.size() + " sites");
      String text = atlas.encode(o);
      Atlas back = Atlas.decode(text, o);
      assertNotNull(back, "read back");
      assertEquals(atlas.sites, back.sites, "the same sites");
      for (Atlas.Site s : atlas.sites) {
         assertEquals(atlas.territory(s) == null, back.territory(s) == null);
      }

      Atlas.Options other = new Atlas.Options();
      other.half = 1500.0;
      other.density = 2.0;
      assertNull(Atlas.decode(text, other), "another density: planned afresh");
      assertNull(Atlas.decode("", o), "nothing saved");
      assertNull(Atlas.decode("8 0 0 1500 1 true\n", o), "another format");
      System.out.println("AtlasSaveTest: " + atlas.sites.size() + " sites, " + text.length() + " characters");
   }
}
