"""Download official OWASP and CWE documents into resources/owasp.

OWASP Top 10 (2021, 2025) and the Cheat Sheet Series are published as Markdown,
not PDF (OWASP/Top10#934). Those files are rendered to plain-text PDFs so
ingest-static can chunk them. ASVS is stored as the official release PDF.
The full CWE list PDF is about 50 MB, so the corpus uses the official 2025
Top 25 view (booklet HTML rendered to PDF, plus the official XML zip).
"""

from __future__ import annotations

import json
import re
import urllib.request
import zipfile
from html.parser import HTMLParser
from io import BytesIO
from pathlib import Path

from fontTools.ttLib import TTFont
from fpdf import FPDF

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "resources" / "owasp"
FONT = Path(r"C:\Windows\Fonts\arial.ttf")
UA = {"User-Agent": "edupulse-official-docs"}
FONT_CHARS = set(TTFont(str(FONT)).getBestCmap())
HYPHENS = {
    "\u2010": "-",
    "\u2011": "-",
    "\u2012": "-",
    "\u2013": "-",
    "\u2014": "-",
    "\u2212": "-",
}


def get(url: str) -> bytes:
    request = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(request, timeout=120) as response:
        if response.status != 200:
            raise RuntimeError(f"{url} returned {response.status}")
        return response.read()


def get_json(url: str):
    return json.loads(get(url).decode("utf-8"))


def commit_sha(repo: str) -> str:
    payload = get_json(f"https://api.github.com/repos/{repo}/commits/master")
    return payload["sha"]


def github_files(repo: str, path: str, sha: str) -> list[dict]:
    url = f"https://api.github.com/repos/{repo}/contents/{path}?ref={sha}"
    entries = get_json(url)
    return sorted(
        (entry for entry in entries if entry["name"].lower().endswith(".md")),
        key=lambda entry: entry["name"].lower(),
    )


def markdown_to_text(markdown: str) -> str:
    text = re.sub(r"<!--.*?-->", "", markdown, flags=re.S)
    text = re.sub(r"```.*?```", "", text, flags=re.S)
    text = re.sub(r"`([^`]*)`", r"\1", text)
    text = re.sub(r"!\[([^\]]*)\]\([^)]*\)", r"\1", text)
    text = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", text)
    text = re.sub(r"^#{1,6}\s*", "", text, flags=re.M)
    text = re.sub(r"[*_>]{1,3}", "", text)
    text = text.replace("\r\n", "\n").replace("\r", "\n")
    text = re.sub(r"\n{3,}", "\n\n", text)
    return text.strip()


class TextExtractor(HTMLParser):
    def __init__(self) -> None:
        super().__init__()
        self._skip = 0
        self.parts: list[str] = []

    def handle_starttag(self, tag, attrs):
        if tag in {"script", "style", "nav", "header", "footer"}:
            self._skip += 1

    def handle_endtag(self, tag):
        if tag in {"script", "style", "nav", "header", "footer"} and self._skip:
            self._skip -= 1
        if tag in {"p", "div", "li", "tr", "h1", "h2", "h3", "br", "section"}:
            self.parts.append("\n")

    def handle_data(self, data):
        if self._skip == 0:
            self.parts.append(data)


def html_to_text(html: str) -> str:
    parser = TextExtractor()
    parser.feed(html)
    text = "".join(parser.parts)
    text = re.sub(r"[ \t]+", " ", text)
    text = re.sub(r"\n{3,}", "\n\n", text)
    return text.strip()


def sanitize(text: str) -> str:
    for source, target in HYPHENS.items():
        text = text.replace(source, target)
    text = text.replace("\u00a0", " ").replace("\t", " ").replace("\u200b", "")
    kept = []
    for char in text:
        if char == "\n" or ord(char) in FONT_CHARS:
            kept.append(char)
        elif char.isascii():
            kept.append(char)
        else:
            kept.append(" ")
    return "".join(kept)


def break_long_tokens(text: str, width: int = 80) -> str:
    broken: list[str] = []
    for token in text.split(" "):
        if len(token) <= width or "\n" in token:
            broken.append(token)
            continue
        pieces = [token[i : i + width] for i in range(0, len(token), width)]
        broken.append(" ".join(pieces))
    return " ".join(broken)


def write_pdf(path: Path, title: str, banner: str, body: str) -> None:
    pdf = FPDF()
    pdf.set_auto_page_break(auto=True, margin=15)
    pdf.add_font("Body", "", str(FONT))
    pdf.add_page()
    pdf.set_font("Body", size=14)
    pdf.multi_cell(0, 8, sanitize(title))
    pdf.ln(2)
    pdf.set_font("Body", size=9)
    pdf.multi_cell(0, 5, sanitize(break_long_tokens(banner)))
    pdf.ln(3)
    pdf.set_font("Body", size=11)
    body = sanitize(body)
    for paragraph in re.split(r"\n\s*\n", body):
        paragraph = break_long_tokens(paragraph.strip())
        if not paragraph:
            continue
        pdf.multi_cell(0, 6, paragraph)
        pdf.ln(2)
    path.parent.mkdir(parents=True, exist_ok=True)
    pdf.output(path)


def render_markdown_bundle(path: Path, title: str, banner: str, files: list[tuple[str, str]]) -> None:
    sections = []
    for name, markdown in files:
        sections.append(f"{name}\n\n{markdown_to_text(markdown)}")
    write_pdf(path, title, banner, "\n\n".join(sections))


def main() -> None:
    top10_sha = commit_sha("OWASP/Top10")
    cheat_sha = commit_sha("OWASP/CheatSheetSeries")

    top10_dir = OUT / "top10"
    for year, title in (("2021", "OWASP Top 10 2021"), ("2025", "OWASP Top 10 2025")):
        entries = github_files("OWASP/Top10", f"{year}/docs/en", top10_sha)
        files = []
        for entry in entries:
            raw = f"https://raw.githubusercontent.com/OWASP/Top10/{top10_sha}/{year}/docs/en/{entry['name']}"
            files.append((entry["name"], get(raw).decode("utf-8")))
            print(f"top10 {year}: {entry['name']}")
        banner = (
            f"Plain-text rendering of the official English Markdown at "
            f"https://github.com/OWASP/Top10/tree/{top10_sha}/{year}/docs/en. "
            "OWASP does not publish a PDF for this edition. "
            "License: Creative Commons Attribution-ShareAlike 4.0, OWASP Foundation."
        )
        render_markdown_bundle(top10_dir / f"owasp-top10-{year}.pdf", title, banner, files)

    asvs_url = (
        "https://github.com/OWASP/ASVS/releases/download/v5.0.0_release/"
        "OWASP_Application_Security_Verification_Standard_5.0.0_en.pdf"
    )
    asvs_path = OUT / "asvs" / "OWASP_Application_Security_Verification_Standard_5.0.0_en.pdf"
    asvs_path.parent.mkdir(parents=True, exist_ok=True)
    asvs_bytes = get(asvs_url)
    if not asvs_bytes.startswith(b"%PDF"):
        raise RuntimeError("ASVS download is not a PDF")
    asvs_path.write_bytes(asvs_bytes)
    print(f"asvs: {len(asvs_bytes)} bytes")

    cheat_dir = OUT / "cheatsheets"
    cheat_entries = github_files("OWASP/CheatSheetSeries", "cheatsheets", cheat_sha)
    for entry in cheat_entries:
        raw = (
            "https://raw.githubusercontent.com/OWASP/CheatSheetSeries/"
            f"{cheat_sha}/cheatsheets/{entry['name']}"
        )
        markdown = get(raw).decode("utf-8")
        pdf_name = Path(entry["name"]).with_suffix(".pdf").name
        banner = (
            f"Plain-text rendering of the official Markdown file {entry['name']} at "
            f"https://github.com/OWASP/CheatSheetSeries/blob/{cheat_sha}/cheatsheets/{entry['name']}. "
            "License: Creative Commons Attribution-ShareAlike 4.0, OWASP Foundation."
        )
        write_pdf(
            cheat_dir / pdf_name,
            Path(entry["name"]).stem.replace("_", " "),
            banner,
            markdown_to_text(markdown),
        )
        print(f"cheat sheet: {pdf_name}")

    cwe_dir = OUT / "cwe"
    cwe_dir.mkdir(parents=True, exist_ok=True)
    xml_url = "https://cwe.mitre.org/data/xml/views/1435.xml.zip"
    xml_bytes = get(xml_url)
    if not zipfile.is_zipfile(BytesIO(xml_bytes)):
        raise RuntimeError("CWE Top 25 download is not a zip")
    (cwe_dir / "cwe-top25-2025.xml.zip").write_bytes(xml_bytes)
    booklet_url = "https://cwe.mitre.org/data/slices/1435.html"
    booklet = html_to_text(get(booklet_url).decode("utf-8", errors="replace"))
    write_pdf(
        cwe_dir / "cwe-top25-2025.pdf",
        "CWE Top 25 Most Dangerous Software Weaknesses (2025)",
        "Plain-text rendering of the official MITRE booklet "
        "https://cwe.mitre.org/data/slices/1435.html (view 1435). "
        "The official XML for the same view is stored next to this file. "
        "Terms: https://cwe.mitre.org/about/termsofuse.html.",
        booklet,
    )
    print(f"cwe booklet chars: {len(booklet)}")

    sources = f"""Official documents for the EduPulse static knowledge base.
Collected 2026-11-22. No credentials are stored in this folder.

OWASP Top 10 2021 and 2025
  Repository: https://github.com/OWASP/Top10
  Commit: {top10_sha}
  English Markdown: 2021/docs/en and 2025/docs/en
  License: CC BY-SA 4.0, The OWASP Foundation
  These editions have no official PDF (https://github.com/OWASP/Top10/issues/934).
  resources/owasp/top10/owasp-top10-2021.pdf and owasp-top10-2025.pdf are plain-text
  renderings of that official Markdown, in repository filename order.

OWASP ASVS 5.0.0
  Official release PDF, stored unchanged:
  {asvs_url}
  License: CC BY-SA 4.0, The OWASP Foundation
  File: resources/owasp/asvs/OWASP_Application_Security_Verification_Standard_5.0.0_en.pdf

OWASP Cheat Sheet Series
  Repository: https://github.com/OWASP/CheatSheetSeries
  Commit: {cheat_sha}
  Source directory: cheatsheets/*.md
  License: CC BY-SA 4.0, The OWASP Foundation
  The project publishes Markdown, not PDFs. Each file in resources/owasp/cheatsheets
  is a plain-text rendering of one official cheat sheet.

MITRE CWE Top 25 (2025), view 1435
  Official booklet: https://cwe.mitre.org/data/slices/1435.html
  Official XML: {xml_url}
  List page: https://cwe.mitre.org/top25/archive/2025/2025_cwe_top25.html
  Terms of Use: https://cwe.mitre.org/about/termsofuse.html
  The full CWE list PDF (https://cwe.mitre.org/data/published/cwe_latest.pdf) is about 50 MB
  and is not vendored. resources/owasp/cwe/cwe-top25-2025.pdf renders the official booklet.
  resources/owasp/cwe/cwe-top25-2025.xml.zip is the official XML download, unchanged.

Refresh: python scripts/collect_official_docs.py
"""
    (OUT / "SOURCES.txt").write_text(sources, encoding="utf-8", newline="\n")
    print("wrote", OUT / "SOURCES.txt")


if __name__ == "__main__":
    main()
