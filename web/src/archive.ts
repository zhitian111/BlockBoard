type Entry = {
  title: string;
  note: string;
  photo?: string | null;
  time: number;
};
async function thumbnail(url: string) {
  const r = await fetch(url, { signal: AbortSignal.timeout(15000) });
  if (!r.ok) throw Error("缩略图读取失败，请重试或取消附图");
  const blob = await r.blob();
  return new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(Error("图片读取失败"));
    reader.onload = () => resolve(String(reader.result));
    reader.readAsDataURL(blob);
  });
}
export async function archive(
  name: string,
  events: Entry[],
  day: (s: number) => string,
  img: (id: string, size: string) => string,
  photos: boolean,
) {
  const doc = document.implementation.createHTMLDocument(name + " · 基地年表");
  const head = doc.createElement("meta");
  head.setAttribute("charset", "utf-8");
  doc.head.prepend(head);
  const style = doc.createElement("style");
  style.textContent =
    "body{max-width:760px;margin:3em auto;padding:1em;font:16px/1.6 system-ui;color:#133839;overflow-wrap:anywhere}section{border-left:3px solid #19aa84;padding:1em;break-inside:avoid}h2{font-size:18px;margin:0}p{margin:0 0 5px;color:#427771}img{max-width:100%}";
  doc.head.append(style);
  const title = doc.createElement("h1");
  title.textContent = doc.title;
  doc.body.append(title);
  const images = new Map<string, string>();
  for (const e of events) {
    const section = doc.createElement("section");
    const h = doc.createElement("h2"),
      p = doc.createElement("p");
    h.textContent = e.title;
    p.textContent = day(e.time) + " · " + e.note;
    section.append(p, h);
    if (photos && e.photo) {
      if (!images.has(e.photo))
        images.set(e.photo, await thumbnail(img(e.photo, "thumb")));
      const photo = doc.createElement("img");
      photo.src = images.get(e.photo)!;
      section.append(photo);
    }
    doc.body.append(section);
  }
  const a = document.createElement("a");
  a.href = URL.createObjectURL(
    new Blob(["<!doctype html>", doc.documentElement.outerHTML], {
      type: "text/html;charset=utf-8",
    }),
  );
  a.download = "BlockBoard-history.html";
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 2000);
}
