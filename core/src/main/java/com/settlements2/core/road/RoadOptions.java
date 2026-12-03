/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.city.archetype.Tier;
import java.lang.reflect.RecordComponent;
import java.util.HashMap;
import java.util.Map;

/**
 * The 36th list's 1h.10 (the user's picks of 2026-11-13, docs/picks/list36-roads-2026-11-13.json: "Each piece on/off",
 * "Spacing", "Which get roads", "Road widths"): the Roads mod's settings for a world, from its config when the world is
 * made, then saved with its roads (encode) and read back with them, so a world keeps the roads it was made with whatever
 * the config says later (its chunks made before and after a change still meet).
 *
 * The world's own (`world`) is set by the Roads mod alone (as a world is made or loaded), never by the tests: the
 * planners' plain calls read it, and the tests pass their own to the planners' overloads that take one.
 *
 * @param lamps      the royal roads' lamps, and those at bridges, gates, inns and camps
 * @param milestones milestones on the royal and trade roads
 * @param signposts  the junctions' signposts
 * @param welcome    the welcome boards where a road reaches a town
 * @param hubs       the hubs (plazas) at the royal and trade roads' junctions
 * @param edges      hedges, fences and banners along the roads
 * @param inns       the roadside inns on the royal roads
 * @param camps      the travellers' camps on the trade roads
 * @param beware     the BEWARE signs on the pillagers' tracks
 * @param trestles   timber trestles over narrow water on lanes and tracks (off: stone bridges)
 * @param lampApart  blocks between the royal and trade roads' lamps
 * @param royalMile  blocks between milestones on a royal road
 * @param tradeMile  blocks between milestones on a trade road
 * @param innApart   about this many blocks between roadside inns
 * @param campApart  about this many blocks between travellers' camps
 * @param lighthouses the lighthouses on the headlands near the roads, each with its track (1h.7)
 * @param lighthouseApart at least this many blocks between lighthouses
 * @param docks      the roadside docks: a fisher hamlet and the village dock by the sea or a wide river, with its track (1h.5)
 * @param dockApart  at least this many blocks between roadside docks
 */
public record RoadOptions(boolean lamps, boolean milestones, boolean signposts, boolean welcome, boolean hubs, boolean edges, boolean inns, boolean camps,
   boolean beware, boolean trestles, int lampApart, int royalMile, int tradeMile, int innApart, int campApart, boolean capitals, boolean cities,
   boolean marketTowns, boolean towns, boolean villages, boolean hamlets, boolean pillagers, int royalWidth, int tradeWidth, int laneWidth, int trackWidth,
   boolean lighthouses, int lighthouseApart, boolean docks, int dockApart) {
   /**
    * As the roads were before 1h.10: everything on, the old spacing and widths (and a world saved without settings); the
    * lighthouses (1h.7) on, at least Lighthouses.APART apart (a world saved before them has none saved: it gets none).
    */
   public static final RoadOptions DEFAULT = new RoadOptions(true, true, true, true, true, true, true, true, true, true, (int)RoadFurniture.LAMP_APART,
      (int)RoadFurniture.ROYAL_MILE, (int)RoadFurniture.TRADE_MILE, (int)Waystations.INN_APART, (int)Waystations.CAMP_APART, true, true, true, true, true, true,
      true, 9, 7, 5, 5, true, Lighthouses.APART, true, RoadsideDocks.APART);

   private static volatile RoadOptions world = DEFAULT;

   /** The settings of the world being played (DEFAULT when none is). */
   public static RoadOptions world() {
      return world;
   }

   /** Sets the world's settings: the Roads mod's, as a world is made (from its config) or loaded (as saved), or stopped. */
   public static void world(RoadOptions o) {
      world = o == null ? DEFAULT : o;
   }

   /**
    * A road class's paved width in blocks (a pillagers' track twice a track: LIST-38 1j.25, the user, 2026-11-14: "the
    * roads for pillagers should be 2 times wider than this").
    */
   public int width(RoadClass cls) {
      return switch (cls) {
         case ROYAL -> this.royalWidth;
         case TRADE -> this.tradeWidth;
         case LANE -> this.laneWidth;
         case TRACK -> this.trackWidth;
         // (A pillagers' rough track keeps its 4 (LIST-38 1j.25) since a hamlet's track is a village's lane's 5, 1k.18.)
         case PILLAGER -> RoadClass.PILLAGER.width;
      };
   }

   /** Whether a settlement of this tier is joined by the roads (a pillagers' site by its rough track). */
   public boolean joins(Tier tier) {
      if (tier.pillager) {
         return this.pillagers;
      }

      return switch (tier) {
         case CAPITAL -> this.capitals;
         case CITY -> this.cities;
         case MARKET_TOWN -> this.marketTowns;
         case TOWN -> this.towns;
         case VILLAGE -> this.villages;
         default -> this.hamlets;
      };
   }

   /** Whether pieces of this kind are built. */
   public boolean keeps(RoadFurniture.Kind kind) {
      if (kind.lamp()) {
         return this.lamps;
      }

      return switch (kind) {
         case MILESTONE -> this.milestones;
         case SIGNPOST -> this.signposts;
         case WELCOME -> this.welcome;
         default -> true;
      };
   }

   /** The settings as text to save with the world: "name=value" by `;`, every setting. */
   public String encode() {
      StringBuilder out = new StringBuilder();
      try {
         for (RecordComponent c : RoadOptions.class.getRecordComponents()) {
            out.append(out.length() == 0 ? "" : ";").append(c.getName()).append('=').append(c.getAccessor().invoke(this));
         }
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }

      return out.toString();
   }

   /** The settings saved as `encode` wrote them; any not there (saved by an older Roads) as DEFAULT's. */
   public static RoadOptions decode(String text) {
      Map<String, String> saved = new HashMap<>();
      for (String part : text == null ? new String[0] : text.split(";")) {
         int eq = part.indexOf('=');
         if (eq > 0) {
            saved.put(part.substring(0, eq).trim(), part.substring(eq + 1).trim());
         }
      }

      try {
         RecordComponent[] cs = RoadOptions.class.getRecordComponents();
         Object[] args = new Object[cs.length];
         Class<?>[] types = new Class<?>[cs.length];
         for (int k = 0; k < cs.length; k++) {
            types[k] = cs[k].getType();
            String v = saved.get(cs[k].getName());
            Object d = cs[k].getAccessor().invoke(DEFAULT);
            if (v == null) {
               args[k] = d;
            } else if (types[k] == boolean.class) {
               args[k] = Boolean.parseBoolean(v);
            } else {
               try {
                  args[k] = Integer.parseInt(v);
               } catch (NumberFormatException e) {
                  args[k] = d;
               }
            }
         }

         return RoadOptions.class.getDeclaredConstructor(types).newInstance(args);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }
}
