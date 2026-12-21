"""Check built HTML for missing titles, headings, alt text and broken local links."""
import re
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urlsplit, urljoin

SITE = Path(__file__).resolve().parents[1] / "site"


class Page(HTMLParser):
    def __init__(self, text):
        super().__init__()
        self.tags = []
        self.feed(text)

    def handle_starttag(self, tag, attrs):
        self.tags.append((tag, dict(attrs)))


def main():
    problems = []
    titles = {}
    for path in sorted(SITE.rglob("*.html")):
        text = path.read_text(encoding="utf-8")
        page = Page(text)
        rel = path.relative_to(SITE).as_posix()
        h1 = [attrs for tag, attrs in page.tags if tag == "h1"]
        if len(h1) != 1:
            problems.append(f"{rel}: h1 count {len(h1)}")
        title = re.search(r"<title>(.*?)</title>", text)
        if not title or not title.group(1).strip():
            problems.append(f"{rel}: missing title")
        elif path.name != "404.html" and "noindex" not in text:
            titles.setdefault(title.group(1), []).append(rel)
        for tag, attrs in page.tags:
            if tag == "img" and "alt" not in attrs:
                problems.append(f"{rel}: image without alt")
            ref = attrs.get("href") or attrs.get("src")
            if not ref or ref.startswith(("http://", "https://", "mailto:")):
                continue
            local = urlsplit(urljoin("/" + rel, ref)).path
            if local.startswith("/"):
                target = SITE / local.lstrip("/")
                if local.endswith("/"):
                    target = target / "index.html"
                if local in ("", "/"):
                    target = SITE / "index.html"
                if not target.exists():
                    problems.append(f"{rel}: missing {ref}")
    for title, pages in titles.items():
        if len(pages) > 1:
            problems.append("duplicate title: " + ", ".join(pages))
    if problems:
        print("\n".join(problems))
        raise SystemExit(1)
    print("seo ok")


if __name__ == "__main__":
    main()
