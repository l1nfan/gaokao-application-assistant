# -*- coding: utf-8 -*-
"""验证“手机号找回密码”接口流程：注册带手机号账号 -> 获取验证码 -> 重置密码 -> 新密码登录。"""
import json
import urllib.parse
import urllib.request

BASE = "http://127.0.0.1:8080"
opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
PHONE = "18128335244"
USERNAME = "stu18128335244"


def call(method, path, body=None):
    req = urllib.request.Request(BASE + path,
                                 data=json.dumps(body).encode("utf-8") if body is not None else None,
                                 method=method)
    req.add_header("Content-Type", "application/json")
    try:
        with opener.open(req, timeout=60) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        return {"code": e.code, "message": e.read().decode("utf-8")[:300]}


fails = []


def check(name, cond, detail=""):
    print(("  PASS  " if cond else "  FAIL  ") + name + ("  " + detail if detail else ""))
    if not cond:
        fails.append(name)


print("=== 1. 注册账号（用户名 %s / 手机号 %s） ===" % (USERNAME, PHONE))
r = call("POST", "/api/user/auth/register", {"username": USERNAME, "password": "Init123456",
                                            "role": "STUDENT", "phone": PHONE})
check("注册成功（已存在时复用账号）", r.get("code") == 0 or "用户名已存在" in (r.get("message") or ""),
      r.get("message") or f"用户ID={(r.get('data') or {}).get('id')}")
if r.get("code") == 0:
    u = r["data"]
    print(f"      用户名={u.get('username')} 手机号={u.get('phone')} 角色={u.get('role')}")

r = call("POST", "/api/user/auth/login", {"username": USERNAME, "password": "Init123456"})
if r.get("code") != 0:
    # 复跑脚本时账号密码可能已被上一次流程修改，先用验证码把密码重置回初始密码
    cap = call("POST", "/api/user/auth/captcha?" + urllib.parse.urlencode({"account": PHONE}))
    code0 = (cap.get("data") or {}).get("code")
    if code0:
        call("POST", "/api/user/auth/reset-password",
             {"account": PHONE, "code": code0, "newPassword": "Init123456"})
    r = call("POST", "/api/user/auth/login", {"username": USERNAME, "password": "Init123456"})
check("初始密码可登录", r.get("code") == 0, r.get("message") or "")

print("\n=== 2. 获取验证码（按手机号） ===")
r = call("POST", "/api/user/auth/captcha?" + urllib.parse.urlencode({"account": PHONE}))
captcha = r.get("data") or {}
code = captcha.get("code")
check("手机号获取验证码成功", r.get("code") == 0 and captcha.get("mock") is True and code,
      f"验证码={code} 有效期={captcha.get('expireSeconds')}s")

print("\n=== 3. 重置密码 ===")
r = call("POST", "/api/user/auth/reset-password",
         {"account": PHONE, "code": "000000", "newPassword": "Api123456"})
check("错误验证码被拒绝", r.get("code") != 0, f"message={r.get('message')}")
r = call("POST", "/api/user/auth/reset-password",
         {"account": PHONE, "code": code, "newPassword": "Api123456"})
check("正确验证码重置成功", r.get("code") == 0, r.get("message") or "")

print("\n=== 4. 新旧密码验证 ===")
r = call("POST", "/api/user/auth/login", {"username": USERNAME, "password": "Init123456"})
check("旧密码已失效", r.get("code") != 0, f"message={r.get('message')}")
r = call("POST", "/api/user/auth/login", {"username": USERNAME, "password": "Api123456"})
check("新密码可登录", r.get("code") == 0, r.get("message") or "")

print("\n=== 5. 边界情况 ===")
r = call("POST", "/api/user/auth/captcha?" + urllib.parse.urlencode({"account": "19999999999"}))
check("未注册手机号获取验证码被拒绝", r.get("code") != 0, f"message={r.get('message')}")
if code:
    r = call("POST", "/api/user/auth/reset-password",
             {"account": PHONE, "code": code, "newPassword": "Api123456"})
    check("验证码使用后不可重复使用", r.get("code") != 0, f"message={r.get('message')}")
else:
    check("验证码使用后不可重复使用", False, "没有拿到验证码")

print("\n" + ("全部通过" if not fails else "失败项: " + ", ".join(fails)))
