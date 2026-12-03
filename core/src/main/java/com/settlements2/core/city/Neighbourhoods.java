/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.util.Rnd;
import com.settlements2.core.watabou.wards.WardType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The city's named quarters (PLAN §7.7): neighbouring wards of the same kind grouped, each group named by its kind
 * and where it lies - "Westgate", "The Docks", "Tanners' Row", "North Heights". Names are unique within a city.
 * (Names in the culture's own language come with nations, M7.)
 */
public final class Neighbourhoods {
   public record Neighbourhood(String name, WardType type, List<Patch> patches, Point centre) {
   }

   private static final String[] COMPASS = {"East", "South-East", "South", "South-West", "West", "North-West", "North", "North-East"};
   private static final String[] GATE = {"East", "South", "West", "North"};

   private static final Map<WardType, String[]> NAMES = Map.ofEntries(
      Map.entry(WardType.MARKET, new String[]{"Market Square", "Cornmarket", "Haymarket", "Old Market", "New Market"}),
      Map.entry(WardType.CATHEDRAL, new String[]{"Cathedral Close", "Temple Precinct", "Abbey Close", "Chantry Yard"}),
      Map.entry(WardType.ADMINISTRATION, new String[]{"Guildhall Quarter", "Town Hall", "Exchequer Row", "Court Quarter"}),
      Map.entry(WardType.CRAFTSMEN, new String[]{"Tanners' Row", "Smiths' Lane", "Weavers' Quarter", "Coopers' Row", "Masons' Yard",
         "Potters' Lane", "Dyers' Quarter", "Chandlers' Row", "Cordwainers' Street", "Fletchers' Lane", "Bakers' Row", "Brewers' Quarter",
         "Carpenters' Yard", "Wheelwrights' Row", "Glaziers' Lane", "Saddlers' Quarter"}),
      Map.entry(WardType.MERCHANT, new String[]{"Merchants' Quarter", "Mercers' Street", "Goldsmiths' Row", "Drapers' Quarter",
         "Spicers' Lane", "Vintners' Row"}),
      Map.entry(WardType.PATRICIATE, new String[]{"Lords' Quarter", "Highgarden", "Kingsway", "Silver Terraces", "The Crescent"}),
      Map.entry(WardType.SLUM, new String[]{"The Rookery", "Mudside", "Rag Lanes", "Bottom End", "The Warrens", "Cinder Row"}),
      Map.entry(WardType.MILITARY, new String[]{"The Barracks", "Garrison Quarter", "Armoury Yards", "Marshal's Field"}),
      Map.entry(WardType.DOCKS, new String[]{"The Docks", "Quayside", "Shipwrights' Yard", "Fishers' Wharf", "Ropewalk"}),
      Map.entry(WardType.PARK, new String[]{"The Green", "Physic Garden", "Orchard Close", "Lime Gardens"}),
      Map.entry(WardType.CASTLE, new String[]{"The Citadel", "Castle Hill", "The Keep"}),
      Map.entry(WardType.GATE, new String[]{"Gatehouse Quarter", "Carters' Yard", "Bargate"}));

   private Neighbourhoods() {
   }

   public static List<Neighbourhood> of(Model model, Rnd rnd) {
      List<Patch> city = new ArrayList<>();
      for (Patch p : model.patches) {
         if (p.withinCity && !p.water && p.ward != null && NAMES.containsKey(p.ward.type())) {
            city.add(p);
         }
      }

      Point middle = model.center != null ? model.center : new Point(0.0, 0.0);
      Set<String> used = new HashSet<>();
      Set<Patch> done = new HashSet<>();
      List<Neighbourhood> out = new ArrayList<>();
      for (Patch seed : city) {
         if (done.contains(seed)) {
            continue;
         }

         // The ward and its neighbours of the same kind.
         WardType type = seed.ward.type();
         Set<Patch> group = new LinkedHashSet<>();
         List<Patch> open = new ArrayList<>(List.of(seed));
         while (!open.isEmpty()) {
            Patch p = open.remove(open.size() - 1);
            if (!group.add(p)) {
               continue;
            }

            for (Patch q : city) {
               if (!group.contains(q) && q.ward.type() == type && q.shape.borders(p.shape)) {
                  open.add(q);
               }
            }
         }

         done.addAll(group);
         Point c = new Point(0.0, 0.0);
         for (Patch p : group) {
            c.addEq(p.shape.centroid());
         }

         c.scaleEq(1.0 / group.size());
         out.add(new Neighbourhood(name(type, c.subtract(middle), group.size(), rnd, used), type, List.copyOf(group), c));
      }

      return out;
   }

   private static String name(WardType type, Point offset, int size, Rnd rnd, Set<String> used) {
      int octant = Math.floorMod((int)Math.round(Math.atan2(offset.y, offset.x) / (Math.PI / 4.0)), 8);
      List<String> options = new ArrayList<>();
      if (type == WardType.GATE) {
         int quadrant = Math.floorMod((int)Math.round(Math.atan2(offset.y, offset.x) / (Math.PI / 2.0)), 4);
         options.add(GATE[quadrant] + "gate");
         options.add(GATE[quadrant] + " Barbican");
      }

      String[] names = NAMES.get(type);
      int start = rnd.nextInt(0, names.length);
      for (int i = 0; i < names.length; i++) {
         options.add(names[(start + i) % names.length]);
      }

      // Big or repeated quarters by direction: "North Heights", "West Docks".
      String plural = switch (type) {
         case PATRICIATE -> "Heights";
         case SLUM -> "Lanes";
         case DOCKS -> "Docks";
         case MARKET -> "Market";
         case CRAFTSMEN -> "Quarter";
         default -> "Ward";
      };
      options.add((size >= 3 ? "Great " : "") + COMPASS[octant] + " " + plural);
      options.add(COMPASS[octant] + " " + plural);
      for (String o : options) {
         if (used.add(o)) {
            return o;
         }
      }

      for (int k = 2; ; k++) {
         String o = options.get(0) + " " + k;
         if (used.add(o)) {
            return o;
         }
      }
   }
}
