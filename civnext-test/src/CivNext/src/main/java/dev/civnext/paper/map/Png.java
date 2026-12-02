package dev.civnext.paper.map;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;

/** PNG без AWT-зависимостей при записи (быстро и потокобезопасно) и чтение через ImageIO. */
public final class Png {
   private Png() {
   }

   /** Кодирует ARGB-пиксели (0xAARRGGBB) в PNG RGBA. */
   public static byte[] encode(int[] argb, int w, int h) {
      try {
         ByteArrayOutputStream out = new ByteArrayOutputStream();
         out.write(new byte[]{-119, 80, 78, 71, 13, 10, 26, 10});
         ByteArrayOutputStream ihdr = new ByteArrayOutputStream();
         DataOutputStream d = new DataOutputStream(ihdr);
         d.writeInt(w);
         d.writeInt(h);
         d.write(new byte[]{8, 6, 0, 0, 0});
         chunk(out, "IHDR", ihdr.toByteArray());
         byte[] raw = new byte[h * (1 + w * 4)];
         int o = 0;

         for (int y = 0; y < h; y++) {
            raw[o++] = 0;

            for (int x = 0; x < w; x++) {
               int v = argb[y * w + x];
               raw[o++] = (byte)(v >> 16);
               raw[o++] = (byte)(v >> 8);
               raw[o++] = (byte)v;
               raw[o++] = (byte)(v >>> 24);
            }
         }

         Deflater def = new Deflater(6);
         def.setInput(raw);
         def.finish();
         ByteArrayOutputStream z = new ByteArrayOutputStream();
         byte[] buf = new byte[8192];

         while (!def.finished()) {
            z.write(buf, 0, def.deflate(buf));
         }

         def.end();
         chunk(out, "IDAT", z.toByteArray());
         chunk(out, "IEND", new byte[0]);
         return out.toByteArray();
      } catch (IOException e) {
         throw new IllegalStateException(e);
      }
   }

   /** Декодирует PNG в ARGB нужного размера; null — если файл битый или другого размера. */
   public static int[] decode(byte[] png, int w, int h) {
      try {
         BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
         if (img == null || img.getWidth() != w || img.getHeight() != h) {
            return null;
         }

         return img.getRGB(0, 0, w, h, null, 0, w);
      } catch (IOException | RuntimeException e) {
         return null;
      }
   }

   private static void chunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
      DataOutputStream d = new DataOutputStream(out);
      d.writeInt(data.length);
      byte[] t = type.getBytes(StandardCharsets.US_ASCII);
      d.write(t);
      d.write(data);
      CRC32 crc = new CRC32();
      crc.update(t);
      crc.update(data);
      d.writeInt((int)crc.getValue());
   }
}
