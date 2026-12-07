#!/usr/bin/env python3
"""Preserve accepted backend and dependencies; update own desktop JAR and bundle exact publisher JDK."""
import hashlib, json, pathlib, shutil, subprocess, sys, zipfile
def sha(p):
    with p.open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
def members(root): return {p.relative_to(root).as_posix():sha(p) for p in root.rglob('*') if p.is_file()}
def checks(root):
    return {n:h for h,n in (l.split('  ',1) for l in (root/'SHA256SUMS.txt').read_text(encoding='utf-8').splitlines() if l)}
def sums(root):
    values=members(root);values.pop('SHA256SUMS.txt',None)
    (root/'SHA256SUMS.txt').write_text(''.join(h+'  '+n+'\n' for n,h in sorted(values.items())),encoding='utf-8',newline='\n')
    assert {n:h for n,h in members(root).items() if n!='SHA256SUMS.txt'}==checks(root)
def pin_jar(app,digest):
    found=[]
    for jar in sorted(app.glob('*.jar')):
        with zipfile.ZipFile(jar) as z:
            if 'nooir-qa-backend.sha256' in z.namelist():
                assert z.read('nooir-qa-backend.sha256')==digest.encode('ascii')
                found.append(jar)
    assert len(found)==1,found
    return found[0]
def props(p):
    return dict((k,v.strip('"')) for k,v in (line.split('=',1) for line in p.read_text(encoding='utf-8').splitlines() if '=' in line))
mode=sys.argv[1]
root=pathlib.Path(sys.argv[2]).resolve()
app=root/'Nooir-Hub-Windows-Isolated-QA'/'app'
backend=root/'Nooir-Hub-Windows-Isolated-QA'/'backend-repair'/'Suwayomi-Server-v2.4.2366.jar'
digest=sha(backend)
old_proof=json.loads((root/'build-evidence/rebranded-qa-backend-pin.json').read_text())
assert old_proof['backend_sha256']==digest and old_proof['packaged_pin_verified'] and not old_proof['production_trust_changed']
before=json.loads((root.parent/'original-tree.json').read_text())
if mode=='prepare':
    new_app=pathlib.Path(sys.argv[3]).resolve()
    jdk_zip=pathlib.Path(sys.argv[4]).resolve()
    source=pathlib.Path(sys.argv[5]).resolve()
    assert sha(jdk_zip)=='bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2'
    oldjar=pin_jar(app,digest);newjar=pin_jar(new_app,digest)
    # Compare all packaged dependency/native bytes against the earlier accepted
    # tree. Only our own jar changes; retain its original filename and launcher cfg.
    # Compose may regenerate ZIP metadata in its transformed Skiko JAR and
    # derive a different filename suffix. jpackage also emits its own XML.
    # These are NOT reasons to ship new dependency bytes. Keep the accepted
    # tree, require equal logical dependencies, and verify the exact uncompressed
    # members for the one known transformed JAR; all other dependencies must
    # match byte-for-byte. Print a specific mismatch rather than a generic error.
    import re
    def logical(n):
        return re.sub(r'-[0-9a-f]{16,32}\.jar
    old_hash=sha(oldjar);shutil.copyfile(newjar,oldjar)
    assert sha(oldjar)==sha(newjar) and pin_jar(app,digest)==oldjar
    runtime=root/'backend-runtime';runtime.mkdir()
    with zipfile.ZipFile(jdk_zip) as z:
        assert z.testzip() is None
        files=[n for n in z.namelist() if not n.endswith('/')]
        assert len(files)==len(set(files))
        parents={pathlib.PurePosixPath(n).parts[0] for n in files}
        assert len(parents)==1
        for n in files:
            p=pathlib.PurePosixPath(n)
            assert len(p.parts)>1 and '..' not in p.parts and '\\' not in n and ':' not in n
            dst=runtime.joinpath(*p.parts[1:]);dst.parent.mkdir(parents=True,exist_ok=True)
            with z.open(n) as a,dst.open('xb') as b: shutil.copyfileobj(a,b)
        assert len(members(runtime))==len(files)
        for n in files:
            with z.open(n) as f: assert hashlib.file_digest(f,'sha256').hexdigest()==sha(runtime.joinpath(*pathlib.PurePosixPath(n).parts[1:]))
    release=props(runtime/'release')
    assert release['IMPLEMENTOR']=='Eclipse Adoptium'
    assert release['JAVA_RUNTIME_VERSION']=='21.0.13.1+2-LTS'
    assert release['SOURCE']=='.:git:8799347eca78'
    assert release['BUILD_SOURCE']=='git:8d9fd6fa96e5066571a13823b07c2934e5958d8b'
    assert (runtime/'bin/java.exe').is_file() and (runtime/'bin/javac.exe').is_file()
    assert (runtime/'legal').is_dir() and list((runtime/'legal').rglob('LICENSE'))
    assert sha(runtime/'bin/server/jvm.dll')==sha(root/'Nooir-Hub-Windows-Isolated-QA/runtime/bin/server/jvm.dll')
    material=root/'runtime-source'
    assert sha(material/'OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz')=='427e3eaec042f61c93258b5a42c86f3ddbad45a2ba95132dd4a3e3c07414bc8c'
    assert sha(material/'OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip.json')=='eb05ddc92d3be26198938436b58ac49e60a39bfd02a5f1bdf70c45d2b7b9f6a8'
    revision=subprocess.check_output(['git','-C',str(source),'rev-parse','HEAD'],text=True).strip()
    # Archive the actual checked-out source, not the former application's source.
    subprocess.run(['git','-C',str(source),'archive','--format=tar.gz','--prefix=Nooir-Hub-source/','-o',str(material/'Nooir-Hub-application-source.tar.gz'),'HEAD'],check=True)
    proof=dict(source_revision=revision,prior_app_sha256=old_hash,new_app_sha256=sha(oldjar),retained_app_filename=oldjar.name,backend_sha256=digest,production_trust_changed=False,dependencies_match_prior_accepted_tree=True,verified_transformed_jar_metadata_differences=verified_transform,jdk_zip_sha256=sha(jdk_zip),jdk_release=release,bundled_jdk_member_count=len(members(runtime)),bundled_jdk_files=members(runtime),note='Original build-evidence describes the prior accepted backend and UI; this record supersedes the old application identity. Full publisher JDK legal materials and corresponding source/build archives retained.')
    (material/'bundled-backend-runtime-provenance.json').write_text(json.dumps(proof,indent=2),encoding='utf-8')
    sums(material)
    # Retain exact recipe source, keep the previous backend evidence untouched.
    for name in ('NooirLauncher.cs','repack-bundled-restore.py','test-bundled-restore-launcher.ps1','verify-doubleclick-native.ps1'):
        shutil.copyfile(source/'desktop/backend-repair'/name,root/'build-recipes'/name)
    print('PASS: accepted backend, retained dependency/native bytes, verified transformed JAR members, application pin, and full publisher JDK verified',revision)
elif mode=='pack':
    output=pathlib.Path(sys.argv[3])
    proof=json.loads((root/'runtime-source/bundled-backend-runtime-provenance.json').read_text())
    jar=pin_jar(app,digest)
    assert sha(jar)==proof['new_app_sha256'] and members(root/'backend-runtime')==proof['bundled_jdk_files']
    allowed={'Nooir-Hub.exe','START-HERE.txt','SHA256SUMS.txt','build-recipes/NooirLauncher.cs','build-recipes/repack-bundled-restore.py','build-recipes/test-bundled-restore-launcher.ps1','build-recipes/verify-doubleclick-native.ps1','runtime-source/Nooir-Hub-application-source.tar.gz','runtime-source/SHA256SUMS.txt','runtime-source/bundled-backend-runtime-provenance.json',jar.relative_to(root).as_posix()}
    current=members(root)
    assert {n:v for n,v in before.items() if n not in allowed}=={n:v for n,v in current.items() if n not in allowed and not n.startswith('backend-runtime/')},'Unexpected changes to accepted recipient bytes'
    assert 'Nooir-Hub.exe' in current and not (root/'isolated-test-data').exists()
    sums(root)
    output.mkdir()
    archive=output/'Nooir-Hub-Windows-x64-Bundled-Restore-Test.zip'
    with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED,compresslevel=3,allowZip64=True) as z:
        for n in sorted(members(root)): z.write(root/n,'Nooir-Hub-Windows-x64-Bundled-Restore-Test/'+n)
    with zipfile.ZipFile(archive) as z:
        assert z.testzip() is None
        for n,h in members(root).items():
            with z.open('Nooir-Hub-Windows-x64-Bundled-Restore-Test/'+n) as f: assert hashlib.file_digest(f,'sha256').hexdigest()==h,n
    (output/'SHA256SUMS.txt').write_text(sha(archive)+'  '+archive.name+'\n',encoding='utf-8',newline='\n')
    print('PASS: exact recipient ZIP, preserved backend/source/notices, bundled runtime and updated app',sha(archive))
else: raise ValueError(mode)
, '.jar', n)
    def dependencies(folder,own):
        result={}
        for n,h in members(folder).items():
            if n==own.name or n.endswith('.cfg') or n=='.jpackage.xml': continue
            k=logical(n)
            assert k not in result, ('Duplicate logical dependency',k)
            result[k]=(n,h)
        return result
    def jar_members(path):
        with zipfile.ZipFile(path) as z:
            assert z.testzip() is None,path
            rows=[i for i in z.infolist() if not i.is_dir()]
            assert len(rows)==len({i.filename for i in rows}),path
            return {i.filename:(i.file_size,hashlib.sha256(z.read(i)).hexdigest()) for i in rows}
    prev=dependencies(app,oldjar);fresh=dependencies(new_app,newjar)
    print('Dependency keys removed:',sorted(prev.keys()-fresh.keys()),flush=True)
    print('Dependency keys added:',sorted(fresh.keys()-prev.keys()),flush=True)
    assert prev.keys()==fresh.keys(),'Dependency identities changed'
    differences=[];verified_transform=[]
    for k,(oldname,oldhash) in sorted(prev.items()):
        newname,newhash=fresh[k]
        if oldhash==newhash: continue
        if k=='skiko-awt-runtime-windows-x64-0.9.4.2.jar':
            if jar_members(app/oldname)==jar_members(new_app/newname):
                verified_transform.append(dict(logical=k,old=oldname,new=newname,old_sha256=oldhash,new_sha256=newhash))
                continue
        differences.append(dict(logical=k,old=oldname,new=newname,old_sha256=oldhash,new_sha256=newhash))
    print('Verified ZIP-container-only changes:',json.dumps(verified_transform),flush=True)
    print('Unverified dependency byte changes:',json.dumps(differences),flush=True)
    assert not differences,'Unexpected dependency contents changed'
    old_cfg=list(app.glob('*.cfg'));new_cfg=list(new_app.glob('*.cfg'))
    assert len(old_cfg)==len(new_cfg)==1
    # Translate generated names to the original accepted filenames. Preserve
    # classpath order and every JVM option; do not copy the new cfg or XML.
    translated=new_cfg[0].read_text(encoding='utf-8')
    for k,(oldname,_) in prev.items():
        newname=fresh[k][0]
        translated=translated.replace(newname,oldname)
    translated=translated.replace(newjar.name,oldjar.name)
    prior_cfg=old_cfg[0].read_text(encoding='utf-8')
    if prior_cfg!=translated:
        import difflib
        print('\n'.join(difflib.unified_diff(prior_cfg.splitlines(),translated.splitlines(),fromfile='accepted',tofile='new-normalized')),flush=True)
        raise AssertionError('Unexpected application launcher configuration')
    print('PASS: every logical dependency and launcher option verified; retaining original dependency bytes and metadata',flush=True)
    old_hash=sha(oldjar);shutil.copyfile(newjar,oldjar)
    assert sha(oldjar)==sha(newjar) and pin_jar(app,digest)==oldjar
    runtime=root/'backend-runtime';runtime.mkdir()
    with zipfile.ZipFile(jdk_zip) as z:
        assert z.testzip() is None
        files=[n for n in z.namelist() if not n.endswith('/')]
        assert len(files)==len(set(files))
        parents={pathlib.PurePosixPath(n).parts[0] for n in files}
        assert len(parents)==1
        for n in files:
            p=pathlib.PurePosixPath(n)
            assert len(p.parts)>1 and '..' not in p.parts and '\\' not in n and ':' not in n
            dst=runtime.joinpath(*p.parts[1:]);dst.parent.mkdir(parents=True,exist_ok=True)
            with z.open(n) as a,dst.open('xb') as b: shutil.copyfileobj(a,b)
        assert len(members(runtime))==len(files)
        for n in files:
            with z.open(n) as f: assert hashlib.file_digest(f,'sha256').hexdigest()==sha(runtime.joinpath(*pathlib.PurePosixPath(n).parts[1:]))
    release=props(runtime/'release')
    assert release['IMPLEMENTOR']=='Eclipse Adoptium'
    assert release['JAVA_RUNTIME_VERSION']=='21.0.13.1+2-LTS'
    assert release['SOURCE']=='.:git:8799347eca78'
    assert release['BUILD_SOURCE']=='git:8d9fd6fa96e5066571a13823b07c2934e5958d8b'
    assert (runtime/'bin/java.exe').is_file() and (runtime/'bin/javac.exe').is_file()
    assert (runtime/'legal').is_dir() and list((runtime/'legal').rglob('LICENSE'))
    assert sha(runtime/'bin/server/jvm.dll')==sha(root/'Nooir-Hub-Windows-Isolated-QA/runtime/bin/server/jvm.dll')
    material=root/'runtime-source'
    assert sha(material/'OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz')=='427e3eaec042f61c93258b5a42c86f3ddbad45a2ba95132dd4a3e3c07414bc8c'
    assert sha(material/'OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip.json')=='eb05ddc92d3be26198938436b58ac49e60a39bfd02a5f1bdf70c45d2b7b9f6a8'
    revision=subprocess.check_output(['git','-C',str(source),'rev-parse','HEAD'],text=True).strip()
    # Archive the actual checked-out source, not the former application's source.
    subprocess.run(['git','-C',str(source),'archive','--format=tar.gz','--prefix=Nooir-Hub-source/','-o',str(material/'Nooir-Hub-application-source.tar.gz'),'HEAD'],check=True)
    proof=dict(source_revision=revision,prior_app_sha256=old_hash,new_app_sha256=sha(oldjar),retained_app_filename=oldjar.name,backend_sha256=digest,production_trust_changed=False,dependencies_match_prior_accepted_tree=True,jdk_zip_sha256=sha(jdk_zip),jdk_release=release,bundled_jdk_member_count=len(members(runtime)),bundled_jdk_files=members(runtime),note='Original build-evidence describes the prior accepted backend and UI; this record supersedes the old application identity. Full publisher JDK legal materials and corresponding source/build archives retained.')
    (material/'bundled-backend-runtime-provenance.json').write_text(json.dumps(proof,indent=2),encoding='utf-8')
    sums(material)
    # Retain exact recipe source, keep the previous backend evidence untouched.
    for name in ('NooirLauncher.cs','repack-bundled-restore.py','test-bundled-restore-launcher.ps1','verify-doubleclick-native.ps1'):
        shutil.copyfile(source/'desktop/backend-repair'/name,root/'build-recipes'/name)
    print('PASS: accepted backend, exact dependency/native bytes, application pin, and full publisher JDK verified',revision)
elif mode=='pack':
    output=pathlib.Path(sys.argv[3])
    proof=json.loads((root/'runtime-source/bundled-backend-runtime-provenance.json').read_text())
    jar=pin_jar(app,digest)
    assert sha(jar)==proof['new_app_sha256'] and members(root/'backend-runtime')==proof['bundled_jdk_files']
    allowed={'Nooir-Hub.exe','START-HERE.txt','SHA256SUMS.txt','build-recipes/NooirLauncher.cs','build-recipes/repack-bundled-restore.py','build-recipes/test-bundled-restore-launcher.ps1','build-recipes/verify-doubleclick-native.ps1','runtime-source/Nooir-Hub-application-source.tar.gz','runtime-source/SHA256SUMS.txt','runtime-source/bundled-backend-runtime-provenance.json',jar.relative_to(root).as_posix()}
    current=members(root)
    assert {n:v for n,v in before.items() if n not in allowed}=={n:v for n,v in current.items() if n not in allowed and not n.startswith('backend-runtime/')},'Unexpected changes to accepted recipient bytes'
    assert 'Nooir-Hub.exe' in current and not (root/'isolated-test-data').exists()
    sums(root)
    output.mkdir()
    archive=output/'Nooir-Hub-Windows-x64-Bundled-Restore-Test.zip'
    with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED,compresslevel=3,allowZip64=True) as z:
        for n in sorted(members(root)): z.write(root/n,'Nooir-Hub-Windows-x64-Bundled-Restore-Test/'+n)
    with zipfile.ZipFile(archive) as z:
        assert z.testzip() is None
        for n,h in members(root).items():
            with z.open('Nooir-Hub-Windows-x64-Bundled-Restore-Test/'+n) as f: assert hashlib.file_digest(f,'sha256').hexdigest()==h,n
    (output/'SHA256SUMS.txt').write_text(sha(archive)+'  '+archive.name+'\n',encoding='utf-8',newline='\n')
    print('PASS: exact recipient ZIP, preserved backend/source/notices, bundled runtime and updated app',sha(archive))
else: raise ValueError(mode)
