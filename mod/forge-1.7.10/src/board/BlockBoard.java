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
import java.nio.file.attribute.PosixFilePermissions;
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

@Mod(modid = "blockboard", name = "BlockBoard", version = "0.1.0", acceptableRemoteVersions = "*")
public class BlockBoard {
  final KeyBinding open = new KeyBinding("BlockBoard • 任务池", 37, "BlockBoard");
  final KeyBinding quick = new KeyBinding("BlockBoard • 快速记录", 0, "BlockBoard");
  static final Minecraft mc = Minecraft.func_71410_x();
  final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "BlockBoard IO");
    t.setDaemon(true);
    return t;
  });
  final Queue<Runnable> results = new ConcurrentLinkedQueue<>();
  final Scene scene = new Scene(this);
  final Properties config = new Properties();
  String world = "", msg = "", pair = "";
  JsonObject state;
  Api api;
  int generation;
  long next, until;
  boolean busy;
  int failures;
  Path configFile;
  @Mod.EventHandler
  public void init(FMLInitializationEvent e) {
    configFile = mc.field_71412_D.toPath().resolve("config/blockboard.properties");
    if (Files.exists(configFile))
      try (InputStream stream = Files.newInputStream(configFile)) {
        config.load(stream);
      } catch (IOException ex) {
        msg = "无法读取配置";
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
        return "/bb bind <url> [SHA256] | open | login | logout | unbind | status | add <标题>";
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
            say("先输入 /bb bind <工作区链接>");
          else if (op.equals("login"))
            pair(new Api(api.link(), api.pin));
          else if (op.equals("logout") || op.equals("unbind")) {
            Api old = api;
            if (!old.token.isEmpty())
              worker.execute(() -> {
                try {
                  old.call("logout", obj());
                } catch (Exception ignored) {
                }
              });
            reset();
            if (op.equals("logout"))
              api = new Api(old.link(), old.pin);
            save();
            say("本地授权已清除，可在网页撤销全部设备");
          } else if (op.equals("status"))
            say(api.link() + " " + s(state, "user") + " " + msg);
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
  void save() {
    for (String k : new String[] {"url", "pin", "token"}) config.remove(world + k);
    if (api != null) {
      config.setProperty(world + "url", api.link());
      config.setProperty(world + "pin", api.pin);
      if (configFile.getFileSystem().supportedFileAttributeViews().contains("posix"))
        config.setProperty(world + "token", api.token);
    }
    try {
      Path tmp = Files.createTempFile(configFile.getParent(), "bb", ".tmp");
      if (tmp.getFileSystem().supportedFileAttributeViews().contains("posix"))
        Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-------"));
      try (OutputStream out = Files.newOutputStream(tmp)) {
        config.store(out, "BlockBoard - private");
      }
      Files.move(tmp, configFile, StandardCopyOption.REPLACE_EXISTING);
    } catch (Exception ex) {
      say("配置写入失败，仅本次有效");
    }
  }
  void reset() {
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
    String url = config.getProperty(id + "url");
    try {
      if (url != null) {
        api = new Api(url, config.getProperty(id + "pin", ""));
        api.token = config.getProperty(id + "token", "");
      }
    } catch (Exception ex) {
      msg = "本地配置无效";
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
      say("请先绑定工作区");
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
            data.addProperty("screenshot", s(parse(new String(reply, "UTF-8")), "id"));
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
      say(msg.isEmpty() ? "先输入 /bb bind <工作区链接>" : msg);
      return;
    }
    if (capture)
      scene.request(new Panel(this));
    else
      mc.func_147108_a(new Panel(this));
    next = 0;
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
    if (!world.equals(id))
      switchWorld(id);
    Runnable r;
    while ((r = results.poll()) != null) r.run();
    boolean pressed = open.func_151468_f(), fast = quick.func_151468_f();
    if (mc.field_71462_r == null && (pressed || fast))
      show(fast || GuiScreen.func_146272_n());
    long time = System.currentTimeMillis();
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
            if (!yes(res, "unchanged"))
              state = res;
            if (!scene.tracking.isEmpty()) {
              JsonObject t = task(scene.tracking);
              if (t == null || !s(t, "done").isEmpty() || t.get("context").isJsonNull())
                scene.clear();
            }
          });
    }
  }
}
