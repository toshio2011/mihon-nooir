#!/usr/bin/env python3
"""Finalize a retained isolated test package. No public release or trust changes."""
import hashlib,json,pathlib,shutil,sys,zipfile,re,io,tarfile,os,subprocess
root,recipe=map(pathlib.Path,sys.argv[1:])
delivery=root/'delivery'
inputs=root/'backend-source-inputs'
ev=root/'evidence'
sha=lambda b:hashlib.sha256(b).hexdigest()
def digest(p):
    with p.open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
def text(p,s):
    p.write_text(s,encoding='utf-8',newline='\n')
report=json.loads((inputs/'backend-runtime-source-inventory.json').read_text())
rows=report['resolved_runtime_artifacts']
actual={':'.join(row[k] for k in ('group','module','version')):row for row in rows if row['file'].endswith('.jar')}
assert actual, 'No resolved runtime JARs'
assert not any(k.startswith('com.github.Suwayomi:android-jar:') for k in actual),'Original SDK-derived JAR in repaired runtime'
# Compare against the independently resolved upstream dependency graph.
# The generated Android compatibility JAR is a local file input; it is not
# an external published module. POM-only GraalVM metapackages are excluded.
upstream=root/'runtime-inputs'/'backend-upstream-inventory.zip'
assert digest(upstream)=='8d7f591341f09757bd3edb6b3919cc8058ed8a302672ced4f2bc3361e8e78e22'
with zipfile.ZipFile(upstream) as z:
    assert z.testzip() is None
    prior=json.loads(z.read('backend-runtime-source-inventory.json'))
expected={':'.join(row[k] for k in ('group','module','version')):row for row in prior['resolved_runtime_artifacts'] if row['file'].endswith('.jar') and not (row['group']=='com.github.Suwayomi' and row['module']=='android-jar')}
assert expected==actual,'Repaired external JAR graph changed: '+str(sorted(expected.keys()^actual.keys()))
assert len(actual)==202 # 205 inputs minus two POM-only metapackages and one SDK-derived JAR
components={r['coordinate']:r for r in report['components']}
# Preserve source packages and exact publisher POMs for the actual shipped
# input modules. Source-less BOMs/metapackages are not shipped code.
target=delivery/'backend-dependency-source'
target.mkdir()
available=[]
missing=[]
for coordinate in sorted(actual):
    r=components[coordinate]
    for kind in ('pom','sources'):
        for item in r[kind]:
            p=inputs/item['path']
            assert p.is_file() and p.stat().st_size==item['bytes'] and digest(p)==item['sha256']
            dest=target/item['path']
            dest.parent.mkdir(parents=True,exist_ok=True)
            if not dest.exists(): shutil.copyfile(p,dest)
    if r['sources']: available.append(coordinate)
    else: missing.append(coordinate)
# xml-apis-ext 1.3.04 has no publisher source JAR in the verified graph.
# Preserve its original notices and POM; all other shipped code inputs
# must have the source archive discovered in the successful resolution.
assert set(missing)<= {'xml-apis:xml-apis-ext:1.3.04'},missing
assert all(components[k]['pom'] for k in actual)
for coordinate in ('it.sauronsoftware.cron4j:cron4j:2.2.5','com.h2database:h2:2.4.240','ch.qos.logback:logback-core:1.6.3','ch.qos.logback:logback-classic:1.6.3'):
    assert coordinate in available,coordinate
notice_index=json.loads((inputs/'backend-input-notice-index.json').read_text())
assert notice_index
for row in notice_index:
    assert row['coordinate'] in actual
    src=inputs/row['path']
    assert digest(src)==row['sha256'] and src.stat().st_size==row['bytes']
    dst=target/row['path']
    dst.parent.mkdir(parents=True,exist_ok=True)
    if not dst.exists(): shutil.copyfile(src,dst)
text(target/'backend-input-notice-index.json',json.dumps(notice_index,indent=2))
text(target/'backend-runtime-source-inventory.json',json.dumps(report,indent=2))
text(target/'source-availability.json',json.dumps(dict(shipped_external_jars=len(actual),source_available=available,source_not_available=missing,excluded_original_sdk=True),indent=2))
# Original Apache 2.0 license accompanies the pinned AOSP notice and
# normalized declarations. Retain the exact build recipe itself as well.
generated=delivery/'generated-source-review'
apache_blob='261eeb9e9f8b2b4b0d119366dda99c6fd7d35c64'
assert subprocess.check_output(['git','-C',str(recipe),'rev-parse','HEAD:desktop/backend-repair/delivery-notices/Skiko-0.9.4.2-LICENSE.txt'],text=True).strip()==apache_blob
apache=subprocess.check_output(['git','-C',str(recipe),'cat-file','blob',apache_blob])
assert hashlib.sha1(b'blob '+str(len(apache)).encode()+b'\0'+apache).hexdigest()==apache_blob
(generated/'generated-android-input'/'APACHE-2.0.txt').write_bytes(apache)
text(generated/'generated-android-input'/'PROVENANCE.txt','Generated Android API declarations derived from AOSP frameworks/base 34a1b9c951c38537ab96b69bc308f6e0884823f5, not redistributed Android SDK class bytes. See AOSP-FRAMEWORK-NOTICE.txt and APACHE-2.0.txt. The normalized Java inputs were generated and modified for Nooir Hub compatibility; see compile-normalization.json and the exact build recipe.\n')
# Supply the exact cron4j source release in addition to its publisher source JAR.
# LGPL 2.1 source and relinking materials must accompany the shaded library.
# The release input was fetched and verified before the expensive build.
cron_expected='c96763a5a41314dcd2f4106890e0dcff315b088405cd623af814b1d95f877c1d'
cron_file=pathlib.Path(os.environ['NOOIR_CRON4J_SOURCE_ARCHIVE'])
cron=cron_file.read_bytes()
assert sha(cron)==cron_expected,'cron4j release archive checksum mismatch'
with zipfile.ZipFile(io.BytesIO(cron)) as z:
    assert z.testzip() is None
    assert any(i.filename.endswith('.java') or i.filename.endswith('src.zip') for i in z.infolist()),'cron4j source distribution missing source'
(target/'cron4j-2.2.5-upstream.zip').write_bytes(cron)
# The exact backend source, generation recipe and dependency inputs permit
# rebuilding the server with modified LGPL code. The test pin is an
# isolated-app identity check, not a restriction on rebuilding the source.
recipes=delivery/'build-recipes'
recipes.mkdir()
for name in ('build-nooir-windows-delivery.sh','collect-delivery-backend-runtime.init.gradle','assemble-delivery-notices.py','finalize-windows-test-delivery.py'):
    shutil.copyfile(recipe/name,recipes/name)
text(delivery/'START-HERE.txt','''Nooir Hub Windows x64 isolated test candidate (1.0.22-preview)

This is a test candidate, not the public release or an upgrade installer.
Extract the whole archive. Install a trusted Java 21 JDK separately, set
JAVA_HOME, and run Start-Nooir-Hub-Isolated-QA.ps1 in PowerShell 7.
The launcher keeps data in isolated-test-data beside the package.
Do not point it at an existing production library. Close the normal app
before starting this test. No production update channel has changed.

The application includes a separately managed modified Suwayomi server.
The exact server source and patch are in generated-source-review/ under
MPL 2.0. Corresponding dependency source archives and original publisher
notices are in backend-dependency-source/ and third-party-notices/.
The bundled UI runtime's corresponding source and build provenance are
in runtime-source/. No original SDK-derived android-jar is redistributed.
The generated declarations and their attribution are supplied alongside
the generation recipe. The source code and build recipes remain
available under their respective licenses, not subject to an additional
test-only restriction on modification or redistribution.

cron4j 2.2.5 is included under LGPL 2.1. Its corresponding publisher
source archive and full upstream release are supplied in backend-dependency-source/.
You may modify it for your own use and reverse-engineer the combined work
for debugging modifications as permitted by the LGPL. See the original
library license. To relink, replace the cron4j dependency in the supplied
server Gradle build with your modified library and rebuild :server:shadowJar
using the supplied generation and normalization recipe. Run your rebuilt
server independently or rebuild the application with its own isolated
backend SHA-256. Do not bypass the packaged candidate's identity check.
The application source, backend source and all available publisher source
inputs are supplied to support that rebuild. The shipped test pin is not
a production trust grant.
''')
def sums(folder):
    p=folder/'SHA256SUMS.txt'
    text(p,''.join(digest(f)+'  '+f.relative_to(folder).as_posix()+'\n' for f in sorted(folder.rglob('*')) if f.is_file() and f!=p))
sums(generated)
sums(target)
# Remove only the copied scratch-evidence directory from the recipient tree.
# Retain a narrow set of text proofs; the tested executable tree is unchanged.
proofs=delivery/'build-evidence'
shutil.rmtree(proofs)
proofs.mkdir()
for name in ('rebranded-archive.json','rebranded-package-tree-sha256.txt','generated-backend-runtime.json','legacy-extension-contract.json','persistence-seed-proof.txt','persistence-restart-proof.txt','graceful-result.txt','result.txt','external-java-result.txt','external-java-runtime.json','rebranded-qa-backend-pin.json','exact-package-distribution-inventory.json','harness-input-provenance.json'):
    p=ev/name
    assert p.is_file(),name
    shutil.copyfile(p,proofs/name)
sums(delivery)
print('PASS: assembled actual repaired runtime input source and notices, exact source archives and recipient instructions')
