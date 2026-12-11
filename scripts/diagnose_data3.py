# -*- coding: utf-8 -*-
"""补充数据巡检（修正 ONLY_FULL_GROUP_BY）。"""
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


def show(title, sql):
    print("\n### " + title)
    cur.execute(sql)
    for r in cur.fetchall()[:12]:
        print("   ", r)


show("2025 年新高考改革过渡省份（2024 有文/理、2025 为物理/历史）",
     """SELECT a.province,
               GROUP_CONCAT(DISTINCT CASE WHEN a.category IN ('理科','文科') THEN a.category END) old_cats,
               GROUP_CONCAT(DISTINCT CASE WHEN a.category IN ('物理类','历史类') THEN a.category END) new_cats
        FROM major_admission_score a WHERE a.exam_year IN (2024, 2025)
        GROUP BY a.province
        HAVING old_cats IS NOT NULL AND new_cats IS NOT NULL""")
show("2025 与 2024 科类命名完全不同的省份（无任何同名科类）",
     """SELECT p.province,
               GROUP_CONCAT(DISTINCT CASE WHEN p.exam_year=2024 THEN p.category END) cats_2024,
               GROUP_CONCAT(DISTINCT CASE WHEN p.exam_year=2025 THEN p.category END) cats_2025
        FROM major_admission_score p WHERE p.exam_year IN (2024, 2025)
        GROUP BY p.province
        HAVING COUNT(DISTINCT CONCAT(p.exam_year,'|',p.category)) = (
          SELECT COUNT(*) FROM (SELECT DISTINCT category FROM major_admission_score x
                                WHERE x.province=p.province AND x.exam_year=2024) t1)
             + (SELECT COUNT(*) FROM (SELECT DISTINCT category FROM major_admission_score x
                                WHERE x.province=p.province AND x.exam_year=2025) t2)""")
show("一分一段重复键样例（修复 GROUP BY）",
     """SELECT province, exam_year, category, batch, score_value, COUNT(*) c,
               GROUP_CONCAT(cumulative_count ORDER BY id) cumu
        FROM score_ranking GROUP BY province, exam_year, category, batch, score_value
        HAVING c > 1 ORDER BY c DESC LIMIT 10""")
show("一分一段重复行按批次分布",
     """SELECT IFNULL(batch,'(null)') b, COUNT(*) dup_groups FROM (
          SELECT province, exam_year, category, batch, score_value, COUNT(*) c
          FROM score_ranking GROUP BY province, exam_year, category, batch, score_value HAVING c > 1
        ) t GROUP BY IFNULL(batch,'(null)') ORDER BY dup_groups DESC""")
show("一分一段累计人数倒挂样例",
     """SELECT province, exam_year, category, batch, score_value, cumulative_count, prev_cumu FROM (
          SELECT province, exam_year, category, batch, score_value, cumulative_count,
                 LAG(cumulative_count) OVER (PARTITION BY province, exam_year, category, IFNULL(batch,'')
                                             ORDER BY score_value) prev_cumu
          FROM score_ranking WHERE cumulative_count IS NOT NULL
        ) t WHERE prev_cumu IS NOT NULL AND cumulative_count > prev_cumu LIMIT 10""")
show("专业录取完全重复行（广东2025物理类，全列）",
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
show("院校录取完全重复行（广东2025物理类，全列）",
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
show("专业录取因批次缺控制线的行数（全国）",
     """SELECT COUNT(*) missing_rows, ROUND(100*COUNT(*)/(SELECT COUNT(*) FROM major_admission_score),2) pct
        FROM major_admission_score a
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
show("同校同专业同年记录条数分布（广东2024物理类）",
     """SELECT cnt, COUNT(*) group_cnt FROM (
          SELECT school_name, major_name, COUNT(*) cnt FROM major_admission_score
          WHERE province='广东' AND exam_year=2024 AND category='物理类' AND min_rank IS NOT NULL
          GROUP BY school_name, major_name) t GROUP BY cnt ORDER BY cnt""")
show("同校同专业同年门槛差异>50%（广东2024物理类）",
     """SELECT COUNT(*) total_groups,
               SUM(CASE WHEN easiest >= 1.5 * hardest THEN 1 ELSE 0 END) big_spread
        FROM (SELECT school_name, major_name, MAX(min_rank) easiest, MIN(min_rank) hardest
              FROM major_admission_score
              WHERE province='广东' AND exam_year=2024 AND category='物理类' AND min_rank IS NOT NULL
              GROUP BY school_name, major_name) t""")
show("一分一段年份/科类是否存在（河南）",
     """SELECT exam_year, category, COUNT(*) FROM score_ranking WHERE province='河南'
        GROUP BY exam_year, category ORDER BY exam_year, category""")
show("一分一段河南 2025 控制线",
     """SELECT batch, MAX(control_line) FROM score_ranking
        WHERE province='河南' AND exam_year=2025 AND control_line IS NOT NULL GROUP BY batch""")
cur.close()
conn.close()
print("\n完成")
