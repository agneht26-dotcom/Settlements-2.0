/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.Fast;
import com.settlements2.core.world.Shapes;
import java.util.ArrayList;
import java.util.List;

/**
 * Animal pens kept off the settlement's paths (LIST-38 1j.38, the user 2026-11-14: "animal pens generating right in front
 * of the paths of this settlement, fix that"): a pen (a pasture lot) that a street, lane or road runs through or beside,
 * that stands at a lane's or a road's end, or that stands in front of a building's door is left out, its land open meadow.
 */
public final class PenClear {
   /** How close (blocks) a pen's edge may come to a path's line. */
   public static final double BESIDE = 1.5;
   /** How close (blocks) a pen's edge may come to a path's end. */
   public static final double END = 7.0;
   /** How far in front of a building's door (blocks) a pen's edge may stand. */
   public static final double FRONT = 9.0;

   private PenClear() {
   }

   /**
    * Removes the pens (pasture lots) from `plots` that stand on or by a line of `paths`, at the ends of `ends` (the lines
    * whose ends are free: lanes and roads), or in front of a building's door.
    */
   static void apply(List<CityPlan.Plot> plots, List<List<double[]>> paths, List<List<double[]>> ends) {
      plots.removeIf(p -> "pasture".equals(p.use()) && p.landmark() == null && p.footprint() == null && blocked(p, plots, paths, ends));
   }

   /** Whether pen `pen` is in the way of a path (see apply). */
   public static boolean blocked(CityPlan.Plot pen, List<CityPlan.Plot> plots, List<List<double[]>> paths, List<List<double[]>> ends) {
      double[] box = Shapes.box(pen.outline());
      for (List<double[]> line : paths) {
         double[] e = Shapes.box(line);
         if (e[0] > box[2] + BESIDE || e[2] < box[0] - BESIDE || e[1] > box[3] + BESIDE || e[3] < box[1] - BESIDE) {
            continue;
         }

         // The line's samples every two blocks (a line's middle through a pen's corner too).
         for (double[] s : samples(line, 2.0)) {
            if (near(pen.outline(), s[0], s[1], BESIDE)) {
               return true;
            }
         }
      }

      for (List<double[]> line : ends) {
         if (line.size() < 2) {
            continue;
         }

         for (double[] end : new double[][]{line.get(0), line.get(line.size() - 1)}) {
            if (near(pen.outline(), end[0], end[1], END)) {
               return true;
            }
         }
      }

      for (CityPlan.Plot q : plots) {
         if (q == pen || q.footprint() == null || q.front() == null || q.front().size() < 2 || q.footprint().size() < 3) {
            continue;
         }

         double[] a = q.front().get(0);
         double[] b = q.front().get(1);
         double[] c = Shapes.centre(q.footprint());
         double mx = (a[0] + b[0]) / 2.0;
         double mz = (a[1] + b[1]) / 2.0;
         double nx = -(b[1] - a[1]);
         double nz = b[0] - a[0];
         double len = Fast.hypot(nx, nz);
         if (len < 1.0e-6) {
            continue;
         }

         // (Away from the building: the side its middle is not on.)
         double side = Math.signum(nx * (mx - c[0]) + nz * (mz - c[1]));
         nx = nx / len * (side == 0.0 ? 1.0 : side);
         nz = nz / len * (side == 0.0 ? 1.0 : side);
         for (double t = 1.0; t <= FRONT; t += 2.0) {
            if (Shapes.inside(pen.outline(), mx + nx * t, mz + nz * t) || near(pen.outline(), mx + nx * t, mz + nz * t, 1.5)) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether the point is inside the outline or within `d` of its edge. */
   private static boolean near(List<double[]> outline, double x, double z, double d) {
      return Shapes.inside(outline, x, z) || Shapes.edge(x, z, outline) <= d;
   }

   /** The points along a line every `step` blocks, its ends too. */
   private static List<double[]> samples(List<double[]> line, double step) {
      List<double[]> out = new ArrayList<>();
      for (int i = 0; i + 1 < line.size(); i++) {
         double[] a = line.get(i);
         double[] b = line.get(i + 1);
         int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1]) / step));
         for (int k = 0; k < n; k++) {
            out.add(new double[]{a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n});
         }
      }

      if (!line.isEmpty()) {
         out.add(line.get(line.size() - 1));
      }

      return out;
   }
}
