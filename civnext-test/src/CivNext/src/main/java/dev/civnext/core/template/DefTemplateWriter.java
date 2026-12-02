package dev.civnext.core.template;

import java.io.IOException;
import java.io.Writer;

public final class DefTemplateWriter {
   private DefTemplateWriter() {
   }

   public static void write(Template t, Writer out) throws IOException {
      out.write(t.sizeX() + ";" + t.sizeY() + ";" + t.sizeZ() + "\n");
      StringBuilder sb = new StringBuilder(64);

      for (TemplateBlock b : t.blocks()) {
         sb.setLength(0);
         sb.append(b.x()).append(':').append(b.y()).append(':').append(b.z()).append(',');
         String spec = b.spec();
         if (spec.startsWith("legacy:")) {
            spec = spec.substring(7);
         }

         sb.append(spec);
         if (b.signLines() != null) {
            for (int i = 0; i < 4; i++) {
               String l = i < b.signLines().length && b.signLines()[i] != null ? b.signLines()[i] : "";
               sb.append(',').append(l.replace(',', ' ').replace('\n', ' '));
            }
         }

         sb.append('\n');
         out.write(sb.toString());
      }
   }
}
