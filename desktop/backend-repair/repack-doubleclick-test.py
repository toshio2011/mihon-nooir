#!/usr/bin/env python3
"""Wrap the exact accepted Windows delivery with a native launcher. No app or backend rebuild."""
import hashlib,pathlib,shutil,sys,zipfile,json
def sha(p):
    with p.open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
def members(root): return {p.relative_to(root).as_posix():sha(p) for p in root.rglob('*') if p.is_file()}
def checks(root):
    p=root/'SHA256SUMS.txt'
    return {line.split('  ',1)[1]:line.split('  ',1)[0] for line in p.read_text(encoding='utf-8').splitlines() if line}
mode=sys.argv[1];root=pathlib.Path(sys.argv[2]);dest=pathlib.Path(sys.argv[3])
if mode=='extract':
    assert sha(root)=='37219381b0754aa863e1c730adea24dc942e9a1540a895037b94008e916dbe29'
    with zipfile.ZipFile(root) as z:
        assert z.testzip() is None
        names=z.namelist();assert len(names)==len(set(names))
        assert all(n.startswith('Nooir-Hub-Windows-x64-Isolated-Test/') and '..' not in pathlib.PurePosixPath(n).parts and '\\' not in n for n in names)
        z.extractall(dest)
    target=dest/'Nooir-Hub-Windows-x64-Isolated-Test'
    before=members(target);expected=checks(target)
    assert {n:v for n,v in before.items() if n!='SHA256SUMS.txt'}==expected
    (dest/'original-tree.json').write_text(json.dumps(before,sort_keys=True),encoding='utf-8')
    print('PASS: accepted recipient tree and all original checksums verified',len(before))
elif mode=='pack':
    before=json.loads((root.parent/'original-tree.json').read_text())
    current=members(root)
    allowed={'Nooir-Hub.exe','START-HERE.txt','SHA256SUMS.txt','build-recipes/NooirLauncher.cs','build-recipes/NOOIR_LAUNCHER_BUILD.txt'}
    assert {n:v for n,v in before.items() if n not in allowed}=={n:v for n,v in current.items() if n not in allowed},'Original recipient tree changed'
    assert all(n in current for n in allowed)
    current.pop('SHA256SUMS.txt')
    (root/'SHA256SUMS.txt').write_text(''.join(v+'  '+n+'\n' for n,v in sorted(current.items())),encoding='utf-8',newline='\n')
    assert {n:v for n,v in members(root).items() if n!='SHA256SUMS.txt'}==checks(root)
    dest.mkdir(exist_ok=False)
    output=dest/'Nooir-Hub-Windows-x64-DoubleClick-Test.zip'
    with zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED,compresslevel=3,allowZip64=True) as z:
        for p in sorted(root.rglob('*')):
            if p.is_file(): z.write(p,'Nooir-Hub-Windows-x64-DoubleClick-Test/'+p.relative_to(root).as_posix())
    with zipfile.ZipFile(output) as z:
        assert z.testzip() is None
        for n,v in members(root).items(): 
            with z.open('Nooir-Hub-Windows-x64-DoubleClick-Test/'+n) as f: assert hashlib.file_digest(f,'sha256').hexdigest()==v,n
    (dest/'SHA256SUMS.txt').write_text(sha(output)+'  '+output.name+'\n',encoding='utf-8',newline='\n')
    print('PASS: original app/backend and source material bytes unchanged; complete repack verified',sha(output))
else: raise ValueError(mode)
