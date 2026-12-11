# -*- coding: utf-8 -*-
"""
将 gaokao arrow 数据集清洗后导入 MySQL。
策略：arrow -> pandas 清洗 -> 临时 CSV -> LOAD DATA LOCAL INFILE（百万级行数秒级入库）

数据质量说明：enrollment_plan 源数据集每个分片内部存在约 50% 的完全重复行，
导入前先按整行去重；如库中已有重复数据，使用 scripts/dedup_enrollment_plan.py 清理。

用法：
    set MYSQL_HOST=127.0.0.1 & set MYSQL_PORT=3306 & set MYSQL_USER=root & set MYSQL_PASSWORD=xxx
    python import_data.py [--only university,school_score,major_score,plan,ranking]
"""
import argparse
import csv
import glob
import os
import tempfile

import pandas as pd
import pyarrow as pa
import pymysql

BASE = "D:/Dev/FYP/gaokao"

PROVINCE_MAP = {
    "an_hui": "安徽", "bei_jing": "北京", "chong_qing": "重庆", "fu_jian": "福建",
    "gan_su": "甘肃", "guang_dong": "广东", "guang_xi": "广西", "gui_zhou": "贵州",
    "hai_nan": "海南", "he_bei": "河北", "he_nan": "河南", "hei_long_jiang": "黑龙江",
    "hu_bei": "湖北", "hu_nan": "湖南", "ji_lin": "吉林", "jiang_su": "江苏",
    "jiang_xi": "江西", "liao_ning": "辽宁", "nei_meng_gu": "内蒙古", "ning_xia": "宁夏",
    "qing_hai": "青海", "shan_dong": "山东", "shan_xi": "山西", "shan_xi_sh": "陕西",
    "shang_hai": "上海", "si_chuan": "四川", "tian_jin": "天津", "xi_zang": "西藏",
    "xin_jiang": "新疆", "yun_nan": "云南", "zhe_jiang": "浙江",
}


def load_arrow(name):
    files = sorted(glob.glob(os.path.join(BASE, name, "*.arrow")))
    frames = []
    for f in files:
        with pa.memory_map(f, "r") as src:
            try:
                t = pa.ipc.open_file(src).read_all()
            except pa.ArrowInvalid:
                src.seek(0)
                t = pa.ipc.open_stream(src).read_all()
        frames.append(t.to_pandas())
    return pd.concat(frames, ignore_index=True)


def clean_text(v):
    """文本字段：去空白、去换行（防止破坏 CSV 行结构）、空->None"""
    if v is None:
        return None
    s = str(v).strip()
    if s == "" or s.lower() == "nan":
        return None
    return s.replace("\r", " ").replace("\n", " ")


def clean_int(v):
    """'12.0'/'5000.0'/'' -> int or None"""
    if v is None:
        return None
    s = str(v).strip()
    if s == "" or s.lower() == "nan":
        return None
    try:
        return int(float(s))
    except ValueError:
        return None


def clean_code(v):
    """院校代码 '9883.0' -> '9883'"""
    if v is None:
        return None
    s = str(v).strip()
    if s == "" or s.lower() == "nan":
        return None
    try:
        return str(int(float(s)))
    except ValueError:
        return s


def clean_flag(v):
    """'是'/'985'/'985.0'/'1.0'/'双一流' -> 1; '否'/''/'nan'/'0.0' -> 0"""
    if v is None:
        return 0
    s = str(v).strip()
    if s == "" or s.lower() == "nan":
        return 0
    return 0 if s in ("否", "0", "0.0") else 1


def prov(v):
    return PROVINCE_MAP.get(str(v).strip(), str(v).strip())


def write_csv(path, header, rows):
    """写 CSV：None -> \\N（LOAD DATA 解析为 NULL），最小化引号"""
    with open(path, "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, quoting=csv.QUOTE_MINIMAL, lineterminator="\n")
        for row in rows:
            w.writerow(["\\N" if v is None else v for v in row])


def load_data(cur, csv_path, table, columns):
    sql_path = csv_path.replace("\\", "/")
    sql = (
        f"LOAD DATA LOCAL INFILE '{sql_path}' INTO TABLE {table} "
        "CHARACTER SET utf8mb4 "
        "FIELDS TERMINATED BY ',' OPTIONALLY ENCLOSED BY '\"' ESCAPED BY '\\\\' "
        "LINES TERMINATED BY '\\n' "
        f"({','.join(columns)})"
    )
    cur.execute(sql)
    return cur.rowcount


def build_university(df):
    def row(r):
        return (
            clean_text(r["学校名称"]), clean_text(r["新院校名称"]), clean_int(r["排名"]),
            prov(r["所在省"]), clean_text(r["城市"]), clean_text(r["类型"]),
            clean_text(r["隶属单位"]), clean_flag(r["是否985"]), clean_flag(r["是否211"]),
            clean_text(r["一流大学"]), clean_flag(r["是否艺术"]), clean_text(r["国重/省重"]),
            clean_text(r["公私性质"]), clean_text(r["本科/专科"]), clean_text(r["保研率"]),
            clean_text(r["国家特色专业"]), clean_text(r["省特色专业"]),
            clean_flag(r["是否国重点"]), clean_text(r["世界一流"]), clean_flag(r["是否双一流"]),
            clean_int(r["硕士点（个）"]), clean_int(r["博士点（个）"]), clean_text(r["成立时间"]),
            clean_int(r["女生比例"]), clean_int(r["男生比例"]),
            clean_text(r["招办电话"]), clean_text(r["电子邮箱"]), clean_text(r["通讯地址"]),
            clean_text(r["官网"]), clean_text(r["评估结果"]), clean_text(r["大学简介"]),
        )
    cols = ["school_name", "new_school_name", "rank_no", "province", "city", "school_type",
            "affiliation", "is_985", "is_211", "top_uni_class", "is_art", "key_level",
            "ownership", "edu_level", "grad_rate", "national_special_major",
            "provincial_special_major", "is_national_key", "world_class", "is_double_first",
            "master_point_count", "doctor_point_count", "founded_year", "female_ratio",
            "male_ratio", "phone", "email", "address", "website", "discipline_eval", "intro"]
    return "university", cols, (row(r) for _, r in df.iterrows())


def build_school_score(df):
    def row(r):
        return (
            clean_int(r["年份"]), clean_text(r["院校名称"]), clean_code(r["院校代码"]),
            clean_text(r["科类"]), clean_text(r["批次"]), clean_text(r["招生类型"]),
            clean_text(r["专业组"]), clean_text(r["选科要求"]), clean_int(r["录取人数"]),
            clean_int(r["最低分数"]), clean_int(r["最低分位"]), clean_int(r["批次线差"]),
            prov(r["学校所在"]), clean_text(r["学校性质"]), clean_flag(r["是否985"]),
            clean_flag(r["是否211"]), prov(r["省份"]),
        )
    cols = ["exam_year", "school_name", "school_code", "category", "batch", "enroll_type",
            "major_group", "subject_requirement", "enroll_count", "min_score", "min_rank",
            "batch_line_diff", "school_province", "school_nature", "is_985", "is_211", "province"]
    return "school_admission_score", cols, (row(r) for _, r in df.iterrows())


def build_major_score(df):
    def row(r):
        return (
            clean_int(r["年份"]), clean_text(r["院校名称"]), clean_code(r["院校代码"]),
            clean_text(r["科类"]), clean_text(r["批次"]), clean_text(r["专业"]),
            clean_code(r["专业代码"]), clean_text(r["所属专业组"]), clean_text(r["专业备注"]),
            clean_text(r["选科要求"]), clean_int(r["录取人数"]), clean_int(r["最低分数"]),
            clean_int(r["最低位次"]), prov(r["学校所在"]), clean_text(r["学校性质"]),
            clean_flag(r["是否985"]), clean_flag(r["是否211"]), prov(r["省份"]),
        )
    cols = ["exam_year", "school_name", "school_code", "category", "batch", "major_name",
            "major_code", "major_group", "major_note", "subject_requirement", "enroll_count",
            "min_score", "min_rank", "school_province", "school_nature", "is_985", "is_211",
            "province"]
    return "major_admission_score", cols, (row(r) for _, r in df.iterrows())


def build_plan(df):
    def row(r):
        return (
            clean_int(r["年份"]), clean_text(r["院校名称"]), clean_code(r["院校代码"]),
            clean_text(r["科类"]), clean_text(r["批次"]), clean_text(r["招生类型"]),
            clean_text(r["专业名称"]), clean_code(r["专业代码"]), clean_text(r["所属专业组"]),
            clean_text(r["专业备注"]), clean_text(r["选科要求"]), clean_int(r["招生人数"]),
            clean_text(r["学制(年)"]), clean_int(r["学费(元)"]), prov(r["省份"]),
        )
    cols = ["exam_year", "school_name", "school_code", "category", "batch", "enroll_type",
            "major_name", "major_code", "major_group", "major_note", "subject_requirement",
            "plan_count", "duration_years", "tuition", "province"]
    return "enrollment_plan", cols, (row(r) for _, r in df.iterrows())


def build_ranking(df):
    def score_value(s):
        s = str(s).strip()
        return clean_int(s.split("-")[0])
    def row(r):
        return (
            clean_int(r["年份"]), clean_text(r["科类"]), clean_text(r["批次"]),
            clean_int(r["控制线(分)"]), clean_text(r["分数(分)"]), score_value(r["分数(分)"]),
            clean_int(r["本段人数(人)"]), clean_int(r["累计人数(人)"]),
            clean_text(r["排名区间"]), clean_text(r["历史同位次考生得分"]), prov(r["省份"]),
        )
    cols = ["exam_year", "category", "batch", "control_line", "score", "score_value",
            "segment_count", "cumulative_count", "rank_range", "historical_score", "province"]
    return "score_ranking", cols, (row(r) for _, r in df.iterrows())


TASKS = {
    "university": ("universities_with_grad_rate_ds", build_university),
    "school_score": ("school_admission_score_ds", build_school_score),
    "major_score": ("major_admission_score_ds", build_major_score),
    "plan": ("enrollment_plan_ds", build_plan),
    "ranking": ("score_ranking_ds", build_ranking),
}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--only", default=None, help="逗号分隔，只导入指定任务")
    args = ap.parse_args()
    selected = args.only.split(",") if args.only else list(TASKS.keys())

    conn = pymysql.connect(
        host=os.environ.get("MYSQL_HOST", "127.0.0.1"),
        port=int(os.environ.get("MYSQL_PORT", "3306")),
        user=os.environ.get("MYSQL_USER", "root"),
        password=os.environ.get("MYSQL_PASSWORD", ""),
        database=os.environ.get("MYSQL_DB", "gaokao"),
        local_infile=True,
        charset="utf8mb4",
    )
    cur = conn.cursor()

    with tempfile.TemporaryDirectory() as tmp:
        for key in selected:
            ds_name, builder = TASKS[key]
            print(f"[{key}] 读取 {ds_name} ...", flush=True)
            df = load_arrow(ds_name)
            if key == "plan":
                # 源数据集每个 arrow 分片内部约 50% 为完全重复行，导入前先按整行去重，
                # 保证后续统计与概率模型拿到的招生人数口径正确。
                before = len(df)
                df = df.drop_duplicates()
                print(f"[{key}] 源数据去重：{before:,} -> {len(df):,}（删除重复行 {before - len(df):,}）", flush=True)
            table, cols, rows = build_ranking(df) if key == "ranking" else builder(df)
            csv_path = os.path.join(tmp, f"{table}.csv")
            print(f"[{key}] 清洗并写 CSV（{len(df)} 行）...", flush=True)
            write_csv(csv_path, cols, rows)
            del df
            print(f"[{key}] LOAD DATA -> {table} ...", flush=True)
            n = load_data(cur, csv_path, table, cols)
            conn.commit()
            cur.execute(f"SELECT COUNT(*) FROM {table}")
            print(f"[{key}] 完成，插入 {n} 行，表内共 {cur.fetchone()[0]} 行", flush=True)

    cur.close()
    conn.close()


if __name__ == "__main__":
    main()
