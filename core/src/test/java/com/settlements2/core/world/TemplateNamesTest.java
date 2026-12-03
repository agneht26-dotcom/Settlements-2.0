/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

/**
 * Every template's block names are ids the game can read (the batch of 2026-11-20: 1m.16's careening yard had
 * "minecraft:minecraft:spruce_planks" under its goods, so the game could not load it and no cove had its yard).
 */
class TemplateNamesTest {
   private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");
   private static final byte[] NAME = {8, 0, 4, 'N', 'a', 'm', 'e'};

   @Test
   void everyBlockNameIsAnId() throws IOException {
      List<String> bad = new ArrayList<>();
      int read = 0;
      try (Stream<Path> files = Files.walk(Path.of("..", "neoforge", "src", "main", "resources", "data"))) {
         for (Path p : (Iterable<Path>)files.filter(f -> f.toString().endsWith(".nbt"))::iterator) {
            byte[] b;
            try (GZIPInputStream in = new GZIPInputStream(Files.newInputStream(p))) {
               b = in.readAllBytes();
            }

            read++;
            for (int i = 0; i + NAME.length + 2 <= b.length; i++) {
               if (!at(b, i)) {
                  continue;
               }

               int n = (b[i + 7] & 0xff) << 8 | b[i + 8] & 0xff;
               String name = new String(b, i + 9, Math.min(n, b.length - i - 9), StandardCharsets.UTF_8);
               if (!ID.matcher(name).matches()) {
                  bad.add(p.getFileName() + ": " + name);
               }

               i += 8 + n;
            }
         }
      }

      System.out.println("template names: " + read + " templates, " + bad.size() + " bad names " + bad);
      assertTrue(read > 100, "the templates were found: " + read);
      assertTrue(bad.isEmpty(), "block names the game cannot read: " + bad);
   }

   private static boolean at(byte[] b, int i) {
      for (int k = 0; k < NAME.length; k++) {
         if (b[i + k] != NAME[k]) {
            return false;
         }
      }

      return true;
   }
}
