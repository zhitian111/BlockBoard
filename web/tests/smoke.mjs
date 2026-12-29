import { chromium } from "playwright";
import { spawn, spawnSync } from "node:child_process";
import { mkdtempSync, rmSync } from "node:fs";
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
  await click(page, "＋ 新建任务");
  await page.getByPlaceholder("有什么要做的？").fill("更换能源仓");
  await page.locator("input[type=checkbox]").first().check();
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
  await b.locator(".check").click();
  await b.locator("article").waitFor({ state: "detached" });
  await click(b, "完成记录");
  await b.getByText(/Player 完成/).waitFor();
  assert.equal(errors.length, 0);
  console.log("PASS web / mobile / invite / label / create / claim / complete");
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
