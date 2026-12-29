"""Build public routing metadata from a reviewed Phase 1 export, never from device data."""
import csv
from collections import defaultdict
from pathlib import Path
import re
import sys


# Reviewed programme corrections are specific to these files, not their source pages.
PROGRAMMES = {
    "12XZ5KsQtuIwBEi35CsK28pGBQ51j2xXC": "M.Tech",
    "14aOsXPZNxbBlR-0txM5Pmuw_To1v-G8K": "M.Tech",
    "15PMOWHN50oDQoikUgKyZ0s3X3lFZ-yTe": "M.Tech",
    "165Z0v-QGhtRqRC-Uq3FveGJkWEcp_2X9": "M.Tech",
    "1Cw7th7NOO5j5Yomzfbv4oKlGXNbPmnNL": "M.Tech",
    "1Esmq73rnxbV38-9CwrakzRaPDeu_Ozh-": "M.Tech",
    "1J88RbhAe_VYnb6oHzlbkrM7ixpF0IvPf": "M.Tech",
    "1RND_TGcv9cgEFdnYj5e-a7vzlzG_ahgo": "M.Tech",
    "1XxbuDxYfVD-pEpcG5C4aAdVPL_ribfsF": "M.Tech",
    "1_yrfvUGINX-hU1oWb2uPY0bEDjEesHeR": "M.Tech",
    "1aq84o-O5cqSkRd5EdZFx1zdCE-97A0xV": "M.Tech",
    "1bW6xhvKCFMmi6m91QrlsOHn6kaXDRTcj": "M.Tech",
    "1d_-IkV62HDaLZf79L1HAja-EVV7sFkio": "M.Tech",
    "1gKLoH_kBUnOl4dsZk14aeHPQcnqJroK_": "M.Tech",
    "1iTwWpm3GwkyfVWRZHcUAXASbgDeG41oU": "M.Tech",
    "1lnt9QcltuyD81cMutJcALjw1PZOJ94Oa": "M.Tech",
    "1rHIK1Sqvf7gcoLFiV4u5H2Z2PSDWXJhb": "M.Tech",
    "1vMOHZakkEfMi_LRjSPfYJ3pLOO3ZTQxU": "B.Arch",
}


def generate(folder: Path, target: Path):
    def rows(name):
        with (folder / (name + ".csv")).open(encoding="utf-8-sig", newline="") as source:
            yield from csv.DictReader(source)

    codes = defaultdict(set)
    for row in rows("Code-routing"):
        key = (row["Programme"], row["Dept"], row["Year"])
        codes[key].add(row["Code token"])
    headers = {r["File ID"]: r for r in rows("Headers")}
    patches = {}
    totals = defaultdict(int)
    for row in rows("Catalogue"):
        totals[row["Dept"]] += 1
        key = row["File ID"]
        if key in PROGRAMMES:
            programme = PROGRAMMES[key]
            patches[key] = (programme, row["Effective semester"], row["Effective codes"], "",
                            "ARCH" if programme == "B.Arch" else "", row["Dept"], row["Year"])
        elif key in headers:
            assert re.fullmatch("[A-Za-z0-9_-]{10,100}", key)
            patches[key] = (row["Effective programme"], row["Effective semester"],
                            row["Effective codes"], row["Effective title"] if row["Effective title"] != row["Subject"] else "",
                            headers[key]["Named branches"], row["Dept"], row["Year"])
    assert headers and headers.keys() | PROGRAMMES.keys() == patches.keys()
    lines = [("route", *k, " ".join(sorted(v)).strip()) for k, v in sorted(codes.items())]
    lines += [("total", dept, str(n)) for dept, n in sorted(totals.items())]
    lines += [("paper", k, *v) for k, v in sorted(patches.items())]
    assert all(not re.search(r"[|\r\n]", value) for line in lines for value in line)
    target.write_text("".join("|".join(line) + "\n" for line in lines), encoding="utf-8")


if __name__ == "__main__":
    generate(Path(sys.argv[1]), Path(__file__).resolve().parents[1] / "app/src/main/assets/archive.idx")
