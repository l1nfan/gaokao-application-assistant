# -*- coding: utf-8 -*-
"""
清理 enrollment_plan 表的重复数据。

背景：源数据集（enrollment_plan_ds）的每个 arrow 分片内部就存在大量完全重复的行
      （每个文件约 50% 为重复），导致导入后招生计划数虚高约一倍。
      经核查其他表（major_admission_score / school_admission_score / score_ranking /
      university）无此问题，无需处理。

策略：按除 id 外的全部业务字段去重，保留 id 最小的一条。
      使用临时表 + INSERT ... SELECT 的方式，避免 DELETE 大量行时的锁与 undo 膨胀。

用法：
    MYSQL_USER=root MYSQL_PASSWORD=xxx python dedup_enrollment_plan.py [--dry-run]
"""
import os
import sys
import time

import pymysql

HOST = os.environ.get("MYSQL_HOST", "127.0.0.1")
PORT = int(os.environ.get("MYSQL_PORT", "3306"))
USER = os.environ.get("MYSQL_USER", "root")
PASSWORD = os.environ.get("MYSQL_PASSWORD", "")
DB = os.environ.get("MYSQL_DB", "gaokao")

# 参与去重判定的业务字段（不含 id）
BUSINESS_COLUMNS = [
    "exam_year", "school_name", "school_code", "category", "batch", "enroll_type",
    "major_name", "major_code", "major_group", "major_note", "subject_requirement",
    "plan_count", "duration_years", "tuition", "province",
]

DRY_RUN = "--dry-run" in sys.argv


def main():
    conn = pymysql.connect(host=HOST, port=PORT, user=USER, password=PASSWORD,
                           database=DB, charset="utf8mb4")
    try:
        with conn.cursor() as cur:
            cur.execute("SELECT COUNT(*) FROM enrollment_plan")
            before = cur.fetchone()[0]
            print(f"去重前总行数: {before:,}")

            # 统计去重后应剩多少行
            cols = ", ".join(BUSINESS_COLUMNS)
            cur.execute(f"SELECT COUNT(*) FROM (SELECT DISTINCT {cols} FROM enrollment_plan) t")
            after_expected = cur.fetchone()[0]
            print(f"去重后应剩行数: {after_expected:,}  (将删除 {before - after_expected:,} 行)")

            if DRY_RUN:
                print("\n[dry-run] 未做任何修改。")
                return

            confirm = input("\n确认执行去重？该操作会重建 enrollment_plan 表，输入 yes 继续: ")
            if confirm.strip().lower() != "yes":
                print("已取消。")
                return

            t0 = time.time()
            print("\n[1/4] 创建去重后的新表...")
            cur.execute("DROP TABLE IF EXISTS enrollment_plan_dedup")
            cur.execute("CREATE TABLE enrollment_plan_dedup LIKE enrollment_plan")

            print("[2/4] 写入去重数据...")
            # 按全部业务字段 GROUP BY：同组内各行的业务字段值完全相同，
            # 任取一行作为代表即可，无需保留原 id（由新表自增重新生成）。
            cur.execute(f"""
                INSERT INTO enrollment_plan_dedup ({cols})
                SELECT {cols} FROM enrollment_plan GROUP BY {cols}
            """)
            conn.commit()
            print(f"      写入 {cur.rowcount:,} 行，耗时 {time.time() - t0:.1f}s")

            print("[3/4] 校验行数...")
            cur.execute("SELECT COUNT(*) FROM enrollment_plan_dedup")
            after = cur.fetchone()[0]
            if after != after_expected:
                conn.rollback()
                raise SystemExit(f"校验失败：新表 {after:,} 行，预期 {after_expected:,} 行，已回滚")

            print("[4/4] 替换原表...")
            cur.execute("RENAME TABLE enrollment_plan TO enrollment_plan_backup, "
                        "enrollment_plan_dedup TO enrollment_plan")
            conn.commit()

            print(f"\n完成：{before:,} → {after:,} 行，耗时 {time.time() - t0:.1f}s")
            print("原表已保留为 enrollment_plan_backup，确认无误后可手动 DROP。")
    finally:
        conn.close()


if __name__ == "__main__":
    main()
