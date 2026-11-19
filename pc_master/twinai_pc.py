#!/usr/bin/env python3
"""TwinAI PC Master — a lightweight Windows/Linux/macOS controller for TwinAI Warehouse.

Uses only Python's standard library. It stores only the Warehouse endpoint and bearer token;
chat history, models, skills, projects and long-term memory remain on the Warehouse device.
"""
from __future__ import annotations
import argparse
import json
import os
import sys
import urllib.error
import urllib.request
from pathlib import Path

API = "/v1"

def config_path() -> Path:
    if os.name == "nt":
        base = Path(os.environ.get("APPDATA", Path.home()))
    else:
        base = Path(os.environ.get("XDG_CONFIG_HOME", Path.home() / ".config"))
    return base / "TwinAI" / "pc_master.json"

class Warehouse:
    def __init__(self, host: str, port: int, token: str = ""):
        self.host, self.port, self.token = host, port, token

    @property
    def base(self) -> str:
        return f"http://{self.host}:{self.port}"

    def request(self, path: str, method: str = "GET", payload: dict | None = None):
        data = json.dumps(payload).encode() if payload is not None else None
        headers = {"Content-Type": "application/json"}
        if self.token:
            headers["Authorization"] = f"Bearer {self.token}"
        req = urllib.request.Request(self.base + path, data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=180) as response:
                return response.read().decode("utf-8")
        except urllib.error.HTTPError as exc:
            detail = exc.read().decode("utf-8", "replace")[:300]
            raise RuntimeError(f"Warehouse HTTP {exc.code}: {detail}") from exc
        except (urllib.error.URLError, TimeoutError) as exc:
            raise RuntimeError(f"Warehouse недоступен: {exc}") from exc

    def json(self, path: str, method: str = "GET", payload: dict | None = None) -> dict:
        raw = self.request(path, method, payload)
        return json.loads(raw or "{}")

    def chat(self, message: str) -> None:
        data = json.dumps({"message": message}).encode()
        req = urllib.request.Request(self.base + API + "/chat/stream", data=data,
            headers={"Content-Type": "application/json", "Authorization": f"Bearer {self.token}"}, method="POST")
        try:
            with urllib.request.urlopen(req, timeout=600) as response:
                for raw in response:
                    line = raw.decode("utf-8", "replace").strip()
                    if not line.startswith("data:"):
                        continue
                    item = json.loads(line[5:].strip())
                    if item.get("error"):
                        raise RuntimeError(item["error"])
                    if item.get("done"):
                        break
                    chunk = item.get("t", "")
                    if chunk:
                        print(chunk, end="", flush=True)
            print()
        except urllib.error.HTTPError as exc:
            raise RuntimeError(f"Warehouse HTTP {exc.code}: {exc.read().decode('utf-8','replace')[:300]}") from exc


def load_config() -> dict:
    p = config_path()
    if not p.exists():
        raise RuntimeError("Сначала выполните: python twinai_pc.py pair --host IP_СКЛАДА --code КОД")
    return json.loads(p.read_text(encoding="utf-8"))

def save_config(host: str, port: int, token: str) -> None:
    p = config_path()
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps({"host": host, "port": port, "token": token}, indent=2), encoding="utf-8")
    try:
        p.chmod(0o600)
    except OSError:
        pass

def connected(args) -> Warehouse:
    cfg = load_config()
    return Warehouse(cfg["host"], int(cfg.get("port", 8765)), cfg["token"])

def main() -> int:
    parser = argparse.ArgumentParser(description="TwinAI PC Master — управление удалённым Warehouse")
    sub = parser.add_subparsers(dest="cmd", required=True)
    pair = sub.add_parser("pair", help="привязать этот ПК к Warehouse")
    pair.add_argument("--host", required=True); pair.add_argument("--port", type=int, default=8765); pair.add_argument("--code", required=True)
    sub.add_parser("status", help="проверить Warehouse")
    chat = sub.add_parser("chat", help="отправить сообщение TwinAI"); chat.add_argument("message", nargs="+")
    sub.add_parser("history", help="показать последние сообщения")
    skill = sub.add_parser("teach", help="сохранить навык на Warehouse")
    skill.add_argument("--name", required=True); skill.add_argument("--instructions", required=True); skill.add_argument("--tags", default="")
    task = sub.add_parser("task", help="передать агенту многошаговую задачу"); task.add_argument("prompt", nargs="+")
    sub.add_parser("projects", help="показать файлы проектов на Warehouse")
    sub.add_parser("unpair", help="удалить сохранённый ключ доступа с этого ПК")
    args = parser.parse_args()
    try:
        if args.cmd == "pair":
            wh = Warehouse(args.host, args.port)
            result = wh.json(API + "/pairing/request", "POST", {"code": args.code, "device": f"PC-{os.uname().nodename if hasattr(os, 'uname') else 'Windows'}"})
            save_config(args.host, args.port, result["token"])
            print("ПК привязан. Ключ сохранён локально; история и память остаются на Warehouse.")
            return 0
        if args.cmd == "unpair":
            p = config_path()
            if p.exists(): p.unlink()
            print("Локальный ключ удалён. Для отзыва доступа на Warehouse используйте «Отозвать все устройства».")
            return 0
        wh = connected(args)
        if args.cmd == "status":
            print(json.dumps(wh.json(API + "/status"), ensure_ascii=False, indent=2))
        elif args.cmd == "chat":
            wh.chat(" ".join(args.message))
        elif args.cmd == "history":
            for item in wh.json(API + "/history").get("messages", []):
                print(f"[{item.get('role','?')}] {item.get('content','')}")
        elif args.cmd == "teach":
            result = wh.json(API + "/skills", "POST", {"name": args.name, "instructions": args.instructions, "tags": args.tags})
            print("Навык сохранён на Warehouse:", result.get("id", "OK"))
        elif args.cmd == "task":
            result = wh.json(API + "/tasks", "POST", {"prompt": " ".join(args.prompt)})
            print(json.dumps(result, ensure_ascii=False, indent=2))
        elif args.cmd == "projects":
            for item in wh.json(API + "/projects").get("files", []): print(item)
        return 0
    except Exception as exc:
        print(f"TwinAI PC: {exc}", file=sys.stderr)
        return 2

if __name__ == "__main__":
    raise SystemExit(main())
