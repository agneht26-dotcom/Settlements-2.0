/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.PillagerKinds;
import com.settlements2.core.city.archetype.Tier;
import java.util.ArrayList;
import java.util.List;

/**
 * The pillagers' spiked gatehouses (Gemini's PB-4; the user's pick of 2026-11-04, "All palisade gates"): one on every
 * gate of an outpost's, a war camp's and the citadel's outer palisade, the small in the camps, the large on the
 * citadel's (the small where a bend of its palisade comes into the large's box). Square to the world on the gate, its
 * front (the template's north side) outward, along the axis nearest the palisade's normal there: a gate the palisade
 * could not be straightened through (a few outposts') still gets one, the palisade meeting its towers' sides aslant.
 * From the plan alone, so the planner (`clear`: no tent on its ground), the ground's gate pads and the builder agree;
 * its box is the kind's biggest template's (PillagerKinds), each climate's centred in it.
 */
public final class GateHouses {
   private GateHouses() {
   }

   /**
    * A gatehouse: its kind (`pillager_spiked_gatehouse_small` or `_large`), the gate it stands on, its box (lowest corner,
    * blocks along x and z), and the way out (0 north, 1 east, 2 south, 3 west).
    */
   public record House(String kind, double gx, double gz, int x0, int z0, int w, int d, int facing) {
      public boolean inside(double x, double z, double pad) {
         return x >= this.x0 - pad && x < this.x0 + this.w + pad && z >= this.z0 - pad && z < this.z0 + this.d + pad;
      }

      /**
       * Whether a column lies in its way through: the box's middle columns across, three in the small and five in the
       * large (every climate's template is centred in the box, its passage in its middle).
       */
      public boolean passage(int x, int z) {
         int i = this.facing % 2 == 1 ? z - this.z0 : x - this.x0;
         int front = this.facing % 2 == 1 ? this.d : this.w;
         return this.inside(x + 0.5, z + 0.5, 0.0) && Math.abs(i - front / 2) <= (this.kind.endsWith("large") ? 2 : 1);
      }

      /** Its half width along the palisade (blocks). */
      public double half() {
         return (this.facing % 2 == 1 ? this.d : this.w) / 2.0;
      }
   }

   /** Whether a site of this tier has gatehouses (its palisade's gates). */
   static boolean has(Tier tier) {
      return tier == Tier.OUTPOST || tier == Tier.WAR_CAMP || tier == Tier.CITADEL;
   }

   public static List<House> of(CityPlan plan) {
      List<House> out = new ArrayList<>();
      Tier tier = java.util.Arrays.stream(Tier.values()).filter(t -> t.id.equals(plan.tier())).findFirst().orElse(null);
      if (tier == null || !has(tier)) {
         return out;
      }

      for (CityPlan.Wall wall : plan.walls()) {
         if (!"palisade".equals(wall.kind()) || wall.line() == null || wall.line().size() < 3) {
            continue;
         }

         for (double[] g : wall.gates()) {
            House h = tier == Tier.CITADEL ? house(wall.line(), g, true) : null;
            // (The large where no bend of the palisade but the gate's own comes into its box.)
            if (h == null || bent(wall.line(), g, h)) {
               h = house(wall.line(), g, false);
            }

            out.add(h);
         }
      }

      return out;
   }

   private static House house(List<double[]> line, double[] g, boolean large) {
      double[] u = WallLayout.tangent(line, g);
      double nx = -u[1];
      double nz = u[0];
      // The way out: the normal's side away from the inside.
      if (Shapes.inside(line, g[0] + nx * 3.0, g[1] + nz * 3.0)) {
         nx = -nx;
         nz = -nz;
      }

      PillagerKinds.Kind k = PillagerKinds.SPIKED_GATEHOUSE;
      int front = k.front(large);
      int depth = k.depth(large);
      boolean alongX = Math.abs(nx) >= Math.abs(nz);
      int facing = alongX ? (nx > 0 ? 1 : 3) : (nz > 0 ? 2 : 0);
      int w = alongX ? depth : front;
      int d = alongX ? front : depth;
      int x0 = (int)Math.floor(g[0]) - w / 2;
      int z0 = (int)Math.floor(g[1]) - d / 2;
      return new House("pillager_spiked_gatehouse_" + (large ? "large" : "small"), g[0], g[1], x0, z0, w, d, facing);
   }

   /** Whether a vertex of the line other than the gate's lies in the house's box. */
   private static boolean bent(List<double[]> line, double[] g, House h) {
      for (double[] v : line) {
         if (Fast.hypot(v[0] - g[0], v[1] - g[1]) > 1.0 && h.inside(v[0], v[1], 0.0)) {
            return true;
         }
      }

      return false;
   }

   /**
    * The plan without the tents, gers and fires whose lots come within a gatehouse's ground (its box and the pad before
    * and behind it, PAD blocks round): the gate census found one in about every eight gates.
    */
   public static CityPlan clear(CityPlan plan) {
      List<House> houses = of(plan);
      if (houses.isEmpty()) {
         return plan;
      }

      List<CityPlan.Plot> plots = new ArrayList<>();
      for (CityPlan.Plot p : plan.plots()) {
         if (p.landmark() == null && CLEARED.contains(p.use()) && p.outline() != null && near(p.outline(), houses)) {
            continue;
         }

         plots.add(p);
      }

      return plots.size() == plan.plots().size() ? plan : new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(),
         plan.walls(), plan.streets(), plan.roads(), plan.bridges(), plan.wards(), plan.quarters(), plots, plan.lanes(), plan.squares(), plan.trees());
   }

   /** What gives way to a gatehouse. */
   private static final java.util.Set<String> CLEARED = java.util.Set.of("tent", "ger", "campfire");
   /** Blocks of level ground kept round a gatehouse's box (GroundPlan's gate pad). */
   static final double PAD = 2.0;

   private static boolean near(List<double[]> outline, List<House> houses) {
      double[] b = Shapes.box(outline);
      for (House h : houses) {
         if (b[0] < h.x0 + h.w + PAD && b[2] > h.x0 - PAD && b[1] < h.z0 + h.d + PAD && b[3] > h.z0 - PAD) {
            return true;
         }
      }

      return false;
   }
}
