"""Check fixed contextual guide destinations against the checked-out docs."""
import pathlib
import re

root = pathlib.Path(__file__).resolve().parents[2]
source = (root / "desktop/compose-preview/src/main/kotlin/ComposeExport.kt").read_text(encoding="utf-8")
enum = source.split("internal enum class DesktopGuide", 1)[1].split("val url:String", 1)[0]
rows = re.findall(r'^\s+([A-Z_]+)\("([A-Z0-9_]+\.md)"(?:,"([a-z0-9-]+)")?\)[,;]', enum, re.M)
assert len(rows) >= 25, f"Unexpected guide count: {len(rows)}"
assert len({r[0] for r in rows}) == len(rows)
for name, page, anchor in rows:
    p = root / "docs" / page
    assert p.is_file(), (name, page)
    headings = re.findall(r'^#{1,6}\s+(.+?)\s*#*\s*$', p.read_text(encoding="utf-8"), re.M)
    slugs = {re.sub(r"[^\w -]", "", h.lower()).replace(" ", "-") for h in headings}
    assert not anchor or anchor in slugs, (name, page, anchor, sorted(slugs))
print(f"PASS: {len(rows)} fixed guide pages and heading anchors exist")
