/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Castles v2, the redrawn plans (B2): one castle's floor plan as `tools/claude/castle_plans.py` drew it and the user
 * approved it (2026-10-28, "Approve, start building"), read from `castle-plans/<key>.json` in the test resources. The
 * plan builder builds from this alone (picks "replan" / "build"). Authoring code only: nothing here goes into the mod.
 *
 * <p>The plan's y runs north; the world's z runs south, so a plan point (x, y) is the world's (x, -y): the gate, at the
 * plan's south, lies at +z. A room's blocks are the blocks whose centre lies inside its outline (a block on a shared
 * edge goes to one room only).
 */
final class CastlePlan {
   final String key;
   final int storey;
   final Map<String, Integer> levels = new LinkedHashMap<>();
   final List<Ring> rings = new ArrayList<>();
   final List<Room> rooms = new ArrayList<>();
   final Map<String, Room> by = new LinkedHashMap<>();
   final List<Door> doors = new ArrayList<>();
   final List<Mark> marks = new ArrayList<>();
   final List<Shape> shapes = new ArrayList<>();
   final Keep keep;
   final int counted;

   /** A curtain wall: a regular polygon, its outer face and its inner face (world x, z), in-plan depth `mid` unsheared, `height` high. */
   record Ring(String tag, int n, double r, double wall, double rot, double mid, int height, double[][] outer, double[][] face) {
   }

   /**
   * One room on one floor: its outline (world x, z) or a circle, its floor's level `y0` and height `h` in blocks above the
   * ground floor; `status` open, sealed, extra, pass, yard or void (the upper part of a hall two storeys high); `graph`
   * when it has no shape of its own (the arcade, court, terraces: their ground is a shape); `k`, `ring`, `t`, `d` for a
   * room along a range (side k of the ring, `t` along the side, `d` in from the wall's inner face).
   */
   record Room(String id, String floor, String label, String status, String zone, int y0, int h, boolean graph,
               boolean counted, double[][] poly, double[] circle, int k, String ring, double[] t, double[] d, String group,
               String future, String upper) {
      boolean built() {
         return !this.graph && !this.status.equals("void");
      }

      /** Whether the block at world (x, z) is this room's: its centre inside the outline. */
      boolean has(int x, int z) {
         double px = x + 0.5;
         double pz = z + 0.5;
         if (this.circle != null) {
            double dx = px - this.circle[0];
            double dz = pz - this.circle[1];
            return dx * dx + dz * dz <= this.circle[2] * this.circle[2];
         }
         return inside(this.poly, px, pz);
      }

      /** The room's blocks (x, z). */
      List<int[]> blocks() {
         double[] b = this.bounds();
         List<int[]> out = new ArrayList<>();
         for (int x = (int)Math.floor(b[0]) - 1; x <= (int)Math.ceil(b[2]); x++) {
            for (int z = (int)Math.floor(b[1]) - 1; z <= (int)Math.ceil(b[3]); z++) {
               if (this.has(x, z)) {
                  out.add(new int[]{x, z});
               }
            }
         }
         return out;
      }

      /** min x, min z, max x, max z. */
      double[] bounds() {
         if (this.circle != null) {
            return new double[]{this.circle[0] - this.circle[2], this.circle[1] - this.circle[2], this.circle[0] + this.circle[2], this.circle[1] + this.circle[2]};
         }
         double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
         for (double[] p : this.poly) {
            b[0] = Math.min(b[0], p[0]);
            b[1] = Math.min(b[1], p[1]);
            b[2] = Math.max(b[2], p[0]);
            b[3] = Math.max(b[3], p[1]);
         }
         return b;
      }

      double[] centre() {
         if (this.circle != null) {
            return new double[]{this.circle[0], this.circle[1]};
         }
         double x = 0.0;
         double z = 0.0;
         for (double[] p : this.poly) {
            x += p[0];
            z += p[1];
         }
         return new double[]{x / this.poly.length, z / this.poly.length};
      }
   }

   /**
    * A door between two rooms at a spot (world x, z) on the floor of `a`; no spot for a stair or a ladder between floors.
    * `size` an archway's opening (wide, high), the mansion's; null for the castles' doors and gates.
    */
   record Door(String a, String b, String kind, String floor, double[] pt, int[] size) {
   }

   /** A stair's or a future door's mark on a floor. */
   record Mark(String floor, String kind, double[] pt, String label) {
   }

   /**
   * A drawn ground: walls (outer and inner face), towers, the arcade ring, the court, the keep, flights and treads; `top`
   * how high a solid one stands over the ground floor where it is not its curtain's (the palace block's walls, the
   * capital's outer drums), else 0; `peak` a drum's roof peak over the ground floor by climate (Style.Climate's names)
   * where it is not the roof pitch's (the capital's drums, picks capital_tower_heights and _snow), else empty.
   */
   record Shape(String floor, String kind, String label, List<double[][]> polys, double[] circle, int top, Map<String, Integer> peak) {
   }

   /** The keep: its centre, the foot's level, the tower's level (it rises from there), its storey and its lookout's level. */
   record Keep(String shape, double[] centre, double half, double radius, double buttress, int foot, int tower, int storey, int lookout) {
   }

   private CastlePlan(JsonObject o) {
      this.key = o.get("key").getAsString();
      this.storey = o.get("storey").getAsInt();
      for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("levels").entrySet()) {
         this.levels.put(e.getKey(), e.getValue().getAsInt());
      }
      for (JsonElement e : o.getAsJsonArray("rings")) {
         JsonObject r = e.getAsJsonObject();
         this.rings.add(new Ring(r.get("tag").getAsString(), r.get("n").getAsInt(), r.get("r").getAsDouble(), r.get("wall").getAsDouble(),
            r.get("rot").getAsDouble(), r.get("mid").getAsDouble(), r.get("height").getAsInt(), points(r.getAsJsonArray("outer")), points(r.getAsJsonArray("face"))));
      }
      for (JsonElement e : o.getAsJsonArray("rooms")) {
         JsonObject r = e.getAsJsonObject();
         Room room = new Room(r.get("id").getAsString(), r.get("floor").getAsString(), r.get("label").getAsString(), r.get("status").getAsString(),
            r.get("zone").getAsString(), (int)Math.round(r.get("y0").getAsDouble()), (int)Math.round(r.get("h").getAsDouble()), r.get("graph").getAsBoolean(),
            r.get("counted").getAsBoolean(), r.has("poly") ? points(r.getAsJsonArray("poly")) : null, r.has("circle") ? circle(r.getAsJsonArray("circle")) : null,
            r.has("k") ? r.get("k").getAsInt() : -1, text(r, "ring"), numbers(r, "t"), numbers(r, "d"), text(r, "group"), text(r, "future"), text(r, "upper"));
         this.rooms.add(room);
         this.by.put(room.id(), room);
      }
      for (JsonElement e : o.getAsJsonArray("doors")) {
         JsonObject d = e.getAsJsonObject();
         this.doors.add(new Door(d.get("a").getAsString(), d.get("b").getAsString(), d.get("kind").getAsString(), d.get("floor").getAsString(),
            d.get("pt").isJsonNull() ? null : point(d.getAsJsonArray("pt")),
            d.has("size") ? new int[]{d.getAsJsonArray("size").get(0).getAsInt(), d.getAsJsonArray("size").get(1).getAsInt()} : null));
      }
      for (JsonElement e : o.getAsJsonArray("marks")) {
         JsonObject m = e.getAsJsonObject();
         this.marks.add(new Mark(m.get("floor").getAsString(), m.get("kind").getAsString(), point(m.getAsJsonArray("pt")), text(m, "label")));
      }
      for (JsonElement e : o.getAsJsonArray("shapes")) {
         JsonObject s = e.getAsJsonObject();
         List<double[][]> polys = new ArrayList<>();
         if (s.has("polys")) {
            for (JsonElement q : s.getAsJsonArray("polys")) {
               polys.add(points(q.getAsJsonArray()));
            }
         }
         this.shapes.add(new Shape(s.get("floor").getAsString(), s.get("kind").getAsString(), text(s, "label"), polys,
            s.has("circle") ? circle(s.getAsJsonArray("circle")) : null, s.has("top") && !s.get("top").isJsonNull() ? s.get("top").getAsInt() : 0,
            peaks(s)));
      }
      // (A house, the nobles' mansion (0w.25), has no keep: tools/claude/mansion_plans.py.)
      JsonObject k = o.has("keep") && !o.get("keep").isJsonNull() ? o.getAsJsonObject("keep") : null;
      this.keep = k == null ? null : new Keep(k.get("shape").getAsString(), point(k.getAsJsonArray("centre")), k.get("half").getAsDouble(),
         k.has("radius") ? k.get("radius").getAsDouble() : 0.0, k.get("buttress").getAsDouble(), k.get("foot").getAsInt(),
         k.get("tower").getAsInt(), k.get("storey").getAsInt(), k.get("lookout").getAsInt());
      this.counted = o.get("counted").getAsInt();
   }

   /** A shape's roof peaks by climate, empty where it has none. */
   private static Map<String, Integer> peaks(JsonObject s) {
      Map<String, Integer> out = new LinkedHashMap<>();
      if (s.has("peak") && s.get("peak").isJsonObject()) {
         for (Map.Entry<String, JsonElement> e : s.getAsJsonObject("peak").entrySet()) {
            out.put(e.getKey(), e.getValue().getAsInt());
         }
      }
      return out;
   }

   /** Whether this is a house (the mansion) and not a castle: no keep, no curtain; its floors are its levels'. */
   boolean house() {
      return this.keep == null;
   }

   /** A house's floors, lowest first (its levels' order); the castles keep `PlanBuilder.FLOORS`. */
   String[] floors() {
      return this.levels.entrySet().stream().sorted(Map.Entry.comparingByValue()).map(Map.Entry::getKey).toArray(String[]::new);
   }

   /** The plan of a tier, "capital" or "city". */
   static CastlePlan load(String key) {
      try (InputStream in = CastlePlan.class.getResourceAsStream("/castle-plans/" + key + ".json")) {
         if (in == null) {
            throw new IllegalArgumentException("no castle plan " + key);
         }
         return new CastlePlan(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
      } catch (IOException e) {
         throw new UncheckedIOException(e);
      }
   }

   /** The rooms on a floor ("B2", "B1", "G", "F1", "F2", "R", "K"). */
   List<Room> on(String floor) {
      return this.rooms.stream().filter(r -> r.floor().equals(floor)).toList();
   }

   /** The rooms a room's doors lead to. */
   Set<String> next(String id) {
      Set<String> out = new LinkedHashSet<>();
      for (Door d : this.doors) {
         if (d.a().equals(id)) {
            out.add(d.b());
         } else if (d.b().equals(id)) {
            out.add(d.a());
         }
      }
      return out;
   }

   /** Even-odd crossing with half-open edges, so a point on an edge two outlines share falls in exactly one of them. */
   static boolean inside(double[][] poly, double px, double pz) {
      boolean in = false;
      for (int i = 0, j = poly.length - 1; i < poly.length; j = i++) {
         double xi = poly[i][0];
         double zi = poly[i][1];
         double xj = poly[j][0];
         double zj = poly[j][1];
         if (zi > pz != zj > pz && px < (xj - xi) * (pz - zi) / (zj - zi) + xi) {
            in = !in;
         }
      }
      return in;
   }

   /** A plan point (x, y north) as the world's (x, z south). */
   private static double[] point(JsonArray a) {
      return new double[]{a.get(0).getAsDouble(), -a.get(1).getAsDouble()};
   }

   private static double[][] points(JsonArray a) {
      double[][] out = new double[a.size()][];
      for (int i = 0; i < a.size(); i++) {
         out[i] = point(a.get(i).getAsJsonArray());
      }
      return out;
   }

   private static double[] circle(JsonArray a) {
      return new double[]{a.get(0).getAsDouble(), -a.get(1).getAsDouble(), a.get(2).getAsDouble()};
   }

   private static double[] numbers(JsonObject o, String key) {
      if (!o.has(key) || o.get(key).isJsonNull()) {
         return null;
      }
      JsonArray a = o.getAsJsonArray(key);
      return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble()};
   }

   private static String text(JsonObject o, String key) {
      return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : null;
   }
}
