package board;

import static board.Api.*;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

// No game or existing account. Exercise the exact Java transport against a temporary Rust server.
public final class ActivityLiveTest {
  private static JsonObject action(Api api, String op, JsonObject data) throws Exception {
    data.addProperty("op", op);
    data.addProperty("key", UUID.randomUUID().toString());
    return api.call("w/demo", data);
  }

  public static void main(String[] args) throws Exception {
    String password = UUID.randomUUID().toString();
    int port;
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      port = socket.getLocalPort();
    }
    String addr = "127.0.0.1:" + port;
    ProcessBuilder server =
        new ProcessBuilder(args[0], "Owner").redirectError(ProcessBuilder.Redirect.INHERIT);
    server.environment().put("BB_ADDR", addr);
    server.environment().put("BB_DB", args[1]);
    server.environment().remove("BB_CERT");
    Process init = server.start();
    try (OutputStream out = init.getOutputStream()) {
      out.write(password.getBytes("UTF-8"));
    }
    if (init.waitFor() != 0)
      throw new AssertionError("initialization failed");
    Process running = server.command(args[0]).start();
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      String link = "http://" + addr + "/w/demo";
      Api game = new Api(link, ""), web = new Api(link, "");
      CookieHandler.setDefault(new CookieManager(null, (uri, cookie) -> {
        // Simulate browser Cookie headers instead of Java's quoted RFC 2965 format.
        cookie.setVersion(0);
        return true;
      }));
      for (int i = 0; i < 100; i++) {
        try {
          web.call("login", obj("user", "Owner", "password", password));
          break;
        } catch (ConnectException e) {
          Thread.sleep(40);
        }
      }
      web.call("create", obj("slug", "demo", "name", "Demo"));
      JsonObject pair = game.call("pair", obj("slug", "demo"));
      web.call("approve", obj("slug", "demo", "code", s(pair, "code")));
      game.token = s(game.call("redeem", pair), "token");
      String invite = s(action(web, "invite", obj()), "code");
      web.call("register", obj("user", "Builder", "code", invite, "password", password));
      Activity feed = new Activity();
      feed.delivered(game.call("w/demo", feed.poll()));
      Future<JsonObject> waiting = pool.submit(() -> game.call("w/demo", feed.poll()));
      Thread.sleep(200);
      JsonObject task = action(game, "new", obj("title", "更换能源仓"));
      JsonObject first = waiting.get(4, TimeUnit.SECONDS);
      if (!feed.messages(first).get(0).contains("Owner"))
        throw new AssertionError("wrong workspace");
      feed.delivered(first);
      task = action(web, "claim", task);
      JsonObject live = game.call("w/demo", feed.poll());
      String line = feed.messages(live).get(0);
      if (!line.contains("Builder") || !line.contains("认领了"))
        throw new AssertionError(line);
      feed.delivered(live);
      game.call("w/demo", obj("op", "gameLeave", "after", feed.seen));
      action(web, "complete", task);
      Activity back = new Activity();
      JsonObject digest = game.call("w/demo", back.poll());
      if (digest.get("mine").getAsInt() != 1 || digest.get("total").getAsInt() != 1)
        throw new AssertionError("unexpected summary");
      System.out.println(line);
      back.messages(digest).forEach(System.out::println);
      back.delivered(digest);
      if (game.call("w/demo", back.history(true, 1)).getAsJsonArray("events").size() != 1)
        throw new AssertionError("report pagination");
      System.out.println("PASS Java + Rust / game join / live claim / offline completion");
    } finally {
      pool.shutdownNow();
      running.destroy();
      running.waitFor();
    }
  }
}
