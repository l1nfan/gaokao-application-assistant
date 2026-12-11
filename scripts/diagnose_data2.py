# -*- coding: utf-8 -*-
"""补充数据巡检：类别/年份覆盖、重复键、控制线缺失、排序空值等。"""
import sys

import pymysql

sys.stdout.reconfigure(encoding="utf-8")
pw = ""
for line in open(r"D:\Dev\FYP\fyp-server\.env", encoding="utf-8-sig"):
    line = line.strip()
    if line.startswith("MYSQL_PASSWORD="):
        pw = line.split("=", 1)[1].strip().strip('"').strip("'")
conn = pymysql.connect(host="127.0.0.1", port=3306, user="root", password=pw,
                       database="gaokao", charset="utf8mb4")
cur = conn.cursor()


def show(title, sql, params=None):
    print("\n### " + title)
    cur.execute(sql, params or ())
    for r in cur.fetchall()[:15]:
        print("   ", r)


show("河南：各科类各年份专业录取行数",
     """SELECT category, exam_year, COUNT(*) FROM major_admission_score
        WHERE province='河南' GROUP BY category, exam_year ORDER BY category, exam_year""")
show("河南：各科类各年份招生计划行数",
     """SELECT category, exam_year, COUNT(*) FROM enrollment_plan
        WHERE province='河南' GROUP BY category, exam_year ORDER BY category, exam_year""")
show("西藏：各科类各年份专业录取行数",
     """SELECT category, exam_year, COUNT(*) FROM major_admission_score
        WHERE province='西藏' GROUP BY category, exam_year ORDER BY category, exam_year""")
show("一分一段重复键样例",
     """SELECT province, exam_year, category, batch, score_value, COUNT(*) c,
               GROUP_CONCAT(cumulative_count ORDER BY id) cumu
        FROM score_ranking GROUP BY province, exam_year, category, IFNULL(batch,''), score_value
        HAVING c > 1 ORDER BY c DESC LIMIT 10""")
show("一分一段累计人数倒挂样例（分数升序累计应不增）",
     """SELECT * FROM (
          SELECT province, exam_year, category, batch, score_value, cumulative_count,
                 LAG(cumulative_count) OVER (PARTITION BY province, exam_year, category, IFNULL(batch,'')
                                             ORDER BY score_value) prev_cumu
          FROM score_ranking WHERE cumulative_count IS NOT NULL
        ) t WHERE prev_cumu IS NOT NULL AND cumulative_count > prev_cumu LIMIT 10""")
show("专业录取完全重复行（广东2025物理类，全 18 列）",
     """SELECT COUNT(*) FROM (
          SELECT exam_year, school_name, school_code, category, batch, major_name, major_code,
                 major_group, major_note, subject_requirement, enroll_count, min_score, min_rank,
                 school_province, school_nature, is_985, is_211, province, COUNT(*) c
          FROM major_admission_score
          WHERE province='广东' AND exam_year=2025 AND category='物理类'
          GROUP BY exam_year, school_name, school_code, category, batch, major_name, major_code,
                   major_group, major_note, subject_requirement, enroll_count, min_score, min_rank,
                   school_province, school_nature, is_985, is_211, province
          HAVING c > 1) t""")
show("院校录取完全重复行（广东2025物理类，全 18 列）",
     """SELECT COUNT(*) FROM (
          SELECT exam_year, school_name, school_code, category, batch, enroll_type, major_group,
                 subject_requirement, enroll_count, min_score, min_rank, batch_line_diff,
                 school_province, school_nature, is_985, is_211, province, COUNT(*) c
          FROM school_admission_score
          WHERE province='广东' AND exam_year=2025 AND category='物理类'
          GROUP BY exam_year, school_name, school_code, category, batch, enroll_type, major_group,
                   subject_requirement, enroll_count, min_score, min_rank, batch_line_diff,
                   school_province, school_nature, is_985, is_211, province
          HAVING c > 1) t""")
show("专业录取批次缺控制线的行数占比（全国）",
     """SELECT COUNT(*) missing_rows FROM major_admission_score a
        LEFT JOIN (SELECT DISTINCT province, exam_year, category, batch FROM score_ranking
                   WHERE control_line IS NOT NULL AND batch IS NOT NULL) c
          ON c.province=a.province AND c.exam_year=a.exam_year
         AND c.category=a.category AND c.batch=a.batch
        WHERE a.batch IS NOT NULL AND c.batch IS NULL""")
show("缺控制线批次 TOP10",
     """SELECT a.batch, COUNT(*) rows_cnt FROM major_admission_score a
        LEFT JOIN (SELECT DISTINCT province, exam_year, category, batch FROM score_ranking
                   WHERE control_line IS NOT NULL AND batch IS NOT NULL) c
          ON c.province=a.province AND c.exam_year=a.exam_year
         AND c.category=a.category AND c.batch=a.batch
        WHERE a.batch IS NOT NULL AND c.batch IS NULL
        GROUP BY a.batch ORDER BY rows_cnt DESC LIMIT 10""")
show("同校同专业同年多条录取记录条数分布（广东2024物理类）",
     """SELECT cnt AS record_cnt, COUNT(*) AS group_cnt FROM (
          SELECT school_name, major_name, COUNT(*) cnt FROM major_admission_score
          WHERE province='广东' AND exam_year=2024 AND category='物理类' AND min_rank IS NOT NULL
          GROUP BY school_name, major_name) t GROUP BY cnt ORDER BY cnt""")
show("同校同专业同年门槛差异>50%的组数（广东2024物理类）",
     """SELECT COUNT(*) total_groups,
               SUM(CASE WHEN easiest >= 1.5 * hardest THEN 1 ELSE 0 END) big_spread
        FROM (SELECT school_name, major_name, MAX(min_rank) easiest, MIN(min_rank) hardest
              FROM major_admission_score
              WHERE province='广东' AND exam_year=2024 AND category='物理类' AND min_rank IS NOT NULL
              GROUP BY school_name, major_name) t""")
show("一分一段按科类/批次累计人数最大值（检查是否全省累计）",
     """SELECT province, exam_year, category, IFNULL(batch,'(null)') b, MAX(cumulative_count) max_cumu
        FROM score_ranking GROUP BY province, exam_year, category, IFNULL(batch,'')
        ORDER BY max_cumu DESC LIMIT 8""")
show("招生计划与专业录取的专业名交集规模",
     """SELECT
          (SELECT COUNT(DISTINCT major_name) FROM enrollment_plan) plan_majors,
          (SELECT COUNT(DISTINCT major_name) FROM major_admission_score) score_majors,
          (SELECT COUNT(*) FROM (SELECT DISTINCT major_name FROM enrollment_plan) p
            LEFT JOIN (SELECT DISTINCT major_name FROM major_admission_score) s USING(major_name)
            WHERE s.major_name IS NULL) plan_only_majors""")
show("专业组字段空值分省（前 8）",
     """SELECT province, COUNT(*) total, SUM(major_group IS NULL) group_null
        FROM major_admission_score GROUP BY province ORDER BY total DESC LIMIT 8""")
cur.close()
conn.close()
print("\n完成")
