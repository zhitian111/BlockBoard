package board;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;

/** Per-instance bindings, including the original flat properties format. */
final class BindingStore {
  final Properties values = new Properties();
  private final Path file;

  BindingStore(Path instanceFile, Path home) throws IOException {
    Path dir = instanceFile.toAbsolutePath().getParent();
    Files.createDirectories(dir);
    if (canProtect(dir)) {
      file = instanceFile;
    } else {
      // Portable instances on filesystems without file permissions, e.g. FAT.
      String identity = dir.toRealPath().toUri().toASCIIString();
      String name = UUID.nameUUIDFromBytes(identity.getBytes("UTF-8")) + ".properties";
      file = home.resolve(".blockboard").resolve(name);
    }
    Path source = Files.exists(file) ? file : instanceFile;
    if (Files.exists(source)) {
      try (InputStream in = Files.newInputStream(source)) {
        values.load(in);
      }
      migrateServerKeys();
    }
  }

  private static boolean canProtect(Path dir) throws IOException {
    FileStore store = Files.getFileStore(dir);
    return store.supportsFileAttributeView(PosixFileAttributeView.class)
        || store.supportsFileAttributeView(AclFileAttributeView.class);
  }

  static String normalize(String world) {
    if (!world.startsWith("server:"))
      return world;
    String host = world.substring(7).trim().toLowerCase(Locale.ROOT);
    // Do not interpret the final segment of an unbracketed IPv6 address as a port.
    if (host.endsWith(":25565")
        && (host.indexOf(':') == host.lastIndexOf(':') || host.endsWith("]:25565")))
      host = host.substring(0, host.length() - 6);
    return "server:" + host;
  }

  private void migrateServerKeys() {
    for (String key : values.stringPropertyNames()) {
      if (!key.startsWith("server:") || !key.endsWith("url"))
        continue;
      String old = key.substring(0, key.length() - 3);
      String canonical = normalize(old);
      if (canonical.equals(old))
        continue;
      // Never combine a token from one entry with an unrelated endpoint.
      boolean move = !values.containsKey(canonical + "url");
      for (String suffix : new String[] {"url", "pin", "token", "view", "chat"}) {
        Object value = values.remove(old + suffix);
        if (move && value != null)
          values.put(canonical + suffix, value);
      }
    }
  }

  Api restore(String world) {
    String key = normalize(world);
    String url = values.getProperty(key + "url");
    if (url == null)
      return null;
    Api api = new Api(url, values.getProperty(key + "pin", ""));
    api.token = values.getProperty(key + "token", "");
    return api;
  }

  void save(String world, Api api) throws IOException {
    String key = normalize(world);
    if (key.isEmpty() || key.equals("server:"))
      throw new IOException("Missing world");
    for (String suffix : new String[] {"url", "pin", "token"}) values.remove(key + suffix);
    if (api != null) {
      values.setProperty(key + "url", api.link());
      values.setProperty(key + "pin", api.pin);
      if (!api.token.isEmpty())
        values.setProperty(key + "token", api.token);
    }
    Path dir = file.toAbsolutePath().getParent();
    Files.createDirectories(dir);
    Path tmp = Files.createTempFile(dir, "blockboard-", ".tmp");
    try {
      protect(tmp);
      try (OutputStream out = Files.newOutputStream(tmp)) {
        values.store(out, "BlockBoard - private");
      }
      try {
        Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException ex) {
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  private static void protect(Path path) throws IOException {
    if (Files.getFileStore(path).supportsFileAttributeView(PosixFileAttributeView.class)) {
      Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
      return;
    }
    AclFileAttributeView acl = Files.getFileAttributeView(path, AclFileAttributeView.class);
    if (acl == null)
      throw new IOException("Private storage unavailable");
    // On NTFS limit the new file before writing any credential bytes.
    AclEntry allowOwner = AclEntry.newBuilder()
                              .setType(AclEntryType.ALLOW)
                              .setPrincipal(acl.getOwner())
                              .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                              .build();
    acl.setAcl(Collections.singletonList(allowOwner));
  }
}
