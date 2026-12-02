package dev.civnext.core.template;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

public final class DefTemplateParser {
   private DefTemplateParser() {
   }

   public static Template parse(String id, Reader source) throws IOException {
      BufferedReader in = source instanceof BufferedReader br ? br : new BufferedReader(source);
      String header = in.readLine();
      if (header == null) {
         throw new IOException(id + ": empty template");
      }

      header = stripBom(header).trim();
      String[] dims = header.split(";");
      if (dims.length < 3) {
         throw new IOException(id + ": bad header '" + header + "'");
      }

      int sx = Integer.parseInt(dims[0].trim());
      int sy = Integer.parseInt(dims[1].trim());
      int sz = Integer.parseInt(dims[2].trim());
      List<TemplateBlock> blocks = new ArrayList<>();
      int lineNo = 1;

      String line;
      while ((line = in.readLine()) != null) {
         lineNo++;
         if (!line.isBlank()) {
            try {
               blocks.add(parseLine(line));
            } catch (RuntimeException e) {
               throw new IOException(id + ": line " + lineNo + " '" + line + "': " + e.getMessage(), e);
            }
         }
      }

      return new Template(id, sx, sy, sz, blocks);
   }

   static TemplateBlock parseLine(String line) {
      int c1 = line.indexOf(44);
      if (c1 < 0) {
         throw new IllegalArgumentException("expected 'x:y:z,id:data'");
      }

      String[] xyz = line.substring(0, c1).split(":");
      if (xyz.length != 3) {
         throw new IllegalArgumentException("bad coords");
      }

      int x = Integer.parseInt(xyz[0].trim());
      int y = Integer.parseInt(xyz[1].trim());
      int z = Integer.parseInt(xyz[2].trim());
      String rest = line.substring(c1 + 1);
      String spec;
      String tail;
      if (rest.startsWith("minecraft:")) {
         int br = rest.indexOf(91);
         int comma = rest.indexOf(44);
         int end;
         if (br >= 0 && (comma < 0 || br < comma)) {
            end = rest.indexOf(93, br);
            if (end < 0) {
               throw new IllegalArgumentException("unclosed [");
            }

            end++;
         } else {
            end = comma < 0 ? rest.length() : comma;
         }

         spec = rest.substring(0, end);
         tail = end < rest.length() && rest.charAt(end) == ',' ? rest.substring(end + 1) : null;
      } else {
         int comma = rest.indexOf(44);
         String idData = comma < 0 ? rest : rest.substring(0, comma);
         String[] p = idData.split(":");
         int id = Integer.parseInt(p[0].trim());
         int data = p.length > 1 ? Integer.parseInt(p[1].trim()) : 0;
         spec = "legacy:" + id + ":" + data;
         tail = comma < 0 ? null : rest.substring(comma + 1);
      }

      String[] sign = null;
      String marker = null;
      if (tail != null) {
         String[] parts = tail.split(",", -1);
         sign = new String[4];

         for (int i = 0; i < 4; i++) {
            sign[i] = i < parts.length ? parts[i] : "";
         }

         if (sign[0].startsWith("/")) {
            marker = sign[0].substring(1).trim().toLowerCase();
         }
      }

      return new TemplateBlock(x, y, z, spec, sign, marker);
   }

   private static String stripBom(String s) {
      return !s.isEmpty() && s.charAt(0) == '\ufeff' ? s.substring(1) : s;
   }
}
