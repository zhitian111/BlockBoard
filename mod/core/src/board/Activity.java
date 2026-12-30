package board;

import static board.Api.*;

import com.google.gson.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** One feed per visit. Advance the cursor only on the game thread, after display. */
final class Activity {
  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MM-dd HH:mm");
  private static final Map<String, String> VERBS = new LinkedHashMap<>();
  static {
    VERBS.put("new", "发布");
    VERBS.put("newClaim", "发布并认领");
    VERBS.put("claim", "认领");
    VERBS.put("complete", "完成");
    VERBS.put("reopen", "重开");
    VERBS.put("unclaim", "放弃认领");
    VERBS.put("release", "解除认领");
    VERBS.put("edit", "更新");
    VERBS.put("delete", "删除");
  }
  long seen = -1;
  JsonObject report;
  private JsonElement historyEnd;
  boolean waiting, unavailable;
  long retry;
  int failures;

  JsonObject poll() {
    return seen < 0 ? obj("op", "gameJoin") : obj("op", "watch", "after", seen);
  }

  private static String date(JsonObject o, String key) {
    return DATE.format(
        Instant.ofEpochSecond(o.get(key).getAsLong()).atZone(ZoneId.systemDefault()));
  }

  private static String plain(String str, int max) {
    String clean = str.replaceAll("[§\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]", " ").trim();
    return clean.codePointCount(0, clean.length()) > max
        ? clean.substring(0, clean.offsetByCodePoints(0, max)) + "…"
        : clean;
  }

  static String event(JsonObject e, boolean timed) {
    String kind = s(e, "kind"), honor = plain(s(e, "honor"), 24),
           title = plain(s(e, "title"), timed ? 120 : 46);
    String color = "complete".equals(kind) ? "§a" : "claim".equals(kind) ? "§b" : "§e";
    return (timed ? "§7" + date(e, "time") + " " : "")
        + (honor.isEmpty() ? "" : "§6「" + honor + "」") + "§f" + plain(s(e, "actor"), 32) + " "
        + color + VERBS.getOrDefault(kind, "处理") + "了 §7#" + s(e, "id") + " §f"
        + (title.isEmpty() ? "（任务已删除）" : title);
  }

  static List<String> digest(JsonObject data, boolean away) {
    List<String> lines = new ArrayList<>();
    if (data.get("total").getAsInt() == 0)
      return lines;
    lines.add(
        (away ? "§b离线简报 §7" + date(data, "from") + " → " + date(data, "to") : "§b动态汇总")
        + " §f· " + s(data, "players") + " 人 · " + s(data, "total") + " 条");
    List<String> counts = new ArrayList<>();
    for (JsonElement row : data.getAsJsonArray("counts")) {
      JsonObject c = row.getAsJsonObject();
      counts.add(VERBS.getOrDefault(s(c, "kind"), "处理") + " " + s(c, "count"));
    }
    lines.add(String.join(" · ", counts));
    if (data.get("mine").getAsInt() > 0)
      lines.add("§a队友完成了你发布的 " + s(data, "mine") + " 项任务！");
    for (JsonElement row : data.getAsJsonArray("events"))
      lines.add(event(row.getAsJsonObject(), false));
    if (data.get("total").getAsInt() > 3)
      lines.add(
          away ? "§7输入 /bb report 1 分页查看本次离线记录" : "§7输入 /bb history 查看近期动态");
    return lines;
  }

  List<String> messages(JsonObject reply) {
    if (seen < 0)
      return digest(reply, true);
    if (reply.has("total"))
      return digest(reply, false);
    List<String> lines = new ArrayList<>();
    for (JsonElement row : reply.getAsJsonArray("events")) {
      JsonObject e = row.getAsJsonObject();
      if (e.get("seq").getAsLong() > seen && !"edit".equals(s(e, "kind")))
        lines.add(event(e, false));
    }
    return lines;
  }
  void delivered(JsonObject reply) {
    if (seen < 0)
      report = reply;
    seen = reply.get("end").getAsLong();
  }

  JsonObject history(boolean offline, int page) {
    if (offline && report == null)
      throw new IllegalStateException("还没有收到上线简报");
    if (page < 1 || page > 10000000)
      throw new IllegalArgumentException("页码应为正整数");
    JsonObject query = obj("op", "history", "page", page);
    if (!offline && page > 1 && historyEnd != null)
      query.add("end", historyEnd);
    if (offline) {
      query.add("start", report.get("start"));
      query.add("end", report.get("end"));
    }
    return query;
  }
  void rememberPage(JsonObject reply) {
    historyEnd = reply.get("end");
  }
}
