# -*- coding: utf-8 -*-
"""任务8：志愿智能推荐接口验证脚本（考生档案 + 偏好 + 概率内核 -> 冲稳保分层）。"""
import json
import urllib.parse
import urllib.request

BASE = "http://127.0.0.1:8080"
opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def call(method, path, token=None, body=None):
    url = BASE + path
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with opener.open(req, timeout=120) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        return {"code": e.code, "message": e.read().decode("utf-8")[:300]}


fails = []


def check(name, cond, detail=""):
    print(("  PASS  " if cond else "  FAIL  ") + name + ("  " + detail if detail else ""))
    if not cond:
        fails.append(name)


print("=== 登录 ===")
r = call("POST", "/api/user/auth/login", body={"username": "stu001", "password": "654321"})
token = r["data"]["token"]
print("  token 长度", len(token))

print("\n=== 模块8 考生档案联动 ===")
call("PUT", "/api/user/profile", token, {"realName": "测试考生", "province": "广东", "examYear": 2025,
                                          "category": "物理类", "subjectChoice": "物理+化学+生物",
                                          "score": 600, "rankNo": 26988, "targetBatch": "本科批"})
r = call("POST", "/api/recommend/recommendation", token, {})
rec = r["data"] if r.get("code") == 0 else None
check("从考生档案读取并生成推荐", rec is not None and rec["candidate"].get("fromProfile") is True,
      r.get("message") or f"考生位次={rec['candidate']['rank']}")
if rec:
    check("档案分数换算位次正确", rec["candidate"]["rank"] == 26988, f"rank={rec['candidate']['rank']}")
    total = sum(rec["layers"][k]["count"] for k in ("chong", "wen", "bao"))
    check("返回冲稳保三层推荐", total > 0,
          f"冲={rec['layers']['chong']['count']} 稳={rec['layers']['wen']['count']} 保={rec['layers']['bao']['count']}"
          f"，候选池={rec['candidatePool']}，命中={rec['matchedCount']}")

print("\n=== 模块8 偏好过滤 ===")
body = {"province": "广东", "category": "物理类", "examYear": 2025, "score": 600,
        "majorKeyword": "计算机", "limitPerLayer": 5}
r = call("POST", "/api/recommend/recommendation", token, body)
rec = r["data"] if r.get("code") == 0 else None
all_items = []
if rec:
    for key in ("chong", "wen", "bao"):
        all_items.extend(rec["layers"][key]["items"])
check("专业关键字过滤(计算机)", rec is not None and len(all_items) > 0
      and all("计算机" in x["majorName"] for x in all_items), f"共 {len(all_items)} 条")
if all_items:
    x = all_items[0]
    print(f"      示例：{x['schoolName']} {x['majorName']} {x['batch']} | 概率={x['probabilityPercent']}% "
          f"分档={x['bucket']} | 基准{x['baseYear']}年 {x['baseMinScore']}分/{x['baseMinRank']}位")
    check("推荐项含完整字段", all(k in x for k in ("schoolName", "majorName", "probability", "bucket",
                                                  "predictedRank", "baseMinRank", "schoolProvince")))

r = call("POST", "/api/recommend/recommendation", token,
         {**body, "is985": 1, "limitPerLayer": 10})
rec = r["data"] if r.get("code") == 0 else None
items = [x for k in ("chong", "wen", "bao") for x in (rec["layers"][k]["items"] if rec else [])]
check("985 过滤", rec is not None and len(items) > 0 and all(x["is985"] == 1 for x in items),
      f"{len(items)} 条")

r = call("POST", "/api/recommend/recommendation", token,
         {**body, "schoolProvince": "广东", "limitPerLayer": 10})
rec = r["data"] if r.get("code") == 0 else None
items = [x for k in ("chong", "wen", "bao") for x in (rec["layers"][k]["items"] if rec else [])]
check("地域偏好过滤(院校在广东)", rec is not None and len(items) > 0
      and all(x["schoolProvince"] == "广东" for x in items), f"{len(items)} 条")

r = call("POST", "/api/recommend/recommendation", token, {**body, "batch": "本科批", "limitPerLayer": 3})
rec = r["data"] if r.get("code") == 0 else None
counts = [rec["layers"][k]["count"] for k in ("chong", "wen", "bao")] if rec else []
check("每档数量限制生效", rec is not None and all(c <= 3 for c in counts), f"{counts}")

r = call("POST", "/api/recommend/recommendation", token, {**body, "majorKeyword": "不存在的专业xyz"})
check("无匹配时给出友好提示", r.get("code") != 0, f"message={r.get('message')}")

r = call("POST", "/api/recommend/recommendation", token, {**body, "excludeSpecial": True})
check("排除高收费项目可用", r.get("code") == 0, f"matched={r['data']['matchedCount'] if r.get('code') == 0 else r.get('message')}")

print("\n=== 历史年份补齐 ===")
# 深圳大学软件工程在 2024 年数据中缺失、2023 年只有“腾班”数据；候选池应回退到最近有数据的年份
r = call("POST", "/api/recommend/recommendation", token, {
    "province": "广东", "category": "物理类", "examYear": 2025, "score": 600, "rank": 26988,
    "majorKeyword": "软件工程", "schoolKeyword": "深圳大学", "batch": "本科批", "limitPerLayer": 6
})
rec = r["data"] if r.get("code") == 0 else None
items = [x for k in ("chong", "wen", "bao") for x in (rec["layers"][k]["items"] if rec else [])]
check("院校+专业只在历史年份有数据时仍可命中", rec is not None and len(items) >= 1
      and all(x.get("baseYear", 0) <= 2023 for x in items),
      r.get("message") or f"baseYears={[x.get('baseYear') for x in items]}")

print("\n=== 选科要求提示 ===")
r = call("POST", "/api/recommend/recommendation", token, {
    "province": "广东", "category": "物理类", "examYear": 2025, "score": 478, "rank": 17178,
    "majorKeyword": "数学类", "schoolKeyword": "北京大学", "batch": "本科批",
    "subjectRequirement": "首选物理，再选不限", "limitPerLayer": 6
})
msg = r.get("message") or ""
check("选科要求不一致时提示实际要求", r.get("code") != 0 and "再选化学" in msg and "不一致" in msg, msg)
r = call("POST", "/api/recommend/recommendation", token, {
    "province": "广东", "category": "物理类", "examYear": 2025, "score": 478, "rank": 17178,
    "majorKeyword": "数学类", "schoolKeyword": "北京大学", "batch": "本科批",
    "subjectRequirement": "首选物理，再选化学", "limitPerLayer": 6
})
check("选科要求与实际要求一致时可命中", r.get("code") == 0, r.get("message"))

print("\n=== 鉴权 ===")
r = call("POST", "/api/recommend/recommendation", None, body)
check("游客可只读生成推荐（fromProfile=False）",
      r.get("code") == 0 and r.get("data", {}).get("candidate", {}).get("fromProfile") is False,
      f"code={r.get('code')}")

print("\n" + ("全部通过" if not fails else "失败项: " + ", ".join(fails)))
