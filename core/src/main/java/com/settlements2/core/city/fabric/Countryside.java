/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import com.settlements2.core.Fast;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.util.Rnd;
import com.settlements2.core.watabou.wards.WardType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.locationtech.jts.geom.Geometry;

/**
 * Outside the walls (PLAN §7.12): the roadside houses thinning out away from the gates (ribbon development), and
 * the farmland round the town - open-field strips laid across from the roads, orchards and vineyards on sunny
 * slopes, pastures on rough ground - with windmills on the rises.
 */
public final class Countryside {
   private static final String[] CROPS = {"wheat", "wheat", "wheat", "barley", "potatoes", "carrots", "beetroots", "flax", "cabbages"};

   private Countryside() {
   }

   public static void lay(Fabric f, Model m, Rnd rnd) {
      if (m.site == null) {
         return;
      }

      ribbons(f, m, rnd);
      List<Patch> farmland = farmland(m);
      // (The big ones outside the walls before the fields, which are laid round them: the user's 29th list, 1a.16,
      // "generate the farmlands after the structures and landmarks are placed"; the pick "Fields after". They were cut
      // out of the fields laid first. outside() draws nothing from rnd: the fields' draws are as before.)
      int had = f.lots.size();
      Hamlets hamlets = outside(f, m, farmland);
      hubs(f);
      List<Polygon> standing = new ArrayList<>();
      for (Lot lot : f.lots.subList(had, f.lots.size())) {
         standing.add(lot.shape);
      }

      for (Patch p : farmland) {
         // (Drawn only for a share below one, so the other tiers' fields stay as they were.)
         if (m.options.farmShare >= 1.0 || rnd.bool(m.options.farmShare)) {
            fields(f, m, p, rnd, standing);
         }
      }

      // (The arena and its neighbours were set before the fields: Fabric.build, arenaFirst.)
      for (Polygon land : f.arenaLand) {
         clear(f, land);
      }

      windmills(f, m, farmland, rnd);
      // (The hamlets last, the fields cut from under them: what stood before, and so the town's size, as before.)
      if (hamlets != null) {
         hamlets(f, m, farmland, hamlets.list(), hamlets.walls(), hamlets.made());
      }
   }

   /** What outside() leaves for the hamlets: the work landmarks set, the walls' keep-outs, and the ground taken. */
   private record Hamlets(List<Hamlet> list, Geometry walls, Geometry made) {
   }

   /** The farmland patches of the city: its countryside and farms within its reach (Options.farmReach). */
   private static List<Patch> farmland(Model m) {
      double reach = Math.max(m.cityRadius, 20.0) * m.options.farmReach;
      Point centre = m.center;
      List<Patch> farmland = new ArrayList<>();
      for (Patch p : m.patches) {
         if (p.water || p.withinCity || p.ward == null) {
            continue;
         }

         WardType t = p.ward.type();
         if ((t == WardType.COUNTRYSIDE || t == WardType.FARM) && Point.distance(p.shape.centroid(), centre) < reach) {
            farmland.add(p);
         }
      }

      return farmland;
   }

   /**
    * A capital's arena and what stands round it (arena), before the town's landmarks (Fabric.build): the user's pick for
    * 1a.3, "arena tavern get priority, so generate that first".
    */
   static void arenaFirst(Fabric f, Model m) {
      if (m.site == null) {
         return;
      }

      arena(f, m, farmland(m));
   }

   /**
    * An arena's footprint (blocks across x and along z): the smaller, a capital's great one; its templates' own sizes and
    * Prebuilt.SPARE (Prebuilt.rooms). (They were the sizes in the templates' names, 70 x 82 and 82 x 98, which trimmed to
    * what they build are 66 x 85 and 76 x 100: no arena fitted its lot, 2026-11-03.)
    */
   private static final double[][] ARENA = arenaRooms();

   private static double[][] arenaRooms() {
      double[][] rooms = com.settlements2.core.world.Prebuilt.rooms("arena");
      if (rooms.length < 2) {
         return new double[][]{{70.0, 82.0}, {82.0, 98.0}};
      }

      java.util.Arrays.sort(rooms, (x, y) -> Double.compare(x[0] * x[1], y[0] * y[1]));
      return new double[][]{rooms[0], rooms[rooms.length - 1]};
   }

   /** Blocks the castle's land may grow by in the world (CastleWalls.GROW_MOST 24, and a little). */
   private static final double CASTLE_GROW = 32.0;
   /** Blocks from the castle's line within which a stretch of the town's wall runs along it (CastleWalls.ALONG 6). */
   private static final double CASTLE_ALONG = 6.0;

   /**
    * Where the town's wall may run once the castle is drawn round its building in the world (CastleWalls.draw, after this
    * plan): the stretch of the town's wall along the castle goes round the new castle's corners instead, straight from
    * them back to the town's wall, and across what stood outside there (a river city's barracks, 2026-11-03). Kept clear:
    * the hull of the castle's land, grown by CASTLE_GROW, and the town's wall points beside each stretch along it, with
    * the wall's half width and Squaring.WALL_GAP round it. Empty where there is no castle.
    */
   static Geometry castleKeep(Model m) {
      if (m.citadel == null || !(m.citadel.ward instanceof com.settlements2.core.watabou.wards.Castle castle) || castle.wall == null
         || castle.wall.shape == null || castle.wall.shape.size() < 3 || m.site == null) {
         return Geo.F.createPolygon();
      }

      double u = m.site.unit;
      Geometry land = Geo.of(castle.wall.shape);
      Geometry edge = land.getBoundary();
      List<org.locationtech.jts.geom.Coordinate> points = new ArrayList<>();
      for (org.locationtech.jts.geom.Coordinate c : land.buffer(CASTLE_GROW / u).getCoordinates()) {
         points.add(c);
      }

      for (com.settlements2.core.watabou.building.CurtainWall w : java.util.Arrays.asList(m.wall, m.border)) {
         if (w == null || w.shape == null || w.shape.size() < 3) {
            continue;
         }

         List<Point> line = w.line();
         int n = line.size();
         for (int i = 0; i < n; i++) {
            Point a = line.get(i);
            Point b = line.get((i + 1) % n);
            boolean along = true;
            for (Point q : new Point[]{a, b, new Point((a.x + b.x) / 2.0, (a.y + b.y) / 2.0)}) {
               along &= edge.distance(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(q.x, q.y))) * u < CASTLE_ALONG;
            }

            if (along) {
               for (int k = -1; k <= 2; k++) {
                  Point q = line.get(((i + k) % n + n) % n);
                  points.add(new org.locationtech.jts.geom.Coordinate(q.x, q.y));
               }
            }
         }
      }

      double half = m.options == null ? 1.5 : m.options.wallHalf;
      return Geo.F.createMultiPointFromCoords(points.toArray(org.locationtech.jts.geom.Coordinate[]::new)).convexHull()
         .buffer((half + Squaring.WALL_GAP) / u);
   }

   /**
    * A capital's arena, just outside the walls as the Romans built them (the user, 2026-10-29: town blocks are never
    * big enough for ChatGPT's): on the levelest farmland nearest a gate, its whole oval owned, with open ground round it
    * for its way in. The fields there go; houses stay (the arena goes elsewhere).
    */
   private static void arena(Fabric f, Model m, List<Patch> farmland) {
      if (m.nPatches < 26) {
         return;
      }

      List<Point> gates = m.gates == null ? List.of() : m.gates;
      // Clear of the walls' moat (about 12 blocks out: BuildPlan.moatPlots leaves out what lies in it) and of the
      // gates' barbicans and approaches.
      Geometry walls = Geo.F.createPolygon();
      for (com.settlements2.core.watabou.building.CurtainWall w : java.util.Arrays.asList(m.wall, m.border)) {
         if (w != null && w.shape != null && w.shape.size() >= 3) {
            walls = Geo.union(walls, Geo.of(w.shape).getBoundary().buffer(20.0 / m.site.unit));
         }
      }

      walls = Geo.union(walls, castleKeep(m));

      for (Point g : gates) {
         walls = Geo.union(walls, Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(g.x, g.y)).buffer(32.0 / m.site.unit));
      }

      Polygon[] best = null;
      Patch at = null;
      double bestScore = -Double.MAX_VALUE;
      for (Patch p : farmland) {
         Polygon[] site = openSite(m.site, p.shape, Geo.union(blocked(f, p), walls), ARENA, 1, 0.0, q -> {
            double d = Double.MAX_VALUE;
            for (Point g : gates) {
               d = Math.min(d, Point.distance(g, q));
            }

            return gates.isEmpty() ? -Point.distance(q, m.center) : -d;
         }, q -> false);
         if (site != null && site[3].get(0).x > bestScore) {
            bestScore = site[3].get(0).x;
            best = site;
            at = p;
         }
      }

      if (best == null) {
         return;
      }

      clear(f, best[2]);
      // (Its lot with its corners cut, ARENA_CORNER, GroundPlan levelling lots by their outline: the oval's own ground levelled, the box's corners left
      // to the open ground round it, which follows the land; the user's answer of 2026-11-18, "Ease corners into land".)
      double[] fb = box(best[0]);
      Lot lot = new Lot(cornersCut(best[1], fb), null, null, Frontage.NONE, Lot.Use.LANDMARK, at, at.ward.type());
      lot.landmark = "arena";
      lot.footprint = best[0];
      lot.storeys = 3;
      f.lots.add(lot);
      f.arenaLand.add(best[2]);
      if (m.options.pillagerKinds == null) {
         arenaRing(f, m, farmland, best, walls);
      }
   }

   /** What stands round a capital's arena (arenaRing), in this order. */
   private static final String[] ARENA_RING = {"tavern", "inn", "house", "house", "house", "house"};
   /** How far (blocks) from the arena's open ground they stand at most. */
   private static final double ARENA_REACH = 64.0;
   /** What a tavern's or inn's narrow front turned away from the arena costs (blocks nearer it). */
   private static final double ARENA_TURN = 24.0;
   /** A house's footprints round the arena (blocks across x and along z; the bigger first), its own ground and open ground round it. */
   private static final double[][] HOUSE_ROOM = {{9.0, 11.0}, {7.0, 9.0}};
   private static final double HOUSE_OWN = 2.0;
   private static final double HOUSE_OPEN = 2.0;

   /**
    * Round a capital's arena (the user's picks for 1a.3, docs/picks/core-2026-11-07-arena.json: "Round the arena", "3 to
    * 4" houses): a tavern and an inn on the open ground nearest it, INN_APART_BLOCKS apart (LM-2), their narrow fronts
    * toward it, then up to four houses facing it; each within ARENA_REACH of its open ground (`arena`: footprint, lot,
    * cleared ground), clear of that ground (its way in), of the walls' keep-outs `walls` and of each other, its front
    * on the side toward the arena (open country: its way in ends at its own ground's edge). Counted with the works
    * outside (Fabric.outsideWorks), so the town is sized as before.
    */
   private static void arenaRing(Fabric f, Model m, List<Patch> farmland, Polygon[] arena, Geometry walls) {
      double u = m.site.unit;
      Geometry ground = Geo.of(arena[2]);
      Geometry reach = ground.buffer(ARENA_REACH / u);
      Point mid = arena[0].centroid();
      // (Only the farmland within reach, cut to it: the search runs over a ring round the arena, not whole patches.)
      List<Patch> near = new ArrayList<>();
      List<Polygon> areas = new ArrayList<>();
      for (Patch p : farmland) {
         Polygon area = Geo.largest(Geo.intersection(Geo.of(p.shape), reach));
         if (area != null && area.size() >= 3) {
            near.add(p);
            areas.add(area);
         }
      }

      Geometry made = ground;
      java.util.Map<String, List<Point>> stood = new java.util.HashMap<>();
      for (String kind : ARENA_RING) {
         boolean house = kind.equals("house");
         double[][] sizes = house ? HOUSE_ROOM : Landmarks.outsideRooms(kind);
         String other = kind.equals("tavern") ? "inn" : kind.equals("inn") ? "tavern" : null;
         List<Point> rival = other == null ? List.of() : stood.getOrDefault(other, List.of());
         Geometry keep = Geo.union(walls, made);
         Polygon[] best = null;
         Patch at = null;
         double bestScore = -Double.MAX_VALUE;
         for (int k = 0; k < sizes.length && best == null; k++) {
            for (int turn = 0; turn < 2; turn++) {
               double[][] one = {turn == 0 ? sizes[k] : new double[]{sizes[k][1], sizes[k][0]}};
               // (Its narrow sides across x, facing +-y: a template's front is its narrow side.)
               boolean narrowX = one[0][0] <= one[0][1];
               for (int i = 0; i < near.size(); i++) {
                  Patch p = near.get(i);
                  Polygon[] site = openSite(m.site, areas.get(i), Geo.union(blocked(f, p), keep), one, 0, 0.0, q -> {
                     double dx = Math.abs(mid.x - q.x);
                     double dy = Math.abs(mid.y - q.y);
                     boolean faces = house || (narrowX ? dy >= dx : dx >= dy);
                     return -ground.distance(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(q.x, q.y))) * u - (faces ? 0.0 : ARENA_TURN);
                  }, q -> rival.stream().anyMatch(o -> Point.distance(o, q) * u < INN_APART_BLOCKS), house ? HOUSE_OWN : MILL_OWN,
                     house ? HOUSE_OPEN : MILL_OPEN);
                  if (site != null && site[3].get(0).x > bestScore) {
                     bestScore = site[3].get(0).x;
                     best = site;
                     at = p;
                  }
               }
            }
         }

         if (best == null) {
            continue;
         }

         // (Its front the side of its own ground toward the arena: for a tavern or an inn one of its narrow sides.)
         double[] b = box(best[1]);
         Point c = best[0].centroid();
         double fw = box(best[0])[2] - box(best[0])[0];
         double fd = box(best[0])[3] - box(best[0])[1];
         boolean alongY = house ? Math.abs(mid.y - c.y) >= Math.abs(mid.x - c.x) : fw <= fd;
         Point fa;
         Point fb;
         if (alongY) {
            double y = mid.y > c.y ? b[3] : b[1];
            fa = new Point(b[0], y);
            fb = new Point(b[2], y);
         } else {
            double x = mid.x > c.x ? b[2] : b[0];
            fa = new Point(x, b[1]);
            fb = new Point(x, b[3]);
         }

         Lot lot = new Lot(best[1], fa, fb, Frontage.NONE, house ? Lot.Use.HOUSE : Lot.Use.LANDMARK, at, at.ward.type());
         lot.landmark = house ? null : kind;
         lot.footprint = best[0];
         lot.storeys = house ? 2 : 1;
         f.lots.add(lot);
         f.outsideWorks++;
         f.arenaLand.add(best[2]);
         made = Geo.union(made, Geo.of(best[1]));
         stood.computeIfAbsent(kind, x -> new ArrayList<>()).add(c);
      }
   }

   /**
    * ChatGPT's big ones no town block had room for (Fabric.outside, Landmarks.bigWorks; the user's pick of 2026-10-30,
    * "Outside the walls there"): each just outside the walls on the fields beside a road (its lot reaching the road, its
    * way in over it), a stable nearest a gate, a building site nearest the town (where it grows); the bigger template
    * where it fits, its narrow front either way round. Clear of the moat, the gates' approaches and what stands there;
    * the fields under it go.
    */
   private static Hamlets outside(Fabric f, Model m, List<Patch> farmland) {
      if (f.outside.isEmpty()) {
         return null;
      }

      List<Point> gates = m.gates == null ? List.of() : m.gates;
      Geometry walls = Geo.F.createPolygon();
      for (com.settlements2.core.watabou.building.CurtainWall w : java.util.Arrays.asList(m.wall, m.border)) {
         if (w != null && w.shape != null && w.shape.size() >= 3) {
            walls = Geo.union(walls, Geo.of(w.shape).getBoundary().buffer(20.0 / m.site.unit));
         }
      }

      walls = Geo.union(walls, castleKeep(m));

      for (Point g : gates) {
         walls = Geo.union(walls, Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(g.x, g.y)).buffer(24.0 / m.site.unit));
      }

      // (1n.12: and where the roads between the settlements start, and their way on out: a stable's lot over a gate road's
      // end had the trade road start inside it, cut through its platform.)
      if (ROAD_SITES.get()) {
         walls = Geo.union(walls, roadStarts(m, gates));
      }

      // (The roads out, along the patches' edges: the lot must reach one. As plain segments {x1, y1, x2, y2}: the ray test
      // runs for every spot tried, so it is plain arithmetic.)
      List<double[]> ways = new ArrayList<>();
      for (List<Polygon> list : java.util.Arrays.asList(m.roads, m.arteries)) {
         for (Polygon r : list == null ? List.<Polygon>of() : list) {
            for (int i = 0; i + 1 < r.size(); i++) {
               ways.add(new double[]{r.get(i).x, r.get(i).y, r.get(i + 1).x, r.get(i + 1).y});
            }
         }
      }

      if (ways.isEmpty()) {
         return null;
      }

      // (Only the patches outside the walls big enough for the smaller square and near a road; what stands on each worked
      // out once.)
      double u = m.site.unit;
      double reach = OUT_FAR / u;
      double small = Math.min(Math.min(Landmarks.STABLE_ROOM[1][0] * Landmarks.STABLE_ROOM[1][1], Landmarks.SITE_ROOM[1][0] * Landmarks.SITE_ROOM[1][1]),
         Landmarks.MINE_ROOM[1][0] * Landmarks.MINE_ROOM[1][1]) / (u * u);
      boolean city = m.nPatches >= 14;
      for (String kind : f.outside) {
         if (Landmarks.WATER_ROOM.containsKey(kind)) {
            for (double[] r : Landmarks.waterRoom(kind, city)) {
               small = Math.min(small, r[0] * r[1] / (u * u));
            }
         }
      }
      List<Patch> near = new ArrayList<>();
      List<Patch> open = new ArrayList<>();
      // (The farmsteads' (smaller): only the FARM_PATCHES nearest the town, near a road; the search over every patch
      // doubled a town's planning time.)
      double farmSmall = Double.MAX_VALUE;
      for (double[][] rooms : FARM_ROOM.values()) {
         for (double[] r : rooms) {
            farmSmall = Math.min(farmSmall, r[0] * r[1] / (u * u));
         }
      }

      List<Patch> farmNear = new ArrayList<>();
      java.util.Map<Patch, Geometry> standing = new java.util.HashMap<>();
      boolean anyFarm = f.outside.stream().anyMatch(FARM_ROOM::containsKey);
      for (Patch p : farmland) {
         if (p.withinWalls || Math.abs(p.shape.square()) < Math.min(small, anyFarm ? farmSmall : small)) {
            continue;
         }

         double[] b = box(p.shape);
         boolean close = false;
         for (double[] w : ways) {
            close |= Math.max(w[0], w[2]) >= b[0] - reach && Math.min(w[0], w[2]) <= b[2] + reach
               && Math.max(w[1], w[3]) >= b[1] - reach && Math.min(w[1], w[3]) <= b[3] + reach;
         }

         if (close) {
            farmNear.add(p);
         }

         if (Math.abs(p.shape.square()) < small) {
            continue;
         }

         open.add(p);
         if (close) {
            near.add(p);
            standing.put(p, blocked(f, p));
         }
      }

      farmNear.sort(java.util.Comparator.comparingDouble(p -> Point.distance(p.shape.centroid(), m.center)));
      if (farmNear.size() > FARM_PATCHES) {
         farmNear.subList(FARM_PATCHES, farmNear.size()).clear();
      }

      // (The waterfront's: on the shore, the patches with a side on the water or a corner within SHORE_REACH of it, worked
      // out once.)
      java.util.Set<Patch> shore = new java.util.HashSet<>();
      for (Patch p : open) {
         boolean by = m.waterSides(p) > 0;
         for (int i = 0; i < p.shape.size() && !by; i++) {
            by = m.site.shore(p.shape.get(i)) <= SHORE_REACH;
         }

         if (by) {
            shore.add(p);
         }
      }

      Geometry made = Geo.F.createPolygon();
      List<Point> farms = new ArrayList<>();
      List<Hamlet> hamlets = new ArrayList<>();
      // (A shipyard and a ferry house first: their slipway and boat bay need the waterline itself, which the other
      // waterfront kinds, each as near the water as it can stand, would take before them.)
      List<String> order = new ArrayList<>(f.outside);
      order.sort(java.util.Comparator.comparingInt(k -> Landmarks.WATER_FACING.contains(k) ? 0 : 1));
      // (Ours with no room inside: only the patches within NEAR_WALLS of the walls searched, and a kind none found a spot
      // for not searched again; a capital's dozen taverns made its plan four times slower.)
      com.settlements2.core.watabou.building.CurtainWall wallLine = m.wall != null ? m.wall : m.border;
      Geometry wallEdge = wallLine != null && wallLine.shape != null && wallLine.shape.size() >= 3 ? Geo.of(wallLine.shape).getBoundary() : null;
      java.util.Map<Patch, Boolean> byWalls = new java.util.HashMap<>();
      java.util.Set<String> noSpot = new java.util.HashSet<>();
      for (String kind : order) {
         // (S2: a pillagers' building searched so too, near the walls only.)
         boolean ours = Landmarks.TEMPLATE_FIRST.contains(kind) || kind.startsWith(Landmarks.PILLAGER);
         if (ours && noSpot.contains(kind)) {
            continue;
         }

         boolean stable = kind.equals("stable");
         boolean mine = kind.equals("mine_entrance");
         boolean water = Landmarks.WATER_ROOM.containsKey(kind);
         boolean farm = FARM_ROOM.containsKey(kind);
         // (A shipyard's or a ferry house's front is to the water: no road needed, its way in over its own ground.)
         boolean facing = Landmarks.WATER_FACING.contains(kind);
         // (S2: a pillagers' building with no room inside their walls (Landmarks.pillagers): its template's room, and near the
         // walls as ours.)
         boolean pillager = kind.startsWith(Landmarks.PILLAGER) && m.options.pillagerRooms != null && m.options.pillagerRooms.containsKey(kind);
         // (One of ours with no room inside the walls: its own templates' rooms, Landmarks.TEMPLATE_FIRST.)
         double[][] sizes = pillager ? new double[][]{m.options.pillagerRooms.get(kind)} : farm ? FARM_ROOM.get(kind) : water ? Landmarks.waterRoom(kind, city) : stable ? Landmarks.STABLE_ROOM : mine ? Landmarks.MINE_ROOM
            : Landmarks.TEMPLATE_FIRST.contains(kind) ? Landmarks.outsideRooms(kind) : Landmarks.SITE_ROOM;
         Polygon[] best = null;
         Patch at = null;
         double bestScore = -Double.MAX_VALUE;
         // (One of a kind kept apart, Landmarks.SPREAD: never within SPREAD_BLOCKS of another of its kind, inside the walls or
         // out (the user's LM-1); two taverns with no room inside a city's walls stood side by side outside them.)
         List<Point> same = new ArrayList<>();
         if (Landmarks.SPREAD.contains(kind)) {
            for (Lot l : f.lots) {
               if (kind.equals(l.landmark)) {
                  same.add((l.footprint != null ? l.footprint : l.shape).centroid());
               }
            }
         }
         // (And a tavern INN_APART_BLOCKS from every inn, an inn from every tavern: the user's LM-2 outside the walls too; a
         // capital's tavern outside stood 51 blocks from an inn outside, InnerWardTest, 2026-11-03.)
         List<Point> rival = new ArrayList<>();
         String other = kind.equals("tavern") ? "inn" : kind.equals("inn") ? "tavern" : null;
         if (other != null) {
            for (Lot l : f.lots) {
               if (other.equals(l.landmark)) {
                  rival.add((l.footprint != null ? l.footprint : l.shape).centroid());
               }
            }
         }
         Geometry keep = Geo.union(walls, made);
         java.util.Map<Patch, Geometry> kept = new java.util.HashMap<>();
         java.util.function.Function<Patch, Geometry> keptOf = p -> kept.computeIfAbsent(p, q -> {
            double[] b = box(q.shape);
            Geometry env = Geo.F.toGeometry(new org.locationtech.jts.geom.Envelope(b[0] - 1.0, b[2] + 1.0, b[1] - 1.0, b[3] + 1.0));
            return Geo.union(standing.computeIfAbsent(q, r -> blocked(f, r)), Geo.intersection(keep, env));
         });

         // (A road within OUT_REACH first; where none, as far as OUT_FAR: a market town's few roads out, the land beside them
         // mostly within the gates' and walls' keep-outs. Last (0), anywhere on the fields outside, no road needed: a way in
         // over its own ground, its front toward the town.)
         double bestOut = OUT_REACH;
         // (The site chosen read block by block for water the coarse land missed, its own ground dry, else searched again
         // without it, up to WET_TRIES times: a wetland's small pools, taken for filled ponds, are traced as a stream in
         // game and left open in its levelled lot; the 35th list's 1g.26, "structures are spawning on ftf wetland terrain".)
         List<double[]> wetHere = water ? new ArrayList<>() : m.site.wetFound;
         for (int wetTry = 0; ; wetTry++) {
         best = null;
         at = null;
         bestScore = -Double.MAX_VALUE;
         bestOut = OUT_REACH;
         for (double out : facing ? new double[]{0.0} : new double[]{OUT_REACH, OUT_FAR, 0.0}) {
         for (int k = 0; k < sizes.length && best == null; k++) {
            for (int turn = 0; turn < 2; turn++) {
               double[][] one = {turn == 0 ? sizes[k] : new double[]{sizes[k][1], sizes[k][0]}};
               double hw = one[0][0] / u / 2.0 + (MILL_OWN + MILL_OPEN) / u;
               double hd = one[0][1] / u / 2.0 + (MILL_OWN + MILL_OPEN) / u;
               for (Patch p : farm ? farmNear : out > 0.0 ? near : open) {
                  if (Math.abs(p.shape.square()) < 4.0 * hw * hd || water && !shore.contains(p)) {
                     continue;
                  }

                  if (ours && wallEdge != null && !byWalls.computeIfAbsent(p, q -> wallEdge.distance(Geo.of(q.shape)) * u <= NEAR_WALLS)) {
                     continue;
                  }

                  // (A mine entrance up the hillside: each block of height weighs as much as a unit nearer the town.)
                  Polygon[] site = openSite(m.site, p.shape, keptOf.apply(p), one, 0, mine ? 1.0 : 0.0, q -> {
                     double d = Double.MAX_VALUE;
                     if (stable) {
                        for (Point g : gates) {
                           d = Math.min(d, Point.distance(g, q));
                        }
                     }

                     // (A farmstead near the town among its fields, but FARM_APART from the others.)
                     if (farm) {
                        double apart = FARM_APART / u;
                        for (Point o : farms) {
                           apart = Math.min(apart, Point.distance(o, q));
                        }

                        return apart - Point.distance(q, m.center);
                     }

                     // (A waterfront one as near the water as it can stand (each block off it as a unit), then the town.)
                     return -(water ? m.site.shore(q) + 0.2 * Point.distance(q, m.center) : gates.isEmpty() || !stable ? Point.distance(q, m.center) : d);
                  }, q -> same.stream().anyMatch(o -> Point.distance(o, q) * u < SPREAD_BLOCKS)
                     || water && m.site.shore(q) > WATER_NEAR + Math.min(one[0][0], one[0][1]) / 2.0
                     || rival.stream().anyMatch(o -> Point.distance(o, q) * u < INN_APART_BLOCKS)
                     || facing && waterSide(m.site, q, hw, hd) < 0 || out > 0.0 && Double.isNaN(roadAhead(q, hw, hd, ways, u, out, hw <= hd))
                     && (!mine || Double.isNaN(roadAhead(q, hw, hd, ways, u, out, hw > hd))), MILL_OWN, MILL_OPEN, wetHere, water ? 0.0 : WET_AROUND,
                     // (1n.12: a level site first; not a mine's, up its hillside, nor a waterfront one's, at its shore.)
                     ROAD_SITES.get() && !mine && !water ? OUT_ROUGH : Double.POSITIVE_INFINITY);
                  if (site != null && site[3].get(0).x > bestScore) {
                     bestScore = site[3].get(0).x;
                     best = site;
                     at = p;
                     bestOut = out;
                  }
               }
            }
         }
         }

         // (A waterside one, a shipyard or a ferry house, stands at the water: only its building is read, and the water it
         // finds kept to its own search, so the shore's water does not keep the others, nor itself, off the shore.)
         if (best == null || fineDry(m.site, water ? best[0] : best[1], wetHere)) {
            break;
         }

         if (wetTry == WET_TRIES) {
            best = null;
            break;
         }
         }

         if (best == null) {
            if (ours) {
               noSpot.add(kind);
            }

            continue;
         }

         // (One of ours with no room inside only just outside the walls, NEAR_WALLS of them at most, else none: the user's
         // pick of 2026-11-02, "Outside, near walls only", docs/picks/core-0y4-landmarks.json.)
         com.settlements2.core.watabou.building.CurtainWall line = m.wall != null ? m.wall : m.border;
         if ((Landmarks.TEMPLATE_FIRST.contains(kind) || pillager) && line != null && line.shape != null && line.shape.size() >= 3
            && Geo.of(line.shape).getBoundary().distance(Geo.of(best[2])) * u > NEAR_WALLS) {
            noSpot.add(kind);
            continue;
         }

         // (Its lot the whole cleared square and a strip its full width from the narrow side facing the road out to just
         // past it, so the way in runs straight over its own ground onto the road.)
         Polygon c = best[2];
         double x0 = c.get(0).x, y0 = c.get(0).y, x1 = c.get(2).x, y1 = c.get(2).y;
         Point mid = new Point((x0 + x1) / 2.0, (y0 + y1) / 2.0);
         double hw = (x1 - x0) / 2.0, hd = (y1 - y0) / 2.0;
         // (Its narrow side to the road; a mine entrance, near square, either. With no road (bestOut 0) the side toward the
         // town, no strip.)
         double toX = m.center.x - mid.x, toY = m.center.y - mid.y;
         if (facing) {
            // (Toward the water: the side it lies nearest straight out from.)
            int k = Math.max(0, waterSide(m.site, mid, hw, hd));
            toX = k == 2 ? -1.0 : k == 3 ? 1.0 : 0.0;
            toY = k == 0 ? -1.0 : k == 1 ? 1.0 : 0.0;
         }

         boolean narrowX = bestOut == 0.0 ? (mine || facing ? Math.abs(toY) >= Math.abs(toX) : hw <= hd)
            : !Double.isNaN(roadAhead(mid, hw, hd, ways, u, bestOut, hw <= hd)) ? hw <= hd : hw > hd;
         double ahead = bestOut == 0.0 ? ((narrowX ? toY : toX) >= 0.0 ? 1.0 : -1.0) : roadAhead(mid, hw, hd, ways, u, bestOut, narrowX);
         if (Double.isNaN(ahead)) {
            continue;
         }

         int e = ahead > 0.0 ? 1 : -1;
         double len = bestOut == 0.0 ? 0.0 : Math.abs(ahead) - 1.0 + 2.0 / u;
         // (Its lot cut to the footprint and OUT_KEEP round it, and a strip OUT_WAY wide from the middle of its side toward
         // the road out to just past it: the search keeps its margins, but the lot was the whole cleared square and a strip
         // its full width, a farmstead of 19 x 22 on 1700 square blocks of levelled grass; the 35th list's 1g.28, "why are
         // these structures still taking alot of empty spaces". The fields come up to it.)
         double[] fp = box(best[0]);
         double rim = OUT_KEEP / u;
         double half = OUT_WAY / 2.0 / u;
         Polygon own = rect(fp[0] - rim, fp[1] - rim, fp[2] + rim, fp[3] + rim);
         double far = len <= 0.0 ? (narrowX ? (e > 0 ? fp[3] + rim : fp[1] - rim) : (e > 0 ? fp[2] + rim : fp[0] - rim))
            : narrowX ? (e > 0 ? y1 + len : y0 - len) : (e > 0 ? x1 + len : x0 - len);
         Polygon band = narrowX
            ? (e > 0 ? rect(mid.x - half, fp[3] + rim, mid.x + half, far) : rect(mid.x - half, far, mid.x + half, fp[1] - rim))
            : (e > 0 ? rect(fp[2] + rim, mid.y - half, far, mid.y + half) : rect(far, mid.y - half, fp[0] - rim, mid.y + half));
         Polygon land = len <= 0.0 ? own : Geo.largest(Geo.union(Geo.of(own), Geo.of(band)));
         if (land == null) {
            continue;
         }

         clear(f, land);
         // (Open country (NONE): its way in may end at its own ground's edge by the road, which the fields may cover; its
         // front the strip's road end, so it faces the road.)
         Point fa = narrowX ? new Point(mid.x - half, far) : new Point(far, mid.y - half);
         Point fb = narrowX ? new Point(mid.x + half, far) : new Point(far, mid.y + half);
         Lot lot = new Lot(land, fa, fb, Frontage.NONE, Lot.Use.LANDMARK, at, at.ward.type());
         lot.landmark = kind;
         lot.footprint = best[0];
         lot.storeys = 1;
         f.lots.add(lot);
         f.outsideWorks++;
         made = Geo.union(made, Geo.of(land).buffer(4.0 / u));
         if (farm) {
            farms.add(mid);
         }

         // (Every waterfront one too, 1m.12: its hamlet's houses take the land round it where no fields do, see hamlets.)
         if (HAMLET_KINDS.contains(kind) || water) {
            hamlets.add(new Hamlet(kind, land, c, fa, fb, e, narrowX, bestOut > 0.0, at));
         }
      }

      return new Hamlets(hamlets, walls, made);
   }

   /** A waterfront landmark's ring (blocks) and the share of it in fields above which it gets no hamlet (1m.12). */
   static final double WATER_RING = 20.0;
   static final double WATER_FIELDS = 0.35;

   /** The share of the ring `ring` (patch units) round `land` that the fields cover. */
   private static double fieldShare(Fabric f, Polygon land, double ring) {
      Geometry inner = Geo.of(land);
      Geometry around = Geo.difference(inner.buffer(ring), inner);
      double all = around.getArea();
      if (all <= 0.0) {
         return 1.0;
      }

      double fields = 0.0;
      for (Lot lot : f.lots) {
         if (FARM.contains(lot.use) && lot.shape != null && lot.shape.size() >= 3) {
            Geometry g = Geo.of(lot.shape);
            if (g.intersects(around)) {
               fields += Geo.intersection(g, around).getArea();
            }
         }
      }

      return fields / all;
   }

   /** The work landmarks outside the walls that get a hamlet (1a.9, the user's pick "Work landmarks"). */
   static final java.util.Set<String> HAMLET_KINDS = java.util.Set.of("mine_entrance", "stable", "building_site", "shipyard", "ferryhouse", "inn",
      "tavern");
   /** A hamlet's houses, at least and at most (the user's "3 to 8 houses"). */
   static final int HAMLET_LEAST = 3;
   static final int HAMLET_MOST = 8;
   /** Its lane's line runs this far (blocks) off its landmark's land, this long at least and at most, its ground this wide either side. */
   static final double LANE_OFF = 3.0;
   static final double LANE_SHORTEST = 24.0;
   static final double LANE_LONGEST = 64.0;
   static final double LANE_GROUND = 2.0;
   /** Its houses stand within this far (blocks) of its lane (or of its landmark's land, where it has none). */
   static final double HAMLET_REACH = 32.0;

   /** A work landmark set outside the walls (outside), waiting for its hamlet: its land, cleared square, front (on the road when `road`) and the way it faces. */
   private record Hamlet(String kind, Polygon land, Polygon square, Point fa, Point fb, int e, boolean narrowX, boolean road, Patch at) {
   }

   /**
    * The hamlets by the work landmarks outside the walls (the user's 29th list, 1a.9/1a.10; picks
    * docs/picks/list29-1a9-1a10-hamlets.json: "Work landmarks", "Workers' cottages", "Along the path"): from where its
    * way in meets the road, a lane runs beside the landmark's land as deep as it (LANE_SHORTEST to LANE_LONGEST), on the
    * side where nothing stands; on its far side a row of HAMLET_LEAST to HAMLET_MOST small houses (the arena's, HOUSE_ROOM),
    * their fronts to the lane. With no road (a shipyard's or a ferry house's front is to the water) or no clear side, no
    * lane: the houses stand round the landmark's land. How many from the place (no draws: the fields' are as before).
    * The lanes join the plan's roads (CityPlan.of, from Fabric.hamletWays; never the model's, which the fabric is laid from
    * again as the town grows, nor another landmark's way in). Laid last, after the fields and the windmills, the fields
    * cut from under the lanes and the houses' cleared ground (so all else stands as before); the houses are not counted
    * among the wards' buildings (Lot.hamlet): the town is sized as before.
    */
   private static void hamlets(Fabric f, Model m, List<Patch> farmland, List<Hamlet> hamlets, Geometry walls, Geometry made) {
      if (hamlets.isEmpty()) {
         return;
      }

      double u = m.site.unit;
      for (Hamlet h : hamlets) {
         // (The 1m list's 1m.12, the user 2026-11-19, "fery house landmark wasting too much ground": round a waterfront
         // landmark outside the walls the land was levelled to a lawn up to 24 blocks out where no fields came; their pick
         // "if there are fields nearby, let them take it. if not let other structures take the empty space, like houses":
         // a waterfront one's hamlet only where fields cover less than WATER_FIELDS of the ring round it.)
         if (Landmarks.WATER_ROOM.containsKey(h.kind()) && !HAMLET_KINDS.contains(h.kind()) && fieldShare(f, h.land(), WATER_RING / u) >= WATER_FIELDS) {
            continue;
         }

         // The lane: beside the land, from the front's corner on the road inward, on a side with nothing in its way.
         Point lane0 = null;
         Point lane1 = null;
         if (h.road()) {
            double[] sq = box(h.square());
            double far = h.narrowX() ? (h.e() > 0 ? sq[1] : sq[3]) : (h.e() > 0 ? sq[0] : sq[2]);
            double deep = Math.abs((h.narrowX() ? h.fa().y : h.fa().x) - far) * u;
            double len = Math.max(LANE_SHORTEST, Math.min(LANE_LONGEST, deep)) / u;
            double ix = h.narrowX() ? 0.0 : -h.e();
            double iy = h.narrowX() ? -h.e() : 0.0;
            for (int side = 0; side < 2 && lane0 == null; side++) {
               Point corner = side == 0 ? h.fa() : h.fb();
               Point other = side == 0 ? h.fb() : h.fa();
               double lx = h.narrowX() ? Math.signum(corner.x - other.x) : 0.0;
               double ly = h.narrowX() ? 0.0 : Math.signum(corner.y - other.y);
               Point a = new Point(corner.x + lx * LANE_OFF / u, corner.y + ly * LANE_OFF / u);
               Point b = new Point(a.x + ix * len, a.y + iy * len);
               Polygon strip = rectAround(a, b, LANE_GROUND / u);
               if (laneClear(f, m, h, strip, walls, a, b)) {
                  lane0 = a;
                  lane1 = b;
               }
            }

            if (lane0 != null) {
               Polygon strip = rectAround(lane0, lane1, LANE_GROUND / u);
               clear(f, strip);
               f.hamletWays.add(new Point[]{lane0, lane1});
               f.hamletKinds.add(h.kind());
               made = Geo.union(made, Geo.of(strip));
            }
         }

         // The houses: a row along the lane's far side, the nearest spots first.
         Geometry target = lane0 != null ? Geo.F.createLineString(new org.locationtech.jts.geom.Coordinate[]{
            new org.locationtech.jts.geom.Coordinate(lane0.x, lane0.y), new org.locationtech.jts.geom.Coordinate(lane1.x, lane1.y)}) : Geo.of(h.land());
         Geometry reach = target.buffer(HAMLET_REACH / u);
         List<Patch> near = new ArrayList<>();
         List<Polygon> areas = new ArrayList<>();
         for (Patch p : farmland) {
            if (p.withinWalls) {
               continue;
            }

            Polygon area = Geo.largest(Geo.intersection(Geo.of(p.shape), reach));
            if (area != null && area.size() >= 3) {
               near.add(p);
               areas.add(area);
            }
         }

         long seed = Double.doubleToLongBits(h.fa().x) * 31L + Double.doubleToLongBits(h.fa().y);
         seed ^= seed >>> 29;
         seed *= 0x9E3779B97F4A7C15L;
         int want = HAMLET_LEAST + (int)Math.floorMod(seed >>> 17, (long)(HAMLET_MOST - HAMLET_LEAST + 1));
         for (int n = 0; n < want; n++) {
            Geometry keep = Geo.union(walls, made);
            Polygon[] best = null;
            Patch at = null;
            double bestScore = -Double.MAX_VALUE;
            for (int k = 0; k < HOUSE_ROOM.length && best == null; k++) {
               for (int turn = 0; turn < 2; turn++) {
                  double[][] one = {turn == 0 ? HOUSE_ROOM[k] : new double[]{HOUSE_ROOM[k][1], HOUSE_ROOM[k][0]}};
                  for (int i = 0; i < near.size(); i++) {
                     Patch p = near.get(i);
                     Polygon[] site = openSite(m.site, areas.get(i), Geo.union(blocked(f, p), keep), one, 0, 0.0,
                        q -> -target.distance(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(q.x, q.y))) * u, q -> false, HOUSE_OWN, HOUSE_OPEN);
                     if (site != null && site[3].get(0).x > bestScore) {
                        bestScore = site[3].get(0).x;
                        best = site;
                        at = p;
                     }
                  }
               }
            }

            if (best == null) {
               break;
            }

            // (Its front the side of its own ground toward the lane's nearest point, or the landmark's.)
            double[] b = box(best[1]);
            Point c = best[0].centroid();
            org.locationtech.jts.geom.Coordinate[] nearest = org.locationtech.jts.operation.distance.DistanceOp.nearestPoints(target,
               Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(c.x, c.y)));
            Point to = new Point(nearest[0].x, nearest[0].y);
            boolean alongY = Math.abs(to.y - c.y) >= Math.abs(to.x - c.x);
            Point fa;
            Point fb;
            if (alongY) {
               double y = to.y > c.y ? b[3] : b[1];
               fa = new Point(b[0], y);
               fb = new Point(b[2], y);
            } else {
               double x = to.x > c.x ? b[2] : b[0];
               fa = new Point(x, b[1]);
               fb = new Point(x, b[3]);
            }

            Lot lot = new Lot(best[1], fa, fb, Frontage.NONE, Lot.Use.HOUSE, at, at.ward.type());
            lot.footprint = best[0];
            lot.storeys = Math.floorMod(seed >>> (n + 3), 3L) == 0 ? 2 : 1;
            lot.hamlet = true;
            clear(f, best[2]);
            f.lots.add(lot);
            made = Geo.union(made, Geo.of(best[1]));
         }
      }
   }

   /** Whether a lane's ground `strip` (its line a, b) is clear: off the walls' keep-outs, every lot but its landmark's and the fields, and the water. */
   private static boolean laneClear(Fabric f, Model m, Hamlet h, Polygon strip, Geometry walls, Point a, Point b) {
      Geometry g = Geo.of(strip);
      if (walls.intersects(g)) {
         return false;
      }

      for (Lot lot : f.lots) {
         if (lot.shape != h.land() && !FARM.contains(lot.use) && Geo.of(lot.shape).intersects(g)) {
            return false;
         }
      }

      for (double t = 0.0; t <= 1.0; t += 0.1) {
         if (m.site.water(new Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))) {
            return false;
         }
      }

      return true;
   }

   /** The rectangle round segment a, b (on the world's axes), `half` out either side and past each end. */
   private static Polygon rectAround(Point a, Point b, double half) {
      return rect(Math.min(a.x, b.x) - half, Math.min(a.y, b.y) - half, Math.max(a.x, b.x) + half, Math.max(a.y, b.y) + half);
   }


   /**
    * How far (model units) a road lies straight out from the middle of a side of the square of half-sizes hw, hd about q
    * (its sides across x when `narrowX`, else across y), within `blocks`: 1 + the distance for the side toward +x or +y,
    * -(1 + the distance) for the other; NaN where neither has a road ahead.
    */
   private static double roadAhead(Point q, double hw, double hd, List<double[]> ways, double u, double blocks, boolean narrowX) {
      double reach = blocks / u;
      double best = Double.NaN;
      for (int e = 1; e >= -1; e -= 2) {
         double sx = narrowX ? q.x : q.x + e * hw;
         double sy = narrowX ? q.y + e * hd : q.y;
         // (The ray runs along one axis: where each segment crosses its line, within reach.)
         double d = Double.NaN;
         for (double[] w : ways) {
            double a0 = narrowX ? w[0] - sx : w[1] - sy, a1 = narrowX ? w[2] - sx : w[3] - sy;
            double b0 = (narrowX ? w[1] - sy : w[0] - sx) * e, b1 = (narrowX ? w[3] - sy : w[2] - sx) * e;
            if (a0 * a1 > 0.0 || a0 == a1) {
               continue;
            }

            double t = b0 + (b1 - b0) * (a0 / (a0 - a1));
            if (t >= 0.0 && t <= reach && (Double.isNaN(d) || t < d)) {
               d = t;
            }
         }

         if (Double.isNaN(d)) {
            continue;
         }

         if (Double.isNaN(best) || d + 1.0 < Math.abs(best)) {
            best = e > 0 ? 1.0 + d : -(1.0 + d);
         }
      }

      return best;
   }

   private static Polygon rect(double x0, double y0, double x1, double y1) {
      Polygon r = new Polygon();
      r.add(new Point(x0, y0));
      r.add(new Point(x1, y0));
      r.add(new Point(x1, y1));
      r.add(new Point(x0, y1));
      return r;
   }

   /** How far (blocks) one of ours with no room inside (Landmarks.TEMPLATE_FIRST) may stand outside the walls. */
   static final double NEAR_WALLS = 60.0;
   /** How far apart (blocks) two of a Landmarks.SPREAD kind stand at least (LM-1; the test measures 180). */
   static final double SPREAD_BLOCKS = 200.0;
   /** How far apart (blocks, between their middles) a tavern and an inn outside the walls stand at least (LM-2, Landmarks.INN_APART). */
   static final double INN_APART_BLOCKS = 80.0;
   /** How far (blocks) a big one's cleared square outside the walls may stand from its road. */
   private static final double OUT_REACH = 10.0;
   /** How near the water (blocks) a corner of a patch outside the walls lies for the waterfront to stand on it. */
   private static final double SHORE_REACH = 24.0;
   /**
    * How far (blocks) from the water a waterfront building's nearest side stands at most (the user's 29th list, 1a.27,
    * "the water related structures in a settlement should be within atleast 50 blocks of water"): its site's middle no
    * further than this and half its smaller side; where no site is so near, it is not built.
    */
   static final double WATER_NEAR = 50.0;
   /** How far straight out from a side (blocks) a shipyard's or a ferry house's water lies at most. */
   private static final double FACE_REACH = 24.0;

   /**
    * The side of the square of half-sizes hw, hd about q (model units) with water nearest straight out from its middle,
    * within FACE_REACH: 0 toward -y, 1 +y, 2 -x, 3 +x; -1 where none has.
    */
   private static int waterSide(com.settlements2.core.city.Site site, Point q, double hw, double hd) {
      // (None where the site's water map has none within reach of its middle: the look-outs below ask the terrain itself.)
      if (site.shoreMapped(q) > Fast.hypot(hw, hd) * site.unit + FACE_REACH + 8.0) {
         return -1;
      }

      double[][] from = {{q.x, q.y - hd, 0.0, -1.0}, {q.x, q.y + hd, 0.0, 1.0}, {q.x - hw, q.y, -1.0, 0.0}, {q.x + hw, q.y, 1.0, 0.0}};
      int best = -1;
      double near = Double.MAX_VALUE;
      for (int k = 0; k < 4; k++) {
         for (double s = 0.0; s <= FACE_REACH && s < near; s += 1.0) {
            if (site.water(new Point(from[k][0] + from[k][2] * s / site.unit, from[k][1] + from[k][3] * s / site.unit))) {
               near = s;
               best = k;
            }
         }
      }

      return best;
   }
   /**
    * The farthest (blocks): with its cleared margin (MILL_OWN + MILL_OPEN) and the footprint's own block its way in stays
    * within LandmarkSite.REACH (24).
    */
   private static final double OUT_FAR = 15.0;
   /** An outside landmark's own ground round its footprint, and its strip's width to the road (blocks; 1g.28). */
   private static final double OUT_KEEP = 2.0;
   private static final double OUT_WAY = 5.0;

   /**
    * LIST-40 1n.12 (the user's screenshot of 2026-11-26 by market town #27, "wierd un-smoothed terrain near road side inn,
    * and the road side in is blocking a road, fix that"; in the save the town's stable and its hamlet outside the west gate
    * stood on a desert hillside levelled 14 blocks over the land round it, on grass, the stable's lot over the end of the
    * gate road where the trade road starts): the lots outside the walls kept off where the roads between the settlements
    * start (roadStarts), a site rising OUT_ROUGH or less across taken first, and a stable's grass the land's own ground
    * (ChunkLayout.ownGround). Per-thread switch for tests (on in the world).
    */
   public static final ThreadLocal<Boolean> ROAD_SITES = ThreadLocal.withInitial(() -> true);
   /** 1n.12: an outside landmark's cleared square rising more than this (blocks) across is taken only where none rises less (Waystations.ROUGH). */
   static final double OUT_ROUGH = 8.0;
   /** 1n.12: the score a site rising more than its `rough` loses in openSite (any level one beats it). */
   static final double ROUGH_COST = 1.0e6;
   /** 1n.12: kept clear round a road's start (blocks), its line on outward this far, and this far either side of that. */
   static final double START_KEEP = 16.0;
   static final double START_RUN = 40.0;
   static final double START_SIDE = 6.0;
   /** 1n.12: a road's end this near a gate (blocks) is the gate's (GateRoads.AT_GATE). */
   static final double START_GATE = 10.0;

   /**
    * The farmer's and the shepherd's farmsteads (ChatGPT's; the user's pick of 2026-10-31, "Farms out, library in"):
    * the room (blocks, across and deep) of the farmstead form, then the cottage's, a block round each.
    */
   public static final java.util.Map<String, double[][]> FARM_ROOM = java.util.Map.of(
      "farmer", new double[][]{{21.0, 24.0}, {17.0, 18.0}}, "shepherd", new double[][]{{23.0, 28.0}, {19.0, 22.0}});
   /** How far apart (blocks) the farmsteads outside a town are wanted. */
   private static final double FARM_APART = 60.0;
   /** How many of the patches nearest the town (by a road) the farmsteads are looked for on. */
   private static final int FARM_PATCHES = 12;

   /** The lots on patch p that are not farmland (houses, sheds, great buildings): what a mill or an arena keeps clear of. */
   private static Geometry blocked(Fabric f, Patch p) {
      Geometry blocked = Geo.F.createPolygon();
      Geometry patch = Geo.of(p.shape);
      for (Lot lot : f.lots) {
         if (!FARM.contains(lot.use) && !Geo.apart(lot.shape, patch) && Geo.of(lot.shape).intersects(patch)) {
            blocked = Geo.union(blocked, Geo.of(lot.shape));
         }
      }

      return blocked;
   }

   /**
    * LIST-40 1n.12: where the roads between the settlements start at this town, the ground to keep its outside lots off
    * (model units): START_KEEP round each road out's start, a gate road's GateRoads.END past its gate (it is trimmed
    * there, and the roads join it there, RoadPlan.starts), any other road's far end (PlanCost.ends); and its line on
    * outward START_RUN further (on along its last bearing past its end), START_SIDE either side.
    */
   static Geometry roadStarts(Model m, List<Point> gates) {
      double u = m.site.unit;
      Geometry keep = Geo.F.createPolygon();
      for (Polygon r : m.roads == null ? List.<Polygon>of() : m.roads) {
         if (r.size() < 2) {
            continue;
         }

         List<Point> line = new ArrayList<>(r);
         boolean first = nearAny(gates, line.get(0), START_GATE / u);
         boolean last = nearAny(gates, line.get(line.size() - 1), START_GATE / u);
         // (From its gate outward, or from the town outward.)
         if (last && !first || !first && !last && Point.distance(line.get(0), m.center) > Point.distance(line.get(line.size() - 1), m.center)) {
            java.util.Collections.reverse(line);
         }

         double length = 0.0;
         for (int i = 0; i + 1 < line.size(); i++) {
            length += Point.distance(line.get(i), line.get(i + 1));
         }

         double from = first || last ? Math.min(com.settlements2.core.world.GateRoads.END / u, length) : length;
         double to = from + START_RUN / u;
         List<org.locationtech.jts.geom.Coordinate> run = new ArrayList<>();
         double at = 0.0;
         for (int i = 0; i + 1 < line.size(); i++) {
            Point a = line.get(i);
            Point b = line.get(i + 1);
            double d = Point.distance(a, b);
            if (d > 0.0 && at + d >= from && at <= to) {
               for (double t : new double[]{Math.max(0.0, (from - at) / d), Math.min(1.0, (to - at) / d)}) {
                  run.add(new org.locationtech.jts.geom.Coordinate(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t));
               }
            }

            at += d;
         }

         Point end = line.get(line.size() - 1);
         Point before = line.get(line.size() - 2);
         double d = Point.distance(before, end);
         if (to > length && d > 0.0) {
            // (Past its end on along its last bearing: the roads between the settlements go on outward from it.)
            double on = to - Math.max(from, length);
            if (run.isEmpty()) {
               run.add(new org.locationtech.jts.geom.Coordinate(end.x, end.y));
            }

            run.add(new org.locationtech.jts.geom.Coordinate(end.x + (end.x - before.x) / d * on, end.y + (end.y - before.y) / d * on));
         }

         org.locationtech.jts.geom.Coordinate start = run.isEmpty() ? new org.locationtech.jts.geom.Coordinate(end.x, end.y) : run.get(0);
         keep = Geo.union(keep, Geo.F.createPoint(start).buffer(START_KEEP / u));
         if (run.size() >= 2) {
            keep = Geo.union(keep, Geo.F.createLineString(run.toArray(new org.locationtech.jts.geom.Coordinate[0])).buffer(START_SIDE / u));
         }
      }

      return keep;
   }

   /** Whether `p` lies within `r` of any of `points`. */
   private static boolean nearAny(List<Point> points, Point p, double r) {
      for (Point q : points) {
         if (Point.distance(p, q) <= r) {
            return true;
         }
      }

      return false;
   }

   /** The farmland under `land` goes (a field cut by it keeps its largest piece outside). */
   private static void clear(Fabric f, Polygon land) {
      Geometry clear = Geo.of(land);
      List<Lot> gone = new ArrayList<>();
      for (Lot lot : f.lots) {
         if (FARM.contains(lot.use) && Geo.of(lot.shape).intersects(clear)) {
            Polygon rest = Geo.largest(Geo.difference(Geo.of(lot.shape), clear));
            if (rest != null && Math.abs(rest.square()) > 1.0) {
               lot.shape = rest;
            } else {
               gone.add(lot);
            }
         }
      }

      f.lots.removeAll(gone);
   }

   /**
    * 1m.80 (the user's screenshot of 2026-11-20 at -202137, 545968: "widnmills are still taking alot of space around them,
    * i told u to add fields around them"): the farmland a mill's lot falls on cut round it, every piece of it kept (as
    * one lot each, their strips the same way), so the fields come up to the lot. (clear kept a field's largest piece:
    * one the mill stood in the middle of lost half of itself; and the mill's open ground, MILL_OPEN, was cleared too.)
    */
   private static void clearMill(Fabric f, Polygon land) {
      Geometry clear = Geo.of(land);
      List<Lot> gone = new ArrayList<>();
      List<Lot> more = new ArrayList<>();
      for (Lot lot : f.lots) {
         if (!FARM.contains(lot.use) || !Geo.of(lot.shape).intersects(clear)) {
            continue;
         }

         List<Polygon> rest = new ArrayList<>();
         for (Polygon piece : Geo.polygons(Geo.difference(Geo.of(lot.shape), clear))) {
            if (Math.abs(piece.square()) > 1.0) {
               rest.add(piece);
            }
         }

         if (rest.isEmpty()) {
            gone.add(lot);
            continue;
         }

         rest.sort(Comparator.comparingDouble(q -> -Math.abs(q.square())));
         lot.shape = rest.get(0);
         for (int i = 1; i < rest.size(); i++) {
            Lot piece = new Lot(rest.get(i), lot.frontA, lot.frontB, lot.front, lot.use, lot.patch, lot.ward);
            piece.crop = lot.crop;
            piece.side = lot.side;
            piece.order = lot.order;
            piece.block = lot.block;
            more.add(piece);
         }
      }

      f.lots.removeAll(gone);
      f.lots.addAll(more);
   }

   /** Outside the walls, houses farther from a gate are fewer; those left empty become market gardens. */
   private static void ribbons(Fabric f, Model m, Rnd rnd) {
      if (m.wall == null) {
         return;
      }

      double fade = Math.max(m.cityRadius, 20.0) * 0.6;
      for (Lot lot : f.lots) {
         if (lot.patch.withinWalls || lot.footprint == null || lot.use == Lot.Use.LANDMARK || lot.side == null) {
            continue;
         }

         Point mid = new Point((lot.frontA.x + lot.frontB.x) / 2.0, (lot.frontA.y + lot.frontB.y) / 2.0);
         double d = Double.MAX_VALUE;
         for (Point g : m.wall.gates) {
            d = Math.min(d, Point.distance(mid, g));
         }

         double keep = Math.min(1.0, Math.max(0.1, 1.15 - d / fade)) + (lot.front == Frontage.ARTERY ? 0.25 : 0.0);
         if (!rnd.bool(keep)) {
            lot.footprint = null;
            lot.sheds.clear();
            lot.use = Lot.Use.GARDEN;
         }
      }
   }

   /**
    * A farmland patch of the city: farmed round whatever stands on it and the lots `standing` outside the walls on it
    * (Countryside.outside's), the strips across from its road side.
    */
   private static void fields(Fabric f, Model m, Patch p, Rnd rnd, List<Polygon> standing) {
      Point a = null;
      Point b = null;
      double best = -1.0;
      for (int i = 0; i < p.shape.size(); i++) {
         Point u = p.shape.get(i);
         Point v = p.shape.get((i + 1) % p.shape.size());
         double len = Point.distance(u, v) * (isArtery(m, u, v) ? 2.0 : 1.0);
         if (len > best) {
            best = len;
            a = u;
            b = v;
         }
      }

      // (Pens near the town's wall, its border where it has none: 1a.17.)
      com.settlements2.core.watabou.building.CurtainWall line = m.wall != null ? m.wall : m.border;
      Geometry wall = line != null && line.shape != null && line.shape.size() >= 3 ? Geo.of(line.shape).getBoundary() : null;
      List<Polygon> avoid = p.ward.geometry;
      Geometry patch = Geo.of(p.shape);
      for (Polygon lot : standing) {
         if (Geo.of(lot).intersects(patch)) {
            avoid = avoid == p.ward.geometry ? new ArrayList<>(p.ward.geometry) : avoid;
            avoid.add(lot);
         }
      }

      farm(f, m.site, p.shape, avoid, a, b, p, p.ward.type(), rnd, wall);
   }

   /**
    * A parcel of farmland: by its slope a pasture, an orchard or vineyard (sunny, south-facing), or open-field strips
    * at right angles to the side a-b (its road side) in a furlong of two crops; steep land is left wild. Kept clear
    * of the buildings given.
    */
   public static void farm(Fabric f, com.settlements2.core.city.Site site, Polygon parcel, List<Polygon> avoid, Point a, Point b, Patch patch,
      WardType ward, Rnd rnd) {
      farm(f, site, parcel, avoid, a, b, patch, ward, rnd, null);
   }

   /**
    * The same, `wall` the town's wall's line (its border where it has none; null: none, a village's): pens only within
    * PEN_NEAR blocks of it, and there more of them (PEN_CHANCE_NEAR; the user's 29th list, 1a.17: "animal pens should be
    * closer to the wall, like atleast within 100 blocks, right now they are like 300 blocks away and isolated from the
    * other structures"; 18% of the pens round 24 towns stood within 100 of the wall, PenNearWallTest); further out steep
    * land is left wild and the rest ploughed.
    */
   public static void farm(Fabric f, com.settlements2.core.city.Site site, Polygon parcel, List<Polygon> avoid, Point a, Point b, Patch patch,
      WardType ward, Rnd rnd, Geometry wall) {
      Polygon land = Geo.largest(Geo.of(parcel).buffer(-0.4));
      if (land == null || Math.abs(land.square()) < 6.0) {
         return;
      }

      Point c = land.centroid();
      if (site.water(c)) {
         return;
      }

      // (Not up on a height over the town: the user's 2026-11-19 list, 1m.9, "farm fields generating on top of the cliff
      // like terrain when the actual settlement is on the ground level". The model's middle is the town's.)
      if (FIELD_ABOVE_ON.get() && site.height(c) - site.height(new Point(0.0, 0.0)) > FIELD_ABOVE) {
         return;
      }

      // The ground: how steep, and which way it faces (model y is the world's z; south is +z).
      double e = 3.0;
      double hx = (site.height(new Point(c.x + e, c.y)) - site.height(new Point(c.x - e, c.y))) / (2.0 * e * site.unit);
      double hy = (site.height(new Point(c.x, c.y + e)) - site.height(new Point(c.x, c.y - e))) / (2.0 * e * site.unit);
      double slope = Fast.hypot(hx, hy);
      boolean sunny = hy < -0.03;
      Geometry free = Geo.of(land);
      for (Polygon bld : avoid) {
         free = Geo.difference(free, Geo.of(bld).buffer(1.0));
      }

      if (slope > 0.4) {
         return; // too steep: left wild
      }

      // (Round a town with a shepherd's farmstead its pens about it alone, PEN_HUB of them within PEN_HUB_NEAR: the user's
      // 34th list, 1f.7, "instead of generating animal pens randomly, generate butcher or animal related workshop first, it
      // should be outside ... and then only generate like 6 animal pens nearby"; their pick "Shepherd's only". Elsewhere
      // near the wall as before.)
      boolean hubbed = !f.penHubs.isEmpty();
      int hub = hubbed ? hub(f, site, land) : -1;
      boolean near = hubbed ? hub >= 0 : wall == null || wall.distance(Geo.of(land).getCentroid()) * site.unit <= PEN_NEAR;
      if (slope > 0.2 && !near) {
         return; // steep and far from the wall (the hub): left wild (pens only near it, 1a.17)
      }

      // (Where it snows more pens and fewer fields (the user's 29th list, 1a.19: "less farmlands in snow settlement,
      // instead more animal pens in snow settlements"): near the wall (round a village anywhere) pens more often, further
      // out half the fields left wild.)
      boolean cold = site.cold(c);
      if (cold && !near && rnd.bool(COLD_WILD)) {
         return;
      }

      double pens = wall == null ? (cold ? PEN_CHANCE_COLD_VILLAGE : 0.12) : cold ? PEN_CHANCE_COLD : PEN_CHANCE_NEAR;
      // (Round a shepherd's farmstead the parcel cut into pens of PEN_MAX or less, all kept, the nearest it first, while it
      // has pens left; the rest open meadow.)
      if (hubbed && near) {
         List<Geometry> cut = new ArrayList<>();
         ArrayDeque<Geometry> todo = new ArrayDeque<>(halves(free));
         while (!todo.isEmpty()) {
            Geometry g = todo.poll();
            List<Geometry> h = g.getArea() > PEN_MAX ? halves(g) : List.of();
            if (h.size() >= 2) {
               todo.addAll(h);
            } else if (!g.isEmpty() && g.getArea() >= PEN_MIN) {
               cut.add(g);
            }
         }

         Point at = f.penHubs.get(hub);
         cut.sort(Comparator.comparingDouble(g -> Point.distance(new Point(g.getCentroid().getX(), g.getCentroid().getY()), at)));
         for (Geometry g : cut) {
            if (f.pensLeft[hub] <= 0) {
               break;
            }

            if (Point.distance(new Point(g.getCentroid().getX(), g.getCentroid().getY()), at) * site.unit <= PEN_HUB_NEAR) {
               f.pensLeft[hub] -= site.cold(c) ? 2 : 3;
               add(f, g, patch, ward, Lot.Use.PASTURE, null);
            }
         }

         return;
      }

      // (No pens away from a hub: the 39th list's 1k.30, the user's picks of 2026-11-15, "None without a hub" and "count
      // butcher's yard as hub as well"; a town's pens stood anywhere within PEN_NEAR of its wall, a village's anywhere. Steep
      // land there that was pens is left wild, the rest ploughed.)
      if (!HUBLESS_PENS.get() && near && slope > 0.2) {
         return;
      }

      if (HUBLESS_PENS.get() && near && (slope > 0.2 || rnd.bool(pens))) {
         for (Geometry pen : halves(free)) {
            // (Smaller pens since 2026-10-31, the user's 0y.22, "animal pens should be smaller": a pen over PEN_MAX halved
            // again and again, one half kept, the rest left open meadow.)
            Geometry g = pen;
            while (g.getArea() > PEN_MAX) {
               List<Geometry> h = halves(g);
               if (h.size() < 2) {
                  break;
               }

               g = h.get(0).getArea() >= h.get(1).getArea() ? h.get(0) : h.get(1);
            }

            // (A big parcel's far pen left open meadow: every pen's middle within PEN_NEAR of the wall.)
            if (wall != null && !g.isEmpty() && wall.distance(g.getCentroid()) * site.unit > PEN_NEAR) {
               continue;
            }

            add(f, g, patch, ward, Lot.Use.PASTURE, null);
         }

         return;
      }

      // About one parcel in ten a woodlot (user, 2026-10-14: "trees, farm crops, arnimal pens should be sectioned off
      // diffrently"), picked by its place.
      // ChatGPT's tree farms in place of woodlots (the user's picks of 2026-10-31, "Replace woodlots", "Towns only"), the
      // rest of the parcel still woodlot: round a town every other woodlot by its place, where one fits; a village's (no
      // patch) stay woodlots.
      double[] noWood = NO_WOOD.get();
      if (Math.floorMod((int)Math.floor(c.x * 7.0) * 31 + (int)Math.floor(c.y * 7.0) * 17, 10) == 0
         && (noWood == null || Fast.hypot(c.x - noWood[0], c.y - noWood[1]) > noWood[2])) {
         Polygon farm = patch != null && Math.floorMod((int)Math.floor(c.x * 3.0) * 13 + (int)Math.floor(c.y * 3.0) * 29, 2) == 0
            ? treeFarm(f, site, land, avoid, a, b, patch, ward) : null;
         add(f, farm == null ? free : Geo.difference(free, Geo.of(farm).buffer(0.3)), patch, ward, Lot.Use.WOODLOT, null);
         return;
      }

      if (sunny && slope > 0.05) {
         add(f, free, patch, ward, rnd.bool(0.5) ? Lot.Use.VINEYARD : Lot.Use.ORCHARD, null);
         return;
      }

      double len = Point.distance(a, b);
      double ux = (b.x - a.x) / len;
      double uy = (b.y - a.y) / len;
      double[] span = {Double.MAX_VALUE, -Double.MAX_VALUE};
      double[] across = {Double.MAX_VALUE, -Double.MAX_VALUE};
      for (Point v : land) {
         double s = (v.x - a.x) * ux + (v.y - a.y) * uy;
         double t = -(v.x - a.x) * uy + (v.y - a.y) * ux;
         span[0] = Math.min(span[0], s);
         span[1] = Math.max(span[1], s);
         across[0] = Math.min(across[0], t);
         across[1] = Math.max(across[1], t);
      }

      String main = CROPS[rnd.nextInt(0, CROPS.length)];
      String other = CROPS[rnd.nextInt(0, CROPS.length)];
      // Strips nine blocks wide: eight ploughed and a block of grass between (user, 2026-10-14: "make it 8 block of
      // strips with 1 or 2 block gap"; they were four to nine wide with two between).
      rnd.nextFloat();
      double w = 9.0 / site.unit;
      int k = 0;
      List<Geometry> segments = halves(free);
      for (double s = span[0]; s < span[1]; s += w, k++) {
         Point p0 = new Point(a.x + ux * s - uy * (across[0] - 1), a.y + uy * s + ux * (across[0] - 1));
         Point p1 = new Point(a.x + ux * (s + w) - uy * (across[0] - 1), a.y + uy * (s + w) + ux * (across[0] - 1));
         Point p2 = new Point(a.x + ux * (s + w) - uy * (across[1] + 1), a.y + uy * (s + w) + ux * (across[1] + 1));
         Point p3 = new Point(a.x + ux * s - uy * (across[1] + 1), a.y + uy * s + ux * (across[1] + 1));
         for (Geometry segment : segments) {
            add(f, Geo.intersection(segment, Geo.quad(p0, p1, p2, p3)), patch, ward, Lot.Use.FIELD, k % 3 == 2 ? other : main);
         }
      }
   }

   /** A parcel at least this big (square units) is laid as two segments (see halves). */
   static final double SPLIT_MIN = 40.0;
   /** The biggest pen (model units squared: about 24 by 24 blocks; 0y.22). */
   static final double PEN_MAX = 80.0;
   /** Pens stand within this many blocks of the town's wall (the user's 1a.17, 2026-11-04: "atleast within 100 blocks"). */
   public static final double PEN_NEAR = 100.0;
   /** Whether pens stand away from a hub, near the wall (off since 1k.30; on only to measure the change, PenHubOnlyTest). */
   /** Farmland no more than so many blocks above the town's middle (1m.9); the per-thread switch for tests. */
   public static final double FIELD_ABOVE = 20.0;
   public static final ThreadLocal<Boolean> FIELD_ABOVE_ON = ThreadLocal.withInitial(() -> true);
   public static final ThreadLocal<Boolean> HUBLESS_PENS = ThreadLocal.withInitial(() -> false);

   /**
    * The hubs of the pens laid with the fields (1f.7; 1k.30): the shepherds' farmsteads and the butchers' (a town's
    * butcher shop, set with the landmarks before the fields), each with PEN_HUB pens to give (in thirds, pensLeft).
    */
   /** The same where none are found yet (a village's, its parcels farmed one by one). */
   public static void hubsOnce(Fabric f) {
      if (f.penHubs.isEmpty()) {
         hubs(f);
      }
   }

   public static void hubs(Fabric f) {
      f.penHubs.clear();
      for (Lot lot : f.lots) {
         if (("shepherd".equals(lot.landmark) || "butcher".equals(lot.landmark)) && lot.shape != null) {
            f.penHubs.add(lot.shape.centroid());
         }
      }

      f.pensLeft = new int[f.penHubs.size()];
      java.util.Arrays.fill(f.pensLeft, PEN_HUB * 3);
   }
   /**
    * Round a shepherd's farmstead (1f.7): about this many pens (half as many again where it snows, 1a.19's "more animal
    * pens in snow settlements"; counted in thirds, pensLeft), on parcels within PEN_HUB_REACH blocks of its middle, each
    * pen's middle within PEN_HUB_NEAR.
    */
   public static final int PEN_HUB = 6;
   /** The smallest pen cut round a hub (model units squared, a quarter of PEN_MAX). */
   static final double PEN_MIN = 20.0;
   public static final double PEN_HUB_REACH = 40.0;
   public static final double PEN_HUB_NEAR = 96.0;

   /** The nearest shepherd's farmstead within PEN_HUB_REACH of a parcel with pens left (-1: none). */
   private static int hub(Fabric f, com.settlements2.core.city.Site site, Polygon land) {
      int best = -1;
      double bestD = PEN_HUB_REACH;
      Geometry parcel = Geo.of(land);
      for (int h = 0; h < f.penHubs.size(); h++) {
         Point at = f.penHubs.get(h);
         double d = parcel.distance(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(at.x, at.y))) * site.unit;
         if (f.pensLeft[h] > 0 && d <= bestD) {
            best = h;
            bestD = d;
         }
      }

      return best;
   }
   /** A level parcel there is pens this often (elsewhere, a village's, 0.12). */
   static final double PEN_CHANCE_NEAR = 0.4;
   /** Where it snows (1a.19): a level parcel near the wall pens this often, round a village this often; far out this share left wild. */
   static final double PEN_CHANCE_COLD = 0.7;
   static final double PEN_CHANCE_COLD_VILLAGE = 0.4;
   static final double COLD_WILD = 0.5;

   /**
    * A parcel cut in two across its length, a grass balk between the halves (the user's 0t.13, 2026-10-16: "farm field
    * segments (not the strips) smaller, especially the animal pens"; their answer: about a third less): one bigger than
    * SPLIT_MIN, else the parcel whole.
    */
   private static List<Geometry> halves(Geometry free) {
      if (free.isEmpty() || free.getArea() < SPLIT_MIN) {
         return List.of(free);
      }

      org.locationtech.jts.geom.Coordinate[] r = new org.locationtech.jts.algorithm.MinimumDiameter(free).getMinimumRectangle().getCoordinates();
      if (r.length < 4) {
         return List.of(free);
      }

      double ax = r[1].x - r[0].x;
      double ay = r[1].y - r[0].y;
      double bx = r[2].x - r[1].x;
      double by = r[2].y - r[1].y;
      boolean first = Fast.hypot(ax, ay) >= Fast.hypot(bx, by);
      double len = first ? Fast.hypot(ax, ay) : Fast.hypot(bx, by);
      if (len < 1e-6) {
         return List.of(free);
      }

      double ux = (first ? ax : bx) / len;
      double uy = (first ? ay : by) / len;
      double cx = (r[0].x + r[2].x) / 2.0;
      double cy = (r[0].y + r[2].y) / 2.0;
      double far = len + 10.0;
      double gap = 0.2;
      List<Geometry> out = new ArrayList<>();
      for (int side : new int[]{1, -1}) {
         Point p0 = new Point(cx + side * ux * gap - uy * far, cy + side * uy * gap + ux * far);
         Point p1 = new Point(cx + side * ux * far - uy * far, cy + side * uy * far + ux * far);
         Point p2 = new Point(cx + side * ux * far + uy * far, cy + side * uy * far - ux * far);
         Point p3 = new Point(cx + side * ux * gap + uy * far, cy + side * uy * gap - ux * far);
         out.add(Geo.intersection(free, Geo.quad(p0, p1, p2, p3)));
      }

      return out;
   }

   private static boolean isArtery(Model m, Point u, Point v) {
      for (Polygon artery : m.arteries) {
         int i = artery.indexOf(u);
         if (i >= 0 && (i + 1 < artery.size() && artery.get(i + 1) == v || i > 0 && artery.get(i - 1) == v)) {
            return true;
         }
      }

      return false;
   }

   /** A tree farm's room (ChatGPT's village one 31 x 36, the communal one 39 x 44, a block spare each side), smaller first.
    * (Trimmed to what they build 2026-11-02, tools/claude/prebuilt_trim.py.) */
   private static final double[][] TREE_ROOM = {{32.0, 31.0}, {40.0, 39.0}};
   /**
    * The land a tree farm leaves round its room (blocks): its own, then open for its way in. Less than a mill's: the
    * woodlots round villages are odd-shaped, and a farm of saplings in open country needs no more.
    */
   private static final double TREE_OWN = 1.0;
   private static final double TREE_OPEN = 3.0;

   /**
    * A tree farm on `land` (a woodlot's parcel) where one fits: the bigger where it can, either way round, as level as can
    * be and nearest the parcel's road side a-b, clear of `avoid`; its lot the land it clears (open country, its front the
    * side toward the road), added to the fabric. Its lot's outline, or null when none fits.
    */
   private static Polygon treeFarm(Fabric f, com.settlements2.core.city.Site site, Polygon land, List<Polygon> avoid, Point a, Point b,
      Patch patch, WardType ward) {
      double u = site.unit;
      double[] lb = box(land);
      double need = (TREE_ROOM[0][0] + 2.0 * (TREE_OWN + TREE_OPEN)) / u;
      if (lb[2] - lb[0] < need || lb[3] - lb[1] < need) {
         return null;
      }

      Geometry blocked = Geo.F.createPolygon();
      for (Polygon bld : avoid) {
         blocked = Geo.union(blocked, Geo.of(bld).buffer(1.0));
      }

      Point road = new Point((a.x + b.x) / 2.0, (a.y + b.y) / 2.0);
      Polygon[] best = null;
      double bestScore = -Double.MAX_VALUE;
      for (int k = TREE_ROOM.length - 1; k >= 0 && best == null; k--) {
         for (int turn = 0; turn < 2; turn++) {
            double[][] one = {turn == 0 ? TREE_ROOM[k] : new double[]{TREE_ROOM[k][1], TREE_ROOM[k][0]}};
            Polygon[] s = openSite(site, land, blocked, one, 0, 0.0, q -> -Point.distance(q, road), q -> false, TREE_OWN, TREE_OPEN);
            if (s != null && s[3].get(0).x > bestScore) {
               bestScore = s[3].get(0).x;
               best = s;
            }
         }
      }

      if (best == null) {
         return null;
      }

      // (Its front the side of the cleared square nearest the road side; its way in may end at that edge, open country.)
      // S2: (1j.27: its lot the template and OUT_KEEP round it, as outside()'s, not the whole cleared square, which was 2646
      // blocks round a 38 x 37 farm; the woodlot comes up to it.)
      double[] fb = box(best[0]);
      double rim = OUT_KEEP / u;
      Polygon c = rect(Math.max(box(best[2])[0], fb[0] - rim), Math.max(box(best[2])[1], fb[1] - rim), Math.min(box(best[2])[2], fb[2] + rim),
         Math.min(box(best[2])[3], fb[3] + rim));
      double x0 = c.get(0).x, y0 = c.get(0).y, x1 = c.get(2).x, y1 = c.get(2).y;
      Point[][] sides = {{new Point(x0, y0), new Point(x1, y0)}, {new Point(x1, y0), new Point(x1, y1)}, {new Point(x1, y1), new Point(x0, y1)},
         {new Point(x0, y1), new Point(x0, y0)}};
      Point[] front = sides[0];
      double near = Double.MAX_VALUE;
      for (Point[] side : sides) {
         double d = Point.distance(new Point((side[0].x + side[1].x) / 2.0, (side[0].y + side[1].y) / 2.0), road);
         if (d < near) {
            near = d;
            front = side;
         }
      }

      Lot lot = new Lot(c, front[0], front[1], Frontage.NONE, Lot.Use.LANDMARK, patch, ward);
      lot.landmark = "tree_farm";
      lot.footprint = best[0];
      lot.storeys = 1;
      f.lots.add(lot);
      return c;
   }

   private static void add(Fabric f, Geometry g, Patch p, WardType ward, Lot.Use use, String crop) {
      for (Polygon piece : Geo.polygons(g)) {
         if (Math.abs(piece.square()) < 2.0) {
            continue;
         }

         Lot lot = new Lot(piece, null, null, Frontage.NONE, use, p, ward);
         lot.crop = crop;
         f.lots.add(lot);
      }
   }

   /**
    * Windmills on the highest farmland near the town: one for a town, two for a city, three for a capital. Each gets
    * the whole square its sails sweep (ChatGPT's mills, cardinal only: 46 x 50 blocks for the timber mill, 54 x 58 for
    * the smock mill, 64 x 68 for the tower mill), owned, with a ring of open ground round it for the way in; the crops
    * under that go.
    */
   private static void windmills(Fabric f, Model m, List<Patch> farmland, Rnd rnd) {
      if (MILL_MIDDLE.get()) {
         windmillsMiddle(f, m, farmland);
         return;
      }

      int count = m.nPatches < 8 ? 0 : m.nPatches < 14 ? 1 : m.nPatches < 26 ? 2 : 3;
      List<Patch> byHeight = new ArrayList<>(farmland);
      byHeight.sort(Comparator.comparingDouble(p -> -m.site.height(p.shape.centroid())));
      List<Point> placed = new ArrayList<>();
      for (Patch p : byHeight) {
         if (placed.size() >= count) {
            break;
         }

         // The town's first mill (a city's or a capital's) is the tower mill, the rest smock mills.
         int form = placed.isEmpty() && m.nPatches >= 14 ? 2 : 1;
         // (Only farmland goes for it: a house, a shed or another great building stays.)
         Polygon[] site = millSite(m.site, p.shape, blocked(f, p), form,
            q -> Point.distance(q, m.center) < m.cityRadius * 1.1 || placed.stream().anyMatch(o -> Point.distance(o, q) * m.site.unit < MILL_APART));
         if (site == null) {
            continue;
         }

         // S2: (1j.37, "wind mills should generate on places that have enough flat terrain to spawn crop fields": a mill stood
         // on a 12 x 12 pad among steep stone, no field round it.)
         if (flatShare(m.site, site[2]) < MILL_FLAT_SHARE) {
            continue;
         }

         // (1m.80: the fields up to its lot, site[1]; the open ground round it, site[2], only kept clear of buildings.)
         clearMill(f, site[1]);
         Lot lot = new Lot(site[1], null, null, Frontage.NONE, Lot.Use.LANDMARK, p, p.ward.type());
         lot.landmark = "windmill";
         lot.footprint = site[0];
         lot.storeys = 3;
         f.lots.add(lot);
         placed.add(site[0].centroid());
      }
   }

   /**
    * LIST-40 1n.15 (the user: "core : redo windwill placement system completely, it should spawn in the middle of the fields
    * surrounded by fields, right now its jsut spawning somewere (generate me visual referance to confirm)"; their pick "A:
    * middle of the fields"): per-thread switch, on in the world; off (tests) the mill goes on the highest farmland as before.
    */
   public static final ThreadLocal<Boolean> MILL_MIDDLE = ThreadLocal.withInitial(() -> true);
   /**
    * LIST-40 1n.15: {x, y, radius} (model units) round a village's windmill where no parcel is left woodlot (a woodlot there
    * stood round the mill instead of crops); null: none. Set by the village planner while its fields are laid.
    */
   public static final ThreadLocal<double[]> NO_WOOD = ThreadLocal.withInitial(() -> null);
   /**
    * 1o.2 (the user: "windmills are too close to eachother, fix that", two stood ~40 blocks apart; their answer "Windmills at
    * least 96 blocks apart"): the least distance (blocks) between two windmills of a settlement. Between settlements:
    * CityPlan.within keeps a mill only where half of it (MILL_APART / 2) lies on the settlement's own side of every neighbour.
    */
   public static final double MILL_APART = 96.0;
   /** The grass (blocks) kept round a mill's footprint: its small yard; the crops come right up to it. */
   public static final double MILL_YARD = 2.0;
   /** The rings (blocks beyond the yard) whose crop share scores a mill's place, and the score a fully cropped ring is worth. */
   static final double[] MILL_RINGS = {4.0, 11.0, 20.0};
   public static final double MILL_CROP_WEIGHT = 100.0;
   /** The cart track: its half width (blocks), and the longest it may be. */
   public static final double TRACK_HALF = 1.0;
   static final double TRACK_MAX = 220.0;
   /** A mill's middle is at most this far (blocks) from a way its track can join. */
   public static final double TRACK_NEAR = 130.0;

   /**
    * LIST-40 1n.15: the windmills in the middle of the fields: for each (the town's count as before: one for a town, two for
    * a city, three for a capital), the place on the farmland with the most crops all round it (the share of points on rings
    * round its yard that lie on a field, an orchard or a vineyard), level and dry as ever, kept clear of buildings; its yard
    * is 2 blocks of grass and the crops come up to it; a cart track, 2 wide, runs in from the nearest road or lane.
    */
   private static void windmillsMiddle(Fabric f, Model m, List<Patch> farmland) {
      int count = m.nPatches < 8 ? 0 : m.nPatches < 14 ? 1 : m.nPatches < 26 ? 2 : 3;
      List<Point> placed = new ArrayList<>();
      double u = m.site.unit;
      for (int n = 0; n < count; n++) {
         int form = n == 0 && m.nPatches >= 14 ? 2 : 1;
         org.locationtech.jts.geom.prep.PreparedGeometry crops = crops(f);
         double reach = MILL[form][0] / 2.0 + MILL_YARD;
         List<Point[]> ways = ways(f, m);
         Polygon[] best = null;
         Patch bestPatch = null;
         double bestScore = -Double.MAX_VALUE;
         for (Patch p : farmland) {
            Polygon[] site = openSite(m.site, p.shape, blocked(f, p), MILL, form, 0.2, q -> MILL_CROP_WEIGHT * cropShare(crops, q, reach, u),
               q -> Point.distance(q, m.center) < m.cityRadius * 1.1 || placed.stream().anyMatch(o -> Point.distance(o, q) * m.site.unit < MILL_APART)
                  || wayDistance(ways, q) * u > TRACK_NEAR, MILL_YARD, 0.0);
            if (site == null || flatShare(m.site, site[2]) < MILL_FLAT_SHARE) {
               continue;
            }

            if (site[3].get(0).x > bestScore) {
               bestScore = site[3].get(0).x;
               best = site;
               bestPatch = p;
            }
         }

         if (best == null) {
            continue;
         }

         Polygon[] site = best;
         // The track first (the lot is not yet in f.lots, so only other lots and the wall can bar it).
         Point[] track = millTrack(m.site, site[1], ways, q -> {
            for (Lot lot : f.lots) {
               if (!FARM.contains(lot.use) && Geo.of(lot.shape).intersects(q)) {
                  return true;
               }
            }

            for (com.settlements2.core.watabou.building.CurtainWall w : java.util.Arrays.asList(m.wall, m.border)) {
               if (w != null && w.shape != null && w.shape.size() >= 3 && Geo.of(w.shape).getBoundary().buffer(2.0 / u).intersects(q)) {
                  return true;
               }
            }

            return false;
         });
         clearMill(f, site[1]);
         Lot lot = new Lot(site[1], null, null, Frontage.NONE, Lot.Use.LANDMARK, bestPatch, bestPatch.ward.type());
         lot.landmark = "windmill";
         lot.footprint = site[0];
         lot.storeys = 3;
         f.lots.add(lot);
         placed.add(site[0].centroid());
         if (track != null) {
            f.lanes.add(track);
            Geometry strip = Geo.F.createLineString(new org.locationtech.jts.geom.Coordinate[]{
               new org.locationtech.jts.geom.Coordinate(track[0].x, track[0].y), new org.locationtech.jts.geom.Coordinate(track[1].x, track[1].y)}).buffer(TRACK_HALF / u);
            for (Polygon piece : Geo.polygons(strip)) {
               clearMill(f, piece);
            }
         }
      }
   }

   /** Half a mill form's footprint side (blocks). */
   public static double millHalf(int form) {
      return MILL[form][0] / 2.0;
   }

   /** As millSite with the mill's 2-block yard and no more open ground (LIST-40 1n.15), `high` the weight of the height, `bonus` a score for a centre. */
   public static Polygon[] openMill(com.settlements2.core.city.Site site, Polygon area, Geometry blocked, int form, double high,
      java.util.function.ToDoubleFunction<Point> bonus, java.util.function.Predicate<Point> away) {
      Polygon[] best = openSite(site, area, blocked, MILL, form, high, bonus, away, MILL_YARD, 0.0);
      return best == null ? null : new Polygon[]{best[0], best[1], best[2]};
   }

   /** The crops (fields, orchards, vineyards) as one prepared shape. */
   private static org.locationtech.jts.geom.prep.PreparedGeometry crops(Fabric f) {
      List<Geometry> parts = new ArrayList<>();
      for (Lot lot : f.lots) {
         if (lot.use == Lot.Use.FIELD || lot.use == Lot.Use.ORCHARD || lot.use == Lot.Use.VINEYARD) {
            parts.add(Geo.of(lot.shape));
         }
      }

      Geometry all;
      try {
         all = parts.isEmpty() ? Geo.F.createPolygon() : org.locationtech.jts.operation.union.UnaryUnionOp.union(parts);
      } catch (RuntimeException e) {
         all = Geo.F.createPolygon();
      }

      return org.locationtech.jts.geom.prep.PreparedGeometryFactory.prepare(all);
   }

   /** The share of points on the rings round `c` (half sides `reach` + MILL_RINGS blocks) that lie in `crops`. */
   static double cropShare(org.locationtech.jts.geom.prep.PreparedGeometry crops, Point c, double reach, double u) {
      return ringShare(q -> crops.covers(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(q.x, q.y))), c, reach, u);
   }

   /** The share of the points of the square rings round `c` (half sides `reach` + MILL_RINGS blocks, 16 points each) that `field` accepts. */
   public static double ringShare(java.util.function.Predicate<Point> field, Point c, double reach, double u) {
      int all = 0;
      int in = 0;
      for (double ring : MILL_RINGS) {
         double h = (reach + ring) / u;
         for (int k = 0; k < 16; k++) {
            double a = k * Math.PI / 8.0 + 0.2;
            double dx = Math.cos(a);
            double dy = Math.sin(a);
            double s = h / Math.max(Math.abs(dx), Math.abs(dy));
            all++;
            if (field.test(new Point(c.x + dx * s, c.y + dy * s))) {
               in++;
            }
         }
      }

      return (double)in / all;
   }

   /** How far (model units) `q` is from the nearest of `ways` (segments); a large number when there are none. */
   public static double wayDistance(List<Point[]> ways, Point q) {
      double best = Double.MAX_VALUE;
      for (Point[] w : ways) {
         double vx = w[1].x - w[0].x;
         double vy = w[1].y - w[0].y;
         double l2 = vx * vx + vy * vy;
         double t = l2 < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((q.x - w[0].x) * vx + (q.y - w[0].y) * vy) / l2));
         best = Math.min(best, Fast.hypot(q.x - w[0].x - vx * t, q.y - w[0].y - vy * t));
      }

      return best;
   }

   /** The plain segments of the roads, arteries, lanes and hamlet ways (model units) a mill's track may join. */
   private static List<Point[]> ways(Fabric f, Model m) {
      List<Point[]> out = new ArrayList<>();
      for (List<Polygon> list : java.util.Arrays.asList(m.roads, m.arteries)) {
         for (Polygon r : list == null ? List.<Polygon>of() : list) {
            for (int i = 0; i + 1 < r.size(); i++) {
               out.add(new Point[]{r.get(i), r.get(i + 1)});
            }
         }
      }

      out.addAll(f.lanes);
      out.addAll(f.hamletWays);
      return out;
   }

   /**
    * LIST-40 1n.15: the cart track of a mill whose lot (with its yard) is `lot`: a straight line from the lot's edge to the
    * nearest point of the nearest of `ways` (segments, model units) it can reach, at most TRACK_MAX blocks, clear of what
    * `barred` refuses (given its strip, TRACK_HALF + 0.5 blocks either side) and of water. {start, end}, the end on a way;
    * null when none can be laid.
    */
   public static Point[] millTrack(com.settlements2.core.city.Site site, Polygon lot, List<Point[]> ways, java.util.function.Predicate<Geometry> barred) {
      double[] b = box(lot);
      Point c = new Point((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0);
      double hw = (b[2] - b[0]) / 2.0;
      double hd = (b[3] - b[1]) / 2.0;
      double u = site.unit;
      List<Point> targets = new ArrayList<>();
      for (Point[] w : ways) {
         double vx = w[1].x - w[0].x;
         double vy = w[1].y - w[0].y;
         double len2 = vx * vx + vy * vy;
         double t = len2 < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((c.x - w[0].x) * vx + (c.y - w[0].y) * vy) / len2));
         targets.add(new Point(w[0].x + vx * t, w[0].y + vy * t));
      }

      targets.sort(Comparator.comparingDouble(t -> Point.distance(t, c)));
      for (int i = 0; i < Math.min(10, targets.size()); i++) {
         Point t = targets.get(i);
         double dx = t.x - c.x;
         double dy = t.y - c.y;
         double k = Math.min(Math.abs(dx) < 1e-9 ? Double.MAX_VALUE : hw / Math.abs(dx), Math.abs(dy) < 1e-9 ? Double.MAX_VALUE : hd / Math.abs(dy));
         if (k >= 1.0 || Point.distance(t, c) * u > TRACK_MAX) {
            continue;
         }

         Point s = new Point(c.x + dx * k, c.y + dy * k);
         boolean wet = false;
         for (double q = 0.0; q <= 1.0 && !wet; q += 0.05) {
            wet = site.water(new Point(s.x + (t.x - s.x) * q, s.y + (t.y - s.y) * q));
         }

         Geometry strip = Geo.F.createLineString(new org.locationtech.jts.geom.Coordinate[]{
            new org.locationtech.jts.geom.Coordinate(s.x, s.y), new org.locationtech.jts.geom.Coordinate(t.x, t.y)}).buffer((TRACK_HALF + 0.5) / u);
         if (!wet && !barred.test(strip)) {
            return new Point[]{s, t};
         }
      }

      return null;
   }

   /** How far (blocks) round a mill's cleared square its fields are wanted, how much of that ring must be flat, and how flat. */
   public static final double MILL_FLAT_RING = 24.0;
   public static final double MILL_FLAT_SHARE = 0.6;
   /** The most a ring block's ground may differ (blocks) from the mill's own level to take a crop. */
   public static final double MILL_FLAT_RISE = 3.0;

   /**
    * The share of the ring MILL_FLAT_RING blocks wide round `clear` (a mill's cleared square) that is dry and within
    * MILL_FLAT_RISE of the square's middle: the land its crops would stand on.
    */
   static double flatShare(com.settlements2.core.city.Site site, Polygon clear) {
      double[] b = box(clear);
      double u = site.unit;
      double ring = MILL_FLAT_RING / u;
      double step = 4.0 / u;
      double h0 = site.height(new Point((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0));
      int all = 0;
      int flat = 0;
      for (double x = b[0] - ring; x <= b[2] + ring; x += step) {
         for (double y = b[1] - ring; y <= b[3] + ring; y += step) {
            if (x >= b[0] && x <= b[2] && y >= b[1] && y <= b[3]) {
               continue;
            }

            Point q = new Point(x, y);
            all++;
            if (!site.water(q) && Math.abs(site.height(q) - h0) <= MILL_FLAT_RISE) {
               flat++;
            }
         }
      }

      return all == 0 ? 0.0 : (double)flat / all;
   }

   private static final java.util.Set<Lot.Use> FARM = java.util.EnumSet.of(Lot.Use.FIELD, Lot.Use.ORCHARD, Lot.Use.PASTURE, Lot.Use.VINEYARD,
      Lot.Use.WOODLOT);

   /**
    * A windmill's footprint, in blocks across and along, for each form, the smallest first: its templates' own sizes and
    * Prebuilt.SPARE (Prebuilt.rooms), as the arenas'. (They were the sizes in the templates' names, 48 x 52 to 66 x 70,
    * which trimmed to what they build are 24 x 20 to 31 x 25: a mill stood in one corner of a bare square of grass three
    * times its size, the 35th list's 1g.15, "why is there empty space near windmills, fix that".)
    */
   private static final double[][] MILL = millRooms();

   private static double[][] millRooms() {
      double[][] rooms = com.settlements2.core.world.Prebuilt.rooms("windmill");
      if (rooms.length < 3) {
         return new double[][]{{48.0, 52.0}, {56.0, 60.0}, {66.0, 70.0}};
      }

      // (Square, the longer side both ways: the mill is turned to face its way in, and a 28 x 23 mill turned fits no
      // 30 x 25 lot, which then took the smallest mill.)
      java.util.Arrays.sort(rooms, (x, y) -> Double.compare(x[0] * x[1], y[0] * y[1]));
      double[][] out = new double[3][];
      for (int k = 0; k < 3; k++) {
         double[] r = rooms[k == 0 ? 0 : k == 1 ? rooms.length / 2 : rooms.length - 1];
         double side = Math.max(r[0], r[1]);
         out[k] = new double[]{side, side};
      }

      return out;
   }

   /** The land a mill leaves round its footprint: owned (its own level ground), then open (its way in), in blocks. */
   private static final double MILL_OWN = 3.0;
   private static final double MILL_OPEN = 4.0;

   /**
    * Where on `area` (model units) a windmill of `form` (0 timber, 1 smock, 2 tower; a smaller one when the larger does
    * not fit) stands: its footprint, its lot and the land cleared for it, squares on the world's axes (the mills turn by
    * quarter turns only), all inside `area`, clear of `blocked`, dry, away from what `away` refuses, on the high ground
    * and as level as can be. Null when none fits.
    */
   public static Polygon[] millSite(com.settlements2.core.city.Site site, Polygon area, Geometry blocked, int form,
      java.util.function.Predicate<Point> away) {
      Polygon[] best = openSite(site, area, blocked, MILL, form, 1.0, q -> 0.0, away);
      return best == null ? null : new Polygon[]{best[0], best[1], best[2]};
   }

   /**
    * The best place on `area` for a footprint of `sizes[form]` blocks (a smaller size of `sizes` when it does not fit),
    * with MILL_OWN blocks of its own ground and MILL_OPEN more of open ground round it: squares on the world's axes,
    * inside `area`, clear of `blocked`, dry, away from what `away` refuses; scored by its height (times `high`), its
    * levelness and `bonus`. Its footprint, its lot, the land cleared, and its score (as a one-point polygon, x the
    * score); null when none fits.
    */
   static Polygon[] openSite(com.settlements2.core.city.Site site, Polygon area, Geometry blocked, double[][] sizes, int form, double high,
      java.util.function.ToDoubleFunction<Point> bonus, java.util.function.Predicate<Point> away) {
      return openSite(site, area, blocked, sizes, form, high, bonus, away, MILL_OWN, MILL_OPEN);
   }

   /** As above, with `ownBlocks` of its own ground round it and `openBlocks` more of open ground. */
   static Polygon[] openSite(com.settlements2.core.city.Site site, Polygon area, Geometry blocked, double[][] sizes, int form, double high,
      java.util.function.ToDoubleFunction<Point> bonus, java.util.function.Predicate<Point> away, double ownBlocks, double openBlocks) {
      return openSite(site, area, blocked, sizes, form, high, bonus, away, ownBlocks, openBlocks, site.wetFound, WET_AROUND);
   }

   /** As above, kept `around` blocks off the water found in `wet` (fineDry). */
   static Polygon[] openSite(com.settlements2.core.city.Site site, Polygon area, Geometry blocked, double[][] sizes, int form, double high,
      java.util.function.ToDoubleFunction<Point> bonus, java.util.function.Predicate<Point> away, double ownBlocks, double openBlocks,
      List<double[]> wet, double around) {
      return openSite(site, area, blocked, sizes, form, high, bonus, away, ownBlocks, openBlocks, wet, around, Double.POSITIVE_INFINITY);
   }

   /** As above; a site whose cleared square rises more than `rough` blocks across only where none rises less (1n.12). */
   static Polygon[] openSite(com.settlements2.core.city.Site site, Polygon area, Geometry blocked, double[][] sizes, int form, double high,
      java.util.function.ToDoubleFunction<Point> bonus, java.util.function.Predicate<Point> away, double ownBlocks, double openBlocks,
      List<double[]> wet, double around, double rough) {
      Geometry inside = Geo.of(area).buffer(-0.3);
      // (Prepared: the same answers, indexed; the CPU planning pass of 2026-11-25, Geo.QUICK.)
      boolean quick = Geo.QUICK.get();
      org.locationtech.jts.geom.prep.PreparedGeometry in = quick ? org.locationtech.jts.geom.prep.PreparedGeometryFactory.prepare(inside) : null;
      org.locationtech.jts.geom.prep.PreparedGeometry out = quick && blocked != null ? org.locationtech.jts.geom.prep.PreparedGeometryFactory.prepare(blocked) : null;
      double u = site.unit;
      Polygon[] best = null;
      double bestScore = -Double.MAX_VALUE;
      for (int k = form; k >= 0 && best == null; k--) {
         double hw = sizes[k][0] / u / 2.0;
         double hd = sizes[k][1] / u / 2.0;
         double own = ownBlocks / u;
         double open = (ownBlocks + openBlocks) / u;
         double[] b = box(area);
         double step = Math.max(1.0, Math.min(hw, hd) / 3.0);
         for (double x = b[0] + hw + open; x <= b[2] - hw - open; x += step) {
            for (double y = b[1] + hd + open; y <= b[3] - hd - open; y += step) {
               Point c = new Point(x, y);
               Polygon clear = box(c, hw + open, hd + open);
               if (away.test(c)) {
                  continue;
               }

               Geometry square = Geo.of(clear);
               if (!(in != null ? in.contains(square) : inside.contains(square)) || blocked != null && (out != null ? out.intersects(square) : blocked.intersects(square))) {
                  continue;
               }

               double lo = Double.MAX_VALUE;
               double hi = -Double.MAX_VALUE;
               boolean dry = true;
               for (double sx = -1.0; sx <= 1.0 && dry; sx += 0.25) {
                  for (double sy = -1.0; sy <= 1.0 && dry; sy += 0.25) {
                     Point q = new Point(x + sx * (hw + open), y + sy * (hd + open));
                     dry = !site.water(q);
                     double h = site.height(q);
                     lo = Math.min(lo, h);
                     hi = Math.max(hi, h);
                  }
               }

               // Each block of rise across the square counts against it twice.
               double score = high * (lo + hi) / 2.0 - 2.0 * (hi - lo) + bonus.applyAsDouble(c) - (hi - lo > rough ? ROUGH_COST : 0.0);
               // (Nor within WET_AROUND of water read block by block for a site chosen before, fineDry: a wetland's pools lie
               // all over it; the 35th list's 1g.26.)
               if (dry && score > bestScore && !knownWet(site, wet, c, hw + own + around / u, hd + own + around / u)) {
                  bestScore = score;
                  Polygon mark = new Polygon();
                  mark.add(new Point(score, 0.0));
                  best = new Polygon[]{box(c, hw, hd), box(c, hw + own, hd + own), clear, mark};
               }
            }
         }
      }

      return best;
   }

   /** How many times an outside landmark's site is searched again when the one chosen was wet (outside). */
   static final int WET_TRIES = 12;
   /** A site is kept this far (blocks) from water found under one chosen before (openSite). */
   static final double WET_AROUND = 16.0;

   /** The step (blocks) water is read at by fineDry: every block (at two, a site still reached 5 blocks into a wetland). */
   static final int WET_STEP = 1;

   /**
    * Whether `area` (an axis square, model units) has no water read block by block, no pond filled. The water found and
    * the blocks read are kept on the site for the whole plan (Site.openWater, Site.wetFound): a site over known water is
    * refused unread, and overlapping sites read each block once (in game each reading works out the land's noise there).
    */
   static boolean fineDry(com.settlements2.core.city.Site site, Polygon area) {
      return fineDry(site, area, site.wetFound);
   }

   /** As fineDry, the water found kept in `wet`. */
   static boolean fineDry(com.settlements2.core.city.Site site, Polygon area, List<double[]> wet) {
      java.util.Map<Long, Boolean> read = site.openWater;
      double[] b = box(area);
      double x0 = site.bx(new Point(b[0], b[1]));
      double z0 = site.bz(new Point(b[0], b[1]));
      double x1 = site.bx(new Point(b[2], b[3]));
      double z1 = site.bz(new Point(b[2], b[3]));
      if (knownWet(site, wet, new Point((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0), (b[2] - b[0]) / 2.0, (b[3] - b[1]) / 2.0)) {
         return false;
      }

      for (int x = (int)Math.ceil(x0); x <= (int)Math.floor(x1); x += WET_STEP) {
         for (int z = (int)Math.ceil(z0); z <= (int)Math.floor(z1); z += WET_STEP) {
            int gx = Math.floorDiv(x, WET_STEP) * WET_STEP;
            int gz = Math.floorDiv(z, WET_STEP) * WET_STEP;
            long key = ((long)gx << 32) ^ (gz & 0xffffffffL);
            Boolean w = read.get(key);
            if (w == null) {
               w = !Double.isNaN(site.terrain.openWaterSurface(gx + 0.5, gz + 0.5));
               read.put(key, w);
               site.openReads.incrementAndGet();
            }

            if (w) {
               wet.add(new double[]{gx + 0.5, gz + 0.5});
               return false;
            }
         }
      }

      return true;
   }

   /** Whether water fineDry found lies within hx, hy (model units) of c. */
   static boolean knownWet(com.settlements2.core.city.Site site, List<double[]> wet, Point c, double hx, double hy) {
      if (wet.isEmpty()) {
         return false;
      }

      double x0 = site.bx(new Point(c.x - hx, c.y - hy));
      double z0 = site.bz(new Point(c.x - hx, c.y - hy));
      double x1 = site.bx(new Point(c.x + hx, c.y + hy));
      double z1 = site.bz(new Point(c.x + hx, c.y + hy));
      synchronized (wet) {
         for (double[] w : wet) {
            if (w[0] >= x0 && w[0] <= x1 && w[1] >= z0 && w[1] <= z1) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * How much of an arena's box each corner cut takes, along each side (a share of the side): the oval's templates leave
    * their corners empty to a cut of 0.283 of their box (all six; tools: the corner share past which a built column stands),
    * a little less of the footprint round it: a few blocks to spare.
    */
   static final double ARENA_CORNER = 0.24;

   /**
    * Box `shape` (axis-aligned, round a footprint box `fb` {x0, z0, x1, z1}) with its four corners cut by the lines that
    * cut ARENA_CORNER of the footprint's sides: the same lines for the footprint and for its lot, an octagon.
    */
   static Polygon cornersCut(Polygon shape, double[] fb) {
      double[] b = box(shape);
      double lx = ARENA_CORNER * (fb[2] - fb[0]);
      double lz = ARENA_CORNER * (fb[3] - fb[1]);
      double mx = fb[0] - b[0];
      double mz = fb[1] - b[1];
      // (Where a cut line meets the shape's sides, the shape's margin round the footprint the same each side: further along
      // than on the footprint's own.)
      double ax = lx * (1.0 + mz / lz);
      double az = lz * (1.0 + mx / lx);
      Polygon r = new Polygon();
      r.add(new Point(fb[0] + ax, b[1]));
      r.add(new Point(fb[2] - ax, b[1]));
      r.add(new Point(b[2], fb[1] + az));
      r.add(new Point(b[2], fb[3] - az));
      r.add(new Point(fb[2] - ax, b[3]));
      r.add(new Point(fb[0] + ax, b[3]));
      r.add(new Point(b[0], fb[3] - az));
      r.add(new Point(b[0], fb[1] + az));
      return r;
   }

   private static Polygon box(Point c, double hx, double hy) {
      Polygon r = new Polygon();
      r.add(new Point(c.x - hx, c.y - hy));
      r.add(new Point(c.x + hx, c.y - hy));
      r.add(new Point(c.x + hx, c.y + hy));
      r.add(new Point(c.x - hx, c.y + hy));
      return r;
   }

   private static double[] box(Polygon p) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (Point q : p) {
         b[0] = Math.min(b[0], q.x);
         b[1] = Math.min(b[1], q.y);
         b[2] = Math.max(b[2], q.x);
         b[3] = Math.max(b[3], q.y);
      }

      return b;
   }
}
