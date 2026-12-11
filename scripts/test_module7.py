# -*- coding: utf-8 -*-
"""任务7：志愿模拟填报接口验证脚本（方案 CRUD / 志愿项 / 拖拽排序 / 概率打标 / 权限）。"""
import json
import time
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


def login(username, password):
    r = call("POST", "/api/user/auth/login", body={"username": username, "password": password})
    return r["data"]["token"] if r.get("code") == 0 else None


print("=== 登录 ===")
token = login("stu001", "654321")
admin_token = login("admin", "admin123")
print("  stu001 token 长度", len(token or ""), " admin token 长度", len(admin_token or ""))

suffix = str(int(time.time()))[-5:]
plan_name = "测试方案" + suffix

print("\n=== 模块7 方案 CRUD ===")
r = call("POST", "/api/recommend/plan", token, {"name": plan_name, "province": "广东",
                                                "examYear": 2025, "category": "物理类",
                                                "score": 600})
plan = r["data"] if r.get("code") == 0 else None
check("创建方案", plan is not None and plan.get("id") and plan.get("status") == "DRAFT",
      f"id={plan.get('id')}" if plan else r.get("message"))
plan_id = plan["id"] if plan else None

r = call("GET", "/api/recommend/plan", token)
check("方案列表包含新方案", r.get("code") == 0 and any(p["id"] == plan_id for p in r["data"]),
      f"共 {len(r.get('data') or [])} 个方案")

r = call("PUT", f"/api/recommend/plan/{plan_id}", token, {"score": 600, "remark": "测试备注"})
check("更新方案", r.get("code") == 0 and r["data"].get("remark") == "测试备注")

print("\n=== 模块7 志愿项与概率打标 ===")
items = [
    {"schoolName": "深圳大学", "schoolCode": "10590", "majorName": "计算机科学与技术",
     "majorGroup": "（230）", "batch": "本科批", "subjectRequirement": "首选物理，再选化学"},
    {"schoolName": "广东工业大学", "schoolCode": "11845", "majorName": "计算机科学与技术",
     "majorGroup": "（201）", "batch": "本科批", "subjectRequirement": "首选物理，再选化学"},
    {"schoolName": "广州理工学院", "schoolName2": "", "majorName": "计算机科学与技术",
     "majorGroup": "（201）", "batch": "本科批", "subjectRequirement": "首选物理，再选化学"},
]
# 修正第三个（避免手误字段）
items[2] = {"schoolName": "广州理工学院", "majorName": "计算机科学与技术",
            "majorGroup": "（201）", "batch": "本科批", "subjectRequirement": "首选物理，再选化学"}

page_info = None
for it in items:
    r = call("POST", f"/api/recommend/plan/{plan_id}/item", token, it)
    if r.get("code") == 0:
        page_info = r["data"]
check("添加 3 个志愿项", page_info is not None and page_info["gradient"]["total"] == 3,
      f"total={page_info['gradient']['total'] if page_info else '?'}")

if page_info:
    detail = page_info
    for it in detail["items"]:
        print(f"      {it['sortOrder']}. {it['schoolName']} {it['majorName']} "
              f"概率={it.get('probability')} 分档={it.get('bucket')} 预测门槛={it.get('predictedRank')}")
    probs = [it.get("probability") for it in detail["items"]]
    check("每个志愿都有概率与分档", all(p is not None for p in probs)
          and all(it.get("bucket") for it in detail["items"]), f"{probs}")
    check("保底校概率明显高于冲刺校",
          detail["items"][2]["probability"] > detail["items"][0]["probability"],
          f"广州理工={detail['items'][2]['probability']} 深圳大学={detail['items'][0]['probability']}")
    check("冲稳保统计正确",
          detail["gradient"]["chong"] + detail["gradient"]["wen"] + detail["gradient"]["bao"] == 3,
          f"冲{detail['gradient']['chong']} 稳{detail['gradient']['wen']} 保{detail['gradient']['bao']}")

print("\n=== 模块7 顺序调整 ===")
ids = [it["id"] for it in detail["items"]]
r = call("POST", f"/api/recommend/plan/{plan_id}/sort", token, {"itemIds": list(reversed(ids))})
if r.get("code") == 0:
    sorted_items = r["data"]["items"]
    check("拖拽排序生效", [it["id"] for it in sorted_items] == list(reversed(ids))
          and [it["sortOrder"] for it in sorted_items] == [1, 2, 3],
          f"顺序={[it['sortOrder'] for it in sorted_items]}")
else:
    check("拖拽排序生效", False, r.get("message"))

print("\n=== 模块7 改分会触发全量重新评估 ===")
before = {it["id"]: it["probability"] for it in r["data"]["items"]} if r.get("code") == 0 else {}
r = call("PUT", f"/api/recommend/plan/{plan_id}", token, {"score": 650})
if r.get("code") == 0:
    after = {it["id"]: it["probability"] for it in r["data"]["items"]}
    improved = [i for i in before if before[i] is not None and after.get(i) is not None and after[i] >= before[i]]
    check("提高分数后概率上升", len(improved) >= 2, f"before={before} after={after}")
else:
    check("提高分数后概率上升", False, r.get("message"))

r = call("PUT", f"/api/recommend/plan/{plan_id}/item/{ids[0]}", token,
         {"schoolName": "深圳大学", "majorName": "软件工程", "majorGroup": "（230）", "batch": "本科批"})
updated = next((x for x in r["data"]["items"] if x["id"] == ids[0]), None) if r.get("code") == 0 else None
check("修改志愿项并重新评估", updated is not None and updated["majorName"] == "软件工程",
      r.get("message") or f"majorName={updated['majorName'] if updated else '?'}")

print("\n=== 模块7 删除与序号重排 ===")
r = call("DELETE", f"/api/recommend/plan/{plan_id}/item/{ids[2]}", token)
if r.get("code") == 0:
    orders = [it["sortOrder"] for it in r["data"]["items"]]
    check("删除志愿项后序号连续", orders == list(range(1, len(orders) + 1)), f"{orders}")
else:
    check("删除志愿项后序号连续", False, r.get("message"))

print("\n=== 模块7 确认提交与权限 ===")
r = call("POST", f"/api/recommend/plan/{plan_id}/submit", token)
check("考生确认提交", r.get("code") == 0 and r["data"]["status"] == "CONFIRMED",
      r.get("message") or "")
r = call("PUT", f"/api/recommend/plan/{plan_id}", token, {"score": 640})
check("已确认方案不可修改", r.get("code") != 0, f"message={r.get('message')}")
r = call("DELETE", f"/api/recommend/plan/{plan_id}", token)
check("已确认方案不可删除", r.get("code") != 0, f"message={r.get('message')}")

# 管理员不能确认提交、也不能访问他人方案
r = call("POST", "/api/recommend/plan", admin_token, {"name": "管理员测试方案" + suffix,
                                                      "province": "广东", "examYear": 2025,
                                                      "category": "物理类", "score": 600})
admin_plan = r["data"]["id"] if r.get("code") == 0 else None
if admin_plan:
    call("POST", f"/api/recommend/plan/{admin_plan}/item", admin_token,
         {"schoolName": "深圳大学", "majorName": "计算机科学与技术"})
    r = call("POST", f"/api/recommend/plan/{admin_plan}/submit", admin_token)
    check("管理员不能确认提交", r.get("code") != 0, f"message={r.get('message')}")
    r = call("GET", f"/api/recommend/plan/{plan_id}", admin_token)
    check("不能访问他人方案", r.get("code") != 0, f"message={r.get('message')}")
    r = call("DELETE", f"/api/recommend/plan/{admin_plan}", admin_token)
    check("管理员可删除自己的草稿方案", r.get("code") == 0)

# 删除草稿方案
r = call("POST", "/api/recommend/plan", token, {"name": "临时草稿" + suffix})
tmp_plan = r["data"]["id"] if r.get("code") == 0 else None
if tmp_plan:
    r = call("DELETE", f"/api/recommend/plan/{tmp_plan}", token)
    check("删除草稿方案", r.get("code") == 0)

print("\n=== 鉴权 ===")
r = call("GET", "/api/recommend/plan")
check("未登录应 401", r.get("code") == 401, f"code={r.get('code')}")

print("\n" + ("全部通过" if not fails else "失败项: " + ", ".join(fails)))
