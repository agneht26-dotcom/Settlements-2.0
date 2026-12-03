/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The planner core must never use Minecraft or NeoForge: it is planned, tested and previewed without them (PLAN §2). */
class CoreIsMinecraftFreeTest {
   @Test
   void noMinecraftImports() throws IOException {
      List<String> offenders = new ArrayList<>();
      try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
         for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
            String text = Files.readString(file);
            if (text.contains("net.minecraft") || text.contains("net.neoforged") || text.contains("com.mojang")) {
               offenders.add(file.toString());
            }
         }
      }

      assertTrue(offenders.isEmpty(), "Minecraft code in core: " + offenders);
   }
}
