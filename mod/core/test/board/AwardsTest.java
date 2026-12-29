package board;

import static board.Api.*;

import com.google.gson.*;

public final class AwardsTest {
  private static JsonObject board(boolean completed) {
    JsonObject badge =
        completed ? obj("id", "night", "name", "夜班", "unlocked", 123) : obj("hidden", true);
    JsonObject profile = obj("user", "Ben", "level", obj("name", completed ? "LV" : "ULV"), "total",
        completed ? 1 : 0, "badges", new JsonObject[] {badge});
    return obj("user", "Ben", "awards", obj("players", new JsonObject[] {profile}));
  }
  public static void main(String[] args) {
    JsonObject start = board(false), end = board(true);
    if (!Awards.notice(null, end).isEmpty() || !Awards.notice(obj(), end).isEmpty()
        || !Awards.notice(end, end).isEmpty()
        || !"晋升 LV · 解锁 夜班".equals(Awards.notice(start, end)))
      throw new AssertionError("unexpected award notice");
    System.out.println("PASS achievements / hidden / legacy / no repeat");
  }
}
