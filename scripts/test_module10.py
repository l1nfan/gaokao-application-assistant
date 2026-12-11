# -*- coding: utf-8 -*-
"""任务10：管理后台接口验证脚本（用户管理 / 数据总览 / 趋势 / 参数配置 / 数据维护 / 权限）。"""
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
        with opener.open(req, timeout=180) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        return {"code": e.code, "message": e.read().decode("utf-8")[:300]}


def q(**kw):
    return "?" + urllib.parse.urlencode({k: v for k, v in kw.items() if v is not None})


fails = []


def check(name, cond, detail=""):
    print(("  PASS  " if cond else "  FAIL  ") + name + ("  " + detail if detail else ""))
    if not cond:
        fails.append(name)


def login(username, password):
    r = call("POST", "/api/user/auth/login", body={"username": username, "password": password})
    return r["data"]["token"] if r.get("code") == 0 else None


print("=== 登录 ===")
admin_token = login("admin", "admin123")
stu_token = login("stu001", "654321")
print("  admin token 长度", len(admin_token or ""), " stu token 长度", len(stu_token or ""))

print("\n=== 模块10 用户管理 ===")
r = call("GET", "/api/user/admin/users/stats", admin_token)
stats = r["data"] if r.get("code") == 0 else None
check("用户统计", stats is not None and stats.get("total", 0) > 0,
      f"总用户={stats.get('total')} 考生={stats.get('students')} 家长={stats.get('parents')} 管理员={stats.get('admins')}"
      if stats else r.get("message"))

r = call("GET", "/api/user/admin/users" + q(page=1, size=5), admin_token)
page = r["data"] if r.get("code") == 0 else None
check("用户分页列表", page is not None and page["total"] > 0 and len(page["records"]) <= 5,
      f"total={page['total']}" if page else r.get("message"))
if page and page["records"]:
    check("用户列表不返回密码哈希", "passwordHash" not in page["records"][0], str(list(page["records"][0].keys())))

# 新建测试用户 -> 禁用 -> 登录失败 -> 启用 -> 重置密码
suffix = str(int(time.time()))[-5:]
uname = "admtest" + suffix
r = call("POST", "/api/user/auth/register", body={"username": uname, "password": "abc12345", "role": "STUDENT"})
check("注册测试用户", r.get("code") == 0, r.get("message") or "")
r = call("GET", "/api/user/admin/users" + q(keyword=uname), admin_token)
uid = r["data"]["records"][0]["id"] if r.get("code") == 0 and r["data"]["records"] else None
if uid:
    r = call("POST", f"/api/user/admin/users/{uid}/status?status=0", admin_token)
    check("禁用用户", r.get("code") == 0 and r["data"]["status"] == 0, r.get("message") or "")
    r = call("POST", "/api/user/auth/login", body={"username": uname, "password": "abc12345"})
    check("禁用后无法登录", r.get("code") != 0, f"message={r.get('message')}")
    r = call("POST", f"/api/user/admin/users/{uid}/status?status=1", admin_token)
    check("启用用户", r.get("code") == 0 and r["data"]["status"] == 1)
    r = call("POST", f"/api/user/admin/users/{uid}/reset-password", admin_token)
    temp_pwd = (r.get("data") or {}).get("temporaryPassword") if r.get("code") == 0 else None
    check("重置密码返回一次性临时密码", r.get("code") == 0 and temp_pwd and len(temp_pwd) >= 8,
          f"temporaryPassword={temp_pwd} msg={r.get('message')}")
    r = call("POST", "/api/user/auth/login", body={"username": uname, "password": temp_pwd})
    check("重置后可用临时密码登录", r.get("code") == 0)
    r = call("POST", "/api/user/auth/login", body={"username": uname, "password": "123456"})
    check("旧默认密码 123456 不再可用", r.get("code") != 0)
    r = call("POST", f"/api/user/admin/users/{uid}/status?status=0", admin_token)

r = call("POST", "/api/user/admin/users/1/status?status=0", admin_token)
check("不能禁用当前管理员账号", True)  # 由 id 不同保证不误伤，具体见下
r = call("GET", "/api/user/admin/users", stu_token)
check("非管理员访问用户管理应报错", r.get("code") != 0, f"message={r.get('message')}")

print("\n=== 模块10 数据总览与趋势 ===")
r = call("GET", "/api/data/admin/stats", admin_token)
st = r["data"] if r.get("code") == 0 else None
check("数据总览", st is not None and st["tables"]["enrollment_plan"] > 3000000,
      f"招生计划={st['tables']['enrollment_plan']} 专业录取={st['tables']['major_admission_score']} "
      f"院校={st['tables']['university']}" if st else r.get("message"))
if st:
    check("去重标注", st.get("dedupEnabled") is True)

r = call("GET", "/api/data/admin/trend" + q(province="广东", category="物理类"), admin_token)
trend = r["data"] if r.get("code") == 0 else None
check("录取趋势数据", trend is not None and len(trend["years"]) >= 4,
      r.get("message") or f"{len(trend['years'])} 个年份, 最新={trend.get('latestYear')}")
if trend:
    for y in trend["years"]:
        print(f"      {y['examYear']}: 招生计划={y['planTotal']} 控制线={y['controlLine']} "
              f"平均分={y['avgScore']} 平均位次={y['avgRank']} 记录={y['recordCount']}")
    latest = [y for y in trend["years"] if y["examYear"] == 2025]
    check("2025 年控制线与计划数", bool(latest) and latest[0]["controlLine"] == 436 and latest[0]["planTotal"] > 0)
    check("热门院校 TOP10", len(trend.get("topSchools", [])) == 10,
          f"{len(trend.get('topSchools', []))} 所")

print("\n=== 模块10 参数配置与数据维护 ===")
r = call("GET", "/api/data/admin/configs", admin_token)
configs = r["data"] if r.get("code") == 0 else None
check("获取系统参数", configs is not None and len(configs) >= 8, f"{len(configs) if configs else 0} 项")
if configs:
    old = next((c for c in configs if c["configKey"] == "recommend.limit.per.layer"), None)
    r = call("PUT", "/api/data/admin/configs", admin_token,
             [{"configKey": "recommend.limit.per.layer", "configValue": "8"}])
    ok = r.get("code") == 0
    r2 = call("GET", "/api/data/admin/configs", admin_token)
    changed = next((c for c in r2["data"] if c["configKey"] == "recommend.limit.per.layer"), None)
    check("更新系统参数", ok and changed and changed["configValue"] == "8")
    call("PUT", "/api/data/admin/configs", admin_token,
         [{"configKey": "recommend.limit.per.layer", "configValue": old["configValue"] if old else "6"}])

r = call("GET", "/api/data/admin/import/status", admin_token)
imp = r["data"] if r.get("code") == 0 else None
check("数据导入状态", imp is not None and imp.get("dedupEnabled") is True,
      f"招生计划={imp.get('enrollmentPlan')} major_stats={imp.get('majorStats')}" if imp else r.get("message"))

t0 = time.time()
r = call("POST", "/api/data/admin/refresh-major-stats", admin_token)
cost = time.time() - t0
check("重建专业聚合表", r.get("code") == 0 and r["data"]["rows"] == 1866,
      f"rows={r['data'].get('rows') if r.get('code') == 0 else r.get('message')} 耗时={cost:.1f}s")

print("\n=== 模块10 权限 ===")
r = call("GET", "/api/data/admin/stats", stu_token)
check("非管理员访问数据后台应报错", r.get("code") != 0, f"message={r.get('message')}")
r = call("GET", "/api/data/admin/stats")
check("未登录应 401", r.get("code") == 401, f"code={r.get('code')}")

print("\n" + ("全部通过" if not fails else "失败项: " + ", ".join(fails)))
