"""Compile reviewed Phase 1 curriculum evidence into public, offline matching rules."""
import csv
import re
import sys
from pathlib import Path

# These specific first-year headers were compared to the 2026 teaching tables.
# They identify earlier papers for the same subject, not equivalent syllabus contents.
# Do not generalize a changed prefix to other files or programmes.
PRIOR_SUBJECTS = set("""
25MAC11 25MAC21 25MAE11 25MAE21 25MAM11 25MAM21 25MAV11 25MAV21
25PYC12 25PYV22 25PYEC22 25PYEE22 25PYM22 25CYE12 25CYV12 25CYM12 25CYC22
25PSCAS24 25PSCBT14 25PSCCH24 25PSCCS14 25PSCCV24 25PSCEC24 25PSCEE24 25PSCME24
25PLC14 25PLC24 25HSCC16 25HSCP15 25ETC15
""".split())


def generate(folder: Path, target: Path):
    def rows(name):
        with (folder / (name + ".csv")).open(encoding="utf-8-sig", newline="") as source:
            yield from csv.DictReader(source)

    lines = set()
    for r in rows("Curriculum"):
        code, group = r["Code"], r["Group"]
        if r["Semester basis"] in {"code pattern only", "year only", "table conflicts with heading"}:
            continue
        if not r["Semester"] or group in {"PLACEHOLDER", "PROJECT", "INTERNSHIP"}:
            continue
        # Only positively classified core/general subjects or explicit first-year
        # stream requirements can supply a default. Choices require actual enrollment.
        required = group in {"CORE", "GENERAL"} or (
            r["Semester basis"] == "stream table" and group == "UNCLASSIFIED")
        if re.search(r"OE|AEC|ESC|HSCP[12]6[KM]", code) or "ELECTIVE" in r["Course"].upper():
            required = False
        title = r["Course"]
        if code == "AL58" and title.upper() in {"PROPERTY RIGHTS", "RIGHTS", "INTELLECTUAL PROPERTY RIGHTS", "RESEARCH METHODOLOGY AND IPR"}:
            title = "RESEARCH METHODOLOGY AND INTELLECTUAL PROPERTY RIGHTS"
        if code == "UHV38" and title == "UNIVERSAL HUMAN VALUE":
            title = "UNIVERSAL HUMAN VALUES"
        lines.add(("course", r["Branch"], r["Semester"], code, "required" if required else "enrolled", title))
    for r in rows("First-year"):
        lines.add(("cycle", r["Branch"], r["Semester"], r["Cycle"]))
    for r in rows("Headers"):
        code = r["Printed code summary"]
        # Only expand a prefix when the reviewed header prints the complete alternatives.
        if r["Scope"] in {"shared", "common", "named"} and "/" in code:
            parts = code.split("/")
            prefixes = [p for p in parts if p.isdigit()]
            variants = {p for p in parts if not p.isdigit()}
            expanded = {year + part for year in prefixes for part in variants} if prefixes else variants
            lines.add(("printed", r["File ID"], " ".join(sorted(expanded))))
        # Common papers are only eligible in terms requiring the reviewed successor.
        if r["Scope"] == "common" and code in {"25/ETC15/ETC25", "25/HSCC16/HSCC26"}:
            lines.add(("shared", r["File ID"], " ".join(sorted("26" + part for part in variants))))
        if (r["Scope"] == "named" and code in PRIOR_SUBJECTS) or (
                r["Scope"] == "common" and code == "25HSCP25"):
            assert re.fullmatch("[A-Za-z0-9_-]{10,100}", r["File ID"])
            lines.add(("prior", r["File ID"], code, "26" + code[2:]))
    assert all(not re.search(r"[|\r\n]", field) for row in lines for field in row)
    target.write_text("".join("|".join(row) + "\n" for row in sorted(lines)), encoding="utf-8")


if __name__ == "__main__":
    generate(Path(sys.argv[1]), Path(__file__).resolve().parents[1] / "app/src/main/assets/archive-curriculum.idx")
