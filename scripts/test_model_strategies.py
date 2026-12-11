# -*- coding: utf-8 -*-
"""聚合策略对比：EASIEST / HARDEST / MEDIAN 回测指标。"""
import json
import sys
import urllib.error
import urllib.request

sys.stdout.reconfigure(encoding="utf-8")
BASE = "http://127.0.0.1:8080"
opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def call(method, path, token=None, body=None):
    req = urllib.request.Request(BASE + path,
                                 data=json.dumps(body).encode() if body is not None else None,
                                 method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    with opener.open(req, timeout=300) as resp:
        return json.loads(resp.read().decode("utf-8"))


login = call("POST", "/api/user/auth/login", body={"username": "admin", "password": "admin123"})
token = login["data"]["token"]
print("strategy   accuracy  precision recall  f1      auc     brier   mape")
for strategy in ("EASIEST", "HARDEST", "MEDIAN"):
    r = call("GET", "/api/recommend/evaluate/backtest?province=%E5%B9%BF%E4%B8%9C"
                     "&category=%E7%89%A9%E7%90%86%E7%B1%BB&targetYear=2025&sampleSize=300"
                     f"&strategy={strategy}", token)
    if r.get("code") != 0:
        print(strategy, "FAILED", r.get("message"))
        sys.exit(1)
    d = r["data"]
    m = d["metrics"]["combined"]
    assert d.get("aggregationStrategy") == strategy, d.get("aggregationStrategy")
    print(f"{strategy:9s}  {m['accuracy']:.4f}     {m['precision']:.4f}   {m['recall']:.4f}"
          f"  {m['f1']:.4f}  {m['auc']:.4f}  {m['brier']:.4f}  {d['cutoffMape']:.4f}")
print("全部通过")
