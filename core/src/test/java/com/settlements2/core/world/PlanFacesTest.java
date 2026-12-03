/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The city's and the capital's outermost curtain (PlanFaces; the user's picks of 2026-11-05, 0z.25 "Yes, same rule" for
 * the city and capital castles, and 1a.49): the gate's half a gallery, the far half machicolations, each side's middle
 * built where no drum or the gate stands; arrow slits in the face.
 */
class PlanFacesTest {
   @Test
   void galleriesAndMachicolations() {
      List<String> failed = new ArrayList<>();
      for (String key : new String[]{"city", "capital"}) {
         for (Style.Climate climate : Style.Climate.values()) {
            PlanBuilder b = new PlanBuilder(CastlePlan.load(key), 0).climate(climate).build();
            PlanFaces f = b.faces;
            String at = key + " " + climate;
            assertTrue(f.sides.contains(PlanFaces.GALLERY) && f.sides.contains(PlanFaces.MACHICOLATED), at + ": both faces " + f.sides);
            int checked = 0;
            for (int i = 0; i < f.sides.size(); i++) {
               int kind = f.sides.get(i);
               double[] e = f.ends.get(i);
               double len = Math.hypot(e[2] - e[0], e[3] - e[1]);
               if (kind == 0) {
                  continue;
               }

               double ux = (e[2] - e[0]) / len;
               double uz = (e[3] - e[1]) / len;
               double nx = -uz;
               double nz = ux;
               double mx = (e[0] + e[2]) / 2.0;
               double mz = (e[1] + e[3]) / 2.0;
               if ((mx - f.centre[0]) * nx + (mz - f.centre[1]) * nz < 0.0) {
                  nx = -nx;
                  nz = -nz;
               }

               // (Its middle, or 22 blocks off it where the gate and its drums stand there.)
               for (double off : new double[]{0.0, 22.0, -22.0}) {
                  double px = mx + ux * off;
                  double pz = mz + uz * off;
                  boolean near = f.gate != null && Math.hypot(px - f.gate[0], pz - f.gate[1]) < 10.0;
                  for (CastlePlan.Shape sh : b.p.shapes) {
                     near |= sh.floor().equals("G") && sh.kind().equals("tower") && sh.circle() != null
                        && Math.hypot(px - sh.circle()[0], pz - sh.circle()[1]) <= sh.circle()[2] + 3.5;
                  }
                  if (near) {
                     continue;
                  }

                  int x = (int)Math.floor(px + nx * 0.75);
                  int z = (int)Math.floor(pz + nz * 0.75);
                  Material m = kind == PlanFaces.GALLERY ? b.at(x, f.top + 5, z) : b.at(x, f.top + 1, z);
                  Material want = kind == PlanFaces.GALLERY ? Material.BEAM : Material.WALL_DARK;
                  checked++;
                  if (m != want) {
                     failed.add(at + " side " + i + " (" + (kind == PlanFaces.GALLERY ? "gallery" : "machicolations") + ") at " + x + " " + z + ": " + m);
                  }

                  break;
               }
            }

            System.out.println("PlanFacesTest " + at + ": sides " + f.sides + ", " + f.galleries + " gallery and " + f.machicolations
               + " machicolation blocks, " + f.slits + " slits, " + f.piers + " pier columns, " + checked + " middles checked");
            assertTrue(f.slits > 0, at + ": arrow slits");
            // (Stepped piers on the sides square to the world only, 1d.1; each castle has some.)
            assertTrue(f.piers > 0, at + ": piers");
            assertTrue(checked >= f.sides.size() - 1, at + ": middles checked " + checked);
         }
      }

      assertTrue(failed.isEmpty(), "not built: " + failed);
   }

   /**
    * The dirt paths (1b.14, "paths and real gate doors", the mansion's MF-8): out from the castle's doors onto its court and
    * ward and from its drums' doors, three wide, over the grass.
    */
   @Test
   void paths() {
      for (String key : new String[]{"city", "capital"}) {
         PlanBuilder b = new PlanBuilder(CastlePlan.load(key), 0).build();
         int paths = 0;
         for (ChunkWork.Block k : b.blocks.values()) {
            paths += k.material() == Material.DIRT_PATH ? 1 : 0;
         }
         int feet = 0;
         for (int[] o : b.towers.feet.values()) {
            feet += b.at(o[0], o[1], o[2]) == Material.DIRT_PATH ? 1 : 0;
         }
         System.out.println("PlanFacesTest paths " + key + ": " + paths + " path blocks, " + feet + " of " + b.towers.feet.size() + " drums' doors");
         assertTrue(paths >= 9, key + ": path blocks " + paths);
         assertTrue(b.unreached.isEmpty(), key + ": unreached " + b.unreached);
      }
   }

   /**
    * The gates shut (1b.14, "paths and real gate doors"): the city's gate and the capital's outer and inner gates each a
    * leaf with a double door two wide in it; every place still reached on foot.
    */
   @Test
   void gatesShut() {
      for (String key : new String[]{"city", "capital"}) {
         PlanBuilder b = new PlanBuilder(CastlePlan.load(key), 0).build();
         assertTrue(b.shut.size() == (key.equals("city") ? 1 : 2), key + ": gates shut " + b.shut.size());
         for (int[] d : b.shut) {
            String at = key + " gate door at " + d[0] + " " + d[1] + " " + d[2];
            // (The door and its partner beside it; the leaf along the same row.)
            int partners = 0;
            int leaves = 0;
            for (int[] s : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               partners += b.at(d[0] + s[0], d[1] + 1, d[2] + s[1]) == Material.DOOR_LOWER ? 1 : 0;
               for (int k = 1; k <= 3; k++) {
                  leaves += b.at(d[0] + s[0] * k, d[1] + 1, d[2] + s[1] * k) == Material.GATE_LEAF ? 1 : 0;
               }
            }
            assertTrue(b.at(d[0], d[1] + 1, d[2]) == Material.DOOR_LOWER && b.at(d[0], d[1] + 2, d[2]) == Material.DOOR_UPPER && partners == 1,
               at + ": a double door (" + b.at(d[0], d[1] + 1, d[2]) + ", partners " + partners + ")");
            assertTrue(leaves >= 1, at + ": its leaf");
         }
         assertTrue(b.unreached.isEmpty(), key + ": unreached " + b.unreached);
      }
   }
}
