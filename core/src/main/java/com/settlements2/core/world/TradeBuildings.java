/* Settlements 2 - GPL-3.0. */
package com.settlements2.core.world;
import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.List;
import java.util.Map;
import java.util.Optional;
/** Incremental villager-trade routing; unimplemented/unsupported trades keep the existing house grammar. */
final class TradeBuildings {
   /**
    * The shop and workshop trades built from ChatGPT's prebuilt templates (the user, 2026-10-31: "Yes, start Core";
    * docs/picks/prebuilt-landmarks.json): the trade's name (Houses.name) to its template kind. A lot no template fits keeps
    * our own house for that trade.
    */
   // (The cooper too since 2026-11-03, the user's pick "Switch to the template": its old procedural builder is gone; a
   // lot the template does not fit is our house, as for the other trades.)
   // (Every other trade since 2026-11-12, ChatGPT's templates of 2026-11-01 to 11-03 with Gemini's interiors where they
   // passed the checks: the user, "just integrate wat we previously planned for settlements 2.0".)
   static final Map<String, String> PREBUILT = Map.ofEntries(Map.entry("Carpenter", "carpenter"), Map.entry("Grocer", "grocer"),
      Map.entry("Wool shop", "wool_shop"), Map.entry("Bookseller", "bookseller"), Map.entry("Map shop", "map_shop"), Map.entry("Weaver", "weaver"),
      Map.entry("Cooper", "cooper"), Map.entry("Armor shop", "armour_shop"), Map.entry("Weapon shop", "weapon_shop"),
      Map.entry("Tool shop", "tool_shop"), Map.entry("Butcher", "butcher"), Map.entry("Fishmonger", "fishmonger"),
      Map.entry("Leather goods", "leather_goods"), Map.entry("Ranger", "ranger"), Map.entry("Apothecary", "apothecary"),
      Map.entry("Baker", "baker"), Map.entry("Armorer", "armourer"), Map.entry("Weaponsmith", "weaponsmith"), Map.entry("Toolsmith", "toolsmith"),
      Map.entry("Mason", "mason"), Map.entry("Fletcher", "fletcher"), Map.entry("Tannery", "tannery"), Map.entry("Cartographer", "cartographer"),
      Map.entry(Houses.FISHERMAN, "fisherman"));


   /** A shop or workshop lot's template kind (PREBUILT), or null where its trade has none. */
   static String kind(CityPlan.Plot p) {
      if (p.landmark() != null || p.footprint() == null || !("shop".equals(p.use()) || "workshop".equals(p.use()))) {
         return null;
      }

      String kind = PREBUILT.get(Houses.name(p).get(0));
      return Prebuilt.has(kind) ? kind : null;
   }

   /**
    * Where lot `id`'s trade template stands (Prebuilt.place over its whole lot, the street side its front), worked out once
    * (BuildPlan.prebuilt); null where its trade has none or none fits.
    */
   static Prebuilt.Placed placed(BuildPlan b, int id, CityPlan.Plot p, int base, Houses.Around around) {
      String kind = kind(p);
      if (kind == null || base == Integer.MIN_VALUE) {
         return null;
      }

      // (Clear of the buildings next door by a block and a half: the template's air would cut their eaves, shutters and
      // sills where they reach over the lot's edge; found 2026-10-31 on 28 of 169 carpenters.)
      Houses.Around clear = new Houses.Around() {
         @Override
         public int height(int x, int z) {
            return near(b, id, x, z) ? BLOCKED : around.height(x, z);
         }

         @Override
         public boolean street(int x, int z) {
            return around.street(x, z);
         }

         @Override
         public Material paving(int x, int z) {
            return around.paving(x, z);
         }
      };
      return b.prebuilt.computeIfAbsent(id, k -> Optional.ofNullable(Prebuilt.place(new CityPlan.Plot(p.use(), kind, p.crop(), p.storeys(), p.ward(),
         p.outline(), p.front(), p.faces(), p.outline(), List.of()), base, clear, b.style.climate()))).orElse(null);
   }

   /** Whether lot `id` (a shop's or workshop's, not a landmark) stands as a trade template (placed, once worked out). */
   static boolean templated(BuildPlan b, int id) {
      Optional<Prebuilt.Placed> o = b.prebuilt.get(id);
      return o != null && o.isPresent() && b.plan.plots().get(id).landmark() == null;
   }

   /** Whether block x, z is within a block and a half of another lot's building (its footprint or a shed). */
   private static boolean near(BuildPlan b, int id, int x, int z) {
      // (And three blocks clear of the town wall and its towers: their roofs and parapets reach over the lots by it.)
      double px = x + 0.5, pz = z + 0.5;
      for (WallLayout.Piece w : b.walls.pieces) {
         if (Math.min(w.ax(), w.bx()) - w.half() - 3.0 <= px && px <= Math.max(w.ax(), w.bx()) + w.half() + 3.0
            && Math.min(w.az(), w.bz()) - w.half() - 3.0 <= pz && pz <= Math.max(w.az(), w.bz()) + w.half() + 3.0
            && segment(px, pz, w.ax(), w.az(), w.bx(), w.bz()) <= w.half() + 3.0) {
            return true;
         }
      }

      for (WallLayout.Tower t : b.walls.towers) {
         if (Fast.hypot(px - t.x(), pz - t.z()) <= t.radius() + 3.0) {
            return true;
         }
      }

      java.util.Set<Integer> seen = new java.util.HashSet<>();
      for (int cx = Math.floorDiv(x - 2, 16); cx <= Math.floorDiv(x + 2, 16); cx++) {
         for (int cz = Math.floorDiv(z - 2, 16); cz <= Math.floorDiv(z + 2, 16); cz++) {
            for (int q : b.plots(cx, cz)) {
               CityPlan.Plot plot = b.plan.plots().get(q);
               if (q == id || !seen.add(q) || plot.footprint() == null) {
                  continue;
               }

               if (Shapes.inside(plot.footprint(), x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, plot.footprint()) <= 1.6) {
                  return true;
               }

               for (List<double[]> shed : plot.sheds()) {
                  if (Shapes.inside(shed, x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, shed) <= 1.6) {
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   /** The distance from point x, z to the segment a-b. */
   private static double segment(double x, double z, double ax, double az, double bx, double bz) {
      double dx = bx - ax, dz = bz - az, len = dx * dx + dz * dz;
      double t = len == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - ax) * dx + (z - az) * dz) / len));
      return Fast.hypot(x - ax - t * dx, z - az - t * dz);
   }
}
