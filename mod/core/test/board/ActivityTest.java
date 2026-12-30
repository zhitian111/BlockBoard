package board;

import static board.Api.*;

import com.google.gson.*;
import java.util.*;

public final class ActivityTest {
  private static void check(boolean ok) {
    if (!ok)
      throw new AssertionError("activity");
  }
  public static void main(String[] args) {
    Activity a = new Activity();
    check("gameJoin".equals(s(a.poll(), "op")));
    JsonObject e = obj("actor", "Ben", "id", 5, "kind", "complete", "seq", 9, "title",
        "换电缆\n§4假消息", "honor", "首席电工", "time", 100);
    JsonObject digest = obj("from", 100, "to", 120, "start", 1, "end", 9, "players", 2, "total", 8,
        "mine", 1, "events", new JsonObject[] {e}, "counts",
        new JsonObject[] {obj("kind", "complete", "count", 8)});
    List<String> summary = a.messages(digest);
    check(summary.size() == 5 && summary.get(2).contains("你发布的"));
    check(a.seen == -1);
    a.delivered(digest);
    check(a.poll().get("after").getAsLong() == 9);
    JsonObject next = obj("events", new JsonObject[] {e}, "end", 9);
    check(a.messages(next).isEmpty());
    e.addProperty("seq", 10);
    next = obj("events", new JsonObject[] {e}, "end", 10);
    String line = a.messages(next).get(0);
    check(line.contains("首席电工") && line.contains("Ben") && line.contains("完成了")
        && !line.contains("\n") && !line.contains("§4"));
    a.delivered(next);
    check(a.messages(next).isEmpty());
    check(a.history(true, 1).get("end").getAsInt() == 9);
    a.rememberPage(next);
    check(a.history(false, 2).get("end").getAsLong() == 10);
    check(!a.history(false, 1).has("end"));
    System.out.println("PASS activity / offline summary / cursor / chat formatting");
  }
}
