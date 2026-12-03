/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.world.Style;
import java.util.ArrayList;
import java.util.List;

/**
 * LIST-38 1j.6 (the user, 2026-11-14: "reuse sign posts, lamp posts, milestones from tongdaway or roadweaver"): the roads'
 * posts and roadside pieces as templates, one per climate (tools/claude/road_posts.py makes them: TongDaWay's streetlights,
 * sign post and roadside life, GPL-3.0, and RoadWeaver's lantern, bench and campfire, MIT; THIRD_PARTY_NOTICES.txt).
 * Every template is made with the road to the north; the Roads mod turns it by the way from the piece to the road (`arm`,
 * 0 north, 1 east, 2 south, 3 west), about the block it stands on (`ax`, `az` in the template's own x and z).
 *
 * The user's pick for the lamps: by the size of the settlement the road serves, which is the road's class
 * (Network.classOf): a city's or a capital's royal road TongDaWay's four-armed streetlight_2, a town's or a market town's
 * trade road its streetlight_0, a village's lane or a hamlet's track RoadWeaver's lantern on a stone brick.
 */
public final class RoadPosts {
   /**
    * A piece: its template's name, its size (x, z) and its stand ax, az, and whether its first layer replaces the ground's
    * top block (`dig`: the shrine's and the well's foot) rather than standing on it.
    */
   public enum Post {
      LAMP_CITY("lamp_city", 3, 3, 1, 1, false),
      LAMP_TOWN("lamp_town", 1, 3, 0, 1, false),
      LAMP_VILLAGE("lamp_village", 1, 1, 0, 0, false),
      SIGNPOST("signpost", 3, 1, 1, 0, false),
      MILESTONE("milestone", 1, 2, 0, 1, false),
      BENCH("bench", 5, 1, 2, 0, false),
      CAMPFIRE("campfire", 5, 5, 2, 0, false),
      SHRINE("shrine", 3, 3, 1, 0, true),
      WELL("well", 4, 3, 1, 0, true),
      CART("cart", 3, 3, 1, 0, false),
      PICNIC("picnic", 5, 3, 2, 0, false);

      public final String id;
      public final int width;
      public final int depth;
      public final int ax;
      public final int az;
      public final boolean dig;

      Post(String id, int width, int depth, int ax, int az, boolean dig) {
         this.id = id;
         this.width = width;
         this.depth = depth;
         this.ax = ax;
         this.az = az;
         this.dig = dig;
      }

      /** Whether it is one of the roadside things (set back from the road on their own ground) rather than a post. */
      public boolean roadside() {
         return this.ordinal() >= BENCH.ordinal();
      }
   }

   private RoadPosts() {
   }

   /** The lamp a road of this class has: by the size of the settlements it joins. */
   public static Post lamp(RoadClass cls) {
      return switch (cls) {
         case ROYAL -> Post.LAMP_CITY;
         case TRADE -> Post.LAMP_TOWN;
         default -> Post.LAMP_VILLAGE;
      };
   }

   /** The template's name for a climate: "lamp_city_cold", "bench_normal", "well_hot". */
   public static String name(Post post, Style.Climate climate) {
      return post.id + "_" + (climate == Style.Climate.COLD ? "cold" : climate == Style.Climate.HOT ? "hot" : "normal");
   }

   /** The way `arm` (0 north, 1 east, 2 south, 3 west) as quarter turns clockwise from the north the templates are made facing. */
   public static int turns(int arm) {
      return Math.floorMod(arm, 4);
   }

   /** The column {x, z} of the template's block at lx, lz (its own x and z) for a piece standing at x, z with its road on side `arm`. */
   public static int[] at(Post post, int x, int z, int arm, int lx, int lz) {
      int[] right = RoadFurniture.WAYS[(arm + 1) % 4];
      int[] away = RoadFurniture.WAYS[(arm + 2) % 4];
      return new int[]{x + right[0] * (lx - post.ax) + away[0] * (lz - post.az), z + right[1] * (lx - post.ax) + away[1] * (lz - post.az)};
   }

   /**
    * The columns a piece covers standing at x, z with its road on side `arm`: {x, z} each, its template's width across
    * (to the right of the way to the road) and depth away from the road, less what lies before its stand.
    */
   public static List<int[]> cells(Post post, int x, int z, int arm) {
      int[] right = RoadFurniture.WAYS[(arm + 1) % 4];
      int[] away = {-RoadFurniture.WAYS[arm][0], -RoadFurniture.WAYS[arm][1]};
      List<int[]> out = new ArrayList<>();
      for (int lx = -post.ax; lx < post.width - post.ax; lx++) {
         for (int lz = -post.az; lz < post.depth - post.az; lz++) {
            out.add(new int[]{x + right[0] * lx + away[0] * lz, z + right[1] * lx + away[1] * lz});
         }
      }

      return out;
   }
}
