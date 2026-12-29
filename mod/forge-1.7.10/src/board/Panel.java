package board;
import static board.Api.*;
import static board.BlockBoard.mc;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.*;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

final class Panel extends GuiScreen {
  final BlockBoard b;
  int W, H, X, Y, mouseX, mouseY, page, filter, group, sort, labelPage;
  String mode = "list", selected = "", label = "", search = "", confirm = "";
  JsonObject context, draft, editing;
  BufferedImage picture;
  JsonObject finishing;
  boolean after;
  ResourceLocation texture;
  GuiTextField first, second, reward;
  boolean canReward() {
    return draft != null
        && (!draft.has("id")
            || (s(draft, "creator").equals(s(b.state, "user")) && s(draft, "assignee").isEmpty()
                && s(draft, "done").isEmpty()));
  }
  final Map<java.awt.Rectangle, Runnable> clicks = new LinkedHashMap<>();
  final String[] filters = {"待办", "待认领", "进行中", "我的", "我提出", "已完成", "附近"};
  final String[] groups = {"不分组", "标签", "发布者", "认领人", "维度", "状态"};
  final String[] orders = {"最新", "最早", "更新", "优先", "距离"};

  Panel(BlockBoard b) {
    this.b = b;
    String pref = b.config.getProperty(b.world + "view", "");
    if (pref.matches("[0-6][0-5][0-4]")) {
      filter = pref.charAt(0) - 48;
      group = pref.charAt(1) - 48;
      sort = pref.charAt(2) - 48;
    }
  }
  public boolean func_73868_f() {
    return false;
  }
  public void func_73866_w_() {
    W = Math.min(450, field_146294_l - 10);
    H = Math.min(310, field_146295_m - 10);
    X = (field_146294_l - W) / 2;
    Y = (field_146295_m - H) / 2;
    if (mode.equals("edit") && reward != null && canReward())
      draft.addProperty("reward", reward.func_146179_b());
    fields(
        first == null ? "" : first.func_146179_b(), second == null ? "" : second.func_146179_b());
  }
  void fields(String a, String d) {
    boolean wide = mode.equals("edit");
    first = new GuiTextField(field_146289_q, X + 10, Y + 30, wide ? W - 20 : W - 98, 16);
    second = new GuiTextField(field_146289_q, X + 10, Y + 51, W - 20, 16);
    reward = new GuiTextField(field_146289_q, X + 65, Y + 112, W - 75, 16);
    reward.func_146203_f(80);
    reward.func_146180_a(s(draft, "reward"));
    first.func_146203_f(mode.equals("labels") ? 24 : 120);
    second.func_146203_f(4000);
    first.func_146180_a(a);
    second.func_146180_a(d);
    first.func_146195_b(wide);
  }
  void line(String text, int x, int y, int color, int max) {
    field_146289_q.func_78261_a(
        field_146289_q.func_78269_a(text, Math.max(1, max)), X + x, Y + y, color);
  }
  void rect(int x, int y, int w, int h, int c) {
    func_73734_a(X + x, Y + y, X + x + w, Y + y + h, c);
  }
  void btn(int x, int y, int w, String name, Runnable fn) {
    button(x, y, w, name, 0xff294553, fn);
  }
  void button(int x, int y, int w, String name, int bg, Runnable fn) {
    boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 16;
    rect(x, y, w, 16, over ? 0xff237b73 : bg);
    line(name, x + 4, y + 4, 0xffffff, w - 6);
    clicks.put(new java.awt.Rectangle(x, y, w, 16), fn);
  }
  void release() {
    if (texture != null)
      mc.func_110434_K().func_147645_c(texture);
    texture = null;
  }
  public void func_146281_b() {
    release();
    if (!b.world.isEmpty() && b.api != null && b.pair.isEmpty()) {
      String pref = "" + filter + group + sort;
      if (!pref.equals(b.config.getProperty(b.world + "view"))) {
        b.config.setProperty(b.world + "view", pref);
        b.save();
      }
    }
  }
  void preview(int x, int y, int w, int h) {
    if (picture == null || h < 5)
      return;
    if (texture == null)
      texture = mc.func_110434_K().func_110578_a("blockboard", new DynamicTexture(picture));
    mc.func_110434_K().func_110577_a(texture);
    double k = Math.min((double) w / picture.getWidth(), (double) h / picture.getHeight());
    int a = (int) (k * picture.getWidth()), d = (int) (k * picture.getHeight());
    org.lwjgl.opengl.GL11.glColor4f(1, 1, 1, 1);
    func_146110_a(X + x, Y + y, 0, 0, a, d, a, d);
  }
  void captured() {
    if (finishing != null) {
      mode = picture == null ? "detail" : "finish";
      if (picture == null)
        finishing = null;
      return;
    }
    if (draft == null) {
      draft = obj("labels", new JsonArray());
      mode = "edit";
    } else {
      draft.remove("screenshot");
    }
    release();
    first = null;
    second = null;
  }
  void list() {
    mode = "list";
    finishing = null;
    release();
    picture = null;
    draft = null;
    context = null;
    editing = null;
    confirm = "";
    fields(search, "");
  }
  void open(JsonObject t) {
    if (b.busy && !s(t, "screenshot").isEmpty()) {
      b.msg = "正在同步，请稍后打开";
      return;
    }
    after = false;
    selected = s(t, "id");
    mode = "detail";
    picture = null;
    confirm = "";
    release();
    if (!s(t, "screenshot").isEmpty()) {
      String id = selected;
      Api api = b.api;
      b.run(()
                -> ImageIO.read(new ByteArrayInputStream(
                    api.request("/image/" + api.slug + "/" + s(t, "screenshot") + "/full", null))),
          img -> {
            if (id.equals(selected) && mode.equals("detail")) {
              release();
              picture = img;
            }
          });
    }
  }
  void edit(JsonObject t) {
    mode = "edit";
    if (after) {
      picture = null;
      release();
      after = false;
    }
    labelPage = 0;
    draft = t == null ? obj("labels", new JsonArray()) : parse(t.toString());
    if (t == null) {
      picture = null;
      release();
      if (!label.isEmpty())
        draft.getAsJsonArray("labels").add(new JsonPrimitive(label));
    }
    context = ctx(draft);
    fields(s(draft, "title"), s(draft, "description"));
  }
  void submit() {
    if (b.busy) {
      b.msg = "等待当前请求结束";
      return;
    }
    JsonObject d = obj("op", draft.has("id") ? "edit" : "new", "title", first.func_146179_b(),
        "description", second.func_146179_b(), "labels", draft.get("labels"), "context", context,
        "pinned", yes(draft, "pinned"), "claim", yes(draft, "claim"));
    if (canReward())
      d.addProperty("reward", reward.func_146179_b());
    for (String k : new String[] {"id", "version", "screenshot"})
      if (draft.has(k))
        d.add(k, draft.get(k));
    b.mutate(d, picture != null && !draft.has("screenshot") ? picture : null, this::list);
  }
  JsonObject ctx(JsonObject t) {
    return t != null && t.has("context") && t.get("context").isJsonObject()
        ? t.getAsJsonObject("context")
        : null;
  }
  void action(JsonObject t, String op) {
    JsonObject d = obj("op", op, "id", t.get("id"), "version", t.get("version"));
    if (op.equals("edit"))
      d.addProperty("pinned", !yes(t, "pinned"));
    b.mutate(d, null, this::list);
  }
  List<JsonObject> labels() {
    List<JsonObject> out = new ArrayList<>();
    for (JsonElement e : b.state.getAsJsonArray("labels")) out.add(e.getAsJsonObject());
    out.sort(Comparator.comparing(x -> !yes(x, "pinned")));
    return out;
  }
  static boolean has(JsonObject t, String id) {
    return t.getAsJsonArray("labels").contains(new JsonPrimitive(id));
  }
  static String status(JsonObject t) {
    return !s(t, "done").isEmpty() ? "已完成" : s(t, "assignee").isEmpty() ? "待认领" : "进行中";
  }
  int rank(JsonObject t, List<JsonObject> labels) {
    int i = 0;
    for (JsonObject l : labels) {
      if (has(t, s(l, "id")))
        return i;
      i++;
    }
    return i;
  }
  int tier(JsonObject t, List<JsonObject> labels) {
    if (!s(t, "done").isEmpty())
      return 2;
    if (yes(t, "pinned"))
      return 0;
    int i = rank(t, labels);
    return i < labels.size() && yes(labels.get(i), "pinned") ? 1 : 2;
  }
  String grouping(JsonObject t, List<JsonObject> labels) {
    int i = rank(t, labels);
    if (!label.isEmpty())
      for (int k = 0; k < labels.size(); k++)
        if (label.equals(s(labels.get(k), "id")))
          i = k;
    switch (group) {
      case 1:
        return i < labels.size() ? s(labels.get(i), "name") : "未分类";
      case 2:
        return s(t, "creator");
      case 3:
        return s(t, "assignee").isEmpty() ? "未认领" : s(t, "assignee");
      case 4:
        return ctx(t) == null ? "无位置" : s(ctx(t), "dim");
      case 5:
        return status(t);
      default:
        return "";
    }
  }
  void pages(int total, int size) {
    int n = Math.max(1, (total + size - 1) / size);
    page = Math.min(n - 1, Math.max(0, page));
    btn(W - 84, H - 21, 20, "<", () -> page = Math.max(0, page - 1));
    line((page + 1) + "/" + n, W - 61, H - 17, 0xcccccc, 37);
    btn(W - 25, H - 21, 18, ">", () -> page = Math.min(page + 1, n - 1));
  }
  // Recompute an ordered snapshot only on edits or movement relevant to the view.
  private List<JsonObject> cachedRows;
  private String cachedKey;
  private long expires;
  void board() {
    first.func_146194_f();
    search = first.func_146179_b();
    btn(W - 83, 30, 75, "+ 新任务", () -> edit(null));
    List<JsonObject> ls = labels();
    int size = (W - 16) / 5;
    btn(8, 50, size - 1, filters[filter], () -> {
      filter = (filter + 1) % filters.length;
      page = 0;
    });
    btn(8 + size, 50, size - 1, groups[group], () -> {
      group = (group + 1) % groups.length;
      page = 0;
    });
    btn(8 + 2 * size, 50, size - 1, orders[sort], () -> {
      sort = (sort + 1) % orders.length;
      page = 0;
    });
    List<String> ids = new ArrayList<>();
    ids.add("");
    String active = "全标签";
    for (JsonObject l : ls) {
      ids.add(s(l, "id"));
      if (label.equals(s(l, "id")))
        active = s(l, "name");
    }
    if (!ids.contains(label))
      label = "";
    btn(8 + 3 * size, 50, size - 1, active, () -> {
      label = ids.get((ids.indexOf(label) + 1) % ids.size());
      page = 0;
    });
    btn(8 + 4 * size, 50, size - 1, "标签管理", () -> {
      mode = "labels";
      fields("", "");
      page = 0;
    });
    String cacheKey = s(b.state, "revision") + "/" + filter + "/" + sort + "/" + group + "/" + label
        + "/" + search;
    long time = System.currentTimeMillis();
    if (!cacheKey.equals(cachedKey) || ((filter == 6 || sort == 4) && time >= expires)) {
      List<JsonObject> rows = new ArrayList<>();
      String me = s(b.state, "user");
      for (JsonElement e : b.state.getAsJsonArray("tasks")) {
        JsonObject t = e.getAsJsonObject();
        String who = s(t, "assignee");
        if ((filter == 5) != !s(t, "done").isEmpty() || filter == 1 && !who.isEmpty()
            || filter == 2 && who.isEmpty() || filter == 3 && !me.equals(who)
            || filter == 4 && !me.equals(s(t, "creator"))
            || filter == 6 && Scene.distance(ctx(t), false) > 128)
          continue;
        if (!label.isEmpty() && !has(t, label))
          continue;
        if (!(s(t, "title") + s(t, "description") + s(t, "creator") + who)
                .toLowerCase(Locale.ROOT)
                .contains(search.toLowerCase(Locale.ROOT)))
          continue;
        rows.add(t);
      }
      rows.sort(Comparator.<JsonObject>comparingInt(t -> tier(t, ls))
              .thenComparingInt(t -> group == 1 ? rank(t, ls) : 0)
              .thenComparing(t -> grouping(t, ls))
              .thenComparingDouble(t
                  -> sort == 3    ? rank(t, ls)
                      : sort == 4 ? Scene.distance(ctx(t), false)
                                  : t.get(sort == 2        ? "updated"
                                             : filter == 5 ? "done"
                                                           : "created")
                                        .getAsLong()
                          * (sort == 1 ? 1 : -1)));
      cachedRows = rows;
      cachedKey = cacheKey;
      expires = time + 500;
    }
    List<JsonObject> rows = cachedRows;
    int n = Math.max(1, (H - 95) / 27);
    pages(rows.size(), n);
    for (int j = 0; j < n && page * n + j < rows.size(); j++) {
      JsonObject t = rows.get(page * n + j);
      int y = 70 + 27 * j;
      boolean hover = mouseX >= 8 && mouseX < W - 8 && mouseY >= y && mouseY < y + 25;
      rect(8, y, W - 16, 25, hover ? 0xff254959 : 0xff1b303d);
      clicks.put(new java.awt.Rectangle(8, y, W - 16, 25), () -> open(t));
      String title = (tier(t, ls) < 2 ? "★ " : "")
          + (group == 0 ? "" : "[" + grouping(t, ls) + "] ") + s(t, "title");
      line(title, 14, y + 3, 0xe5ffff, W - 98);
      line(status(t) + " " + s(t, "assignee"), W - 82, y + 3, 0x71e4c3, 72);
      StringBuilder meta = new StringBuilder(s(t, "creator") + "  ");
      for (JsonObject l : ls)
        if (has(t, s(l, "id")))
          meta.append(" #").append(s(l, "name"));
      double d = Scene.distance(ctx(t), false);
      if (Double.isFinite(d))
        meta.append("   ").append(Math.round(d)).append("m");
      line(meta.toString(), 14, y + 14, 0x9fb9cc, W - 28);
    }
    if (rows.isEmpty())
      line("没有匹配的任务", 14, 80, 0xbbd3de, W - 32);
    btn(8, H - 21, 44, "贡献", () -> {
      mode = "credits";
      page = 0;
    });
    if (!b.scene.tracking.isEmpty())
      btn(55, H - 21, 59, "停止导航", b.scene::clear);
  }
  void details() {
    JsonObject t = b.task(selected);
    if (t == null) {
      list();
      return;
    }
    line(s(t, "title"), 10, 29, 0xffffff, W - 20);
    line(s(t, "description"), 10, 42, 0xb3c6d1, W - 20);
    if (picture != null)
      clicks.put(new java.awt.Rectangle(10, 101, W - 20, H - 146), () -> mode = "photo");
    if (!s(t, "description").isEmpty())
      clicks.put(new java.awt.Rectangle(10, 40, W - 20, 12), () -> {
        func_146275_d(s(t, "description"));
        b.msg = "描述已复制";
      });
    JsonObject g = ctx(t);
    String me = s(b.state, "user"), who = s(t, "assignee");
    line((s(t, "reward").isEmpty() ? "" : "赏 " + s(t, "reward") + "    ") + "发布 "
            + s(t, "creator") + "    " + status(t) + " " + who,
        10, 56, 0x82e0ba, W - 20);
    if (g != null) {
      String pos = "DIM " + s(g, "dim") + "  " + (int) Math.floor(Scene.axis(g, "x", false)) + " "
          + (int) Math.floor(Scene.axis(g, "y", false)) + " "
          + (int) Math.floor(Scene.axis(g, "z", false));
      line(pos + "  " + s(g, "block"), 10, 69, 0xffcf70, W - 20);
      btn(10, 82, 52, "复制位置", () -> {
        func_146275_d(pos);
        b.msg = "已复制";
      });
      btn(65, 82, 52, "目标导航", () -> navigate(g, false));
      btn(120, 82, 52, "现场导航", () -> navigate(g, true));
    }
    if (b.state.has("awards")) {
      if (s(t, "done").isEmpty() && (who.isEmpty() || who.equals(me))) {
        btn(176, 82, 68, "拍照完工", () -> {
          if (b.busy)
            return;
          finishing = obj("op", "complete", "id", t.get("id"), "version", t.get("version"));
          picture = null;
          b.scene.request(this);
        });
      } else if (!s(t, "done").isEmpty()) {
        for (JsonElement e : b.state.getAsJsonArray("credits")) {
          JsonObject c = e.getAsJsonObject();
          if (!selected.equals(s(c, "id")) || !s(t, "round").equals(s(c, "round")))
            continue;
          if (!s(c, "after").isEmpty() && (!after || !s(c, "screenshot").isEmpty()))
            btn(176, 82, 68, after ? "看施工前" : "看完工照", () -> {
              if (b.busy)
                return;
              boolean next = !after;
              JsonObject view =
                  obj("id", t.get("id"), "screenshot", s(c, next ? "after" : "screenshot"));
              open(view);
              after = next;
            });
          break;
        }
      }
    }
    preview(10, 101, W - 20, H - 146);
    int y = H - 42, x = 10;
    if (!s(t, "done").isEmpty()) {
      btn(x, y, 51, "重开", () -> action(t, "reopen"));
      x += 53;
    } else {
      boolean free = who.isEmpty(), mine = who.equals(me);
      if (mine || free) {
        btn(x, y, 42, free ? "认领" : "放弃", () -> action(t, free ? "claim" : "unclaim"));
        x += 44;
        btn(x, y, 42, "完成", () -> action(t, "complete"));
        x += 44;
      } else if (yes(b.state, "manager")) {
        btn(x, y, 48, "解除", () -> action(t, "release"));
        x += 50;
      }
    }
    btn(x, y, 38, "编辑", () -> edit(t));
    x += 40;
    btn(x, y, 50, yes(t, "pinned") ? "取消置顶" : "置顶", () -> action(t, "edit"));
    x += 52;
    if (me.equals(s(t, "creator")) || yes(b.state, "manager"))
      btn(x, y, 50, confirm.equals(selected) ? "确认删除" : "删除", () -> {
        if (confirm.equals(selected))
          action(t, "delete");
        else
          confirm = selected;
      });
  }
  void navigate(JsonObject g, boolean origin) {
    b.scene.tracking = selected;
    b.scene.origin = origin;
    b.say("导航至 DIM " + s(g, "dim") + " · " + s(b.task(selected), "title"));
    mc.func_147108_a(null);
  }
  void editor() {
    first.func_146194_f();
    second.func_146194_f();
    int n = Math.max(1, (W - 44) / 63);
    List<JsonObject> ls = labels();
    for (int i = 0; i < n && i + n * labelPage < ls.size(); i++) {
      JsonObject l = ls.get(i + n * labelPage);
      String id = s(l, "id");
      button(10 + i * 63, 71, 61, s(l, "name"), has(draft, id) ? 0xff167864 : 0xff324251, () -> {
        JsonArray a = draft.getAsJsonArray("labels");
        JsonPrimitive k = new JsonPrimitive(id);
        if (has(draft, id))
          a.remove(k);
        else
          a.add(k);
      });
    }
    if (ls.size() > n)
      btn(W - 32, 71, 22, ">", () -> labelPage = (labelPage + 1) % ((ls.size() + n - 1) / n));
    btn(10, 91, 55, context == null ? "+ 位置" : "移除位置",
        () -> context = context == null ? Scene.snapshot() : null);
    btn(68, 91, 46, "拍照", () -> {
      if (canReward())
        draft.addProperty("reward", reward.func_146179_b());
      draft.addProperty("title", first.func_146179_b());
      draft.addProperty("description", second.func_146179_b());
      b.scene.request(this);
    });
    if (picture != null || !s(draft, "screenshot").isEmpty())
      btn(117, 91, 46, "去图", () -> {
        picture = null;
        release();
        draft.add("screenshot", JsonNull.INSTANCE);
      });
    btn(166, 91, 54, yes(draft, "pinned") ? "已置顶" : "置顶",
        () -> draft.addProperty("pinned", !yes(draft, "pinned")));
    if (!draft.has("id"))
      btn(223, 91, 60, yes(draft, "claim") ? "自己认领" : "待认领",
          () -> draft.addProperty("claim", !yes(draft, "claim")));
    if (canReward()) {
      line("悬赏", 12, 116, 0xffcf70, 50);
      reward.func_146194_f();
    }
    preview(10, 132, W - 20, H - 173);
    btn(W - 75, H - 36, 65, "提交", this::submit);
    line("标题必填 · 第二行为描述", 10, H - 32, 0xabcddd, W - 96);
  }
  void manage() {
    first.func_146194_f();
    List<JsonObject> ls = new ArrayList<>();
    for (JsonObject l : labels()) ls.add(parse(l.toString()));
    btn(W - 82, 30, 74, editing == null ? "添加标签" : "更新名称", () -> {
      String title = first.func_146179_b().trim();
      if (title.isEmpty())
        return;
      if (editing == null)
        ls.add(obj("id", UUID.randomUUID().toString(), "name", title, "color", "#399E92", "pinned",
            false));
      else
        for (JsonObject l : ls)
          if (s(l, "id").equals(s(editing, "id")))
            l.addProperty("name", title);
      saveLabels(ls);
    });
    int n = Math.max(1, (H - 80) / 20);
    pages(ls.size(), n);
    for (int j = 0; j < n && page * n + j < ls.size(); j++) {
      final int i = page * n + j;
      JsonObject l = ls.get(i);
      int y = 52 + j * 20;
      button(10, y, W - 177, s(l, "name"),
          0xff000000 | Integer.parseInt(s(l, "color").substring(1), 16), () -> {
            editing = l;
            first.func_146180_a(s(l, "name"));
          });
      btn(W - 165, y, 22, "↑", () -> {
        if (i > 0) {
          Collections.swap(ls, i, i - 1);
          saveLabels(ls);
        }
      });
      btn(W - 141, y, 22, "↓", () -> {
        if (i + 1 < ls.size()) {
          Collections.swap(ls, i, i + 1);
          saveLabels(ls);
        }
      });
      btn(W - 117, y, 36, yes(l, "pinned") ? "取消" : "置顶", () -> {
        l.addProperty("pinned", !yes(l, "pinned"));
        saveLabels(ls);
      });
      btn(W - 79, y, 30, "颜色", () -> {
        String hex = first.func_146179_b().trim();
        if (!hex.matches("#[a-fA-F0-9]{6}")) {
          first.func_146180_a(s(l, "color"));
          b.msg = "输入 #RRGGBB 再点颜色";
          return;
        }
        l.addProperty("color", hex);
        saveLabels(ls);
      });
      btn(W - 47, y, 38, s(l, "id").equals(confirm) ? "确认" : "删除", () -> {
        if (s(l, "id").equals(confirm)) {
          ls.remove(i);
          saveLabels(ls);
        } else
          confirm = s(l, "id");
      });
    }
  }
  void saveLabels(List<JsonObject> ls) {
    b.mutate(obj("op", "labels", "revision", b.state.get("revision"), "labels", ls), null, () -> {
      editing = null;
      first.func_146180_a("");
      confirm = "";
    });
  }
  public void func_73863_a(int mx, int my, float ticks) {
    mouseX = mx - X;
    mouseY = my - Y;
    clicks.clear();
    rect(0, 0, W, H, 0xfa0d202c);
    rect(0, 0, W, 2, 0xff55deba);
    line("BlockBoard   /   " + s(b.state, "name"), 10, 10, 0x7afad4, W - 76);
    btn(W - 56, 6, 48, mode.equals("list") ? "关闭" : "返回", this::back);
    if (b.state == null) {
      line(b.msg.isEmpty() ? "正在同步任务…" : b.msg, 10, 50, 0xffffff, W - 20);
    } else
      switch (mode) {
        case "list":
          board();
          break;
        case "finish":
          preview(10, 26, W - 20, H - 74);
          btn(10, H - 42, 90, "上传并完成", () -> b.mutate(finishing, picture, this::list));
          btn(105, H - 42, 52, "重拍", () -> {
            if (b.busy)
              return;
            picture = null;
            b.scene.request(this);
          });
          break;
        case "photo":
          preview(6, 26, W - 12, H - 30);
          break;
        case "edit":
          editor();
          break;
        case "detail":
          details();
          break;
        case "labels":
          manage();
          break;
        case "credits":
          contributions();
          break;
      }
    line(b.busy ? "同步中…" : b.msg, mode.equals("list") ? 118 : 10, H - 14, 0xffcc88,
        W - (mode.equals("list") ? 205 : 100));
  }
  String member = "";
  boolean badges;
  void contributions() {
    String me = s(b.state, "user");
    if (Awards.player(b.state, member) == null)
      member = me;
    JsonObject p = Awards.player(b.state, member);
    int top = 30;
    if (p != null) {
      btn(10, top, 50, badges ? "看流水" : "看成就", () -> {
        badges = !badges;
        page = 0;
      });
      btn(63, top, 87, member + " >", () -> {
        JsonArray players = b.state.getAsJsonObject("awards").getAsJsonArray("players");
        for (int i = 0; i < players.size(); i++) {
          if (member.equals(s(players.get(i).getAsJsonObject(), "user"))) {
            member = s(players.get((i + 1) % players.size()).getAsJsonObject(), "user");
            page = 0;
            break;
          }
        }
      });
      btn(153, top, 86, "复制贡献页链接", () -> {
        func_146275_d(b.api.link() + "?view=credits");
        b.msg = "已复制，可在网页查看雷达、施工图和年表";
      });
      line(s(p.getAsJsonObject("level"), "name") + " · " + s(p, "total") + " 次完工  "
              + s(p, "title") + "   " + s(p, "signature"),
          10, top + 21, 0x7afad4, W - 20);
      top += 38;
    }
    boolean catalog = p != null && badges;
    JsonArray items = catalog ? p.getAsJsonArray("badges") : b.state.getAsJsonArray("credits");
    int n = Math.max(1, (H - top - 27) / 19);
    pages(items.size(), n);
    for (int j = 0; j < n && page * n + j < items.size(); j++) {
      JsonObject c = items.get(page * n + j).getAsJsonObject();
      int y = top + 19 * j;
      if (catalog) {
        boolean earned = !s(c, "unlocked").isEmpty();
        String text = s(c, "name").isEmpty() ? "?  隐藏成就"
                                             : s(c, "value") + "/" + s(c, "goal") + "  "
                + s(c, "name") + "   " + s(c, "label") + "  " + s(c, "title");
        line(text, 10, y + 4, earned ? 0xffcf70 : 0xbbd3de, W - 78);
        if (earned && member.equals(me) && !s(c, "title").isEmpty()) {
          boolean worn = s(c, "id").equals(s(p, "worn"));
          btn(W - 64, y, 54, worn ? "摘下" : "佩戴",
              () -> b.mutate(obj("op", "equip", "badge", worn ? "" : s(c, "id")), null, () -> {}));
        }
      } else {
        JsonObject t = b.task(s(c, "id"));
        String title = c.has("title") ? s(c, "title") : s(t, "title");
        btn(10, y, W - 90,
            s(c, "user") + "  #" + s(c, "id") + " " + title + " · 第 " + s(c, "round") + " 轮",
            () -> {
              if (t != null)
                open(t);
            });
        if (!c.has("reactions"))
          continue;
        JsonArray replies = c.getAsJsonArray("reactions");
        String mine = "";
        for (JsonElement e : replies)
          if (me.equals(s(e.getAsJsonObject(), "user")))
            mine = s(e.getAsJsonObject(), "kind");
        if (me.equals(s(c, "user")))
          line("回应 " + replies.size(), W - 72, y + 4, 0xffcf70, 65);
        else {
          String next = mine.isEmpty() ? "感谢"
              : mine.equals("感谢")    ? "救命了"
              : mine.equals("救命了")  ? "漂亮"
                                       : "";
          btn(W - 72, y, 62, (mine.isEmpty() ? "+ 感谢" : mine) + " " + replies.size(),
              ()
                  -> b.mutate(
                      obj("op", "react", "id", c.get("id"), "round", c.get("round"), "kind", next),
                      null, () -> {}));
        }
      }
    }
  }
  void back() {
    if (mode.equals("finish")) {
      if (b.busy)
        return;
      finishing = null;
      JsonObject t = b.task(selected);
      if (t == null)
        list();
      else
        open(t);
      return;
    }
    if (mode.equals("photo")) {
      mode = "detail";
      return;
    }
    if (mode.equals("list"))
      mc.func_147108_a(null);
    else
      list();
  }
  protected void func_73864_a(int x, int y, int button) {
    if (button != 0)
      return;
    for (Map.Entry<java.awt.Rectangle, Runnable> entry : clicks.entrySet()) {
      if (entry.getKey().contains(x - X, y - Y)) {
        Runnable action = entry.getValue();
        clicks.clear();
        action.run();
        return;
      }
    }
    first.func_146192_a(x, y, button);
    if (mode.equals("edit"))
      second.func_146192_a(x, y, button);
    if (mode.equals("edit") && canReward())
      reward.func_146192_a(x, y, button);
  }
  protected void func_73869_a(char c, int k) {
    if (k == 1) {
      back();
      return;
    }
    if (k == 28 && mode.equals("edit")) {
      submit();
      return;
    }
    if (k == 15 && mode.equals("edit")) {
      reward.func_146195_b(false);
      boolean focused = first.func_146206_l();
      first.func_146195_b(!focused);
      second.func_146195_b(focused);
      return;
    }
    if (first.func_146201_a(c, k)) {
      page = 0;
      return;
    }
    if (mode.equals("edit"))
      second.func_146201_a(c, k);
    if (mode.equals("edit") && canReward())
      reward.func_146201_a(c, k);
  }
}
