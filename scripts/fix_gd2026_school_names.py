# -*- coding: utf-8 -*-
"""修复 2026 广东投档数据中受 PDF 水印影响的校名/学校省份。

只更新 school_admission_score 中 exam_year=2026、province=广东 的行：
- 清理校名前的“教/省/东”水印与换行；
- 优先用同院校代码的历史投档数据补全 school_province/school_nature/is_985/is_211；
- 剩余学校用 university 表按校名匹配。
"""
import os
import re
import sys

import pymysql

sys.stdout.reconfigure(encoding="utf-8")
BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
# 2026 新设/更名院校尚未进入 university 表，按校名所属地补省份
EXTRA_PROVINCE = {
    "淄博职业技术大学": "山东",
    "广东江门南粤学院": "广东",
    "海南警察学院": "海南",
    "海南洛桑旅游大学": "海南",
    "河南工业职业技术大学": "河南",
    "山西医药学院": "山西",
    "大湾区大学": "广东",
    "新疆理工职业大学": "新疆",
}


def password():
    value = os.environ.get("MYSQL_PASSWORD")
    if value:
        return value
    path = os.path.join(BASE_DIR, "fyp-server", ".env")
    for line in open(path, encoding="utf-8-sig"):
        line = line.strip()
        if line.startswith("MYSQL_PASSWORD="):
            return line.split("=", 1)[1].strip().strip('"').strip("'")
    raise SystemExit("未找到 MYSQL_PASSWORD")


def clean_name(raw):
    raw = (raw or "").strip()
    parts = [p.strip() for p in raw.splitlines() if p.strip()]
    if len(parts) > 1 and len(parts[-1]) > 1 and all(
            set(p) <= set("广东省教育考试院") for p in parts[:-1]):
        return parts[-1]
    return "".join(parts)


def main():
    conn = pymysql.connect(host=os.environ.get("MYSQL_HOST", "127.0.0.1"),
                           port=int(os.environ.get("MYSQL_PORT", "3306")),
                           user=os.environ.get("MYSQL_USER", "root"),
                           password=password(), database=os.environ.get("MYSQL_DB", "gaokao"),
                           charset="utf8mb4", autocommit=False)
    cur = conn.cursor()

    # 同院校代码的历史省份/性质映射（取最近年份；校名以历史干净名称为准）
    cur.execute("""SELECT school_code, school_name, school_province, school_nature, is_985, is_211
                   FROM school_admission_score
                   WHERE exam_year < 2026 AND school_code IS NOT NULL
                     AND school_province <> '未知'
                   ORDER BY exam_year DESC""")
    by_code = {}
    for code, name, province, nature, is985, is211 in cur.fetchall():
        by_code[code] = (clean_name(name), province, nature, int(is985 or 0), int(is211 or 0))

    # 校名兜底映射
    cur.execute("SELECT school_name, province, ownership, is_985, is_211 FROM university")
    by_name = {}
    for name, province, ownership, is985, is211 in cur.fetchall():
        by_name[clean_name(name)] = (name, province, ownership, int(is985 or 0), int(is211 or 0))

    cur.execute("""SELECT id, school_code, school_name, school_province
                   FROM school_admission_score
                   WHERE exam_year=2026 AND province='广东'""")
    rows = cur.fetchall()
    updates = []
    for row_id, code, raw_name, current_province in rows:
        cleaned = clean_name(raw_name)
        mapped = by_code.get(code)
        if mapped:
            name, province, nature, is985, is211 = mapped
        else:
            name = cleaned
            uni = by_name.get(cleaned) or by_name.get(re.sub(r"[（(].*$", "", cleaned).strip())
            if uni:
                _, province, nature, is985, is211 = uni
            else:
                province = EXTRA_PROVINCE.get(cleaned, current_province or "未知")
                nature, is985, is211 = None, 0, 0
        if name != raw_name or province != current_province or current_province == "未知":
            updates.append((name, province, nature, is985, is211, row_id))

    if updates:
        cur.executemany("""UPDATE school_admission_score
                           SET school_name=%s, school_province=%s, school_nature=%s,
                               is_985=%s, is_211=%s
                           WHERE id=%s""", updates)
    conn.commit()
    cur.execute("""SELECT COUNT(*), SUM(school_province='未知')
                   FROM school_admission_score WHERE exam_year=2026 AND province='广东'""")
    total, unknown = cur.fetchone()
    print(f"检查 {total} 行，更新 {len(updates)} 行；剩余省份未知 {unknown} 行")
    cur.close()
    conn.close()


if __name__ == "__main__":
    main()
