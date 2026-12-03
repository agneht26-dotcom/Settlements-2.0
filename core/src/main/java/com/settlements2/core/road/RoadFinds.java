/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.world.StreetLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The 36th list's 1h.18 (the user, 2026-11-12: "/s2 roads find commands for road mod, to find hubs, signs, road bridges
 * etc."): what `/s2 roads <what>` finds on the roads as planned, nearest first: the hubs (1h.15), the signposts (at the
 * junctions and round the hubs), the milestones, the bridges (stone arches or timber trestles, 1h.19), the roadside inns
 * and the travellers' camps (step 9). These are the planned places: a piece is built when its chunk is made, where it
 * stands clear.
 */
public final class RoadFinds {
   /** What it finds, by the word the command takes (the plural; the singular is taken too). */
   public enum What {
      HUB("hubs", "hub"),
      SIGNPOST("signposts", "signpost"),
      MILESTONE("milestones", "milestone"),
      BRIDGE("bridges", "bridge"),
      INN("inns", "inn"),
      CAMP("camps", "camp"),
      LIGHTHOUSE("lighthouses", "lighthouse");

      /** The command's word for it. */
      public final String word;
      private final String one;

      What(String word, String one) {
         this.word = word;
         this.one = one;
      }

      /** The kind a word names (plural or singular, any case), or null. */
      public static What of(String word) {
         String w = word.toLowerCase(Locale.ROOT).trim();
         for (What k : values()) {
            if (k.word.equals(w) || k.one.equals(w)) {
               return k;
            }
         }

         return null;
      }
   }

   /** One place: what it is, a short name for it (such as "stone bridge, 24 long, on a trade road") and where. */
   public record Found(What what, String name, double x, double z) {
      public double distance(double px, double pz) {
         return Fast.hypot(this.x - px, this.z - pz);
      }
   }

   private RoadFinds() {
   }

   /**
    * Every place of kind `what` on these roads: `hubs` their hubs that are built (or not yet decided), `pieces` their
    * lamps, milestones and signposts (RoadFurniture.of), `inns` and `camps` the roadside sites as kept.
    */
   public static List<Found> of(What what, List<RoadLine> lines, List<RoadHubs.Hub> hubs, List<RoadFurniture.Piece> pieces,
                                List<Waystations.Site> inns, List<Waystations.Camp> camps) {
      return of(what, lines, hubs, pieces, inns, camps, List.of());
   }

   /** As above, `lights` the lighthouses on the headlands (1h.7). */
   public static List<Found> of(What what, List<RoadLine> lines, List<RoadHubs.Hub> hubs, List<RoadFurniture.Piece> pieces,
                                List<Waystations.Site> inns, List<Waystations.Camp> camps, List<Lighthouses.Site> lights) {
      List<Found> out = new ArrayList<>();
      switch (what) {
         case HUB -> {
            for (RoadHubs.Hub h : hubs) {
               out.add(new Found(what, "hub on a " + road(h.cls()), h.midX(), h.midZ()));
            }
         }
         case SIGNPOST, MILESTONE -> {
            RoadFurniture.Kind kind = what == What.SIGNPOST ? RoadFurniture.Kind.SIGNPOST : RoadFurniture.Kind.MILESTONE;
            for (RoadFurniture.Piece p : pieces) {
               if (p.kind() == kind) {
                  String name = what == What.MILESTONE ? "milestone" : RoadHubs.at(hubs, p.x(), p.z(), 1.0) != null ? "signpost at a hub" : "signpost at a junction";
                  out.add(new Found(what, name, p.x() + 0.5, p.z() + 0.5));
               }
            }
         }
         case BRIDGE -> {
            for (RoadLine l : lines) {
               for (RoadBridge b : l.bridges()) {
                  int mid = (b.from() + b.to()) / 2;
                  double length = 0.0;
                  for (int i = b.from() + 1; i <= b.to(); i++) {
                     length += Fast.hypot(l.x[i] - l.x[i - 1], l.z[i] - l.z[i - 1]);
                  }

                  String kind = b.bridge().kind() == StreetLayout.TIMBER ? "timber trestle" : "stone bridge";
                  String over = b.bridge().water() > 0 ? ", over water " + b.bridge().water() + " wide" : ", over a gap";
                  out.add(new Found(what, kind + ", " + Math.round(length) + " long" + over + ", on a " + road(l.cls), l.x[mid], l.z[mid]));
               }
            }
         }
         case INN -> {
            for (Waystations.Site s : inns) {
               out.add(new Found(what, "roadside inn", s.x(), s.z()));
            }
         }
         case CAMP -> {
            for (Waystations.Camp c : camps) {
               out.add(new Found(what, "travellers' camp", c.x() + 0.5, c.z() + 0.5));
            }
         }
         case LIGHTHOUSE -> {
            for (Lighthouses.Site s : lights) {
               out.add(new Found(what, "lighthouse", s.x() + 0.5, s.z() + 0.5));
            }
         }
      }

      return out;
   }

   /** The `n` nearest of these to (x, z), nearest first. */
   public static List<Found> nearest(List<Found> all, double x, double z, int n) {
      List<Found> sorted = new ArrayList<>(all);
      sorted.sort(Comparator.comparingDouble(f -> f.distance(x, z)));
      return sorted.subList(0, Math.min(n, sorted.size()));
   }

   /** A road class's name: "royal road", "trade road", "lane", "track", "pillagers' track". */
   static String road(RoadClass cls) {
      return switch (cls) {
         case ROYAL -> "royal road";
         case TRADE -> "trade road";
         case LANE -> "lane";
         case TRACK -> "track";
         case PILLAGER -> "pillagers' track";
      };
   }
}
