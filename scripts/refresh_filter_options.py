# -*- coding: utf-8 -*-
"""重建查询筛选器预聚合表（数据导入/变更后执行）。

专业查询/录取检索页的省份、年份、科类、批次、选科要求选项从
major_filter_options / score_filter_options 读取，避免每次在 300 万行明细上
做 GROUP BY。导入或清洗数据后执行本脚本即可刷新。

用法：
  python scripts/refresh_filter_options.py
"""
import os
import sys
import time

import pymysql

sys.stdout.reconfigure(encoding="utf-8")


def env_password():
    """优先读取环境变量，否则解析 fyp-server/.env。"""
    password = os.environ.get("MYSQL_PASSWORD")
    if password:
        return password
    env_file = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                            "fyp-server", ".env")
    if os.path.exists(env_file):
        for line in open(env_file, encoding="utf-8-sig"):
            line = line.strip()
            if line.startswith("MYSQL_PASSWORD="):
                return line.split("=", 1)[1].strip().strip('"').strip("'")
    raise SystemExit("未找到 MYSQL_PASSWORD，请设置环境变量或检查 fyp-server/.env")


def main():
    conn = pymysql.connect(host=os.environ.get("MYSQL_HOST", "127.0.0.1"),
                           port=int(os.environ.get("MYSQL_PORT", "3306")),
                           user=os.environ.get("MYSQL_USER", "root"),
                           password=env_password(),
                           database=os.environ.get("MYSQL_DB", "gaokao"),
                           charset="utf8mb4", autocommit=True)
    cur = conn.cursor()
    cur.execute("""CREATE TABLE IF NOT EXISTS major_filter_options (
      province VARCHAR(16) NOT NULL,
      exam_year SMALLINT UNSIGNED NOT NULL,
      dim VARCHAR(16) NOT NULL,
      value VARCHAR(255) NOT NULL,
      cnt INT UNSIGNED NOT NULL,
      PRIMARY KEY (province, exam_year, dim, value),
      KEY idx_dim_scope (dim, province, exam_year)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='专业查询筛选器预聚合选项'""")
    cur.execute("""CREATE TABLE IF NOT EXISTS score_filter_options (
      province VARCHAR(16) NOT NULL,
      exam_year SMALLINT UNSIGNED NOT NULL,
      dim VARCHAR(16) NOT NULL,
      value VARCHAR(255) NOT NULL,
      cnt INT UNSIGNED NOT NULL,
      PRIMARY KEY (province, exam_year, dim, value),
      KEY idx_dim_scope (dim, province, exam_year)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='录取检索筛选器预聚合选项'""")
    cur.execute("TRUNCATE TABLE major_filter_options")
    cur.execute("TRUNCATE TABLE score_filter_options")

    jobs = [
        ("major category", """INSERT INTO major_filter_options (province, exam_year, dim, value, cnt)
             SELECT province, exam_year, 'category', category, COUNT(*) FROM enrollment_plan
             WHERE category IS NOT NULL GROUP BY province, exam_year, category"""),
        ("major batch", """INSERT INTO major_filter_options (province, exam_year, dim, value, cnt)
             SELECT province, exam_year, 'batch', batch, COUNT(*) FROM enrollment_plan
             WHERE batch IS NOT NULL AND batch <> '' GROUP BY province, exam_year, batch"""),
        ("major subject", """INSERT INTO major_filter_options (province, exam_year, dim, value, cnt)
             SELECT province, exam_year, 'subject', subject_requirement, COUNT(*) FROM enrollment_plan
             WHERE subject_requirement IS NOT NULL AND subject_requirement <> ''
             GROUP BY province, exam_year, subject_requirement"""),
        ("score category", """INSERT INTO score_filter_options (province, exam_year, dim, value, cnt)
             SELECT province, exam_year, 'category', category, COUNT(*) FROM major_admission_score
             WHERE category IS NOT NULL GROUP BY province, exam_year, category"""),
        ("score batch", """INSERT INTO score_filter_options (province, exam_year, dim, value, cnt)
             SELECT province, exam_year, 'batch', batch, COUNT(*) FROM major_admission_score
             WHERE batch IS NOT NULL AND batch <> '' GROUP BY province, exam_year, batch""")
    ]
    for name, sql in jobs:
        started = time.time()
        cur.execute(sql)
        print(f"{name}: {cur.rowcount} rows, {time.time() - started:.1f}s")
    cur.execute("SELECT COUNT(*) FROM major_filter_options")
    print("major_filter_options:", cur.fetchone()[0])
    cur.execute("SELECT COUNT(*) FROM score_filter_options")
    print("score_filter_options:", cur.fetchone()[0])
    cur.close()
    conn.close()
    print("筛选器预聚合表已刷新")


if __name__ == "__main__":
    main()
