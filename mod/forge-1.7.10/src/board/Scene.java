package board;

import static board.Api.*;
import static board.BlockBoard.mc;
import static org.lwjgl.opengl.GL11.*;

import com.google.gson.*;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import javax.imageio.ImageIO;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.*;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;

public class Scene {
  final BlockBoard bb;
  String tracking = "";
  boolean origin;
  Panel waiting;
  Scene(BlockBoard b) {
    bb = b;
  }
  void clear() {
    tracking = "";
    waiting = null;
  }
  void request(Panel p) {
    waiting = p;
    mc.func_147108_a(null);
  }
  static String dim() {
    return "" + mc.field_71439_g.field_71093_bK;
  }
  static JsonObject snapshot() {
    net.minecraft.client.entity.EntityClientPlayerMP p = mc.field_71439_g;
    JsonObject g =
        obj("dim", dim(), "mc", "1.7.10", "name", mc.field_71441_e.field_73011_w.func_80007_l(),
            "x", p.field_70165_t, "y", p.field_70121_D.field_72338_b, "z", p.field_70161_v, "yaw",
            p.field_70177_z, "pitch", p.field_70125_A, "pose",
            p.field_71075_bZ.field_75100_b ? "flying"
                : p.func_70093_af()        ? "sneaking"
                                           : "standing");
    MovingObjectPosition hit = mc.field_71476_x;
    if (hit != null && "BLOCK".equals(hit.field_72313_a.name())) {
      int x = hit.field_72311_b, y = hit.field_72312_c, z = hit.field_72309_d;
      g.add("target", obj("x", x, "y", y, "z", z));
      g.addProperty(
          "block", Block.field_149771_c.func_148750_c(mc.field_71441_e.func_147439_a(x, y, z)));
    }
    return g;
  }
  static byte[] jpeg(BufferedImage img) throws Exception {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    ImageIO.write(img, "jpeg", bytes);
    return bytes.toByteArray();
  }
  static BufferedImage capture() {
    int w = mc.field_71443_c, h = mc.field_71440_d;
    if (w <= 0 || h <= 0 || (long) w * h > 24000000)
      throw new IllegalArgumentException();
    ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4);
    glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, buf);
    double scale = Math.min(1, 1600.0 / Math.max(w, h));
    int a = Math.max(1, (int) (w * scale)), b = Math.max(1, (int) (h * scale));
    BufferedImage img = new BufferedImage(a, b, BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < b; y++)
      for (int x = 0; x < a; x++)
        img.setRGB(x, y, buf.getInt(4 * ((h - 1 - y * h / b) * w + x * w / a)) >>> 8);
    return img;
  }
  @SubscribeEvent
  public void frame(TickEvent.RenderTickEvent event) {
    if (waiting == null || event.phase != TickEvent.Phase.END || mc.field_71439_g == null
        || mc.field_71462_r != null)
      return;
    Panel panel = waiting;
    waiting = null;
    panel.context = snapshot();
    try {
      panel.picture = capture();
    } catch (Exception ex) {
      bb.msg = "截图失败，可提交文字和位置";
    }
    panel.captured();
    mc.func_147108_a(panel);
    panel.fields(s(panel.draft, "title"), s(panel.draft, "description"));
  }
  static double axis(JsonObject g, String key, boolean origin) {
    return !origin && g.has("target") && g.get("target").isJsonObject()
        ? g.getAsJsonObject("target").get(key).getAsDouble() + 0.5
        : g.get(key).getAsDouble();
  }
  static double distance(JsonObject g, boolean origin) {
    if (g == null || !dim().equals(s(g, "dim")))
      return Double.POSITIVE_INFINITY;
    double x = axis(g, "x", origin) - mc.field_71439_g.field_70165_t,
           y = axis(g, "y", origin) - mc.field_71439_g.field_70121_D.field_72338_b,
           z = axis(g, "z", origin) - mc.field_71439_g.field_70161_v;
    return Math.sqrt(x * x + y * y + z * z);
  }
  @SubscribeEvent
  public void direction(RenderGameOverlayEvent.Post event) {
    if (event.type != RenderGameOverlayEvent.ElementType.ALL || tracking.isEmpty()
        || mc.field_71439_g == null || mc.field_71462_r != null)
      return;
    JsonObject t = bb.task(tracking);
    if (t == null || !t.get("context").isJsonObject())
      return;
    JsonObject g = t.getAsJsonObject("context");
    String text = "目标维度 " + s(g, "dim");
    double d = distance(g, origin);
    if (Double.isFinite(d)) {
      double dx = axis(g, "x", origin) - mc.field_71439_g.field_70165_t;
      double dz = axis(g, "z", origin) - mc.field_71439_g.field_70161_v;
      double turn = Math.IEEEremainder(
          Math.toDegrees(Math.atan2(-dx, dz)) - mc.field_71439_g.field_70177_z, 360);
      int dy =
          (int) Math.round(axis(g, "y", origin) - mc.field_71439_g.field_70121_D.field_72338_b);
      String direction = Math.abs(turn) < 8
          ? "前方"
          : (turn < 0 ? "向左 " : "向右 ") + Math.round(Math.abs(turn)) + "°";
      text = (d < 2 ? "已到达" : direction) + "  " + Math.round(d) + " m   Y "
          + (dy >= 0 ? "+" : "") + dy;
      if (origin && d < 2) {
        long yaw = Math.round(
            Math.IEEEremainder(g.get("yaw").getAsDouble() - mc.field_71439_g.field_70177_z, 360));
        long pitch = Math.round(g.get("pitch").getAsDouble() - mc.field_71439_g.field_70125_A);
        text = Math.abs(yaw) < 2 && Math.abs(pitch) < 2 ? "已对准原视角"
                                                        : "原视角 " + (yaw < 0 ? "左转 " : "右转 ")
                + Math.abs(yaw) + "°  " + (pitch < 0 ? "抬头 " : "低头 ") + Math.abs(pitch) + "°";
      }
    }
    text = "#" + tracking + "   " + text;
    mc.field_71466_p.func_78261_a(text,
        (event.resolution.func_78326_a() - mc.field_71466_p.func_78256_a(text)) / 2, 8, 0x80ffd7);
  }
  @SubscribeEvent
  public void render(RenderWorldLastEvent event) {
    if (tracking.isEmpty() || mc.field_71439_g == null)
      return;
    JsonObject t = bb.task(tracking);
    if (t == null || t.get("context").isJsonNull())
      return;
    JsonObject g = t.getAsJsonObject("context");
    double d = distance(g, origin);
    if (!Double.isFinite(d))
      return;
    double x = axis(g, "x", origin) - RenderManager.field_78725_b,
           y = axis(g, "y", origin) - RenderManager.field_78726_c,
           z = axis(g, "z", origin) - RenderManager.field_78723_d;
    RenderManager rm = RenderManager.field_78727_a;
    glPushAttrib(GL_ALL_ATTRIB_BITS);
    glPushMatrix();
    try {
      glDisable(GL_DEPTH_TEST);
      glDepthMask(false);
      glDisable(GL_LIGHTING);
      glDisable(GL_FOG);
      if (d < 20 && !origin && g.has("target") && g.get("target").isJsonObject()) {
        glDisable(GL_TEXTURE_2D);
        glLineWidth(2);
        glColor4f(.2f, 1, .8f, 1);
        RenderGlobal.func_147590_a(
            AxisAlignedBB.func_72330_a(x - .51, y - .51, z - .51, x + .51, y + .51, z + .51), -1);
      }
      glEnable(GL_TEXTURE_2D);
      glColor4f(1, 1, 1, 1);
      double f = Math.min(1, 48 / Math.max(d, 1));
      glTranslated(x * f, (y + 1) * f, z * f);
      glRotatef(-rm.field_78735_i, 0, 1, 0);
      glRotatef(rm.field_78732_j, 1, 0, 0);
      double scale = Math.max(.022, Math.min(d, 48) * .002);
      glScaled(-scale, -scale, scale);
      String title = mc.field_71466_p.func_78269_a(s(t, "title"), 130) + "  " + Math.round(d) + "m";
      if (origin)
        title += "  " + Math.round(g.get("yaw").getAsDouble()) + "° / "
            + Math.round(g.get("pitch").getAsDouble()) + "°";
      mc.field_71466_p.func_78261_a(title, -mc.field_71466_p.func_78256_a(title) / 2, 0, 0x69ffce);
    } finally {
      glPopMatrix();
      glPopAttrib();
    }
  }
}
