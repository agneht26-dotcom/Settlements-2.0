/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.archetype;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The archetype recipes shipped with the mod (data packs add more in game, M4). */
public final class Recipes {
   /** The first 8 archetypes (PLAN §6.1, decided). */
   public static final List<String> BUILT_IN = List.of(
      "concentric", "castle_and_market", "river_split", "river_bend", "harbour", "acropolis", "bastide", "high_street");

   private Recipes() {
   }

   public static List<Recipe> builtIn() {
      List<Recipe> out = new ArrayList<>();
      for (String name : BUILT_IN) {
         out.add(load(name));
      }

      return out;
   }

   public static Recipe load(String name) {
      String path = "/data/settlements2/archetype/" + name + ".json";
      try (InputStream in = Recipes.class.getResourceAsStream(path)) {
         if (in == null) {
            throw new IllegalArgumentException("No recipe " + path);
         }

         return Recipe.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
      } catch (IOException e) {
         throw new UncheckedIOException(e);
      }
   }
}
