# -*- coding: utf-8 -*-
"""探查 gaokao 数据集：字段结构、行数、样例数据、空值情况"""
import glob
import json
import os

import pandas as pd
import pyarrow as pa

BASE = "D:/Dev/FYP/gaokao"
DATASETS = [
    "enrollment_plan_ds",
    "major_admission_score_ds",
    "school_admission_score_ds",
    "score_ranking_ds",
    "universities_with_grad_rate_ds",
]


def load_ds(name):
    files = sorted(glob.glob(os.path.join(BASE, name, "*.arrow")))
    tables = []
    for f in files:
        with pa.memory_map(f, "r") as src:
            try:
                tables.append(pa.ipc.open_file(src).read_all())
            except pa.ArrowInvalid:
                tables.append(pa.ipc.open_stream(src).read_all())
    return pd.concat([t.to_pandas() for t in tables], ignore_index=True)


def main():
    for ds in DATASETS:
        print("=" * 70)
        df = load_ds(ds)
        print(f"[{ds}] rows={len(df)}")
        print("-- dtypes --")
        print(df.dtypes)
        print("-- null counts --")
        print(df.isna().sum())
        print("-- sample (3 rows) --")
        print(df.head(3).to_string())
        # 唯一值数量（低基数字段）
        print("-- nunique --")
        print(df.nunique())
        print()


if __name__ == "__main__":
    main()
