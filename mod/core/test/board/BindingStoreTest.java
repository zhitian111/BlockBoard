package board;

import java.net.URI;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.Collections;
import java.util.Properties;

public final class BindingStoreTest {
  private static void check(boolean value, String reason) {
    if (!value)
      throw new AssertionError(reason);
  }

  private static void restart(Path file, Path home) throws Exception {
    String server = "server:mc.example.org:25585";
    Api api =
        new Api("https://board.example.org/w/team", String.join("", Collections.nCopies(64, "1")));
    api.token = "fixture";
    BindingStore first = new BindingStore(file, home);
    first.save(server, api);
    BindingStore second = new BindingStore(file, home);
    Api restored = second.restore(server);
    check(restored != null && api.link().equals(restored.link()), "lost workspace");
    check(api.pin.equals(restored.pin), "lost certificate pin");
    check(api.token.equals(restored.token), "restart requires another login");
    check(second.restore("server:mc.example.org:25586") == null, "leaked between ports");
    check(second.restore("local:mc.example.org:25585") == null, "leaked into singleplayer");
    second.save("local:新世界", api);
    second.save(server, new Api(restored.link(), restored.pin));
    BindingStore loggedOut = new BindingStore(file, home);
    check(loggedOut.restore(server).token.isEmpty(), "logout retained authorization");
    loggedOut.save(server, null);
    BindingStore unbound = new BindingStore(file, home);
    check(unbound.restore(server) == null, "unbind restored a stale link");
    check(api.token.equals(unbound.restore("local:新世界").token), "lost other world");
    if (file.getFileSystem().supportedFileAttributeViews().contains("posix"))
      check(
          Files.getPosixFilePermissions(file).equals(PosixFilePermissions.fromString("rw-------")),
          "permissions");
  }

  public static void main(String[] args) throws Exception {
    Path tmp = Paths.get(args[0]);
    Path game = tmp.resolve("实例/config/blockboard.properties");
    if (args.length == 2) {
      Api resumed = new BindingStore(game, tmp).restore("server:mc.example.org");
      check(resumed != null && "fixture".equals(resumed.token), "fresh JVM requires login");
      System.out.println("PASS fresh JVM on " + System.getProperty("os.name"));
      return;
    }
    // Model 0.1.0 on Windows: it persisted the URL but omitted the device token.
    Files.createDirectories(game.getParent());
    Properties legacy = new Properties();
    legacy.setProperty("server:mc.example.orgurl", "https://board.example.org/w/team");
    try (java.io.OutputStream out = Files.newOutputStream(game)) {
      legacy.store(out, null);
    }
    BindingStore store = new BindingStore(game, tmp);
    Api login = store.restore("server:mc.example.org");
    check(login != null && login.token.isEmpty(), "legacy link must allow /bb login");
    login.token = "fixture";
    store.save("server:mc.example.org", login);
    if (Files.getFileStore(game).supportsFileAttributeView(AclFileAttributeView.class)) {
      AclFileAttributeView acl = Files.getFileAttributeView(game, AclFileAttributeView.class);
      for (AclEntry entry : acl.getAcl()) {
        if (entry.type() == AclEntryType.ALLOW)
          check(entry.principal().equals(acl.getOwner()), "unexpected Windows ACL grant");
      }
      System.out.println("PASS Windows owner ACL");
    }
    String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
    int exit = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
        BindingStoreTest.class.getName(), tmp.toString(), "reload")
                   .inheritIO()
                   .start()
                   .waitFor();
    check(exit == 0, "second JVM failed");
    restart(tmp.resolve("config/blockboard.properties"), tmp);
    Path old = tmp.resolve("existing.properties");
    Properties props = new Properties();
    props.setProperty("server:MC.example.org:25565url", "https://board.example.org/w/team");
    props.setProperty("server:MC.example.org:25565token", "legacy");
    try (java.io.OutputStream out = Files.newOutputStream(old)) {
      props.store(out, null);
    }
    BindingStore upgrade = new BindingStore(old, tmp);
    check("legacy".equals(upgrade.restore("server:mc.example.org").token), "legacy address");
    upgrade.save("server:mc.example.org", null);
    check(new BindingStore(old, tmp).restore("server:MC.example.org:25565") == null,
        "alias survived unbind");

    // A filesystem without POSIX or ACLs must use the user's private storage.
    URI uri = URI.create("jar:" + tmp.resolve("instance.zip").toUri());
    try (FileSystem fs =
             FileSystems.newFileSystem(uri, Collections.singletonMap("create", "true"))) {
      restart(fs.getPath("/config/blockboard.properties"), tmp);
    }
    System.out.println(
        "PASS restart, pin, isolated worlds, legacy migration, logout, unbind, non-POSIX fallback");
  }
}
