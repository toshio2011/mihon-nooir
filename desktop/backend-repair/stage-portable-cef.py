"""Build-time only: stage the pinned publisher WebView files, never download at app launch."""
import hashlib
import json
import pathlib
import shutil
import stat
import sys
import tarfile
import zipfile

review_zip, archive, stage, review_dir = map(pathlib.Path, sys.argv[1:])
assert not stage.exists() and not review_dir.exists()
def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()

assert digest(review_zip) == '4fac41a8b668339ffdc19701fe4ebd1aeac1df318aad1e14af4d367515719763'
review_dir.mkdir(parents=True)
with zipfile.ZipFile(review_zip) as z:
    assert z.testzip() is None
    assert len(z.namelist()) == len(set(z.namelist()))
    for item in z.infolist():
        p = pathlib.PurePosixPath(item.filename)
        assert not p.is_absolute() and '..' not in p.parts and '\\' not in item.filename and ':' not in item.filename
        assert not stat.S_ISLNK(item.external_attr >> 16)
        assert p.suffix.lower() not in ('.exe','.dll','.jar','.so','.lib','.class')
        if item.is_dir():
            continue
        dest = review_dir.joinpath(*p.parts)
        dest.parent.mkdir(parents=True, exist_ok=True)
        with z.open(item) as src, dest.open('xb') as out:
            shutil.copyfileobj(src, out)
info = json.loads((review_dir/'publisher-identity.json').read_text())
inventory = json.loads((review_dir/'archive-inventory.json').read_text())
assert info['tag'] == 'jbr-release-25.0.4b508.27'
assert info['download_url'] == 'https://cache-redirector.jetbrains.com/intellij-jbr/jbr_jcef-25.0.4-windows-x64-b508.27.tar.gz'
assert info['verification'] and digest(archive) == info['archive_sha256']
assert archive.stat().st_size == info['archive_bytes']
assert inventory['version'] == '144.0.15-g72717cf-chromium-144.0.7559.172-api-1.21-262-b52'
prefix = pathlib.PurePosixPath(inventory['release_member']).parent
expected = inventory['entries']
seen = set()
installed = {}
casefolded = set()
stage.mkdir(parents=True)
# Match upstream CEFManager.winMove: flatten the root lib/ and bin/
# into bin/kcef, retaining the publisher release file. Preserve all
# original license texts separately in review_dir.
with tarfile.open(archive, 'r:gz') as tar:
    for m in tar:
        p = pathlib.PurePosixPath(m.name)
        assert not p.is_absolute() and '..' not in p.parts and '\\' not in m.name and ':' not in m.name
        if m.isdir():
            continue
        assert m.isfile() and m.name in expected and m.name not in seen,m.name
        seen.add(m.name)
        rel = p.relative_to(prefix)
        target = None
        if rel == pathlib.PurePosixPath('release'):
            target = rel
        elif len(rel.parts)>1 and rel.parts[0] in ('bin','lib'):
            target = pathlib.PurePosixPath(*rel.parts[1:])
        source = tar.extractfile(m)
        h = hashlib.sha256()
        n = 0
        if target is not None:
            key = target.as_posix().casefold()
            assert key not in casefolded,('Windows target collision',target)
            casefolded.add(key)
            dest = stage.joinpath(*target.parts)
            dest.parent.mkdir(parents=True,exist_ok=True)
            with dest.open('xb') as out:
                for block in iter(lambda:source.read(1024*1024),b''):
                    n+=len(block);h.update(block);out.write(block)
            installed[target.as_posix()] = dict(bytes=n,sha256=h.hexdigest(),publisher_member=m.name)
        else:
            for block in iter(lambda:source.read(1024*1024),b''):
                n+=len(block);h.update(block)
        assert n == expected[m.name]['bytes'] and h.hexdigest() == expected[m.name]['sha256'],m.name
assert seen == set(expected)
assert (stage/'libcef.dll').is_file() and (stage/'jcef.dll').is_file() and (stage/'release').is_file()
assert (stage/'release').read_text() == (review_dir/'CEF-release.txt').read_text()
for rec in inventory['notices']:
    p=review_dir/'license-text'/(rec['sha256']+'.txt')
    assert p.stat().st_size==rec['bytes'] and digest(p)==rec['sha256']
(review_dir/'installed-layout.json').write_text(json.dumps(dict(entries=installed,archive_sha256=info['archive_sha256'],version=inventory['version']),indent=2))
print('PASS: exact verified CEF archive staged in upstream Windows layout;',len(installed),'files')
