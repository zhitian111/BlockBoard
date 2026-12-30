package board;

import static board.Api.*;

import com.google.gson.*;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.*;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.command.*;
import net.minecraft.util.ChatComponentText;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;

@Mod(modid = "blockboard", name = "BlockBoard", version = "0.3.0", acceptableRemoteVersions = "*")
public class BlockBoard {
  final KeyBinding open = new KeyBinding("BlockBoard • 任务池", 37, "BlockBoard");
  final KeyBinding quick = new KeyBinding("BlockBoard • 快速记录", 0, "BlockBoard");
  static final Minecraft mc = Minecraft.func_71410_x();
  final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "BlockBoard IO");
    t.setDaemon(true);
    return t;
  });
  // A waiting HTTP request must never block task writes, image uploads or navigation.
  final ExecutorService feedWorker = Executors.newFixedThreadPool(2, r -> {
    Thread t = new Thread(r, "BlockBoard activity");
    t.setDaemon(true);
    return t;
  });
  Activity feed = new Activity();
  final Queue<Runnable> results = new ConcurrentLinkedQueue<>();
  final Scene scene = new Scene(this);
  BindingStore bindings;
  Properties config = new Properties();
  String world = "", msg = "", pair = "";
  JsonObject state;
  Api api;
  int generation;
  long next, until;
  boolean busy;
  int failures;
  String storageError = "";
  @Mod.EventHandler
  public void init(FMLInitializationEvent e) {
    try {
      Path file = mc.field_71412_D.toPath().resolve("config/blockboard.properties");
      bindings = new BindingStore(file, Paths.get(System.getProperty("user.home")));
      config = bindings.values;
    } catch (IOException | RuntimeException ex) {
      storageError = "无法读取本地配置，请检查实例目录权限";
    }
    FMLCommonHandler.instance().bus().register(this);
    FMLCommonHandler.instance().bus().register(scene);
    MinecraftForge.EVENT_BUS.register(scene);
    ClientRegistry.registerKeyBinding(open);
    ClientRegistry.registerKeyBinding(quick);
    ClientCommandHandler.instance.func_71560_a(new CommandBase() {
      public int compareTo(Object o) {
        return func_71517_b().compareTo(((ICommand) o).func_71517_b());
      }
      public String func_71517_b() {
        return "bb";
      }
      public String func_71518_a(ICommandSender sender) {
        return "/bb bind <url> [SHA256] | open | login | logout | unbind | status | add <标题> | "
            + "chat on/off | report [页] | history [页]";
      }
      public boolean func_71519_b(ICommandSender sender) {
        return true;
      }
      public void func_71515_b(ICommandSender sender, String[] args) {
        try {
          String op = args.length == 0 ? "open" : args[0];
          if (op.equals("bind") && args.length >= 2) {
            pair(new Api(args[1], args.length > 2 ? args[2] : ""));
            return;
          }
          if (op.equals("open"))
            show(false);
          else if (api == null)
            say(bindingHint());
          else if (op.equals("chat")) {
            if (args.length == 2 && ("on".equals(args[1]) || "off".equals(args[1]))) {
              config.setProperty(world + "chat", args[1]);
              save();
            }
            say("实时动态" + (chatEnabled() ? "已开启" : "已关闭")
                + " · /bb chat on 或 off · /bb report 查看简报");
          } else if (op.equals("report") || op.equals("history"))
            history(op.equals("report"), args);
          else if (op.equals("login"))
            pair(new Api(api.link(), api.pin));
          else if (op.equals("logout") || op.equals("unbind")) {
            Api old = api;
            reset();
            if (!old.token.isEmpty())
              worker.execute(() -> {
                try {
                  old.call("logout", obj());
                } catch (Exception ignored) {
                }
              });
            if (op.equals("logout"))
              api = new Api(old.link(), old.pin);
            save();
            say("本地授权已清除，可在网页撤销全部设备");
          } else if (op.equals("status"))
            say(api.link() + " "
                + (api.token.isEmpty() ? bindingHint() : "已授权 " + s(state, "user") + " " + msg));
          else if (op.equals("add") && args.length > 1)
            mutate(obj("op", "new", "title",
                       String.join(" ", Arrays.copyOfRange(args, 1, args.length))),
                null, () -> say("已添加"));
          else
            say(func_71518_a(sender));
        } catch (Exception ex) {
          say(ex.getMessage());
        }
      }
    });
  }
  void say(String text) {
    if (mc.field_71439_g != null)
      mc.field_71439_g.func_145747_a(new ChatComponentText("§b[BlockBoard] §f" + text));
  }
  String bindingHint() {
    if (!storageError.isEmpty())
      return storageError;
    if (!msg.isEmpty())
      return msg;
    if (!pair.isEmpty())
      return "请在浏览器完成授权";
    return api == null ? "先输入 /bb bind <工作区链接>" : "已保存工作区，输入 /bb login 重新授权";
  }

  void save() {
    try {
      if (bindings == null)
        throw new IOException("Configuration unavailable");
      bindings.save(world, api);
    } catch (IOException | RuntimeException ex) {
      say("无法更新本地绑定，请检查配置权限。退出时可在网页撤销设备授权");
    }
  }
  void reset() {
    Api old = api;
    long seen = feed.seen;
    if (old != null && !old.token.isEmpty() && seen >= 0) {
      worker.execute(() -> {
        try {
          old.call("w/" + old.slug, obj("op", "gameLeave", "after", seen));
        } catch (Exception ignored) { /* Last acknowledged heartbeat survives a lost disconnect. */
        }
      });
    }
    feed = new Activity();
    generation++;
    failures = 0;
    busy = false;
    api = null;
    state = null;
    next = 0;
    pair = "";
    msg = "";
    scene.clear();
  }
  void switchWorld(String id) {
    reset();
    world = id;
    if (id.isEmpty())
      return;
    try {
      if (bindings != null)
        api = bindings.restore(world);
    } catch (IllegalArgumentException ex) {
      msg = "本地配置无效，请重新 /bb bind";
    }
  }
  void pair(Api target) {
    if (busy) {
      say("请等当前请求结束");
      return;
    }
    run(() -> target.call("pair", obj("slug", target.slug)), r -> {
      reset();
      api = target;
      pair = s(r, "device");
      until = System.currentTimeMillis() + 300000;
      String link = target.link() + "?pair=" + s(r, "code");
      msg = "网页授权码 " + s(r, "code");
      say(msg + "，授权链接已复制至剪贴板");
      say(link);
      GuiScreen.func_146275_d(link);
    });
  }
  <T> void run(Callable<T> call, Consumer<T> callback) {
    if (busy) {
      msg = "等待网络，请稍后重试";
      return;
    }
    int epoch = generation;
    busy = true;
    worker.execute(() -> {
      try {
        T value = call.call();
        results.add(() -> {
          if (epoch == generation) {
            busy = false;
            msg = "";
            failures = 0;
            callback.accept(value);
          }
        });
      } catch (Exception ex) {
        results.add(() -> {
          if (epoch == generation) {
            busy = false;
            msg = ex.getMessage() == null ? "网络错误" : ex.getMessage();
            if (msg.startsWith("HTTP 401") || msg.startsWith("HTTP 403")
                || msg.startsWith("HTTP 404")) {
              state = null;
              scene.clear();
              if (msg.startsWith("HTTP 401")) {
                api.token = "";
                msg = "授权过期，请 /bb login";
                save();
              }
            }
            if (msg.startsWith("HTTP 410"))
              pair = "";
            failures = Math.min(5, failures + 1);
            if (!(mc.field_71462_r instanceof Panel) && (failures == 1 || scene.tracking.isEmpty()))
              say(msg);
            next = System.currentTimeMillis() + Math.min(60000L, 5000L << (failures - 1));
          }
        });
      }
    });
  }
  void mutate(JsonObject data, java.awt.image.BufferedImage shot, Runnable done) {
    if (api == null || api.token.isEmpty()) {
      say(bindingHint());
      return;
    }
    Api a = api;
    if (!data.has("key"))
      data.addProperty("key", UUID.randomUUID().toString());
    run(
        ()
            -> {
          if (shot != null) {
            byte[] reply = a.request("/image/" + a.slug, Scene.jpeg(shot));
            data.addProperty("complete".equals(s(data, "op")) ? "after" : "screenshot",
                s(parse(new String(reply, "UTF-8")), "id"));
          }
          return a.call("w/" + a.slug, data);
        },
        result -> {
          next = 0;
          done.run();
        });
  }
  JsonObject task(String id) {
    if (state != null)
      for (JsonElement item : state.getAsJsonArray("tasks"))
        if (id.equals(s(item.getAsJsonObject(), "id")))
          return item.getAsJsonObject();
    return null;
  }
  void show(boolean capture) {
    if (api == null || api.token.isEmpty()) {
      say(bindingHint());
      return;
    }
    if (capture)
      scene.request(new Panel(this));
    else
      mc.func_147108_a(new Panel(this));
    next = 0;
  }
  boolean chatEnabled() {
    return !"off".equals(config.getProperty(world + "chat"));
  }

  void history(boolean offline, String[] args) {
    if (api.token.isEmpty()) {
      say(bindingHint());
      return;
    }
    if (offline && args.length == 1) {
      if (feed.report == null) {
        say(feed.unavailable ? "当前无法获取简报" : "正在同步简报，请稍后再试");
        return;
      }
      List<String> lines = Activity.digest(feed.report, true);
      if (lines.isEmpty())
        say("离线期间没有新动态");
      else
        lines.forEach(this::say);
      return;
    }
    int page;
    try {
      page = args.length < 2 ? 1 : Integer.parseInt(args[1]);
    } catch (NumberFormatException ex) {
      say("页码应为正整数");
      return;
    }
    JsonObject request = feed.history(offline, page);
    Api a = api;
    if (busy) {
      say("请等当前请求结束");
      return;
    }
    run(() -> a.call("w/" + a.slug, request), res -> {
      if (!offline)
        feed.rememberPage(res);
      JsonArray rows = res.getAsJsonArray("events");
      if (rows.size() == 0) {
        say("本页没有动态");
        return;
      }
      say((offline ? "离线记录" : "近期动态") + " · 第 " + page + " 页");
      for (JsonElement row : rows) say(Activity.event(row.getAsJsonObject(), true));
      if (yes(res, "more"))
        say("下一页 /bb " + (offline ? "report " : "history ") + (page + 1));
    });
  }

  void listen(long time) {
    Activity current = feed;
    if (api == null || api.token.isEmpty() || current.waiting || current.unavailable
        || time < current.retry)
      return;
    current.waiting = true;
    JsonObject request = current.poll();
    Api client = api;
    feedWorker.execute(() -> {
      try {
        JsonObject reply = client.call("w/" + client.slug, request);
        // Decode on the IO thread. Only validated output reaches the game tick.
        long end = reply.get("end").getAsLong();
        if (end < current.seen)
          throw new IOException("动态序号异常");
        List<String> lines = current.messages(reply);
        results.add(() -> {
          if (current != feed || client.token.isEmpty())
            return;
          current.waiting = false;
          current.failures = 0;
          boolean changed = current.seen >= 0 && end > current.seen;
          if (current.seen < 0 || chatEnabled())
            lines.forEach(this::say);
          current.delivered(reply);
          if (changed)
            next = 0;
        });
      } catch (Exception ex) {
        String reason = String.valueOf(ex.getMessage());
        results.add(() -> {
          if (current != feed || client.token.isEmpty())
            return;
          current.waiting = false;
          if (reason.startsWith("HTTP 401") || reason.startsWith("HTTP 403")) {
            current.unavailable = true;
            say("动态授权已失效，请检查工作区权限或使用 /bb login");
          } else if (reason.startsWith("HTTP 422") || reason.startsWith("HTTP 404")) {
            current.unavailable = true;
            say("工作区暂不支持动态，请确认服务端已升级");
          } else {
            current.failures = Math.min(5, current.failures + 1);
            current.retry =
                System.currentTimeMillis() + Math.min(60000L, 4000L << (current.failures - 1));
            if (current.failures == 2 && chatEnabled())
              say("工作区动态暂时离线，正在自动重连");
          }
        });
      }
    });
  }

  @SubscribeEvent
  public void tick(TickEvent.ClientTickEvent e) {
    if (e.phase != TickEvent.Phase.END)
      return;
    if (mc.field_71439_g == null || mc.field_71441_e == null) {
      if (!world.isEmpty())
        switchWorld("");
      return;
    }
    String id = mc.func_71401_C() != null ? "local:" + mc.func_71401_C().func_71270_I()
        : mc.func_147104_D() != null      ? "server:" + mc.func_147104_D().field_78845_b
                                          : "";
    id = BindingStore.normalize(id);
    if (!world.equals(id))
      switchWorld(id);
    Runnable r;
    while ((r = results.poll()) != null) r.run();
    boolean pressed = open.func_151468_f(), fast = quick.func_151468_f();
    if (mc.field_71462_r == null && (pressed || fast))
      show(fast || GuiScreen.func_146272_n());
    long time = System.currentTimeMillis();
    listen(time);
    if (api == null || busy || time < next)
      return;
    Api a = api;
    next = time + 5000;
    if (!pair.isEmpty()) {
      if (time > until) {
        pair = "";
        say("授权码过期，请 /bb login");
        return;
      }
      String code = pair;
      run(() -> a.call("redeem", obj("device", code)), res -> {
        if (res.has("token")) {
          pair = "";
          a.token = s(res, "token");
          save();
          say("已绑定 " + a.slug + " · " + s(res, "user"));
          next = 0;
        }
      });
    } else if (!a.token.isEmpty()
        && (mc.field_71462_r instanceof Panel || !scene.tracking.isEmpty())) {
      String revision = s(state, "revision");
      run(()
              -> a.call("w/" + a.slug,
                  obj("op", "read", "revision", revision.isEmpty() ? 0 : Long.parseLong(revision))),
          res -> {
            if (!yes(res, "unchanged")) {
              String notice = Awards.notice(state, res);
              state = res;
              if (!notice.isEmpty()) {
                msg = notice;
                say(notice);
              }
            }
            if (!scene.tracking.isEmpty()) {
              JsonObject t = task(scene.tracking);
              if (t == null || !s(t, "done").isEmpty() || t.get("context").isJsonNull())
                scene.clear();
            }
          });
    }
  }
}
