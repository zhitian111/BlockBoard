package board;

import static board.Api.*;

import com.google.gson.*;
import java.util.*;

final class Awards {
  static JsonObject player(JsonObject state, String name) {
    if (state == null || !state.has("awards"))
      return null;
    for (JsonElement row : state.getAsJsonObject("awards").getAsJsonArray("players"))
      if (name.equals(s(row.getAsJsonObject(), "user")))
        return row.getAsJsonObject();
    return null;
  }
  static String notice(JsonObject previous, JsonObject next) {
    String user = s(next, "user");
    JsonObject a = player(previous, user), b = player(next, user);
    if (a == null || b == null || a.get("total").getAsInt() >= b.get("total").getAsInt())
      return "";
    Set<String> earned = new HashSet<>();
    for (JsonElement e : a.getAsJsonArray("badges")) {
      JsonObject badge = e.getAsJsonObject();
      if (!s(badge, "unlocked").isEmpty())
        earned.add(s(badge, "id"));
    }
    List<String> result = new ArrayList<>();
    String level = s(b.getAsJsonObject("level"), "name");
    if (!level.equals(s(a.getAsJsonObject("level"), "name")))
      result.add("晋升 " + level);
    for (JsonElement e : b.getAsJsonArray("badges")) {
      JsonObject badge = e.getAsJsonObject();
      if (!s(badge, "unlocked").isEmpty() && !earned.contains(s(badge, "id")))
        result.add("解锁 " + s(badge, "name"));
    }
    return String.join(" · ", result.subList(0, Math.min(result.size(), 4)))
        + (result.size() > 4 ? " …" : "");
  }
}
