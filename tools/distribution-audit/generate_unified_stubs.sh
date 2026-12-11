#!/usr/bin/env bash
# Reuse the previously exercised generated source path; no prebuilt SDK class bytes.
# Source: 10e7bb294880b54857b5e720c8711748cd5a0e1a:desktop/backend-repair/build-local-nooir-windows.sh
set -euo pipefail
unset PYTHONOPTIMIZE
export PYTHONUTF8=1
test -d upstream/AndroidCompat
test ! -e experiment
test ! -e evidence
test ! -e upstream/AndroidCompat/lib/android.jar
printf '%s  %s\n' 553f3069ab4e69ab32c4302705c24793b3c94a18fb9f3af7b4f22f086641dcac prior-inventory.zip | sha256sum -c -
printf '%s\n' 'Fetch exact public API signature and prepare standalone generator'
(
set -euo pipefail
mkdir -p experiment evidence
curl --fail --location --max-time 90 'https://android.googlesource.com/platform/frameworks/base/+/34a1b9c951c38537ab96b69bc308f6e0884823f5/api/current.txt?format=TEXT' | base64 -d > experiment/api.txt
printf '%s  %s\n' 6d47e06890825e07701ab909a2d0d0dd9ce70e2110358b1df353379aa2c38418 experiment/api.txt | sha256sum -c -
cat > experiment/settings.gradle <<'EOF'
rootProject.name = 'source-stub-experiment'
EOF
cat > experiment/build.gradle <<'EOF'
plugins { id 'java' }
repositories { google(); mavenCentral() }
configurations { generator }
dependencies { generator 'com.android.tools.metalava:metalava:1.0.0-alpha12' }
tasks.register('generateStubs', JavaExec) {
    classpath = configurations.generator
    mainClass = 'com.android.tools.metalava.Driver'
    maxHeapSize = '3g'
    args file('api.txt').absolutePath, '--stubs', file('generated').absolutePath
}
tasks.register('generatorIdentity') {
    doLast {
        def md = java.security.MessageDigest.getInstance('SHA-256')
        configurations.generator.files.sort { it.name }.each { f ->
            println(f.name + ' ' + md.digest(f.bytes).encodeHex())
        }
    }
}
EOF
)

printf '%s\n' 'Generate Java source without SDK prebuilt input'
(
set -euo pipefail
gradle -p experiment --no-daemon --console=plain generatorIdentity > evidence/generator-dependencies.txt
gradle -p experiment --no-daemon --console=plain generateStubs 2>&1 | tee evidence/generator.log
python - <<'PY'
import hashlib,json,pathlib
root=pathlib.Path('experiment/generated')
files=sorted(root.rglob('*.java'))
assert len(files)>1000, len(files)
for name in ('android/content/Context.java','android/view/View.java','android/content/res/Configuration.java','android/webkit/RenderProcessGoneDetail.java'):
    assert (root/name).is_file(), name
items=[dict(path=p.relative_to(root).as_posix(),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in files]
pathlib.Path('evidence/generated-source-inventory.json').write_text(json.dumps(items,indent=2))
print('PASS: generated',len(files),'Java source files from pinned public API signature, no SDK jar input')
print('Generation only: not compiled, not behavior-compatible, not licensed for distribution by this experiment.')
PY
)

printf '%s\n' 'Normalize only observed generator defects in a separate compile tree'
(
set -euo pipefail
python - <<'PY'
import hashlib,json,pathlib,re,shutil
original=pathlib.Path('experiment/generated')
root=pathlib.Path('experiment/compile-source')
shutil.copytree(original,root)
changes=[]
def change(name,transform):
    path=root/name
    before=path.read_text()
    after=transform(before)
    assert after!=before,name
    path.write_text(after)
    changes.append(dict(path=name,before=hashlib.sha256(before.encode()).hexdigest(),after=hashlib.sha256(after.encode()).hexdigest()))
def replace_once(s,old,new):
    assert s.count(old)==1,old
    return s.replace(old,new)
def insert_member(s,name,member):
    pattern=r'(?m)^public (?:final )?(?:class|interface) '+re.escape(name)+r'[^\n]*\{\s*\n'
    matches=list(re.finditer(pattern,s))
    assert len(matches)==1,name
    at=matches[0].end()
    return s[:at]+member+'\n'+s[at:]
change('android/hardware/camera2/params/OutputConfiguration.java',lambda s:replace_once(s,
    'public OutputConfiguration(android.util.Size arg1, java.lang.Class<java.lang.T> arg2)',
    'public <T> OutputConfiguration(android.util.Size arg1, java.lang.Class<T> arg2)'))
change('android/content/res/XmlResourceParser.java',lambda s:insert_member(s,'XmlResourceParser',
    'public java.lang.String getAttributeNamespace(int index);'))
layout_classes=['widget/Toolbar','widget/ListView','widget/FrameLayout','app/FragmentBreadCrumbs','widget/LinearLayout','media/tv/TvView','widget/AbsoluteLayout','widget/AdapterViewFlipper','widget/RelativeLayout','widget/Gallery','widget/GridLayout','widget/GridView','widget/SlidingDrawer','widget/Spinner','widget/StackView']
for name in layout_classes:
    change('android/'+name+'.java',lambda s,n=name:insert_member(s,n.rsplit('/',1)[-1],
        'protected void onLayout(boolean changed, int l, int t, int r, int b) { throw new RuntimeException("Stub!"); }'))
for kind in ('Cdma','Gsm','Lte','Tdscdma','Wcdma','Nr'):
    name='CellSignalStrength'+kind
    change('android/telephony/'+name+'.java',lambda s,n=name:insert_member(s,n,
        'public int hashCode() { throw new RuntimeException("Stub!"); }\n'
        'public boolean equals(java.lang.Object other) { throw new RuntimeException("Stub!"); }'))
# Exclude JDK platform replacements, but retain the Android-specific
# OpenGL declarations for this compile-only experiment. Unlike the
# Java platform, the desktop JDK does not provide these packages.
# Preserve org/xmlpull separately; it is not org/xml.
excluded=[]
retained=[]
for package in ('java','javax','org/w3c','org/xml'):
    directory=root/package
    if directory.exists():
        for p in sorted(directory.rglob('*.java')):
            name=p.relative_to(root).as_posix()
            if name.startswith('javax/microedition/khronos/'):
                retained.append(name)
            else:
                excluded.append(name)
                p.unlink()
excluded.sort()
retained.sort()
assert excluded and any(n.startswith('java/') for n in excluded)
assert any(n.startswith('javax/microedition/khronos/egl/') for n in retained)
assert any(n.startswith('javax/microedition/khronos/opengles/') for n in retained)
pathlib.Path('evidence/compile-normalization.json').write_text(json.dumps(dict(changes=changes,excluded_java_platform_sources=excluded,retained_android_specific_javax_sources=retained,note='Throwing compile-only declarations; not runtime implementations. No original SDK class bytes used.'),indent=2))
print('Normalized',len(changes),'observed source defects; excluded',len(excluded),'generated JDK platform sources')
PY
)

printf '%s\n' 'Compile normalized generated API sources using only JDK and record diagnostics'
(
set -euo pipefail
mkdir -p experiment/classes
find experiment/compile-source -type f -name '*.java' | LC_ALL=C sort > experiment/java-sources.txt
test "$(wc -l < experiment/java-sources.txt)" -gt 1000
python - <<'PY'
import hashlib,json,pathlib
base=pathlib.Path('experiment/compile-source')
ev=pathlib.Path('evidence')
originals=json.loads((ev/'generated-source-inventory.json').read_text())
normalization=json.loads((ev/'compile-normalization.json').read_text())
expected={x['path'] for x in originals}-set(normalization['excluded_java_platform_sources'])
files=sorted(base.rglob('*.java'))
actual={p.relative_to(base).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in files}
assert set(actual)==expected,(len(expected),len(actual),sorted(expected-set(actual))[:20],sorted(set(actual)-expected)[:20])
listed={pathlib.Path(p).relative_to(base).as_posix() for p in pathlib.Path('experiment/java-sources.txt').read_text().splitlines()}
assert listed==expected
assert len(actual)>1000
(ev/'normalized-java-input-manifest.json').write_text(json.dumps(actual,sort_keys=True,indent=2))
print('PASS: exact normalized javac source input manifest:',len(actual),'files')
PY
javac -version 2>&1 | tee evidence/javac-version.txt
set +e
javac --release 21 -encoding UTF-8 -proc:none -Xmaxerrs 300 -Xmaxwarns 50 -classpath experiment/classes -sourcepath experiment/compile-source -d experiment/classes @experiment/java-sources.txt > evidence/javac.log 2>&1
rc=$?
set -e
printf '%s\n' "$rc" > evidence/javac-exit-code.txt
tail -120 evidence/javac.log
if [ "$rc" -ne 0 ]; then
  echo 'Compilation incomplete; no replacement binary or compatibility claim.'
  exit "$rc"
fi
python - <<'PY'
import hashlib,json,pathlib
root=pathlib.Path('experiment/classes')
files=sorted(root.rglob('*.class'))
names={p.relative_to(root).as_posix() for p in files}
required={'android/content/Context.class','android/view/View.class','android/view/View$OnClickListener.class','android/content/res/Configuration.class','android/webkit/RenderProcessGoneDetail.class'}
assert required <= names, required-names
assert len(files)>3000
assert not any(n.startswith(('java/','org/w3c/','org/xml/')) or (n.startswith('javax/') and not n.startswith('javax/microedition/khronos/')) for n in names), 'Generated Java platform classes must not be present'
assert 'javax/microedition/khronos/egl/EGL10.class' in names
assert 'javax/microedition/khronos/opengles/GL10.class' in names
inventory=[dict(path=p.relative_to(root).as_posix(),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in files]
pathlib.Path('evidence/compiled-class-inventory.json').write_text(json.dumps(inventory,indent=2))
print('PASS: compiled',len(files),'classes from public API signature without SDK prebuilt on classpath')
print('Compilation alone does not establish binary API, runtime, extension or license compatibility.')
PY
)


mkdir -p upstream/AndroidCompat/lib
python - <<'PY'
import hashlib,json,pathlib,zipfile
root=pathlib.Path('experiment/classes')
generated={p.relative_to(root).as_posix():p for p in root.rglob('*.class')}
with zipfile.ZipFile('prior-inventory.zip') as z:
    original={n for n in z.read('regenerated-stub-entries.txt').decode().splitlines() if n.endswith('.class')}
    assert z.read('regenerated-stub-sha256.txt').decode().split()[0]=='2743be4f4c9ba50f8c86ccc0769e5be5246542488b34e6085a2574ca8ac303e3'
assert len(original)==3101
# Only classes present in the earlier deduplicated stub inventory.
# Do not overwrite Suwayomi's own implementations with generated stubs.
selected=sorted(n for n in original & generated.keys() if n.startswith('android/'))
missing=sorted(original-set(selected))
assert len(selected)>3000
target=pathlib.Path('upstream/AndroidCompat/lib/android.jar')
assert not target.exists(), 'Refusing to overwrite an existing compatibility JAR'
with zipfile.ZipFile(target,'w',compression=zipfile.ZIP_DEFLATED) as jar:
    for n in selected:
        jar.writestr(n,generated[n].read_bytes())
result=dict(selected_count=len(selected),missing=missing,excluded_generated=sorted(generated.keys()-set(selected)),generated_jar_sha256=hashlib.sha256(target.read_bytes()).hexdigest(),note='Compile-only experiment; not a replacement binary trust grant. No SDK class bytes copied, no non-Android platform classes included.')
pathlib.Path('evidence/backend-compile-input.json').write_text(json.dumps(result,indent=2))
print('Selected generated Android classes:',len(selected),'missing original entries:',len(missing))
PY

