"""Local metadata retrieval. Authentication and ownership come from the library API."""
import hashlib
import http.client
import json
import re
import sqlite3
import subprocess
import sys
import threading
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

ROOT = Path(sys.argv[1]).resolve()
sys.path.insert(0, str(ROOT / "python-libs"))
import numpy as np
import onnxruntime as ort
import sqlite_vec
from tokenizers import Tokenizer

config = json.loads((ROOT / "config.json").read_text(encoding="utf-8-sig"))
api = urlsplit(config["api"])
if api.hostname != "127.0.0.1" or api.scheme != "http":
    raise ValueError("Expected local frame API")
model = ROOT / "models/model_quantized.onnx"
version = hashlib.sha256(model.read_bytes()).hexdigest()
options = ort.SessionOptions()
options.intra_op_num_threads = 3
encoder = ort.InferenceSession(str(model), options, providers=["CPUExecutionProvider"])
tokenizer = Tokenizer.from_file(str(ROOT / "models/tokenizer.json"))
tokenizer.enable_truncation(max_length=512)
locks = [threading.Lock() for _ in range(32)]
generation = threading.Lock()
pool = ThreadPoolExecutor(max_workers=4)


class Problem(Exception):
    def __init__(self, status, message):
        self.status, self.message = status, message


def get(cookie, route):
    with closing(http.client.HTTPConnection(api.hostname, api.port, timeout=20)) as client:
        client.request("GET", api.path + route, headers={"Cookie": cookie})
        response = client.getresponse()
        if response.status != 200:
            raise Problem(response.status, "请重新登录" if response.status == 401 else "素材已变更，请重新同步")
        return json.load(response)["data"]


def embed(text):
    tokens = tokenizer.encode(text)
    inputs = {name: np.array([values], dtype=np.int64) for name, values in (
        ("input_ids", tokens.ids), ("attention_mask", tokens.attention_mask),
        ("token_type_ids", tokens.type_ids))}
    vector = encoder.run(None, inputs)[0][0, 0]
    return (vector / np.linalg.norm(vector)).astype("<f4").tobytes()


def documents(item):
    tags = "、".join(t["name"] for t in item["tags"])
    header = " · ".join(filter(None, [item["title"], item.get("projectName") or "未归档",
                                     tags, item.get("tool"), item.get("model")]))
    yield header + "，时长 %.2f 秒，%s×%s" % (item["seconds"], item["width"], item["height"])
    for key, label in (("description", "说明"), ("prompt", "提示词"),
                       ("negativePrompt", "负面提示词"), ("parameters", "参数"),
                       ("seed", "种子"), ("generatedOn", "生成日期")):
        value = str(item.get(key) or "").strip()
        for i in range(0, len(value), 280):
            yield item["title"][:80] + " · " + label + "：" + value[i:i+320]
            if i + 320 >= len(value):
                break


def connect(owner):
    db = sqlite3.connect(ROOT / ("knowledge-%d.sqlite" % owner), timeout=30)
    db.enable_load_extension(True)
    sqlite_vec.load(db)
    db.enable_load_extension(False)
    db.executescript("""
        CREATE TABLE IF NOT EXISTS assets(id INTEGER PRIMARY KEY, title TEXT, digest TEXT);
        CREATE TABLE IF NOT EXISTS chunks(asset INTEGER, pos INTEGER, text TEXT, embedding BLOB,
            PRIMARY KEY(asset,pos));
        CREATE TABLE IF NOT EXISTS state(id INTEGER PRIMARY KEY, updated TEXT);
    """)
    return db


def sync(db, cookie, rebuild):
    ids = set()
    page = 1
    while True:
        result = get(cookie, "/assets?size=24&page=%d" % page)
        ids.update(row["id"] for row in result["items"])
        if len(ids) >= result["total"]:
            break
        if not result["items"]:
            raise Problem(409, "素材列表正在变化，请重试")
        page += 1
    items = list(pool.map(lambda i: get(cookie, "/assets/%d" % i), sorted(ids)))
    existing = dict(db.execute("SELECT id,digest FROM assets"))
    changed = 0
    with db:
        for removed in existing.keys() - ids:
            db.execute("DELETE FROM chunks WHERE asset=?", (removed,))
            db.execute("DELETE FROM assets WHERE id=?", (removed,))
        for item in items:
            parts = list(documents(item))
            digest = hashlib.sha256((version + json.dumps(parts)).encode()).hexdigest()
            aid = item["id"]
            if not rebuild and existing.get(aid) == digest:
                continue
            db.execute("DELETE FROM chunks WHERE asset=?", (aid,))
            db.execute("INSERT OR REPLACE INTO assets VALUES(?,?,?)", (aid, item["title"], digest))
            db.executemany("INSERT INTO chunks VALUES(?,?,?,?)",
                           ((aid, i, part, embed(part)) for i, part in enumerate(parts)))
            changed += 1
        now = datetime.now(timezone.utc).isoformat()
        db.execute("INSERT OR REPLACE INTO state VALUES(1,?)", (now,))
    rows = db.execute("""SELECT a.id,a.title,count(*) FROM assets a JOIN chunks c
                         ON c.asset=a.id GROUP BY a.id ORDER BY a.id DESC""").fetchall()
    return dict(total=len(rows), vectors=sum(row[2] for row in rows), updated=now,
                changed=changed, removed=len(existing.keys()-ids),
                items=[dict(id=i, title=t, count=n) for i,t,n in rows])


def retrieve(db, question):
    query = embed("为这个句子生成表示以用于检索相关文章：" + question)
    rows = db.execute("""SELECT a.id,a.title,c.text,1-vec_distance_cosine(c.embedding,?) AS score
                         FROM chunks c JOIN assets a ON c.asset=a.id ORDER BY score DESC,a.id,c.pos""", (query,))
    # Preserve explicit model names and file identifiers even when the semantic
    # score of a short, mostly numeric metadata line is low.
    terms = re.findall(r"[a-z0-9][a-z0-9_.-]{2,}", question.lower())
    ranked_rows = []
    for aid, title, text, score in rows:
        exact = any(term in text.lower() for term in terms)
        if score >= 0.45 or exact:
            ranked_rows.append((exact, score, aid, title, text))
    ranked_rows.sort(key=lambda row: (row[0], row[1]), reverse=True)
    hits = {}
    for exact, score, aid, title, text in ranked_rows:
        if ranked_rows[0][0] and not exact:
            continue
        if aid not in hits and len(hits) >= 3:
            continue
        if aid not in hits:
            hits[aid] = dict(id=aid, title=title, score=round(score, 3), passages=[])
        hit = hits[aid]
        if len(hit["passages"]) < 2 and score >= hit["score"] - 0.14:
            hit["passages"].append(text)
    ranked = list(hits.values())
    if ranked_rows and ranked_rows[0][0]:
        return ranked
    return [hit for hit in ranked if hit["score"] >= ranked[0]["score"] - 0.08]


def answer(question, hits):
    if not hits:
        return "当前素材记录中没有找到足够相关的依据。", "empty"
    evidence = [h["passages"] for h in hits]
    try:
        with generation:
            proc = subprocess.run([config["node"], str(Path(__file__).with_name("generate.mjs")), str(ROOT)],
                                  input=json.dumps(dict(question=question, evidence=evidence)).encode(),
                                  capture_output=True, timeout=100, check=True, creationflags=0x08000000)
        answers = json.loads(proc.stdout.decode("utf8").strip().splitlines()[-1])["answers"]
        if len(answers) != len(hits):
            raise ValueError("Incomplete response")
    except (OSError, ValueError, IndexError, KeyError, subprocess.SubprocessError):
        answers = [""] * len(hits)
    paragraphs = []
    generated = 0
    for i, (h, text) in enumerate(zip(hits, answers), 1):
        text = re.sub(r"\[\d+\]", "", text).strip()
        source = " ".join(h["passages"])
        overlap = any(text[j:j+3] in source for j in range(len(text)-2))
        numbers = re.findall(r"\d+(?:\.\d+)?", text)
        if len(text) >= 6 and overlap and all(n in source for n in numbers):
            generated += 1
        else:
            text = h["passages"][0]
        paragraphs.append(f"[{i}] {h['title']}\n{text}")
    return "\n\n".join(paragraphs), "qwen" if generated else "extract"


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, status, message, data=None):
        body = json.dumps(dict(code=0 if status == 200 else status, message=message, data=data),
                          ensure_ascii=False).encode()
        self.send_response(status)
        self.send_header("Content-Type","application/json; charset=utf-8")
        self.send_header("Cache-Control","no-store")
        self.send_header("Content-Length",str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        try:
            if self.headers.get("X-Frame-Request") != "1":
                raise Problem(403,"请求校验失败")
            if self.path not in ("/api/knowledge/sync", "/api/knowledge/rebuild", "/api/knowledge/ask"):
                raise Problem(404,"请求地址无效")
            size = int(self.headers.get("Content-Length", "0"))
            if not 0 <= size <= 8192:
                raise Problem(413,"问题过长")
            cookie = self.headers.get("Cookie","")
            owner = int(get(cookie,"/auth/me")["id"])
            ask = self.path.endswith("/ask")
            if ask:
                data = json.loads(self.rfile.read(size))
                question = data.get("question") if isinstance(data,dict) else None
                if not isinstance(question,str) or not 0 < len(question.strip()) <= 300:
                    raise Problem(400,"请输入 1 到 300 字的问题")
            with locks[owner % len(locks)], closing(connect(owner)) as db:
                result = sync(db,cookie,self.path.endswith("/rebuild"))
                if ask:
                    hits = retrieve(db,question)
            if ask:
                result["answer"], result["mode"] = answer(question,hits)
                result["sources"] = hits
            self.reply(200,"成功",result)
        except Problem as e:
            self.reply(e.status,e.message)
        except (ValueError, TypeError):
            self.reply(400,"请求格式有误")
        except Exception as e:
            print(type(e).__name__, flush=True)
            self.reply(503,"本机知识库暂时不可用，请检查服务后重试")


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1",18478),Handler).serve_forever()
