"""Run against a temporary database. No remote account or game is used."""
import base64
import concurrent.futures
import http.client
import json
import os
import secrets
import socket
import subprocess
import tempfile
import time
from pathlib import Path

exe = Path(__file__).resolve().parents[1] / "target/release/blockboard"
tmp = tempfile.TemporaryDirectory()
with socket.socket() as sock:
    sock.bind(("127.0.0.1", 0))
    port = sock.getsockname()[1]
env = dict(os.environ, BB_ADDR=f"127.0.0.1:{port}", BB_DB=tmp.name+"/db")
password = secrets.token_hex(12)
subprocess.run([exe, "owner"], input=password.encode(), env=env, check=True)

def request(path, data=None, auth="", status=200):
    h = {"X-BlockBoard": "1"}
    if auth:
        h["Cookie" if auth.startswith("bb=") else "Authorization"] = auth
    c = http.client.HTTPConnection("127.0.0.1", port, timeout=8)
    body = json.dumps(data).encode() if isinstance(data,dict) else data
    c.request("POST" if data is not None else "GET", path, body, h)
    r = c.getresponse()
    raw = r.read()
    c.close()
    assert r.status in (status if isinstance(status,tuple) else [status]), (path,r.status,raw[:80])
    if r.getheader("Set-Cookie"):
        return r.getheader("Set-Cookie").split(";")[0]
    return json.loads(raw) if raw.startswith(b"{") else raw

def api(path, data, *args):
    return request("/api/v1/"+path,data,*args)

def command(who,op,status=200,**params):
    return api("w/demo",dict(op=op,key=secrets.token_hex(10),**params),who,status)

def start():
    proc = subprocess.Popen([exe],env=env)
    for _ in range(100):
        try:
            request("/")
            return proc
        except ConnectionRefusedError:
            time.sleep(.04)
    proc.terminate()
    raise RuntimeError("server failed to start")

proc = start()
try:
    a = api("login",dict(user="owner",password=password))
    for w in ["demo","other"]:
        api("create",dict(slug=w,name=w),a)
    code = command(a,"invite")["code"]
    b = api("register",dict(code=code,user="Ben",password=password))
    api("register",dict(code=code,user="Jane",password=password),"",403)
    api("w/other",dict(op="read"),b,403)
    pair = api("pair",dict(slug="demo"))
    assert api("redeem",pair)["pending"]
    api("approve",dict(slug="demo",code=pair["code"]),b)
    device = "Bearer "+api("redeem",pair)["token"]
    api("redeem",pair,"",410)
    api("w/other",dict(op="read"),device,403)
    rev = command(a,"read")["revision"]
    command(a,"labels",revision=rev,labels=[dict(id="x",name="电力",color="#008888",pinned=True)])
    png = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")
    img = request("/image/demo",png,a)["id"]
    assert request("/image/demo/"+img+"/thumb",None,device)[:2]==b"\xff\xd8"
    request("/image/other/"+img+"/full",None,a,404)
    task = command(a,"new",title="改造供电",reward="一组铱",labels=["x"],screenshot=img,context=dict(dim="0",x=0,y=10,z=-3,yaw=0,pitch=0))
    with concurrent.futures.ThreadPoolExecutor() as pool:
        claims = list(pool.map(lambda u:command(u,"claim",(200,409),**task),[a,device]))
    assert sum("id" in t for t in claims)==1
    index = int("error" in claims[0])
    actor,other = [a,device][index],[device,a][index]
    command(a,"edit",403,**claims[index],reward="反悔")
    command(other,"complete",403,**claims[index])
    photo=request("/image/demo",png,actor)["id"]
    stranger=request("/image/demo",png,other)["id"]
    command(actor,"complete",403,**claims[index],after=stranger)
    complete = dict(op="complete",after=photo,key=secrets.token_hex(10),**claims[index])
    first = api("w/demo",complete,actor)
    assert api("w/demo",complete,actor)==first
    task = command(other,"reopen",**first)
    command(other,"complete",**task)
    check=command(a,"read")
    history=command(device,"history")["events"]
    assert [e["kind"] for e in history]==["complete","reopen","complete","claim","new"]
    assert not api("w/other",dict(op="history"),a)["events"]
    assert check["credits"][-1]["after"]==photo and "after" not in check["credits"][0]
    assert len(check["credits"])==2 and len({i["user"] for i in check["credits"]})==2
    command(actor,"react",403,id=1,round=1,kind="感谢")
    command(other,"react",id=1,round=1,kind="感谢")
    command(other,"react",id=1,round=1,kind="漂亮")
    assert [r["kind"] for c in command(a,"read")["credits"] for r in c["reactions"]]==["漂亮"]
    command(a,"milestone",time=int(time.time()),title="星门落成")
    check=command(a,"read")
    assert check["milestones"][0]["title"]=="星门落成"
    command(b,"removeMilestone",403,id=check["milestones"][0]["id"])
    command(device,"pack",403)
    command(b,"previewPack",403,source="{}")
    pack = command(a,"pack")["pack"]
    def preview():
        return command(a,"previewPack",source=json.dumps(pack))
    rule = dict(id="power",name="电工",metric="total",label="电力",goal=1,title="首席电工")
    pack["achievements"].extend([rule,rule])
    assert "problem" in preview()
    pack["achievements"].pop()
    rule["label"]="错别字"
    assert "错别字" in preview()["problem"]
    rule["label"]="电力"
    assert preview()["count"]==len(pack["achievements"])
    command(a,"savePack",409,revision=0,source=json.dumps(pack))
    command(a,"savePack",revision=check["revision"],source=json.dumps(pack))
    check=command(b,"read")
    assert all(p["badges"][-1]["unlocked"] and p["badges"][-1]["value"]==1 for p in check["awards"]["players"])
    command(device,"equip",403,badge="century")
    command(device,"equip",badge="power")
    command(b,"profile",avatar="电",signature="今天不停电")
    check=command(b,"read")
    assert next(p for p in check["awards"]["players"] if p["user"]=="Ben")["title"]=="首席电工"
    command(a,"labels",revision=check["revision"],labels=[dict(check["labels"][0],name="新电力")])
    assert command(a,"pack")["pack"]["achievements"][-1]["label"]=="新电力"
    command(a,"labels",revision=command(a,"read")["revision"],labels=[])
    command(a,"new",title="另一个任务")
    command(device,"claim",id=2,version=1)
    assert command(a,"history")["events"][0]["honor"]=="首席电工"
    command(b,"gameJoin",403)
    command(b,"watch",403,after=0,wait=False)
    join=command(device,"gameJoin")
    assert join["total"]==0 and not join["events"]
    command(device,"watch",422,after=join["end"]+1,wait=False)
    with concurrent.futures.ThreadPoolExecutor() as pool:
        live=pool.submit(command,device,"watch",after=join["end"])
        time.sleep(.15)
        t=command(b,"new",title="补电力管线")
        event=live.result(timeout=3)
        assert event["events"][0]["kind"]=="new"
    # A reply lost before display can be fetched again, even after reconnect.
    assert command(device,"gameJoin")["total"]==1
    assert command(device,"watch",after=join["end"],wait=False)==event
    assert not command(device,"watch",after=event["end"],wait=False)["events"]
    command(device,"gameLeave",after=event["end"])
    t=command(a,"claim",**t)
    t=command(a,"complete",**t)
    proc.terminate()
    proc.wait()
    proc=start()
    report=command(device,"gameJoin")
    assert report["total"]==2 and report["mine"]==1 and report["players"]==1
    assert report["from"]<=report["to"] and report["start"]==event["end"]
    assert [e["kind"] for e in report["events"]]==["complete","claim"]
    for n in range(10):
        t=command(b,"edit",title="补电力管线"+str(n),**t)
    frozen=command(device,"history",start=report["start"],end=report["end"])
    assert frozen["events"]==report["events"]
    burst=command(device,"watch",after=report["end"])
    assert burst["total"]==10 and len(burst["events"])==3
    page=command(device,"history",start=report["end"],end=burst["end"])
    assert len(page["events"])==8 and page["more"]
    assert len(command(device,"history",start=report["end"],end=burst["end"],page=2)["events"])==2
    command(device,"gameLeave",after=burst["end"])
    command(device,"gameLeave",after=join["end"])
    assert command(device,"gameJoin")["total"]==0
    command(b,"delete",**t)
    assert all(not e["title"] for e in command(device,"history")["events"])
    print("PASS: long poll, replay, offline report, restart, pagination, stale device, redaction")
    command(a,"remove",user="Ben")
    command(device,"read",401)
    command(b,"read",403)
    proc.terminate()
    proc.wait()
    proc=start()
    board=command(a,"read")
    assert board["tasks"][0]["assignee"] is None and not board["tasks"][1]["labels"]
    assert len(board["credits"])==2
    assert all(c["labels"]==["x"] and c["title"]=="改造供电" and c["context"]["dim"]=="0" for c in board["credits"])
    print("PASS: accounts, invite, device, workspace isolation, images, labels, concurrent claim, history, revoke, restart")
finally:
    proc.terminate()
    proc.wait()
    tmp.cleanup()
