/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Roads step 4c (docs/ROADS.md §11.12): a world's road plan saved and read back (RoadStore) makes the very same roads
 * again, every point's place and height to the bit, so chunks made before and after a restart meet; data for another
 * atlas, another version or cut short is read as none. The 2048 atlas of RoadPlanTest.
 */
class RoadStoreTest {
   @Test
   void savedRoadsAreTheSameRoads() {
      RoadPlanTest.Result r = RoadPlanTest.plan(7L, 2048.0, 8);
      long stamp = RoadStore.stamp(r.atlas());
      List<RoadLine> routed0 = new java.util.ArrayList<>();
      for (RoadPlan.Trunk t : r.plan().trunks) {
         if (t != null && t.line != null) {
            routed0.add(t.line);
         }
      }

      // (Step 5, version 2: the finished lines, merged, saved too, and read back the very lines the first start built from.)
      List<RoadLine> kept = RoadStore.saved(RoadMerge.merge(routed0, r.land()).lines());
      long[] data = RoadStore.encode(r.plan(), kept, stamp);
      RoadStore.Stored stored = RoadStore.read(data, stamp);
      assertNotNull(stored, "read back");
      assertEquals(kept.size(), stored.lines().size(), "every line saved");
      List<RoadLine> again = RoadStore.saved(kept);
      for (int i = 0; i < kept.size(); i++) {
         RoadLine a = kept.get(i);
         for (RoadLine b : List.of(stored.lines().get(i), again.get(i))) {
            assertEquals(a.cls, b.cls, "line " + i);
            assertArrayEquals(a.x, b.x, "line " + i + " x");
            assertArrayEquals(a.z, b.z, "line " + i + " z");
            assertArrayEquals(a.y, b.y, "line " + i + " y");
            assertArrayEquals(a.ground, b.ground, "line " + i + " ground");
            assertArrayEquals(a.flag, b.flag, "line " + i + " flag");
         }
      }

      List<RoadStore.Saved> back = RoadStore.decode(data, stamp);
      assertNotNull(back, "read back");
      int routed = 0;
      for (RoadPlan.Trunk t : r.plan().trunks) {
         routed += t != null && !t.route.isEmpty() ? 1 : 0;
      }

      assertEquals(routed, back.size(), "every routed road saved");
      long t0 = System.nanoTime();
      for (RoadStore.Saved s : back) {
         RoadPlan.Trunk t = r.plan().trunks[s.road()];
         assertEquals(t.cls, s.cls(), "road " + s.road());
         RoadLine a = t.line;
         RoadLine b = RoadStore.line(s.route(), s.cls(), r.land());
         assertArrayEquals(a.x, b.x, "road " + s.road() + " x");
         assertArrayEquals(a.z, b.z, "road " + s.road() + " z");
         assertArrayEquals(a.y, b.y, "road " + s.road() + " y");
         assertArrayEquals(a.ground, b.ground, "road " + s.road() + " ground");
         assertArrayEquals(a.flag, b.flag, "road " + s.road() + " flag");
      }

      long ms = (System.nanoTime() - t0) / 1_000_000L;
      assertNull(RoadStore.decode(data, stamp + 1), "another atlas's");
      long[] old = data.clone();
      old[0] = RoadStore.VERSION + 1;
      assertNull(RoadStore.decode(old, stamp), "another version's");
      assertNull(RoadStore.decode(java.util.Arrays.copyOf(data, data.length - 1), stamp), "cut short");
      assertNull(RoadStore.decode(new long[0], stamp), "empty");

      String summary = "RoadStoreTest: " + back.size() + " roads and " + kept.size() + " lines saved in " + data.length * 8 / 1024
         + " KB (before the save's own packing), made again in " + ms + " ms";
      System.out.println(summary);
      try {
         File f = new File("build/claude/renders/roads/roadstore.txt");
         f.getParentFile().mkdirs();
         java.nio.file.Files.writeString(f.toPath(), summary + System.lineSeparator());
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }

      assertTrue(back.size() > 10, "roads in the 2048 atlas: " + back.size());
   }
}
