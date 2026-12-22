"""Regenerate the public degree search index from manually reviewed MOE attachments.

Use Python 3.10+, xlrd==2.0.2, python-docx==1.2.0 and pdfplumber==0.11.9. No network access.
Read sources from an explicit directory. --out must name a new file.
Without --out, compare the regenerated UTF-8 index with the committed one.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
from collections import Counter
from pathlib import Path
from urllib.parse import urlsplit

import docx
import pdfplumber
import xlrd

HERE = Path(__file__).resolve().parent
DATA = HERE.parent / "resources" / "degree-directory.json"


def require(ok, why):
    if not ok:
        raise ValueError(why)


def schools(path, adult):
    book = xlrd.open_workbook(str(path), on_demand=True)
    try:
        sheet = book.sheet_by_index(0)
        require(book.nsheets == 1 and sheet.row_values(2)[:3] == ["序号", "学校名称", "学校标识码"], "核对学校表头")
        seq = 0
        pending = 0
        for i in range(3, sheet.nrows):
            serial, name, raw = sheet.row_values(i)[:3]
            if not raw:
                m = re.search(r"[（(](\d+)所[）)]", str(serial))
                require(pending == 0 and m, f"学校分组数量不符，第 {i + 1} 行")
                pending = int(m[1])
                continue
            seq += 1
            pending -= 1
            require(seq == serial and pending >= 0, f"核对学校序号及所属分组，第 {i + 1} 行")
            if isinstance(raw, float):
                require(raw.is_integer(), f"学校标识码格式变化，第 {i + 1} 行")
                raw = str(int(raw))
            require(re.fullmatch("[0-9]{10}", raw.strip()), f"核对学校标识码，第 {i + 1} 行")
            tier = "成人高校" if adult else "普通高校 · " + sheet.cell_value(i, 5).strip()
            yield [raw.strip(), name.strip(), tier]
        require(pending == 0, "最后一组学校数量不符")
    finally:
        book.release_resources()


def text_blocks(path, pattern):
    # Wrapped explanatory notes can continue onto a subsequent line.
    with pdfplumber.open(path) as pdf:
        part = None
        for page in pdf.pages[2:]:
            for line in page.extract_text().splitlines():
                line = line.strip()
                if not line or line.startswith("—"):
                    continue
                m = pattern.fullmatch(line)
                if m:
                    if part:
                        yield part
                    part = list(m.groups())
                elif part and not line[0].isdigit():
                    part[1] += line
        if part:
            yield part


def undergraduate(path):
    for code, label in text_blocks(path, re.compile(r"([0-9]{6,7}[KT]*)\s+(.+)")):
        name, _, notes = label.partition("（")
        old = re.search(r"原专业代码为\s*([0-9]{6,7}[KT]*)", notes)
        result = [code, name.strip(), "普通本科"]
        if old:
            result.append(old[1])
        yield result


def graduate(path):
    for code, label in text_blocks(path, re.compile(r"([0-9]{4})\s+(.+)")):
        name, _, notes = label.partition("（")
        only_master = name.endswith("*")
        name = name.rstrip("*").strip()
        degree = "研究生 · 专业学位（仅硕士）" if only_master else "研究生 · 专业学位（硕博）"
        yield [code, name, degree if code[2] >= "5" else "研究生 · 一级学科"]
        # Clinical medicine, stomatology and pharmacy list their professional
        # degree codes within the discipline's note, not as independent rows.
        other = re.search(r"同时设专业学位类别，代码为\s*(\d{4})", notes)
        if other:
            yield [other[1], name, degree]


def vocational(path):
    book = docx.Document(path)
    headers = [p.text.strip() for p in book.paragraphs if p.text.strip()]
    require(len(book.tables) == 3 and headers[-2:] == ["高等职业教育专科专业", "高等职业教育本科专业"], "核对职教目录层次")
    # Exclude the secondary vocational table. Only tertiary education is in scope.
    for table, level in zip(book.tables[1:], ["高职专科", "职业本科"]):
        seq = 0
        require([c.text.strip() for c in table.rows[0].cells] == ["序号", "专业代码", "专业名称"], "核对职教目录表头")
        for row in table.rows[1:]:
            serial, code, name = (cell.text.strip() for cell in row.cells)
            if not serial.isdigit():
                require(serial == code == name, "核对职教专业类分组")
                continue
            seq += 1
            require(str(seq) == serial and re.fullmatch("[0-9]{6}K?", code), f"核对职教专业代码 {code}")
            yield [code, name, level]


def check_prior(prior, current):
    # Signed January 2025. Four-digit categories only. Keep all alternatives and
    # preserve the code space: old and new codes may be identical but renamed.
    page = urlsplit(prior["link"])
    require(page.scheme == "https" and page.netloc == "www.moe.gov.cn", "核对调整通知来源")
    active = {r[0] for r in current}
    original = set()
    pairs = 0
    for code, name, *targets in prior["rows"]:
        require(re.fullmatch("[0-9]{4}", code) and code not in original, "核对原学科代码")
        require(re.fullmatch("[一-鿿]{1,45}", name), f"核对原名称 {code}")
        require(targets and set(targets) <= active and len(set(targets)) == len(targets), f"核对对应的现行代码 {code}")
        original.add(code)
        pairs += len(targets)
    require((len(original), pairs) == (18, 24), "原学科类别数或对应关系数不符")
    print(f"graduate prior {len(original)} categories, {pairs} references")


def extract(meta, folder):
    groups = []
    seen = set()
    for key, s in meta.items():
        for url in [s["link"], s["attachment"]]:
            host = urlsplit(url)
            approved = ("xz.chsi.com.cn", "t1.chei.com.cn") if key == "vocational" else ("www.moe.gov.cn", "hudong.moe.gov.cn")
            require(host.scheme == "https" and host.netloc in approved, "需要教育部或学信网公开来源")
        path = folder / s["file"]
        require(path.resolve().parent == folder and path.is_file(), f"请先下载并核对 {s['file']}")
        require(hashlib.sha256(path.read_bytes()).hexdigest() == s["sha256"], f"{key} 的文件已变化，需核对发布版本")
        if key in ("schoolsGeneral", "schoolsAdult"):
            rows = list(schools(path, key == "schoolsAdult"))
            kind = "school"
        elif key == "bachelor":
            rows = list(undergraduate(path))
            kind = "major"
        elif key == "vocational":
            rows = list(vocational(path))
            kind = "major"
        elif key == "grad":
            rows = list(graduate(path))
            kind = "major"
        else:
            raise ValueError("未适配的来源 " + key)
        require(len(rows) == s["count"], f"{key} 行数为 {len(rows)}，请对照发布量")
        counts = Counter(row[2] for row in rows)
        require(counts == s["tiers"], f"{key} 层次或数量变化 {counts}")
        for code, label, *_ in rows:
            require(label and len(label) <= 80 and not re.search(r"[\u0000-\u001f<>@]", label), f"核对名称 {code}")
            require((kind, code) not in seen, "重复代码 " + code)
            seen.add((kind, code))
        groups.append({
            "id": key, "kind": kind, "name": s["name"], "link": s["link"],
            "edition": s["edition"], "rows": sorted(rows, key=lambda row: row[0])
        })
        if key == "grad":
            check_prior(s["prior"], rows)
            groups[-1]["prior"] = s["prior"]
        print(f"{key} {len(rows)}")
    return {"schema": 1, "groups": groups}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", required=True, type=Path)
    parser.add_argument("--manifest", type=Path, default=HERE / "degree-sources.json")
    parser.add_argument("--out", type=Path)
    opts = parser.parse_args()
    meta = json.loads(opts.manifest.read_text(encoding="utf-8"))
    result = extract(meta, opts.input.resolve())
    raw = (json.dumps(result, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8")
    if opts.out:
        with opts.out.open("xb") as out:
            out.write(raw)
        require(opts.out.read_bytes() == raw, "输出不完整")
    else:
        require(DATA.read_bytes().replace(b"\r\n", b"\n") == raw, "随应用发布的目录与重建结果存在差异")
    print("index", len(raw), hashlib.sha256(raw).hexdigest())


if __name__ == "__main__":
    main()
