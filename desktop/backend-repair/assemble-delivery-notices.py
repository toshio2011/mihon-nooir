#!/usr/bin/env python3
"""Assemble previously verified third-party materials for the actual Windows package.
No dependency execution, code deserialization, publication, or license clearance.
"""
import hashlib
import json
import pathlib
import re
import sys
import subprocess
import zipfile

HERE=pathlib.Path(__file__).resolve().parent
evidence,native_zip,publisher_zip,dest=map(pathlib.Path,sys.argv[1:])
dest.mkdir(parents=True,exist_ok=False)
digest=lambda data: hashlib.sha256(data).hexdigest()
def verified_zip(path,expected):
    assert digest(path.read_bytes())==expected,path
    z=zipfile.ZipFile(path)
    assert z.testzip() is None
    names=[x.filename for x in z.infolist() if not x.is_dir()]
    assert len(names)==len(set(names))
    for n in names:
        pp=pathlib.PurePosixPath(n)
        assert not pp.is_absolute() and '..' not in pp.parts and '\\' not in n
    return z
def save(relative,data):
    p=dest/relative
    assert dest.resolve() in p.resolve().parents and not p.exists(),relative
    p.parent.mkdir(parents=True,exist_ok=True)
    p.write_bytes(data)
native_sha='bf5c77a0108e6c48995394e829d972859777d40b471f5c5681329e91ea52d3fd'
review_sha='a3d8b4c68f3ecd25cfcd6d6d01144ee74ff47eded0a2f4c8c9229aa591f0e33e'
with verified_zip(native_zip,native_sha) as z:
    expected={}
    for line in z.read('SHA256SUMS.txt').decode().splitlines():
        sha,n=line.split('  ',1)
        assert re.fullmatch('[0-9a-f]{64}',sha) and n not in expected
        expected[n]=sha
    assert set(expected)=={i.filename for i in z.infolist() if not i.is_dir()}-{'SHA256SUMS.txt'}
    for n,h in expected.items():
        assert digest(z.read(n))==h,n
        save('native/'+n,z.read(n))
    save('native/SHA256SUMS.txt',z.read('SHA256SUMS.txt'))
    native=json.loads(z.read('native-attribution.json'))
    assert not native['missing_pinned_notice_paths']
    assert native['verified_icu_data_sha256']=='9ae98c06cbb0ea43c5cd6b5725310c008c65e46072421a1118cb88e1de9a8b92'
    assert native['publisher_archive_sha256']=='9e732386f8db335c401daddab8cac923b68b3f52ef542abebf33b125b7ddeccc'
    assert len(native['records'])==27 and len(native['static_library_inventory'])==22

with verified_zip(publisher_zip,review_sha) as z:
    attr=json.loads(z.read('attribution-map.json'))
    inherited=json.loads(z.read('inherited-license-declarations.json'))
    publishers={r['sha256']:r for r in attr['rows'] if r['status']=='byte-matched'}
    assert len(publishers)==43
    for n in z.namelist():
        if n in ('attribution-map.json','inherited-license-declarations.json','resolved-poms.json','resolved-runtime.json') or re.fullmatch(r'publisher-(?:parent-)?poms/[0-9a-f]{64}\.pom',n):
            data=z.read(n)
            if n.endswith('.pom'):
                assert digest(data)==pathlib.PurePosixPath(n).stem
            save('publisher-metadata/'+n,data)

inventory=json.loads((evidence/'exact-package-distribution-inventory.json').read_text())
app=[r for r in inventory['jars'] if r['path'].startswith('app/')]
rows=[]
seen=set()
for r in app:
    sha=r['sha256']
    name=pathlib.PurePosixPath(r['path']).name
    if sha in publishers:
        seen.add(sha)
        original=publishers[sha]
        rows.append(dict(package=r,identity='exact-publisher',metadata=original['publisher_metadata']))
    elif name.startswith('mihonnooir-compose-preview-'):
        rows.append(dict(package=r,identity='local-application'))
    elif name.startswith('skiko-awt-runtime-windows-x64-0.9.4.2-'):
        rows.append(dict(package=r,identity='skiko-transform',native_publisher_verification_required=True))
    else:
        raise ValueError('Unreviewed application JAR: '+name)
assert seen==set(publishers)
assert len(app)==45 and sum(r['identity']=='local-application' for r in rows)==1
assert sum(r['identity']=='skiko-transform' for r in rows)==1

# Class entries are compiled code, not notice text. Serialized Dorkbox metadata
# is preserved byte-for-byte without invoking Java deserialization or treating
# it as a human-readable license. Retain all other original notice bytes.
notice_index=[]
retained={}
for r in inventory['notices']:
    member=r.get('member') or r['container']
    h=r['sha256']
    if member.lower().endswith('.class'):
        notice_index.append(dict(record=r,classification='compiled-class-not-notice'))
        continue
    p=evidence/'exact-package-legal-text'/(h+'.txt')
    if not p.exists():
        p=evidence/'legal-text'/(h+'.txt')
    data=p.read_bytes()
    assert digest(data)==h and len(data)==r['bytes'],member
    assert not data.startswith(b'\xca\xfe\xba\xbe')
    classification='serialized-license-metadata' if data.startswith(b'\xac\xed\x00\x05') else 'original-notice'
    relative=('serialized-metadata/'+h+'.blob') if classification=='serialized-license-metadata' else ('original-notices/'+h+'.txt')
    if h not in retained:
        save(relative,data)
        retained[h]=relative
    assert retained[h]==relative
    notice_index.append(dict(record=r,classification=classification,retained_file=relative))
# Additional exact upstream copyright and license files for components whose
# publisher artifacts do not embed their own readable license.
extras={
 'SPIRV-Cross-LICENSE.txt':'d645695673349e3947e8e5ae42332d0ac3164cd7',
 'TwelveMonkeys-3.15.3-LICENSE.txt':'bdff7265c88f5fa13340770d5279773af339483a',
 'JSON-java-20250517-LICENSE.txt':'2ef9799e082fa18e62fc5f1fd5ec853e7547bb8e',
}
for name,blob in extras.items():
    # Read the tracked blob, not a Windows autocrlf-transformed worktree.
    path='desktop/backend-repair/delivery-notices/'+name
    observed=subprocess.check_output(['git','-C',str(HERE),'rev-parse','HEAD:'+path],text=True).strip()
    assert observed==blob,(name,observed,blob)
    data=subprocess.check_output(['git','-C',str(HERE),'cat-file','blob',blob])
    assert hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()==blob,name
    save('supplemental/'+name,data)
report=dict(native_artifact_sha256=native_sha,publisher_review_sha256=review_sha,
            application_jars=rows,notice_occurrences=notice_index,
            unique_readable_notice_blobs=sum(v.startswith('original-notices/') for v in retained.values()),
            unique_serialized_metadata_blobs=sum(v.startswith('serialized-metadata/') for v in retained.values()),
            complete_legal_clearance=False,
            remaining='Exact backend shaded dependency/source review, generated declaration attribution, final package identity and actual recipient source delivery.')
save('delivery-notice-index.json',json.dumps(report,indent=2).encode())
readme="""# Nooir Hub third-party materials

The original native publisher notices, supplemental pinned license files, prior
byte-matched publisher POM records (including parent declarations), and actual
package notice occurrences are indexed in delivery-notice-index.json. Raw notice
files are keyed by SHA-256 so duplicate filenames do not overwrite each other.
Serialized license metadata is evidence, not a substitute for readable terms.
Compiled LICENSE.class entries are not notice text. See the separate exact
application, backend, generated-declaration and runtime source materials.
This bundle is an attribution assembly, not a legal clearance or approval to
publish binaries. Review the actual final package and remaining source duties.
"""
save('README.md',readme.encode())
save('SHA256SUMS.txt',''.join(digest(p.read_bytes())+'  '+p.relative_to(dest).as_posix()+'\n' for p in sorted(dest.rglob('*')) if p.is_file()).encode())
print('PASS: 43 publisher JARs reconciled; native and actual readable notice material assembled;',
      report['unique_readable_notice_blobs'],'readable notices;',report['unique_serialized_metadata_blobs'],'serialized metadata blobs')
