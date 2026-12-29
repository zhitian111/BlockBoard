import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;

// Produce a local, compile-only view of the user's jars. No game code in the release.
public class CompileApi extends Remapper {
  final Map<String, String> classes = new HashMap<>(), methods = new HashMap<>(),
                            fields = new HashMap<>();
  public String map(String name) {
    return classes.getOrDefault(name, name);
  }
  public String mapFieldName(String owner, String name, String desc) {
    return fields.getOrDefault(owner + "/" + name, name);
  }
  public String mapMethodName(String owner, String name, String desc) {
    return methods.getOrDefault(owner + "/" + name + desc, name);
  }
  public static void main(String[] args) throws Exception {
    CompileApi api = new CompileApi();
    for (String line : Files.readAllLines(Paths.get("build/joined.srg"))) {
      String[] x = line.split(" ");
      if (x[0].equals("CL:"))
        api.classes.put(x[1], x[2]);
      if (x[0].equals("MD:"))
        api.methods.put(x[1] + x[2], x[3].substring(x[3].lastIndexOf('/') + 1));
      if (x[0].equals("FD:"))
        api.fields.put(x[1], x[2].substring(x[2].lastIndexOf('/') + 1));
    }
    Set<String> seen = new HashSet<>();
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream("build/api.jar"))) {
      for (String file : args) try (ZipFile jar = new ZipFile(file)) {
          for (ZipEntry e : Collections.list(jar.entries())) {
            if (!e.getName().endsWith(".class"))
              continue;
            ClassReader r = new ClassReader(jar.getInputStream(e));
            String name = api.map(r.getClassName()) + ".class";
            if (!seen.add(name))
              continue;
            ClassWriter w = new ClassWriter(0);
            r.accept(new ClassRemapper(w, api),
                ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            out.putNextEntry(new ZipEntry(name));
            out.write(w.toByteArray());
            out.closeEntry();
          }
        }
    }
  }
}
