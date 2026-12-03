/* Settlements 2 - licensed under the GNU General Public License v3.0. */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Optional integration after houses; unbuildable reservations retain their diagnostic marker. (Merge, 2026-10-15: each
 * landmark is built once per plan and kept in BuildPlan.landmarks, its part taken by every chunk it touches, instead of
 * being built again in each.)
 */
final class LandmarkLayout {
   /**
    * A landmark's blocks, name boards and our dressing's things (LandmarkDressing), its form (ChatGPT's words), or none
    * and why; its way in (the columns from its door to the street, see clear), the floor's height and its own blocks there;
    * where its path meets the street (see approach), or null.
    */
   record Built(List<ChunkWork.Block> blocks, List<ChunkWork.Board> boards, List<ChunkWork.Thing> things, String form, String reason,
      java.util.Set<Long> way, int base, java.util.Set<Long> own, int[] approach) {
   }

   /**
    * Where a landmark's path from its double door (LandmarkModel.doorAndPath) meets the street: its two lines' first
    * street blocks {x1, z1, x2, z2} and the way on {dx, dz}; null for an angled site (its path runs aslant).
    */
   static int[] approach(LandmarkSite site) {
      int s = site.streetDistance;
      int dx = site.x(site.aisle, -s - 1) - site.x(site.aisle, -s);
      int dz = site.z(site.aisle, -s - 1) - site.z(site.aisle, -s);
      if (s <= 0 || Math.abs(dx) + Math.abs(dz) != 1) {
         return null;
      }

      return new int[]{site.x(site.aisle, -s), site.z(site.aisle, -s), site.x(site.aisle + 1, -s), site.z(site.aisle + 1, -s), dx, dz};
   }

   /** What may stand on a landmark's way in and is taken off it (see clear): hedges, garden trees, plants, fences, benches. */
   private static final java.util.Set<Material> OBSTACLES = java.util.EnumSet.of(Material.BUSH, Material.GARDEN_LOG, Material.GARDEN_LEAVES,
      Material.GARDEN_PLANT, Material.FIELD_FENCE, Material.TIMBER_RAIL, Material.STAIR_WOOD, Material.FLOWER_POT, Material.PLANTER, Material.BOX_FLOWER);

   /**
    * Landmarks built as our own houses when ChatGPT's builder cannot fit them (a shallow lot): see ChunkLayout.houses.
    * Every kind but the churches since 2026-10-18 (the user's 0v.4: "make sure the important buildigns are not failing":
    * none stands an empty outline; a church's site is now always one its builder fits, Landmarks.SITE).
    */
   static final java.util.Set<String> FALLBACK = java.util.Set.of("tavern", "inn", "smithy", "guardhouse", "guild_hall", "town_hall", "bathhouse",
      "granary", "barracks", "farmstead");
   /**
    * A hamlet's farmstead whose template fits nowhere on its lot (steep or narrow ground) is built as a plain house of one
    * storey, not left an empty foundation (1m.29, the user's screenshots of 2026-11-19, "empty foundations for structures
    * on hamlets"; /s2 here: "lot house (farmstead), ward village, a building").
    */
   static final String FARMSTEAD = "farmstead";

   /** The landmark on lot `id`, built once (see the class). */
   static Built built(BuildPlan b, int id, IntFunction<Houses.Around> terrain) {
      return built(b, id, b.plan.plots().get(id), terrain);
   }

   /** The landmark on lot `id` built as `plot` (a mage tower's square as a wizard tower where no form fits), once. */
   static Built built(BuildPlan b, int id, CityPlan.Plot plot, IntFunction<Houses.Around> terrain) {
      int base = b.ground.terrace(id);
      return b.landmarks.computeIfAbsent(id, k -> {
         // (A kind with templates is its template or nothing (0y.4): its way in the template's, no blocks of its own here.
         // It ran the old builder too, its door paths and the house put in its place where that builder found no room
         // following a building never built, 2026-11-03.)
         if (Prebuilt.has(plot.landmark())) {
            Prebuilt.Placed t = placed(b, id, plot, terrain);
            return new Built(List.of(), List.of(), List.of(), t == null ? "none" : t.entry().id(), t == null ? "no template fits" : "",
               t == null ? java.util.Set.of() : way(t), base, java.util.Set.of(), null);
         }

         // (No other kind is built here since the old landmark builders went, 2026-11-03: the user's pick "Delete it now".)
         return new Built(List.of(), List.of(), List.of(), "none", "no template for this kind", java.util.Set.of(), base, java.util.Set.of(), null);
      });
   }

   /**
    * Keeps every landmark's way in clear (the user's screenshots of 2026-10-17: "pathways to church and chapel blocked by
    * leaves", "no pathway or hole to walk inside": a great building's garden hedge, laid along its lot's edge, closed the
    * approach where the door faced the lot's corner): hedges, garden trees, plants, fences and benches not the landmark's
    * own come off its corridor from the door to the street, from its floor up. Run once the chunk's blocks are all laid.
    */
   static void clear(BuildPlan b, IntFunction<Houses.Around> terrain, int x0, int z0, List<ChunkWork.Block> out) {
      for (int id : b.plots(Math.floorDiv(x0, 16), Math.floorDiv(z0, 16))) {
         CityPlan.Plot plot = b.plan.plots().get(id);
         if (!LandmarkBuilder.builds(plot) || b.moatPlots.contains(id) || b.onRamp(id) || b.ground.terrace(id) == Integer.MIN_VALUE) {
            continue;
         }

         Built built = built(b, id, terrain);
         if (built.way().isEmpty()) {
            continue;
         }

         out.removeIf(k -> OBSTACLES.contains(k.material()) && k.y() > built.base() && k.y() <= built.base() + 12 && built.way().contains(col(k.x(), k.z()))
            && !built.own().contains(key(k.x(), k.y(), k.z())));
      }
   }

   /** A column's key. */
   private static long col(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   /** A block's key. */
   private static long key(int x, int y, int z) {
      return ((long)(x & 0x3ffffff) << 38) | ((long)(z & 0x3ffffff) << 12) | (y & 0xfff);
   }

   static void blocks(BuildPlan b, IntFunction<Houses.Around> terrain, int x0, int z0,
      List<ChunkWork.Block> out, List<ChunkWork.Board> boards, List<ChunkWork.Thing> things, List<ChunkWork.Template> templates) {
      for (int id : b.plots(Math.floorDiv(x0, 16), Math.floorDiv(z0, 16))) {
         CityPlan.Plot planned = b.plan.plots().get(id);
         int base = b.ground.terrace(id);
         // (Not on a castle's way: BuildPlan.onRamp.)
         if (b.onRamp(id)) { continue; }
         if (Prebuilt.has(planned.landmark()) && !b.moatPlots.contains(id) && base != Integer.MIN_VALUE) {
            if (!prebuilt(b, id, planned, base, terrain, x0, z0, out, templates) && "mage_tower".equals(planned.landmark())) {
               // (A mage tower's square where none of its forms fits, the ground too uneven: the round wizard tower's
               // template on it, our own builder's no longer, 2026-11-03.)
               prebuilt(b, id, new CityPlan.Plot(planned.use(), "wizard_tower", planned.crop(), Math.max(5, planned.storeys()), planned.ward(),
                  planned.outline(), planned.front(), planned.faces(), planned.footprint(), planned.sheds()), base, terrain, x0, z0, out, templates);
            }

            continue;
         }
         CityPlan.Plot plot = planned;
         if (!LandmarkBuilder.builds(plot) || b.moatPlots.contains(id) || base == Integer.MIN_VALUE) { continue; }
         Built built = built(b, id, plot, terrain);
         if (built.blocks().isEmpty()) { continue; }
         out.removeIf(k -> k.material() == Material.MARKER_LANDMARK && Shapes.inside(plot.footprint(), k.x() + .5, k.z() + .5));
         for (ChunkWork.Block k : built.blocks()) {
            if (k.x() >= x0 && k.x() < x0 + 16 && k.z() >= z0 && k.z() < z0 + 16) { out.add(k); }
         }
         for (ChunkWork.Board k : built.boards()) {
            if (k.x() >= x0 && k.x() < x0 + 16 && k.z() >= z0 && k.z() < z0 + 16) { boards.add(k); }
         }
         for (ChunkWork.Thing k : built.things()) {
            if (k.x() >= x0 && k.x() < x0 + 16 && k.z() >= z0 && k.z() < z0 + 16) { things.add(k); }
         }
      }
   }

   /**
    * Lot `id`'s template as `as` (the lot itself, or a mage tower's square as a round wizard tower), placed once
    * (Prebuilt.place); null where none fits.
    */
   static Prebuilt.Placed placed(BuildPlan b, int id, CityPlan.Plot as, IntFunction<Houses.Around> terrain) {
      // (The wizard tower in a mage tower's place kept under its own key, -1 - id.)
      int key = java.util.Objects.equals(as.landmark(), b.plan.plots().get(id).landmark()) ? id : -1 - id;
      return b.prebuilt.computeIfAbsent(key, k -> java.util.Optional.ofNullable(Prebuilt.place(as, b.ground.terrace(id), terrain.apply(id),
         b.style.climate()))).orElse(null);
   }

   /**
    * Whether lot `id`'s landmark stands nowhere: a kind with templates where none fits, another where its builder found no
    * room (FALLBACK kinds are then built as our own houses: ChunkLayout.houses).
    */
   static boolean missing(BuildPlan b, int id, IntFunction<Houses.Around> terrain) {
      CityPlan.Plot plot = b.plan.plots().get(id);
      return Prebuilt.has(plot.landmark()) ? placed(b, id, plot, terrain) == null : built(b, id, terrain).blocks().isEmpty();
   }

   /** A placed template's way in, as emit lays it: the columns from its door out to the street, three wide. */
   private static java.util.Set<Long> way(Prebuilt.Placed p) {
      java.util.Set<Long> way = new java.util.HashSet<>();
      int dx = Integer.signum(p.out()[0] - p.door()[0]), dz = Integer.signum(p.out()[1] - p.door()[1]);
      for (int s = 1; s < Math.abs(p.out()[0] - p.door()[0]) + Math.abs(p.out()[1] - p.door()[1]); s++) {
         for (int a = -1; a <= 1; a++) {
            way.add(col(p.door()[0] + dx * s + (dz != 0 ? a : 0), p.door()[1] + dz * s + (dx != 0 ? a : 0)));
         }
      }

      return way;
   }

   /**
    * A prebuilt landmark (Prebuilt, the picks of 2026-10-29: it replaces the procedural kind): its template, the part of
    * its lot in this chunk cleared of the lot's marker, and a path of the street's paving from its way in to the street.
    * Where no template fits the lot stays marked, as an unbuilt landmark's does.
    */
   private static boolean prebuilt(BuildPlan b, int id, CityPlan.Plot plot, int base, IntFunction<Houses.Around> terrain, int x0, int z0,
      List<ChunkWork.Block> out, List<ChunkWork.Template> templates) {
      Prebuilt.Placed p = placed(b, id, plot, terrain);
      if (p == null) {
         return false;
      }
      out.removeIf(k -> k.material() == Material.MARKER_LANDMARK && Shapes.inside(plot.footprint(), k.x() + .5, k.z() + .5));
      int had = templates.size();
      emit(b, p, plot, base, x0, z0, out, templates);
      // (A pillagers' tower in a pirates' cove in the pirates' look: Prebuilt.COVE.)
      if ("cove".equals(b.plan.tier()) && templates.size() > had && p.entry().kind().startsWith("pillager_")) {
         ChunkWork.Template t = templates.get(had);
         templates.set(had, ChunkWork.Template.prebuilt(t.id() + Prebuilt.COVE, t.x(), t.y(), t.z(), t.rotation(), t.w(), t.d()));
      }
      return true;
   }

   /** Whether the plan is a village or hamlet inside walls (its houses roofed in wood, not thatch: Houses.villageWood). */
   private static boolean walledSmall(CityPlan plan) {
      return ("village".equals(plan.tier()) || "hamlet".equals(plan.tier())) && !plan.walls().isEmpty();
   }

   /**
    * A placed template's part for this chunk: the template where its box meets the chunk, and a path of dirt from its way
    * in to the street (also a shop's or workshop's, TradeBuildings). Marked Prebuilt.TOWN inside a town's walls.
    */
   static void emit(BuildPlan b, Prebuilt.Placed p, CityPlan.Plot plot, int base, int x0, int z0, List<ChunkWork.Block> out, List<ChunkWork.Template> templates) {
      if (p.x() <= x0 + 15 && p.x() + p.w() - 1 >= x0 && p.z() <= z0 + 15 && p.z() + p.d() - 1 >= z0) {
         // (Its roof the houses' roof round it, RoofLook: not a rich ward's copy nor the pillagers', pirates' or hot lands' ones.)
         boolean town = Prebuilt.town(b.plan, plot);
         boolean roof = !Houses.RICH.contains(plot.ward()) && !Houses.PILLAGER.equals(plot.ward()) && RoofLook.applies(p.entry().id());
         String tid = p.entry().id() + (Prebuilt.rich(plot) ? Prebuilt.RICH : "") + (town ? Prebuilt.TOWN
            : !roof ? "" : walledSmall(b.plan) ? Prebuilt.WALLED : Prebuilt.VILLAGE);
         templates.add(ChunkWork.Template.prebuilt(tid, p.x(), p.y(), p.z(), p.turns(), p.w(), p.d()));
      }
      // The way in: three wide, from the template's front out to the street, on the lot's level.
      int dx = Integer.signum(p.out()[0] - p.door()[0]), dz = Integer.signum(p.out()[1] - p.door()[1]);
      for (int s = 1; s < Math.abs(p.out()[0] - p.door()[0]) + Math.abs(p.out()[1] - p.door()[1]); s++) {
         for (int a = -1; a <= 1; a++) {
            int x = p.door()[0] + dx * s + (dz != 0 ? a : 0), z = p.door()[1] + dz * s + (dx != 0 ? a : 0);
            if (x >= x0 && x < x0 + 16 && z >= z0 && z < z0 + 16) {
               out.add(new ChunkWork.Block(x, base, z, Material.DIRT_PATH, Material.Shape.FULL, 0));
            }
         }
      }
   }
}
