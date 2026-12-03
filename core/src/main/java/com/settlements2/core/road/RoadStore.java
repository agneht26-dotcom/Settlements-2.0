/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.Atlas;
import java.util.ArrayList;
import java.util.List;

/**
 * A world's road plan as numbers, saved with it (docs/ROADS.md §11.12, step 4c): each routed road's class and its
 * route's points (before smoothing), exact to the bit, and (since step 5, version 2) the finished lines to build, merged:
 * each point's place as floats, its height and the land's under it in half blocks, and its flag. A later start reads the
 * lines at once (made again from the routes they took 7.3 s for the 30 roads of a 2048 world, a minute or more at 8192,
 * while new chunks would wait), and a later change to Smooth, Profile or RoadMerge leaves an existing world's roads as
 * they were. The first start builds from the lines as saved (saved(lines)), so chunks made before and after a restart
 * meet to the bit. Stamped with the atlas it was planned over: a different atlas (other settings) has none of these.
 */
public final class RoadStore {
   /**
    * The format's version: data of another is read as none (version 1, routes only, too: such a world has no roads;
    * version 2, bridges 2 over the water before the town bridges of step 6, R19; version 3, no pillagers' tracks before
    * step 8, R12).
    */
   static final long VERSION = 4L;
   /**
    * Over a line's class: the line is a gate stretch (RoadLine.gate, 1h.37). Not a new version: a world saved before has
    * no stretches and reads as it was (a new version would read as no roads at all).
    */
   static final long GATE = 0x100L;
   /** A point's land height not known (NaN), in its half-block short. */
   private static final short NO_GROUND = Short.MIN_VALUE;

   /** One road read back: its network road, class and route. */
   public record Saved(int road, RoadClass cls, List<double[]> route) {
   }

   /** What a world holds: the routes as found, and the lines to build. */
   public record Stored(List<Saved> routes, List<RoadLine> lines) {
   }

   private RoadStore() {
   }

   /** The road made from a route: smoothed, its heights over the land. The same for a fresh plan and a saved one. */
   public static RoadLine line(List<double[]> route, RoadClass cls, TerrainSource land) {
      return route.isEmpty() ? null : Profile.straight(Smooth.of(route, cls), land, cls, Double.NaN, Double.NaN);
   }

   /** As line(route, cls, land), its curves kept off the lots `clear` tells (1m.72, Smooth.of). */
   public static RoadLine line(List<double[]> route, RoadClass cls, TerrainSource land, Smooth.Clear clear) {
      return route.isEmpty() ? null : Profile.straight(Smooth.of(route, cls, clear), land, cls, Double.NaN, Double.NaN);
   }

   /** A stamp of an atlas's sites (where, which tier, which seed): the road plan belongs to that atlas only. */
   public static long stamp(Atlas atlas) {
      long h = 1125899906842597L;
      for (Atlas.Site s : atlas.sites) {
         h = 31L * h + s.id();
         h = 31L * h + s.tier().ordinal();
         h = 31L * h + Double.doubleToLongBits(s.x());
         h = 31L * h + Double.doubleToLongBits(s.z());
         h = 31L * h + s.seed();
      }

      return h;
   }

   /**
    * {VERSION, stamp, roads, then for each: network road, class, points, x and z of each point (raw bits); then the
    * lines, and for each: class, points, two numbers a point (point(), heights())}.
    */
   public static long[] encode(RoadPlan plan, List<RoadLine> lines, long stamp) {
      return encode(plan.trunks, lines, stamp);
   }

   /** As above, from the plan's trunks (the tests: lines with no plan). */
   static long[] encode(RoadPlan.Trunk[] trunks, List<RoadLine> lines, long stamp) {
      int roads = 0;
      int size = 4;
      for (RoadPlan.Trunk t : trunks) {
         if (t != null && !t.route.isEmpty()) {
            roads++;
            size += 3 + 2 * t.route.size();
         }
      }

      for (RoadLine l : lines) {
         size += 2 + 2 * l.size();
      }

      long[] out = new long[size];
      out[0] = VERSION;
      out[1] = stamp;
      out[2] = roads;
      int k = 3;
      for (RoadPlan.Trunk t : trunks) {
         if (t == null || t.route.isEmpty()) {
            continue;
         }

         out[k++] = t.road;
         out[k++] = t.cls.ordinal();
         out[k++] = t.route.size();
         for (double[] p : t.route) {
            out[k++] = Double.doubleToRawLongBits(p[0]);
            out[k++] = Double.doubleToRawLongBits(p[1]);
         }
      }

      out[k++] = lines.size();
      for (RoadLine l : lines) {
         // (A gate stretch's class with GATE over it: data saved before it had none, and reads as before.)
         out[k++] = l.cls.ordinal() | (l.gate ? GATE : 0L);
         out[k++] = l.size();
         for (int i = 0; i < l.size(); i++) {
            out[k++] = point(l.x[i], l.z[i]);
            out[k++] = heights(l.y[i], l.ground[i], l.flag[i]);
         }
      }

      return out;
   }

   /** A point's place: x and z as floats, in one number. */
   private static long point(double x, double z) {
      return (long)Float.floatToRawIntBits((float)x) << 32 | Float.floatToRawIntBits((float)z) & 0xFFFFFFFFL;
   }

   /** A point's height and its land's in half blocks, and its flag, in one number. */
   private static long heights(double y, double ground, byte flag) {
      return (half(y) & 0xFFFFL) << 48 | (half(ground) & 0xFFFFL) << 32 | flag & 0xFFL;
   }

   private static short half(double v) {
      return Double.isNaN(v) ? NO_GROUND : (short)Math.max(Short.MIN_VALUE + 1, Math.min(Short.MAX_VALUE, Math.round(v * 2.0)));
   }

   private static double unhalf(short v) {
      return v == NO_GROUND ? Double.NaN : v / 2.0;
   }

   /** The roads saved, or null when there are none for this atlas (another stamp, another version, or broken data). */
   public static List<Saved> decode(long[] data, long stamp) {
      Stored s = read(data, stamp);
      return s == null ? null : s.routes();
   }

   /** The routes and lines saved, or null when there are none for this atlas (another stamp, another version, or broken data). */
   public static Stored read(long[] data, long stamp) {
      if (data == null || data.length < 4 || data[0] != VERSION || data[1] != stamp) {
         return null;
      }

      try {
         int roads = (int)data[2];
         List<Saved> out = new ArrayList<>(roads);
         int k = 3;
         for (int r = 0; r < roads; r++) {
            int road = (int)data[k++];
            RoadClass cls = RoadClass.values()[(int)data[k++]];
            int n = (int)data[k++];
            List<double[]> route = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
               route.add(new double[]{Double.longBitsToDouble(data[k++]), Double.longBitsToDouble(data[k++])});
            }

            out.add(new Saved(road, cls, route));
         }

         int count = (int)data[k++];
         List<RoadLine> lines = new ArrayList<>(count);
         for (int r = 0; r < count; r++) {
            long c = data[k++];
            RoadClass cls = RoadClass.values()[(int)(c & ~GATE)];
            boolean gate = (c & GATE) != 0L;
            int n = (int)data[k++];
            double[] x = new double[n];
            double[] z = new double[n];
            double[] y = new double[n];
            double[] ground = new double[n];
            byte[] flag = new byte[n];
            for (int i = 0; i < n; i++) {
               long p = data[k++];
               long h = data[k++];
               x[i] = Float.intBitsToFloat((int)(p >>> 32));
               z[i] = Float.intBitsToFloat((int)p);
               y[i] = unhalf((short)(h >>> 48));
               ground[i] = unhalf((short)(h >>> 32));
               flag[i] = (byte)h;
            }

            lines.add(new RoadLine(cls, x, z, y, ground, flag, gate));
         }

         return k == data.length ? new Stored(out, lines) : null;
      } catch (RuntimeException e) {
         return null;
      }
   }

   /**
    * The lines as a later start reads them (places as floats, heights in half blocks): the first start builds from these,
    * so its chunks and a later start's meet to the bit.
    */
   public static List<RoadLine> saved(List<RoadLine> lines) {
      List<RoadLine> out = new ArrayList<>(lines.size());
      for (RoadLine l : lines) {
         int n = l.size();
         double[] x = new double[n];
         double[] z = new double[n];
         double[] y = new double[n];
         double[] ground = new double[n];
         for (int i = 0; i < n; i++) {
            x[i] = (float)l.x[i];
            z[i] = (float)l.z[i];
            y[i] = unhalf(half(l.y[i]));
            ground[i] = unhalf(half(l.ground[i]));
         }

         out.add(new RoadLine(l.cls, x, z, y, ground, l.flag.clone(), l.gate));
      }

      return out;
   }
}
