/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.io.File;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The 26th list's castle wishes in the 42 prebuilt castles (feature row "Castles: the 26th list's garrison and stable
 * wishes"): per template, its horses (0x.29 stables in every castle, 0x.35 six or more), its armour stands and the rest
 * of its things. A probe: `gradlew :core:castleBench --tests "*CastleWishesProbe" -Ps2.dump=wishes`.
 */
class CastleWishesProbe {
   @Test
   @Tag("bench")
   void wishes() {
      if (!"wishes".equals(System.getProperty("s2.dump"))) {
         return;
      }

      File dir = new File("src/main/resources/data/settlements2/castles");
      Map<String, String> out = new TreeMap<>();
      for (File f : dir.listFiles((d, n) -> n.endsWith(".s2castle"))) {
         String name = f.getName().replace(".s2castle", "");
         CastleTemplate t = CastleTemplate.load(name);
         int horses = 0;
         int stands = 0;
         int other = 0;
         for (ChunkWork.Thing k : t.things) {
            if (k.kind() == ChunkWork.Thing.ANIMAL && ChunkWork.Thing.horse(k.item())) {
               horses++;
            } else if (k.kind() == ChunkWork.Thing.STAND) {
               stands++;
            } else {
               other++;
            }
         }

         out.put(name, "horses " + horses + ", armour stands " + stands + ", other things " + other);
      }

      out.forEach((k, v) -> System.out.println("CastleWishesProbe: " + k + ": " + v));
   }
}
