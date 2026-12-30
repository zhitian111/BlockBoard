import { chromium } from "playwright";
import { spawn, spawnSync } from "node:child_process";
import { mkdtempSync, rmSync, readFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { randomUUID } from "node:crypto";
import assert from "node:assert/strict";
import { once } from "node:events";
const root = mkdtempSync(tmpdir() + "/board-test-");
const env = {
  ...process.env,
  BB_ADDR: "127.0.0.1:18798",
  BB_DB: root + "/test.sqlite",
};
const exe = "../server/target/release/blockboard",
  password = randomUUID();
assert.equal(spawnSync(exe, ["Owner"], { env, input: password }).status, 0);
const proc = spawn(exe, [], { env, stdio: "inherit" });
let browser;
try {
  browser = await chromium.launch({
    executablePath: process.env.CHROME || "/usr/bin/chromium",
    headless: true,
  });
  const page = await browser.newPage();
  const errors = [];
  for (const p of [page]) p.on("pageerror", (e) => errors.push(e));
  async function login(p, user, action) {
    p.setDefaultTimeout(6000);
    await p.locator("input[autocomplete=username]").fill(user);
    await p.locator("input[type=password]").fill(password);
    await p.getByRole("button", { name: action, exact: true }).click();
  }
  function click(p, text) {
    return p.getByText(text, { exact: true }).first().click();
  }
  await page.goto("http://" + env.BB_ADDR + "/");
  await login(page, "Owner", "登录");
  await page.getByPlaceholder("GTNH 生存服").fill("GTNH 生存服");
  await page.getByPlaceholder("gtnh", { exact: true }).fill("demo");
  await click(page, "创建工作区");
  await click(page, "管理");
  await click(page, "添加标签");
  await page.getByPlaceholder("标签名称").fill("电力扩建");
  await click(page, "保存分类");
  await click(page, "工作区设置");
  await click(page, "成就包管理");
  const editor = page.getByLabel("成就包 JSON");
  await page.getByText("重新载入").waitFor();
  await editor.fill("{}");
  await click(page, "校验并预览");
  await page
    .locator("[role=status]")
    .filter({ hasText: "missing field" })
    .waitFor();
  const packFile = page.locator("input[type=file]");
  await packFile.setInputFiles("../packs/default.json");
  await click(page, "校验并预览");
  await page.getByText(/16 项成就/).waitFor();
  await click(page, "GTNH 模板");
  await click(page, "校验并预览");
  await page.getByText(/19 项成就/).waitFor();
  await click(page, "替换本区成就包");
  await page.getByText("成就包已应用").waitFor();
  await click(page, "关闭");
  await click(page, "＋ 新建任务");
  await page.getByPlaceholder("有什么要做的？").fill("更换能源仓");
  await page.locator("input[type=checkbox]").first().check();
  await page.getByPlaceholder("例如 一组铱锭").fill("一组铱");
  const photo = {
    name: "shot.png",
    mimeType: "image/png",
    buffer: Buffer.from(
      "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
      "base64",
    ),
  };
  await page.locator("input[type=file]").setInputFiles(photo);
  await click(page, "保存任务");
  await page.locator("article").waitFor();
  await page.screenshot({ path: "/tmp/blockboard-web.png" });
  await click(page, "工作区设置");
  await click(page, "生成单次邀请链接");
  const link = await page.locator("input[readonly]").inputValue();
  const b = await browser.newPage({ viewport: { width: 390, height: 844 } });
  b.on("pageerror", (e) => errors.push(e));
  await b.goto(link);
  await login(b, "Player", "注册并加入");
  await click(b, "认领");
  await b.getByText("Player · 进行中").waitFor();
  await b.screenshot({ path: "/tmp/blockboard-mobile.png" });
  assert(await b.evaluate(() => document.body.scrollWidth <= innerWidth));
  await b.locator("article").click();
  await b.locator("input[type=file]").setInputFiles(photo);
  await click(b, "完成");
  await b.locator("article").waitFor({ state: "detached" });
  await click(b, "贡献");
  await b.getByText(/Player 完成/).waitFor();
  await click(b, "编辑名片");
  await b.getByPlaceholder("个性签名").fill("夜班值守");
  await click(b, "保存名片");
  await b.getByText("夜班值守").waitFor();
  await click(b, "成就");
  await click(b, "佩戴称号");
  await b.getByText("摘下称号").waitFor();
  for (const name of [
    "专长",
    "日历",
    "回顾",
    "搭档",
    "趣味榜",
    "施工图",
    "流水",
    "年表",
  ]) {
    await click(b, name);
    assert(
      await b
        .locator(".modal")
        .evaluate((e) => e.scrollWidth <= e.clientWidth + 1),
      name + " overflow",
    );
  }
  await b.getByPlaceholder("例如 星门第一次点亮").fill("基地 <起步>");
  await click(b, "记录里程碑");
  await b.getByText(/基地 <起步>/).waitFor();
  const downloaded = b.waitForEvent("download");
  await click(b, "导出离线 HTML");
  const html = readFileSync(await (await downloaded).path(), "utf8");
  assert(
    html.includes("基地 &lt;起步&gt;") &&
      html.includes("data:image/jpeg;base64,"),
  );
  await click(b, "流水");
  await b
    .getByText(/Player 完成/)
    .first()
    .click();
  await b.getByLabel("前后对比").waitFor();
  await click(b, "← 返回贡献页");
  await b.locator(".tabs .active").filter({ hasText: "流水" }).waitFor();
  await click(page, "关闭");
  await page.reload();
  await click(page, "贡献");
  await click(page, "动态");
  await page
    .locator(".entry")
    .filter({ hasText: /Player.*认领.*更换能源仓/ })
    .waitFor();
  await page
    .locator(".entry")
    .filter({ hasText: /Player.*完成.*更换能源仓/ })
    .waitFor();
  await click(page, "流水");
  await click(page, "感谢");
  await page
    .locator(".entry small")
    .filter({ hasText: "Owner · 感谢" })
    .waitFor();
  await click(page, "档案");
  await page.getByLabel("查看成员").selectOption("Player");
  await page.screenshot({ path: "/tmp/blockboard-profile.png" });
  assert.deepEqual(errors, []);
  console.log(
    "PASS web / mobile / import / claim / comparison / achievements / profile / reactions / offline archive",
  );
} finally {
  if (browser) {
    for (const c of browser.contexts())
      for (const p of c.pages())
        await p.screenshot({ path: "/tmp/bb-last.png" });
    await browser.close();
  }
  proc.kill();
  if (proc.exitCode === null && proc.signalCode === null)
    await once(proc, "exit");
  rmSync(root, { recursive: true, force: true });
}
