package dev.civnext.paper.world;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Схематик MCEdit/WorldEdit старого формата (.schematic, Materials=Alpha): числовые id блоков 1.12 и data-нибблы.
 * Свой мини-читатель NBT, чтобы не зависеть от WorldEdit; id переводятся в блоки через {@link LegacyBlockMapper}.
 * Индекс блока: (y × длина + z) × ширина + x; координаты блок-сущностей — относительно угла схемы.
 */
public record LegacySchematic(int width, int height, int length, byte[] blocks, byte[] add, byte[] data, List<Map<String, Object>> tiles) {
   public static LegacySchematic read(File f) throws IOException {
      try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(f)), 1 << 16))) {
         if (in.readByte() != 10) {
            throw new IOException(f.getName() + ": это не NBT-схематик");
         }

         in.readUTF();
         @SuppressWarnings("unchecked")
         Map<String, Object> root = (Map<String, Object>)payload(in, 10);
         if (!"Alpha".equals(root.get("Materials")) || !(root.get("Blocks") instanceof byte[] b) || !(root.get("Data") instanceof byte[] d)) {
            throw new IOException(f.getName() + ": нужен старый формат .schematic (Materials=Alpha, Blocks/Data)");
         }

         int w = ((Number)root.get("Width")).intValue();
         int h = ((Number)root.get("Height")).intValue();
         int l = ((Number)root.get("Length")).intValue();
         if ((long)w * h * l != b.length) {
            throw new IOException(f.getName() + ": размер " + w + "×" + h + "×" + l + " не совпадает с числом блоков " + b.length);
         }

         List<Map<String, Object>> tiles = new ArrayList<>();
         if (root.get("TileEntities") instanceof List<?> list) {
            for (Object o : list) {
               if (o instanceof Map<?, ?> m) {
                  @SuppressWarnings("unchecked")
                  Map<String, Object> mm = (Map<String, Object>)m;
                  tiles.add(mm);
               }
            }
         }

         return new LegacySchematic(w, h, l, b, root.get("AddBlocks") instanceof byte[] a ? a : null, d, tiles);
      }
   }

   public int index(int x, int y, int z) {
      return (y * this.length + z) * this.width + x;
   }

   /** Числовой id блока (с учётом AddBlocks для id &gt; 255); снаружи схемы — -1. */
   public int id(int x, int y, int z) {
      if (x < 0 || y < 0 || z < 0 || x >= this.width || y >= this.height || z >= this.length) {
         return -1;
      }

      int i = this.index(x, y, z);
      int id = this.blocks[i] & 0xFF;
      if (this.add != null && (i >> 1) < this.add.length) {
         int nib = (i & 1) == 0 ? this.add[i >> 1] & 0x0F : (this.add[i >> 1] & 0xF0) >> 4;
         id |= nib << 8;
      }

      return id;
   }

   public int data(int x, int y, int z) {
      return this.data[this.index(x, y, z)] & 0x0F;
   }

   private static Object payload(DataInputStream in, int type) throws IOException {
      switch (type) {
         case 1:
            return in.readByte();
         case 2:
            return in.readShort();
         case 3:
            return in.readInt();
         case 4:
            return in.readLong();
         case 5:
            return in.readFloat();
         case 6:
            return in.readDouble();
         case 7: {
            byte[] b = new byte[in.readInt()];
            in.readFully(b);
            return b;
         }
         case 8:
            return in.readUTF();
         case 9: {
            int et = in.readByte();
            int n = in.readInt();
            List<Object> l = new ArrayList<>(Math.max(0, n));
            for (int i = 0; i < n; i++) {
               l.add(payload(in, et));
            }

            return l;
         }
         case 10: {
            Map<String, Object> m = new LinkedHashMap<>();
            while (true) {
               int t = in.readByte();
               if (t == 0) {
                  return m;
               }

               String name = in.readUTF();
               m.put(name, payload(in, t));
            }
         }
         case 11: {
            int[] a = new int[in.readInt()];
            for (int i = 0; i < a.length; i++) {
               a[i] = in.readInt();
            }

            return a;
         }
         case 12: {
            long[] a = new long[in.readInt()];
            for (int i = 0; i < a.length; i++) {
               a[i] = in.readLong();
            }

            return a;
         }
         default:
            throw new IOException("неизвестный тег NBT " + type);
      }
   }
}
