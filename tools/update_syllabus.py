#!/usr/bin/env python3
"""Review or regenerate the app's indexes from public MSRIT syllabus listings."""
from __future__ import annotations

import argparse
from collections import Counter, defaultdict
from dataclasses import dataclass, fields, replace
from hashlib import sha256
from html.parser import HTMLParser
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
from urllib.error import URLError
from urllib.parse import urljoin
from urllib.request import HTTPRedirectHandler, Request, build_opener

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = ROOT / "app/src/main/java/dev/msritian/resources"
ASSETS = ROOT / "app/src/main/assets/syllabus"
CATALOGUE = PACKAGE / "SyllabusCatalogueData.kt"
SITE = "https://msrit.edu"
PDF_ROOT = SITE + "/storage/syllabus/"
PDF_PATH = re.compile(r"[A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*\.pdf")
YEAR_HEADER = {name + " year": i for i, name in enumerate(("first", "second", "third", "fourth", "fifth"), 1)}
NOT_DEGREES = {"CHEM": "chemistry", "HUM": "humanities", "MATH": "mathematics", "PHY": "physics"}
ROMAN = {key: i for i, key in enumerate(("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"), 1)}
SEM_NO = r"(?:VIII|VII|III|VI|IV|II|IX|V|X|I|10|[1-9])(?:st|nd|rd|th)?"
SEM_RANGE = re.compile(rf"\b({SEM_NO})\s*(?:&|/|–|-|to|and)\s*({SEM_NO})\s+SEM(?:ESTER)?S?\b", re.I)
SEM_SINGLE = re.compile(rf"\b(?:({SEM_NO})\s+SEMESTER|SEMESTER\s*[-–:]?\s*({SEM_NO}))\b", re.I)
CODE = r"(?=[A-Z0-9./-]*[A-Z])[A-Z0-9]+(?:[-.][A-Z0-9]+)*[0-9][A-Z]?(?:/[A-Z0-9]+)?"
CODE_TOKEN = re.compile(rf"^(?:{CODE})$", re.I)
CODE_HEADER = re.compile(rf"\b(?:course\s*(?:code|no\.?)|subject\s*code)\s*[:–-]\s*({CODE})(?=\s|$)", re.I)
CODE_LINE = re.compile(rf"^({CODE})\s{{2,}}(\S.*)$")
CATEGORY = {
    "PCC": "CORE", "IPCC": "CORE", "PSC": "CORE", "PC": "CORE", "CORE": "CORE",
    "PEC": "ELECTIVES", "OEC": "ELECTIVES", "IOE": "ELECTIVES", "PE": "ELECTIVES", "OE": "ELECTIVES", "DEL": "ELECTIVES",
    "PSCL": "LABS", "PCCL": "LABS", "PCL": "LABS", "BSCL": "LABS", "LAB": "LABS",
    "BSC": "GENERAL", "ASC": "GENERAL", "ESC": "GENERAL", "HSMC": "GENERAL", "HSS": "GENERAL",
    "AEC": "GENERAL", "SEC": "GENERAL", "MC": "GENERAL", "NCMC": "GENERAL",
    "UHV": "GENERAL", "IKS": "GENERAL", "SDC": "GENERAL", "PROJ": "GENERAL", "INT": "GENERAL",
}
CATEGORY_CELL = re.compile(r"(" + "|".join(CATEGORY) + r")(?:\s*\(IC\))?", re.I)
SCHEME_ROW = re.compile(rf"^\s*(?:\d+\.?\s+)?(?:(?P<category>{'|'.join(CATEGORY)})\s+)?"
                        rf"(?P<code>{CODE})[#*]?\s+(?P<content>\S.*)$", re.I)
COURSE_DETAIL = re.compile(r"\bcredits?\b|\bcontact hours?\b|\bprerequisite", re.I)
ELECTIVE_TABLE = re.compile(r"\b(?:list of(?: courses for)?|group \d+\s*[-–])\s*(?:open |professional |program(?:me)? |institutional open )?elective", re.I)
LAB_TITLE = re.compile(r"\b(?:laborator(?:y|ies)|lab)\b", re.I)


class ListingParser(HTMLParser):
    def __init__(self):
        super().__init__()
        self.tables = []
        self.table = self.row = self.cell = None

    def handle_starttag(self, tag, attrs):
        if tag == "table":
            self.table = []
        elif tag == "tr" and self.table is not None:
            self.row = []
        elif tag in ("td", "th") and self.row is not None:
            self.cell = [tag, [], []]
        elif tag == "a" and self.cell is not None:
            attrs = dict(attrs)
            if attrs.get("data-syl-title") and attrs.get("href"):
                self.cell[2].append((attrs["data-syl-title"], attrs["href"]))

    def handle_data(self, data):
        if self.cell is not None:
            self.cell[1].append(data)

    def handle_endtag(self, tag):
        if tag in ("td", "th") and self.cell is not None:
            self.row.append(self.cell)
            self.cell = None
        elif tag == "tr" and self.row is not None:
            self.table.append(self.row)
            self.row = None
        elif tag == "table" and self.table is not None:
            self.tables.append(self.table)
            self.table = None


def safe_pdf_path(href: str, listing: str) -> str | None:
    url = urljoin(listing, href)
    path = url.removeprefix(PDF_ROOT)
    return path if url.startswith(PDF_ROOT) and PDF_PATH.fullmatch(path) else None


def listing_links(html: str, url: str) -> list[tuple[int, str, str]]:
    parser = ListingParser()
    parser.feed(html)
    for table in parser.tables:
        header = next((row for row in table if row and all(c[0] == "th" for c in row)), [])
        years = [YEAR_HEADER.get(" ".join(" ".join(c[1]).lower().split())) for c in header]
        if not years or not all(years) or len(set(years)) != len(years):
            continue
        links = []
        for row in table:
            if len(row) != len(years) or any(c[0] != "td" for c in row):
                continue
            for year, cell in zip(years, row):
                for title, href in cell[2]:
                    if path := safe_pdf_path(href, url):
                        links.append((year, title, path))
        if links:
            # Subsequent tables are postgraduate specializations of the primary BE/B.Arch program.
            return list(dict.fromkeys(links))
    return []


def semester_number(raw: str) -> int:
    value = re.sub(r"(?:st|nd|rd|th)$", "", raw, flags=re.I).upper()
    return int(value) if value.isdigit() else ROMAN[value]


def document_semesters(cover: str) -> list[int]:
    if match := SEM_RANGE.search(cover):
        first, last = map(semester_number, match.groups())
        if 1 <= first <= last <= 10 and last - first <= 3:
            return list(range(first, last + 1))
    if match := SEM_SINGLE.search(cover):
        return [semester_number(next(value for value in match.groups() if value))]
    return []


def clean(value: str) -> str:
    return " ".join(value.replace("|", "/").split())


def course_code(value: str) -> bool:
    return 3 <= len(value) <= 28 and bool(CODE_TOKEN.fullmatch(value))


def semester_on(lines: list[str]) -> int | None:
    for line in lines[:6]:
        if len(line) < 100 and (match := SEM_SINGLE.search(line)):
            return semester_number(next(value for value in match.groups() if value))
    return None


@dataclass(frozen=True)
class Course:
    page: int
    code: str
    title: str
    group: str
    semester: int | None

    def row(self) -> str:
        return f"{self.page}|{self.code}|{self.title}|{self.group}|{self.semester or ''}"


def scheme_facts(pages: list[str]) -> tuple[dict[str, set[tuple[str, int | None]]], set[int]]:
    facts = defaultdict(set)
    taught_semesters = set()
    semester = None
    for page in pages:
        lines = [line.strip() for line in page.splitlines() if line.strip()]
        top = " ".join(lines[:12])
        heading = semester_on(lines)
        if heading:
            semester = heading
        elective_table = any(ELECTIVE_TABLE.search(line) for line in lines if len(line) <= 110)
        has_code_and_columns = bool(re.search(r"\b(?:Course|Subject|Elective)\b", top, re.I)) and (
            bool(re.search(r"\bCode\b|\bTitle\b", top, re.I)) and
            bool(re.search(r"Category|Credits|L\s+T\s+P|Teaching", top, re.I) or elective_table)
        )
        category_heading = bool(re.search(r"\bCategory\b", top, re.I))
        if not has_code_and_columns:
            continue
        starts = [(i, match) for i, line in enumerate(lines) if (match := SCHEME_ROW.fullmatch(line))]
        for pos, (line_index, match) in enumerate(starts):
            code = match["code"].upper()
            if not course_code(code):
                continue
            next_line = starts[pos + 1][0] if pos + 1 < len(starts) else line_index + 4
            continuation = lines[line_index + 1:min(next_line, line_index + 4)]
            cells = re.split(r"\s{2,}", match["content"])
            numeric = lambda value: bool(re.search(r"\b\d+\s+\d+\s+\d+\b", value))
            if not elective_table and not numeric(match["content"]) and not any(numeric(line) for line in continuation):
                continue
            remainder = "  ".join([*cells, *continuation])
            direct = match["category"]
            categories = [CATEGORY[classification[1].upper()] for cell in re.split(r"\s{2,}", remainder)
                          if (classification := CATEGORY_CELL.fullmatch(cell.strip("() ")))]
            category = CATEGORY[direct.upper()] if direct else None
            if category is None and category_heading and categories and len(set(categories)) == 1:
                category = categories[0]
            if elective_table and not category_heading:
                category = "ELECTIVES"
            elif category != "ELECTIVES" and LAB_TITLE.search(cells[0]) and re.search(r"(?:^|\D)0\s+0\s+[1-9]\d*\b", remainder):
                category = "LABS"
            facts[code].add((category or "UNCLASSIFIED", semester))
            if heading is not None:
                taught_semesters.add(heading)
    return facts, taught_semesters


def heading_course(lines: list[str]) -> tuple[str, str] | None:
    for i, line in enumerate(lines[:12]):
        if match := CODE_HEADER.search(line):
            if not COURSE_DETAIL.search(" ".join(lines[i:i+5])):
                continue
            code = match.group(1).upper()
            before = clean(line[:match.start()])
            after = re.split(r"\s{2,}|\bCredits?\b", line[match.end():].strip(), maxsplit=1, flags=re.I)[0]
            title = before or (lines[i-1] if i else "") or after
            if title and not semester_on([title]) and title.lower() not in {"category", "course title"}:
                return code, clean(title)
        elif match := CODE_LINE.fullmatch(line):
            if COURSE_DETAIL.search(" ".join(lines[i+1:i+5])) and not re.search(r"\d\s+\d\s+\d", match.group(2)):
                return match.group(1).upper(), clean(match.group(2))
    return None


def pdf_courses(pages: list[str]) -> tuple[list[Course], set[int]]:
    facts, taught = scheme_facts(pages)
    rows = []
    for page, raw in enumerate(pages, 1):
        lines = [line.strip() for line in raw.splitlines() if line.strip()]
        heading = heading_course(lines)
        if not heading:
            continue
        code, title = heading
        options = facts.get(code, set())
        explicit_semester = semester_on(lines)
        if explicit_semester is not None:
            options = {option for option in options if option[1] in (None, explicit_semester)}
            taught.add(explicit_semester)
        groups = {group for group, _ in options if group != "UNCLASSIFIED"}
        semesters = {semester for _, semester in options if semester}
        group = next(iter(groups)) if len(groups) == 1 else "UNCLASSIFIED"
        semester = explicit_semester or (next(iter(semesters)) if len(semesters) == 1 else None)
        rows.append(Course(page, code, title, group, semester))
    return rows, taught


def search_index(pages: list[str]) -> str:
    locations = defaultdict(list)
    for number, text in enumerate(pages, 1):
        for word in set(re.findall(r"[a-z0-9]+", text.lower())):
            locations[word].append(number)
    return "".join(f"{word} {','.join(map(str, locations[word]))}\n" for word in sorted(locations))


@dataclass(frozen=True)
class Entry:
    branch: str
    year: int
    edition: str
    path: str
    digest: str
    index: str
    pages: int
    semesters: str
    label: str
    status: str

    @property
    def key(self) -> str:
        return f"{self.branch}-{self.year}-{self.edition}"

    def row(self) -> str:
        return "|".join(str(getattr(self, f.name)) for f in fields(self))


def load_catalogue(path: Path) -> dict[str, Entry]:
    if not path.exists():
        return {}
    result = {}
    for line in path.read_text().split('"""')[1].splitlines():
        if not line.strip():
            continue
        branch, year, edition, source, digest, index, pages, semesters, label, status = line.strip().split("|")
        entry = Entry(branch, int(year), edition, source, digest, index, int(pages), semesters, label, status)
        if entry.key in result:
            raise ValueError(f"Duplicate catalogue key {entry.key}")
        result[entry.key] = entry
    return result


def edition_info(cover: str, label: str) -> tuple[str, str]:
    batch = re.search(r"\bBatch\s*[:–-]?\s*(20\d{2})(?:\s*[-–]\s*(\d{2,4}))?", cover, re.I)
    year = re.search(r"\bAcademic\s+Year\s*[:–-]?\s*(20\d{2})\s*[-–]\s*(20\d{2}|\d{2})", cover, re.I)
    if batch:
        first, last = batch.groups()
        last = f"20{last}" if last and len(last) == 2 else last
        edition = f"{first}-{last}" if last else first
        return edition, f"{edition} batch"
    if year:
        first, last = year.groups()
        last = f"20{last}" if len(last) == 2 else last
        edition = f"{first}-{last}"
        return edition, f"{edition} academic year"
    advertised = re.search(r"\b20\d{2}(?:\s*[-–]\s*\d{2,4})?\b", label)
    if advertised:
        edition = re.sub(r"\s+", "", advertised.group().replace("–", "-"))
        return edition, f"{edition} scheme"
    return "undated", clean(label)


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


class Sources:
    def __init__(self, directory: Path, offline: bool):
        self.directory = directory
        self.offline = offline
        self.requests = 0
        self.opener = build_opener(NoRedirect())

    def read(self, url: str, name: str, limit: int) -> bytes:
        if not re.fullmatch(r"https://msrit\.edu/(?:departments/[\w-]+|storage/syllabus/[\w/-]+\.pdf)", url):
            raise ValueError(f"Outside official sources: {url}")
        file = self.directory / name
        if self.offline:
            with file.open("rb") as cache:
                data = cache.read(limit + 1)
        else:
            self.requests += 1
            if self.requests > 120:
                raise ValueError("Public request limit reached")
            time.sleep(.2)
            request = Request(url, headers={"User-Agent": "MSRITian syllabus updater/1.0"})
            with self.opener.open(request, timeout=20) as response:
                deadline = time.monotonic() + 90
                data = bytearray()
                while chunk := response.read(min(65536, limit + 1 - len(data))):
                    data.extend(chunk)
                    if len(data) > limit or time.monotonic() > deadline:
                        raise ValueError("Public response exceeded its size or time limit")
            data = bytes(data)
            if file.suffix == ".pdf" and not data.startswith(b"%PDF-"):
                raise ValueError("Response is not a PDF")
            atomic_write(file, data)
        if len(data) > limit or (file.suffix == ".pdf" and not data.startswith(b"%PDF-")):
            raise ValueError("Invalid or oversized cached source")
        return data


def atomic_write(path: Path, content: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as staged:
        temp = Path(staged.name)
        try:
            staged.write(content)
            staged.close()
            os.replace(temp, path)
        finally:
            temp.unlink(missing_ok=True)


def read_pdf(executable: str, data: bytes) -> list[str]:
    extraction = subprocess.run([executable, "-enc", "UTF-8", "-layout", "-", "-"], input=data,
                                capture_output=True, check=True, timeout=30)
    pages = extraction.stdout.decode().removesuffix("\f").split("\f")
    if not 1 <= len(pages) <= 800 or not any(page.strip() for page in pages):
        raise ValueError("No usable PDF text or page limit exceeded")
    return pages


def source_departments() -> dict[str, str]:
    text = (PACKAGE / "Catalogue.kt").read_text().split("val code get()")[0]
    branches = {name.replace("_", "-"): slug for name, slug in
                re.findall(r'^    ([A-Z_]+)\("[^"]+", "([a-z-]+)"\)', text, re.M)}
    return {**branches, **NOT_DEGREES}


def course_sections(text: str) -> dict[str, list[str]]:
    sections = {}
    for row in text.splitlines():
        if row.startswith("@"):
            name = row[1:].split("|", 1)[0]
            sections[name] = [row]
        elif row.strip():
            sections[name].append(row)
    return sections


def merge_courses(old: list[str], courses: list[Course]) -> list[Course]:
    entries = {(course.page, course.code): course for course in courses}
    for row in old[1:]:
        page, code, title, *meta = row.split("|")
        key = int(page), code
        original = Course(int(page), code, title, meta[0] if meta else "UNCLASSIFIED",
                          int(meta[1]) if len(meta) > 1 and meta[1] else None)
        if generated := entries.get(key):
            entries[key] = replace(original,
                                   group=generated.group if original.group == "UNCLASSIFIED" else original.group,
                                   semester=original.semester or generated.semester)
        else:
            entries[key] = original
    return sorted(entries.values(), key=lambda item: (item.page, item.code))


def refresh(sources: Sources, executable: str, write: bool) -> list[str]:
    existing = load_catalogue(CATALOGUE)
    proposed = {key: replace(item, status="archived") for key, item in existing.items()}
    index_file = ASSETS / "courses.txt"
    sections = course_sections(index_file.read_text())
    by_digest = {rows[0].split("|")[1]: name for name, rows in sorted(sections.items(), reverse=True)}
    physical_sources = {}
    prepared = {}
    search_files = {}
    audit = []
    discovered = set()
    retained = set()

    for branch, slug in sorted(source_departments().items()):
        listing = f"{SITE}/departments/{slug}"
        years = 5 if branch == "ARCH" else 2 if branch in ("MCA", "MBA") else 4
        available = set()
        try:
            links = listing_links(sources.read(listing, branch.lower() + ".html", 2_000_000).decode(), listing)
        except (OSError, UnicodeError, ValueError) as error:
            audit.append(f"UNAVAILABLE {branch} listing: {error}")
            continue
        for hinted_year, advertised, path in links:
            discovered.add((branch, path))
            try:
                if path not in physical_sources:
                    url = PDF_ROOT + path
                    cache_name = sha256(url.encode()).hexdigest()[:24] + ".pdf"
                    data = sources.read(url, cache_name, 50 * 1024 * 1024)
                    pdf_hash = sha256(data).hexdigest()
                    physical_sources[path] = pdf_hash
                    if pdf_hash not in prepared:
                        pages = read_pdf(executable, data)
                        index = by_digest.get(pdf_hash, "doc-" + pdf_hash[:24])
                        by_digest[pdf_hash] = index
                        headings, taught = pdf_courses(pages)
                        parsed = merge_courses(sections.get(index, []), headings)
                        if any(not (1 <= course.page <= len(pages)) for course in parsed):
                            raise ValueError(f"Course page falls outside PDF {path}")
                        sections[index] = [f"@{index}|{pdf_hash}"] + [course.row() for course in parsed]
                        if not (ASSETS / f"{index}.idx").is_file():
                            search_files[index] = search_index(pages)
                        prepared[pdf_hash] = pages[0], len(pages), index, parsed, taught
                pdf_hash = physical_sources[path]
                cover, count, index, parsed, taught = prepared[pdf_hash]
            except (OSError, UnicodeError, ValueError, subprocess.SubprocessError, KeyError) as error:
                audit.append(f"UNAVAILABLE {branch} year {hinted_year} {path}: {error}")
                continue

            semesters = document_semesters(cover)
            expected = {hinted_year * 2 - 1, hinted_year * 2}
            verified = taught & set(range(1, years * 2 + 1))
            # The department's year column is authoritative for which volume is advertised.
            # Internal tables may refer to other years or electives and cannot establish
            # additional volumes. Respect the cover where it explicitly identifies terms.
            if semesters:
                chosen = set(semesters) & expected
                if not chosen:
                    audit.append(f"AMBIGUOUS {branch} listing year {hinted_year}: cover {semesters} | {path}")
                    continue
                semesters = sorted(chosen)
            elif verified & expected:
                semesters = sorted(verified & expected)
                audit.append(f"SEMESTER EVIDENCE {branch} year {hinted_year}: internal {semesters} | {path}")
            elif 1 <= hinted_year <= years:
                semesters = sorted(expected)
                audit.append(f"TABLE-ONLY {branch} year {hinted_year}: {path}")
            if not semesters or any(semester > years * 2 for semester in semesters):
                audit.append(f"AMBIGUOUS {branch} listing year {hinted_year}: {path}")
                continue
            edition, label = edition_info(cover, advertised)
            for year in sorted({(semester + 1) // 2 for semester in semesters}):
                covered = ",".join(str(s) for s in semesters if (s + 1) // 2 == year)
                same = next((item for item in proposed.values() if item.branch == branch and item.year == year and
                             item.digest == pdf_hash and item.path == path), None)
                if not same:
                    same = next((item for item in proposed.values() if item.branch == branch and item.year == year and
                                 item.digest == pdf_hash and (branch, item.path) not in discovered), None)
                entry = Entry(branch, year, same.edition if same else edition, path, pdf_hash, index, count,
                              covered, label, "current")
                if entry.key in proposed and proposed[entry.key].digest != pdf_hash:
                    entry = replace(entry, edition=f"{edition}-{pdf_hash[:12]}")
                if same and same.path != path:
                    audit.append(f"MOVED {entry.key}: {same.path} -> {path}")
                elif entry.key not in existing:
                    action = "REVISED" if any(item.branch == branch and item.year == year and item.path == path
                                              for item in existing.values()) else "ADDED"
                    audit.append(f"{action} {entry.key}: {path}")
                group_counts = Counter(course.group for course in parsed)
                audit.append(f"VERIFIED {entry.key} | semester {covered} | {count} pages | {len(parsed)} headings | "
                             + ", ".join(f"{group}={total}" for group, total in sorted(group_counts.items())))
                proposed[entry.key] = entry
                retained.add(entry.key)
                available.update(int(value) for value in covered.split(","))
        if branch not in NOT_DEGREES:
            missing = sorted(set(range(1, years * 2 + 1)) - available)
            if missing:
                audit.append(f"MISSING {branch} semesters {','.join(map(str, missing))}: {listing}")
        elif not links:
            audit.append(f"NO DEGREE LISTING {branch}: {listing}")

    if not retained:
        raise ValueError("No official editions verified, catalogue left in place")
    for key, item in sorted(existing.items()):
        if key not in retained and item.status == "current":
            audit.append(f"RETAINED PRIOR {key}: {item.path} ({item.digest})")
    # A branch may advertise multiple batches at once. Keep every verified choice.
    ordered = sorted(proposed.values(), key=lambda item: item.edition, reverse=True)
    ordered.sort(key=lambda item: (item.branch, item.year, item.status != "current"))
    if write:
        for index, contents in search_files.items():
            atomic_write(ASSETS / f"{index}.idx", contents.encode())
        atomic_write(index_file, ("\n".join(row for name in sorted(sections) for row in sections[name]) + "\n").encode())
        header = 'package dev.msritian.resources\n\n// Generated by tools/update_syllabus.py.\ninternal const val syllabusCatalogueData = """\n'
        atomic_write(CATALOGUE, (header + "\n".join(item.row() for item in ordered) + '\n"""\n').encode())
    audit.append(f"Summary: {len(retained)} verified entries, {len(proposed)} catalogue entries, {len(prepared)} verified PDF digests.")
    return audit


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache-dir", type=Path, help="Store official source snapshots outside the repository")
    parser.add_argument("--offline", action="store_true", help="Use only previously captured source snapshots")
    parser.add_argument("--pdftotext", default="pdftotext", help="Poppler PDF text extractor")
    parser.add_argument("--report", type=Path, help="Save the full verification audit")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--dry-run", action="store_true", help="Review results without changing app files (default)")
    action.add_argument("--apply", action="store_true", help="Write the validated catalogue and indexes")
    args = parser.parse_args()
    if args.offline and args.cache_dir is None:
        parser.error("--offline requires --cache-dir")
    try:
        with tempfile.TemporaryDirectory(prefix="msritian-syllabus-") as temporary:
            sources = Sources(args.cache_dir or Path(temporary), args.offline)
            audit = refresh(sources, args.pdftotext, args.apply)
        if args.report:
            atomic_write(args.report, ("\n".join(audit) + "\n").encode())
        else:
            print("\n".join(audit[:-1]))
        print(audit[-1])
    except (OSError, ValueError, URLError) as error:
        print(error, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
