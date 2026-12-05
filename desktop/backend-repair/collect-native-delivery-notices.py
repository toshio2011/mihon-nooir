#!/usr/bin/env python3
"""Collect actual upstream native attribution files; never run downloaded code."""
import base64
import hashlib
import json
import pathlib
import re
import shutil
import sys
import tempfile
import urllib.error
import urllib.request
import zipfile

HERE = pathlib.Path(__file__).resolve().parent
SOURCE = HERE / 'delivery-notices'
DEST = pathlib.Path(sys.argv[1]).resolve()
DEST.mkdir(parents=True, exist_ok=False)
TAG = 'm132-a00c390e98-1'
URL = f'https://github.com/JetBrains/skia-pack/releases/download/{TAG}/Skia-{TAG}-windows-Release-x64.zip'
ICU_HASH = '9ae98c06cbb0ea43c5cd6b5725310c008c65e46072421a1118cb88e1de9a8b92'
def sha(data):
    return hashlib.sha256(data).hexdigest()
def blob(data):
    return hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()
records = []
def store(name, data, origin):
    assert len(data) <= 8*1024*1024 and data and b'\0' not in data, name
    target = DEST / name
    assert DEST in target.resolve().parents
    assert not target.exists(), name
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(data)
    records.append(dict(path=name,sha256=sha(data),bytes=len(data),origin=origin))

pinned = {'Skiko-0.9.4.2-LICENSE.txt':'261eeb9e9f8b2b4b0d119366dda99c6fd7d35c64',
          'Skiko-0.9.4.2-NOTICE.txt':'bc646e35dcbf08a6eb0404c88864cf26b55f9581',
          'Skia-m132-LICENSE.txt':'e32636d5668d51ca7a938ae6cef93c795c656d7c',
          'Skia-m132-DEPS.txt':'16d496c2b7a20905a699b88c995364bc0fc79a4b'}
for name, expected in pinned.items():
    data=(SOURCE/name).read_bytes()
    assert blob(data)==expected, name
    store('pinned/'+name,data,'repository verified upstream Git blob '+expected)
store('pinned/PROVENANCE.md',(SOURCE/'README.md').read_bytes(),'repository native attribution provenance')
deps=dict((name,(url,ref)) for name,url,ref in re.findall(
    r'^\s*"third_party/externals/([^"]+)"\s*:\s*"([^"]+)@([0-9a-f]{40})"',(SOURCE/'Skia-m132-DEPS.txt').read_text(),re.M))
def retrieve(url, limit):
    with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'Nooir-Hub-source-notice-collector/1'}),timeout=90) as response:
        data=response.read(limit+1)
    assert 0<len(data)<=limit, url
    return data
# Validate the exact publisher archive's ICU payload against the final native
# package's verified data hash, rather than using a generic ICU version.
archive=retrieve(URL,64*1024*1024)
libraries=[]
collected=set()
with tempfile.TemporaryDirectory() as temp:
    p=pathlib.Path(temp)/'skia.zip'
    p.write_bytes(archive)
    with zipfile.ZipFile(p) as z:
        assert z.testzip() is None
        files=[i for i in z.infolist() if not i.is_dir()]
        names=[i.filename for i in files]
        assert len(names)==len(set(names))
        icu=[i for i in files if pathlib.PurePosixPath(i.filename).name=='icudtl.dat']
        assert len(icu)==1 and sha(z.read(icu[0]))==ICU_HASH, 'Publisher ICU data mismatch'
        for i in files:
            pp=pathlib.PurePosixPath(i.filename)
            assert not pp.is_absolute() and '..' not in pp.parts and '\\' not in i.filename
            if pp.suffix.lower() in ('.lib','.a'):
                libraries.append(dict(name=i.filename,sha256=sha(z.read(i)),bytes=i.file_size))
            if len(pp.parts)>=4 and pp.parts[:2]==('third_party','externals') and re.match(r'^(LICENSE|LICENCE|NOTICE|COPYING|COPYRIGHT|PATENTS|FTL|GPLv2)(?:[._-]|$)',pp.name,re.I):
                store('publisher-archive/'+i.filename,z.read(i),URL+' member '+i.filename)
                collected.add(pp.parts[2])
assert libraries, 'Missing upstream library inventory'
# Archive recipe intentionally omits some notice files. Fetch only pinned
# revisions from DEPS; never substitute a current-version license.
# Alternative paths handle layout differences at the exact same revision.
requests={
    'icu': [('LICENSE','source/LICENSE','LICENSE.txt','source/license.html')],
    'expat': [('expat/COPYING','COPYING','LICENSE')],
    'libjpeg-turbo': [('LICENSE.md','LICENSE','COPYING'),('README.ijg','README')],
    'wuffs': [('LICENSE','LICENSE.txt','COPYING')],
    'dng_sdk': [('LICENSE','LICENSE.txt','NOTICE')],
    'piex': [('LICENSE','LICENSE.txt','NOTICE')],
    'libavif': [('LICENSE','LICENSE.txt','COPYING')],
    'libyuv': [('LICENSE','LICENSE.txt'),('PATENTS',)],
    'brotli': [('LICENSE','LICENSE.txt')],
    'd3d12allocator': [('LICENSE.txt','LICENSE')],
    'highway': [('LICENSE','LICENSE.txt')],
}
missing=[]
for component,groups in requests.items():
    repo,rev=deps[component]
    repo=repo.rstrip('/')
    for choices in groups:
        for choice in choices:
            # Gitiles serves original bytes as base64 at the fixed commit.
            url=repo+'/+/'+rev+'/'+choice+'?format=TEXT'
            try:
                raw=retrieve(url,2*1024*1024)
                data=base64.b64decode(b''.join(raw.split()),validate=True)
                store('pinned-deps/'+component+'/'+choice,data,url)
                collected.add(component)
                break
            except (OSError,ValueError,AssertionError) as error:
                print('Unavailable pinned path:',component,choice,type(error).__name__)
        else:
            missing.append(dict(component=component,paths=list(choices),revision=rev))
# Preserve all exact publisher archive notices and clearly distinguish
# conservative coverage of possible dependencies from verified link identity.
report=dict(publisher_archive=URL,publisher_archive_sha256=sha(archive),
            skia_pack_revision='1f06eeb21dfccf56d3293da49935a6b6f6db9113',
            verified_icu_data_sha256=ICU_HASH,static_library_inventory=libraries,
            retained_components=sorted(collected),missing_pinned_notice_paths=missing,
            records=records,
            scope='Publisher archive and pinned source notices; listed static libraries are upstream inventory, not proof of final DLL link inclusion. Other shaded/runtime/declaration obligations reviewed separately.')
(DEST/'native-attribution.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
(DEST/'SHA256SUMS.txt').write_text(''.join(sha(p.read_bytes())+'  '+p.relative_to(DEST).as_posix()+'\n' for p in sorted(DEST.rglob('*')) if p.is_file()),encoding='utf-8',newline='\n')
print('Native notices:',len(records),'publisher static libraries:',len(libraries),'missing pinned groups:',len(missing))
if missing:
    print('Unresolved pinned paths:',json.dumps(missing))
    raise SystemExit(1)
print('PASS: exact upstream ICU data identity and native notice collection')
