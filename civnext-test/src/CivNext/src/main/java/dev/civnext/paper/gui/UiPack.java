package dev.civnext.paper.gui;

import dev.civnext.paper.CivContext;
import dev.civnext.paper.map.Png;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public final class UiPack implements Listener {
   public static final String PATH = "/civnext-ui.zip";
   static final String SHADER_150 = "civnext_hud_1_21_6";
   static final String SHADER_330 = "civnext_hud_1_21_9";
   /** Minecraft 26.2 (формат ресурспаков 88): шейдер текста — core/text.vsh. */
   static final String SHADER_26 = "civnext_hud_26_2";
   private final CivContext ctx;
   private byte[] zip;
   private byte[] sha1;

   public UiPack(CivContext ctx) {
      this.ctx = ctx;
   }

   public byte[] zip() {
      this.build();
      return this.zip;
   }

   public byte[] sha1() {
      this.build();
      return this.sha1;
   }

   private synchronized void build() {
      if (this.zip == null) {
         try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();

            try (ZipOutputStream z = new ZipOutputStream(bos)) {
               z.setLevel(9);
               put(
                  z,
                  "pack.mcmeta",
                  ("{\"pack\":{\"description\":\"CivNext: тёмные окна и HUD\",\"pack_format\":34,\"supported_formats\":{\"min_inclusive\":34,\"max_inclusive\":99},\"min_format\":34,\"max_format\":99},"
                        + "\"overlays\":{\"entries\":["
                        + "{\"formats\":[63,64],\"min_format\":63,\"max_format\":64,\"directory\":\"" + SHADER_150 + "\"},"
                        + "{\"formats\":[65,75],\"min_format\":65,\"max_format\":75,\"directory\":\"" + SHADER_330 + "\"},"
                        + "{\"formats\":[88,88],\"min_format\":88,\"max_format\":88,\"directory\":\"" + SHADER_26 + "\"}]}}")
                     .getBytes(StandardCharsets.UTF_8)
               );
               // кнопки и поля — полупрозрачные скруглённые плашки как в HUD; наведение — золотая обводка
               String base = "assets/minecraft/textures/gui/sprites/widget/";
               pill(z, base + "button", 200, 20, 0xB4101010, 0x1CFFFFFF);
               pill(z, base + "button_highlighted", 200, 20, 0xDC202020, 0xE6F2C14E);
               pill(z, base + "button_disabled", 200, 20, 0x5A101010, 0);
               pill(z, base + "slider", 200, 20, 0xB4101010, 0x1CFFFFFF);
               pill(z, base + "slider_highlighted", 200, 20, 0xDC202020, 0xE6F2C14E);
               pill(z, base + "slider_handle", 8, 20, 0xC8E8EAED, 0);
               pill(z, base + "slider_handle_highlighted", 8, 20, 0xF0F2C14E, 0);
               pill(z, base + "text_field", 200, 20, 0xC80C0C0C, 0x30FFFFFF);
               pill(z, base + "text_field_highlighted", 200, 20, 0xDC0C0C0C, 0xE6F2C14E);               HudGlyphs.addTo(z, SHADER_150, SHADER_330, SHADER_26);
               // окно древа технологий занимает и место инвентаря игрока (HoverTap подменяет его предметы) — подпись
               // «Инвентарь» над ним не нужна (пустая строка во всех окнах-контейнерах)
               for (String lang : new String[]{"ru_ru", "en_us", "en_gb", "uk_ua", "be_by", "kk_kz"}) {
                  put(z, "assets/minecraft/lang/" + lang + ".json", "{\"container.inventory\":\"\"}".getBytes(StandardCharsets.UTF_8));
               }
            }

            this.zip = bos.toByteArray();
            this.sha1 = MessageDigest.getInstance("SHA-1").digest(this.zip);
         } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
         }
      }
   }

   private static void put(ZipOutputStream z, String name, byte[] data) throws IOException {
      ZipEntry e = new ZipEntry(name);
      e.setTime(0L);
      z.putNextEntry(e);
      z.write(data);
      z.closeEntry();
   }

   /** Скруглённый прямоугольник (радиус 3, сглаженный) с необязательной обводкой 1 px; тянется как nine_slice. */
   private static void pill(ZipOutputStream z, String path, int w, int h, int fill, int line) throws IOException {
      int[] px = new int[w * h];
      double r = 3.0;

      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            double cx = Math.max(r - 0.5 - x, Math.max(0.0, x - (w - r - 0.5)));
            double cy = Math.max(r - 0.5 - y, Math.max(0.0, y - (h - r - 0.5)));
            double d = cx > 0.0 && cy > 0.0 ? Math.sqrt(cx * cx + cy * cy) : Math.max(cx, cy);
            double outer = Math.max(0.0, Math.min(1.0, r + 0.5 - d));
            if (cx <= 0.0 || cy <= 0.0) {
               outer = 1.0;
            }

            if (outer > 0.0) {
               boolean edge = x == 0 || y == 0 || x == w - 1 || y == h - 1 || cx > 0.0 && cy > 0.0 && d > r - 1.2;
               int c = line != 0 && edge ? line : fill;
               int a = (int)Math.round((c >>> 24) * outer);
               px[y * w + x] = a << 24 | c & 0xFFFFFF;
            }
         }
      }

      put(z, path + ".png", Png.encode(px, w, h));
      int border = Math.min(4, Math.min(w, h) / 2 - 1);
      put(
         z,
         path + ".png.mcmeta",
         ("{\"gui\":{\"scaling\":{\"type\":\"nine_slice\",\"width\":" + w + ",\"height\":" + h + ",\"border\":" + border + "}}}")
            .getBytes(StandardCharsets.UTF_8)
      );
   }
   public String url() {
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      String custom = cfg.getString("ui.pack.url", "");
      if (custom != null && !custom.isBlank()) {
         return custom;
      } else {
         return !this.ctx.webmap.running()
            ? null
            : "http://" + cfg.getString("webmap.public-host", "localhost") + ":" + this.ctx.webmap.port() + "/civnext-ui.zip";
      }
   }

   public void offer(Player p) {
      String url = this.url();
      if (url != null) {
         p.setResourcePack(
            url, this.sha1(), Component.text("Ресурспак CivNext: плашки HUD и окна в их стиле (без него — таблица справа и обычные окна)"), this.ctx.plugin.getConfig().getBoolean("ui.pack.force", false)
         );
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      if (this.ctx.plugin.getConfig().getBoolean("ui.pack.enabled", true)) {
         Bukkit.getScheduler().runTaskLater(this.ctx.plugin, () -> {
            if (e.getPlayer().isOnline()) {
               this.offer(e.getPlayer());
            }
         }, 60L);
      }
   }
}
