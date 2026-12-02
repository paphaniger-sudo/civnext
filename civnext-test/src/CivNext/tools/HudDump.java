package dev.civnext.paper.gui;

import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipOutputStream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;

/** Offline check: writes the generated HUD part of the resource pack and a sample bossbar title. */
public final class HudDump {
   public static void main(String[] args) throws Exception {
      Path out = Path.of(args[0]);
      Files.createDirectories(out);
      try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out.resolve("hud-pack.zip").toFile()))) {
         HudGlyphs.addTo(z, UiPack.SHADER_150, UiPack.SHADER_330);
      }

      Files.write(out.resolve("full-pack.zip"), new UiPack(null).zip());
      List<Component> parts = new ArrayList<>();
      int[] TEXT = {15264493};
      int muted = 10133670;
      parts.add(HudGlyphs.line(0, 0).icon("coin").gap(3).text("12 345", TEXT[0]).build());
      parts.add(HudGlyphs.line(0, 1).icon("town").gap(3).text("Новгород", TEXT[0]).gap(6).icon("star").gap(2).text("3", TEXT[0]).gap(6).icon("users").gap(2).text("12", TEXT[0]).build());
      parts.add(HudGlyphs.line(0, 2).icon("hammer").gap(2).text("120", TEXT[0]).text("/ч", muted).gap(6).icon("flask").gap(2).text("45", TEXT[0]).text("/ч", muted).gap(6).icon("culture").gap(2).text("30", TEXT[0]).text("/ч", muted).build());
      parts.add(HudGlyphs.line(0, 3).icon("smile").gap(2).text("82%", TEXT[0]).gap(6).icon("treasury").gap(2).text("48.2k", TEXT[0]).build());
      parts.add(HudGlyphs.line(0, 4).icon("build").gap(3).text("Амбар", TEXT[0]).gap(5).bar(0.45, 36, 15242586).gap(4).text("45%", muted).build());
      parts.add(HudGlyphs.line(0, 5).icon("quests").gap(3).text("Постройте библиотеку в городе", muted).build());
      parts.add(HudGlyphs.line(1, 0).icon("civ").gap(3).text("Русь", TEXT[0]).gap(5).text("Монархия", muted).build());
      parts.add(HudGlyphs.line(1, 1).icon("treasury").gap(2).text("1.2M", TEXT[0]).gap(6).icon("city").gap(2).text("4", TEXT[0]).build());
      parts.add(HudGlyphs.line(1, 2).icon("flask").gap(3).text("Письменность", TEXT[0]).gap(5).bar(0.7, 36, 7328767).gap(4).text("70%", muted).build());
      Component title = Component.empty().children(parts);
      Files.writeString(out.resolve("hud-title.json"), GsonComponentSerializer.gson().serialize(title), StandardCharsets.UTF_8);
      System.out.println("ok " + out);
   }
}
