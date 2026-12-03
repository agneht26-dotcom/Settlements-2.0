/* Settlements 2 - licensed under the GNU General Public License v3.0. */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * ChatGPT's prebuilt landmarks (the user, 2026-10-27: every landmark a fixed template, turned by quarter turns only; picks of
 * 2026-10-29, docs/picks/prebuilt-landmarks.json: a prebuilt one replaces the procedural kind wherever it fits). The
 * catalogue `data/settlements2/prebuilt.tsv` is written by tools/claude/prebuilt_import.py from ChatGPT's manifest; the
 * templates themselves are set by the mod (ChunkBuilder), each chunk its own part.
 */
public final class Prebuilt {
   /** One template: its id, kind and climate, its size, the height of its ground block in it, the side its way in faces. */
   record Entry(String id, String kind, Style.Climate climate, int sx, int sy, int sz, int ground, int front) {
   }

   /**
    * Where a template stands: its id, its box's corner after turning (x, z; y its lowest layer), the quarter turns, the
    * box's size after turning, and the way in, from the door's middle out to the street.
    */
   record Placed(Entry entry, int x, int y, int z, int turns, int w, int d, int[] door, int[] out) {
   }

   static final List<Entry> ALL = load();
   /**
    * 1o.1: per windmill template, where its walls stand (and what they enclose) as columns [x][z] in the template's own frame
    * (tools/claude/windmill_bases.py); the rest of the box is open ground under its sails.
    */
   private static final java.util.Map<String, boolean[][]> BASES = loadBases();
   /**
    * Put after a template's id for the rich palette (the mod's RichPalette; the user's pick of 2026-10-30, "Grander"): the
    * rich quarter's extra well.
    */
   public static final String RICH = "#rich";
   /**
    * Put after a pillagers' template's id in a pirates' cove for the pirates' look (the mod's PirateLook; the user's
    * 29th list, 1a.41, and the pick "Pillager tower, pirate look", docs/picks/core-2026-11-07-list29-picks.json).
    */
   public static final String COVE = "#cove";
   /**
    * In a template's id, a small work's rich copy (the 29th list, 1a.18: "1 more rich verson of all of them ... near all the
    * rich/fancy/noble housing structures"; tools/claude/rich_calcite.py frames it in calcite and dark oak): set on the
    * plots of the rich wards (Houses.RICH), never elsewhere, and never a lot's room of its own (the plain one's size).
    */
   static final String RICH_FORM = "_rich_";
   /**
    * Put after a template's id (after RICH, before COVE) where it stands inside the walls of a market town, town, city or
    * capital: there ChatGPT's landmarks take the town's look (the mod's TownLook, 1a.7); in villages and hamlets and outside
    * a town's walls they keep their own, the village look. The user, 2026-11-10: "village/hamlet pallete if its in a village
    * or hamlet, normal pallete if its inside wall of a town/market town/city/capital, rich ... if its inside a rich ward"
    * (docs/picks/landmark-palette-by-ward-2026-11-10.json; the rich copies, RICH_FORM, in the rich wards: place).
    */
   public static final String TOWN = "#town";
   /**
    * Put after a template's id (where TOWN would go) where it stands anywhere else, in a village or hamlet, at a roadside inn,
    * outside a town's walls: its roof and gable trim take the houses' roofs there (RoofLook.Mode.VILLAGE; the 38th list's
    * 1j.10 and 1j.13). TOWN-marked ones take the town houses' roof (RoofLook.Mode.TOWN) in the same processor.
    */
   public static final String VILLAGE = "#village";
   /**
    * As VILLAGE for a walled village or hamlet, whose houses are roofed in wood (oak, spruce, dark oak; Houses.villageWood, the
    * user's 0w.44), not thatch: the landmark's roof is dark oak, the town's roof, without TownLook's stone.
    */
   public static final String WALLED = "#walled";
   /** The tiers whose walls make a landmark's look the town's (TOWN). */
   static final java.util.Set<String> TOWN_TIERS = java.util.Set.of("market_town", "town", "city", "capital");

   /** Whether `plot`'s template takes the town's look (TOWN): its middle inside the outer wall of a walled villagers' tier. */
   static boolean town(CityPlan plan, CityPlan.Plot plot) {
      if (!TOWN_TIERS.contains(plan.tier()) || plot.footprint() == null) {
         return false;
      }

      double[] c = Shapes.centre(plot.footprint());
      for (CityPlan.Wall w : plan.walls()) {
         if ("outer".equals(w.kind()) && w.line().size() >= 3 && Shapes.inside(w.line(), c[0], c[1])) {
            return true;
         }
      }

      return false;
   }

   private Prebuilt() {
   }

   private static java.util.Map<String, boolean[][]> loadBases() {
      java.util.Map<String, boolean[][]> out = new java.util.HashMap<>();
      try (InputStream in = Prebuilt.class.getResourceAsStream("/data/settlements2/windmill_bases.tsv")) {
         if (in != null) {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line; (line = r.readLine()) != null; ) {
               String[] f = line.split("	");
               if (f.length < 4) {
                  continue;
               }

               int w = Integer.parseInt(f[1]);
               int d = Integer.parseInt(f[2]);
               boolean[][] base = new boolean[w][d];
               for (int z = 0; z < d && 3 + z < f.length; z++) {
                  for (int x = 0; x < w; x++) {
                     base[x][z] = f[3 + z].charAt(x) == '1';
                  }
               }

               out.put(f[0], base);
            }
         }
      } catch (IOException e) {
         throw new IllegalStateException("windmill_bases.tsv", e);
      }

      return out;
   }

   /**
    * 1o.1: whether block (px, pz) lies within `reach` blocks of a template's walls (a column of them or what they enclose), the
    * template turned `turns` quarter turns with its turned box's corner at (x, z); true where nothing is known of its walls.
    */
   static boolean nearBase(Entry e, int turns, int x, int z, int px, int pz, int reach) {
      boolean[][] base = BASES.get(e.id);
      if (base == null) {
         return true;
      }

      int w = e.sx;
      int d = e.sz;
      int tx = px - x;
      int tz = pz - z;
      int lx;
      int lz;
      switch (turns & 3) {
         case 1 -> {
            lx = tz;
            lz = d - 1 - tx;
         }
         case 2 -> {
            lx = w - 1 - tx;
            lz = d - 1 - tz;
         }
         case 3 -> {
            lx = w - 1 - tz;
            lz = tx;
         }
         default -> {
            lx = tx;
            lz = tz;
         }
      }

      for (int a = lx - reach; a <= lx + reach; a++) {
         for (int c = lz - reach; c <= lz + reach; c++) {
            if (a >= 0 && c >= 0 && a < w && c < d && base[a][c]) {
               return true;
            }
         }
      }

      return false;
   }

   private static List<Entry> load() {
      List<Entry> all = new ArrayList<>();
      try (InputStream in = Prebuilt.class.getResourceAsStream("/data/settlements2/prebuilt.tsv")) {
         if (in == null) {
            return List.of();
         }
         BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
         for (String line; (line = r.readLine()) != null; ) {
            if (line.isBlank() || line.startsWith("#")) {
               continue;
            }
            String[] f = line.split("\t");
            Style.Climate c = switch (f[2]) {
               case "cold" -> Style.Climate.COLD;
               case "hot" -> Style.Climate.HOT;
               default -> Style.Climate.TEMPERATE;
            };
            all.add(new Entry(f[0], f[1], c, Integer.parseInt(f[3]), Integer.parseInt(f[4]), Integer.parseInt(f[5]), Integer.parseInt(f[6]),
               Integer.parseInt(f[7])));
         }
      } catch (IOException e) {
         throw new IllegalStateException("prebuilt.tsv", e);
      }
      return List.copyOf(all);
   }

   /** Whether plot's template is set in the rich palette: the patricians' own well (Landmarks' RICH_EXTRA). */
   static boolean rich(CityPlan.Plot plot) {
      return "well".equals(plot.landmark()) && "patriciate".equals(plot.ward());
   }

   /** A template within this share of the biggest that fits a site is one of the biggest (place, 1k.36). */
   static final double BIG_FIT = 0.85;

   /** Blocks of room round a template in the lot cut for it (Landmarks' rooms): a block each side. */
   public static final double SPARE = 2.0;

   /**
    * The rooms (blocks: across the front, back from it) a kind's lot is cut for (0y.4, the user's pick of 2026-11-02,
    * "Template first", "Biggest that fits"): each of its forms' (its templates in every climate, the biggest of them) and
    * SPARE, the biggest first; none where it has no template.
    */
   public static double[][] rooms(String kind) {
      java.util.Map<String, double[]> forms = new java.util.TreeMap<>();
      for (Entry e : ALL) {
         if (!e.kind.equals(kind) || e.id.contains(RICH_FORM)) {
            continue;
         }

         String form = e.id.replaceAll("_(cold|hot|normal)$", "");
         double across = e.front % 2 == 0 ? e.sx : e.sz;
         double deep = e.front % 2 == 0 ? e.sz : e.sx;
         double[] had = forms.get(form);
         forms.put(form, had == null ? new double[]{across, deep} : new double[]{Math.max(had[0], across), Math.max(had[1], deep)});
      }

      return forms.values().stream().map(r -> new double[]{r[0] + SPARE, r[1] + SPARE}).sorted((x, y) -> Double.compare(y[0] * y[1], x[0] * x[1]))
         .toArray(double[][]::new);
   }

   /** Whether a landmark kind is built from a template. */
   static boolean has(String kind) {
      return kind != null && ALL.stream().anyMatch(e -> e.kind.equals(kind));
   }

   /**
    * Each of a kind's forms (as rooms reads them) once: its template in this climate, else its temperate one, else any;
    * the biggest first.
    */
   static List<Entry> forms(String kind, Style.Climate climate) {
      return forms(kind, climate, false);
   }

   /** forms(), of the rich copies (RICH_FORM) where `rich` and the kind has them, else of the plain ones. */
   static List<Entry> forms(String kind, Style.Climate climate, boolean rich) {
      if (rich && ALL.stream().noneMatch(e -> e.kind.equals(kind) && e.id.contains(RICH_FORM))) {
         rich = false;
      }

      java.util.Map<String, Entry> byForm = new java.util.TreeMap<>();
      for (Entry e : ALL) {
         if (!e.kind.equals(kind) || e.id.contains(RICH_FORM) != rich) {
            continue;
         }

         String form = e.id.replaceAll("_(cold|hot|normal)$", "");
         Entry had = byForm.get(form);
         int rank = e.climate == climate ? 0 : e.climate == Style.Climate.TEMPERATE ? 1 : 2;
         int hadRank = had == null ? 3 : had.climate == climate ? 0 : had.climate == Style.Climate.TEMPERATE ? 1 : 2;
         if (rank < hadRank) {
            byForm.put(form, e);
         }
      }

      List<Entry> list = new ArrayList<>(byForm.values());
      list.sort((a, b) -> Integer.compare(b.sx * b.sz, a.sx * a.sz));
      return list;
   }

   /** The templates of a kind in a climate (the temperate ones where it has none), the biggest first. */
   static List<Entry> of(String kind, Style.Climate climate) {
      return of(kind, climate, false);
   }

   /** of(), of the rich copies (RICH_FORM) where `rich` and the kind has them, else of the plain ones. */
   static List<Entry> of(String kind, Style.Climate climate, boolean rich) {
      boolean r = rich && ALL.stream().anyMatch(e -> e.kind.equals(kind) && e.id.contains(RICH_FORM));
      List<Entry> list = new ArrayList<>(ALL.stream().filter(e -> e.kind.equals(kind) && e.climate == climate && e.id.contains(RICH_FORM) == r).toList());
      if (list.isEmpty()) {
         list.addAll(ALL.stream().filter(e -> e.kind.equals(kind) && e.climate == Style.Climate.TEMPERATE && e.id.contains(RICH_FORM) == r).toList());
      }
      list.sort((a, b) -> Integer.compare(b.sx * b.sz, a.sx * a.sz));
      return list;
   }

   /**
    * The template of plot `id`'s kind that fits one of its street sites (LandmarkSite.findAll: level ground of its own with
    * a way to the street), turned so its way in faces that street, its front on the site's street side and its middle on
    * the site's; a plot's own pick among those that fit (by its place). Null when none fits.
    */
   static Placed place(CityPlan.Plot plot, int base, Houses.Around around, Style.Climate climate) {
      // (One cut for its template, Landmarks.TEMPLATE_FIRST: its square is cut for one of the kind's forms in any
      // climate (rooms), so each form is tried, in this climate where it has one, else its temperate one; a city's
      // tavern square cut for a form with no cold template stood empty in a cold city, 2026-11-02.)
      // (A small work in a rich ward its rich copy, 1a.18.)
      boolean rich = Houses.RICH.contains(plot.ward());
      List<Entry> kinds = com.settlements2.core.city.fabric.Landmarks.TEMPLATE_FIRST.contains(plot.landmark()) ? forms(plot.landmark(), climate, rich)
         : of(plot.landmark(), climate, rich);
      if (kinds.isEmpty()) {
         return null;
      }
      for (LandmarkSite site : LandmarkSite.findAll(plot, base, around, climate == Style.Climate.HOT)) {
         List<Entry> fit = kinds.stream().filter(e -> e.sx <= site.width && e.sz <= site.depth).toList();
         if (fit.isEmpty()) {
            continue;
         }
         double[] box = Shapes.box(plot.footprint());
         // (Of the others one of the biggest that fit (within BIG_FIT of the biggest), not any: the 39th list's 1k.36, "alot of
         // wasted areas around this landmarks", and the user's "check if u are giving them more space than they actualy need";
         // a smaller template in a square cut for a bigger form left about a third of it bare.)
         double most = fit.stream().mapToDouble(f -> f.sx * (double)f.sz).max().orElse(0.0);
         List<Entry> big = fit.stream().filter(f -> f.sx * (double)f.sz >= most * BIG_FIT).toList();
         // (A stable the biggest that fits: a town's site is cut for the town stable, a village's for its own; a mine
         // entrance too, the communal one where its room was found for it.)
         // (A mage tower too: its square is cut for the form the town's size takes; a library and a farmstead the same; and
         // a windmill, its lot cut for its form's template since 1g.15, Countryside.MILL.)
         Entry e = plot.landmark().equals("stable") || plot.landmark().equals("mine_entrance") || plot.landmark().equals("mage_tower")
            || plot.landmark().equals("windmill")
            || plot.landmark().equals("librarian") || plot.landmark().equals("farmer") || plot.landmark().equals("shepherd")
            || com.settlements2.core.city.fabric.Landmarks.WATER_ROOM.containsKey(plot.landmark())
            || com.settlements2.core.city.fabric.Landmarks.BIG_TRADES.contains(plot.landmark())
            || com.settlements2.core.city.fabric.Landmarks.TEMPLATE_FIRST.contains(plot.landmark()) ? fit.get(0) : big.get(Math.floorMod((int)Math.floor(box[0]) * 31 + (int)Math.floor(box[1]) * 17, big.size()));
         // The template's own frame (u across its front, v back from it) laid on the site's: its front row on the site's
         // street side (v 0), its middle on the site's middle.
         int u0 = (site.width - e.sx) / 2;
         int turns = Math.floorMod(site.facing - e.front, 4);
         int ax = site.x(u0, 0), az = site.z(u0, 0), bx = site.x(u0 + e.sx - 1, e.sz - 1), bz = site.z(u0 + e.sx - 1, e.sz - 1);
         int x = Math.min(ax, bx), z = Math.min(az, bz);
         int w = Math.abs(bx - ax) + 1, d = Math.abs(bz - az) + 1;
         int mid = u0 + e.sx / 2;
         int[] door = {site.x(mid, 0), site.z(mid, 0)};
         int[] out = {site.x(mid, -site.streetDistance), site.z(mid, -site.streetDistance)};
         return new Placed(e, x, base - e.ground, z, turns, w, d, door, out);
      }
      return null;
   }
}
