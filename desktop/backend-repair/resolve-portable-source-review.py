"""Review retained exact dependency inputs; no application compilation or binary publication."""
import collections
import concurrent.futures
import hashlib
import io
import json
import pathlib
import re
import subprocess
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

out=pathlib.Path('source-closure')
out.mkdir()
poms=out/'parent-and-publisher-poms'
poms.mkdir()
sources=out/'publisher-source-candidates'
sources.mkdir()
with zipfile.ZipFile('exact-deps.zip') as z:
    matches=[n for n in z.namelist() if n.endswith('/dependency-review.json') or n=='dependency-review.json']
    assert len(matches)==1
    prior=json.loads(z.read(matches[0]))
assert prior['input_artifact']==16192306773
assert len(prior['components'])==247
repos=['https://repo.maven.apache.org/maven2','https://dl.google.com/dl/android/maven2','https://packages.jetbrains.team/maven/p/ij/intellij-dependencies','https://packages.jetbrains.team/maven/p/kpm/public','https://maven.pkg.jetbrains.space/public/p/compose/dev','https://jitpack.io']
def fetch(url,limit=2*1024*1024):
    try:
        req=urllib.request.Request(url,headers={'User-Agent':'Nooir-source-review/1.0'})
        with urllib.request.urlopen(req,timeout=12) as f:
            data=f.read(limit+1)
        if len(data)<=limit: return data
    except (OSError,ValueError): pass
    return None
def field(node,name):
    x=node.find('{*}'+name) if node is not None else None
    return x.text.strip() if x is not None and x.text else ''
def licenses(node):
    return [dict(name=field(l,'name'),url=field(l,'url')) for l in node.findall('{*}licenses/{*}license')]
def rel(key):
    assert len(key)==3 and all(re.fullmatch(r'[A-Za-z0-9_.+-]+',v) and v not in ('.','..') for v in key),key
    g,a,v=key
    return g.replace('.','/')+'/'+a+'/'+v+'/'+a+'-'+v
def save_pom(key,raw,url):
    h=hashlib.sha256(raw).hexdigest()
    p=poms/(h+'.pom')
    p.write_bytes(raw)
    return dict(coordinate=':'.join(key),url=url,sha256=h)
def pom(key,preferred=None):
    urls=([preferred] if preferred else [])+[b+'/'+rel(key)+'.pom' for b in repos]
    for url in dict.fromkeys(urls):
        if not url.startswith(tuple(b+'/' for b in repos)): continue
        raw=fetch(url)
        if not raw: continue
        try: n=ET.fromstring(raw)
        except ET.ParseError: continue
        if n.tag.rsplit('}',1)[-1]!='project': continue
        # Parent coordinates can be inherited; never accept a mismatched artifact ID.
        if field(n,'artifactId')!=key[1]: continue
        group=field(n,'groupId') or field(n.find('{*}parent'),'groupId')
        version=field(n,'version') or field(n.find('{*}parent'),'version')
        if group and '$' not in group and group!=key[0]: continue
        if version and '$' not in version and version!=key[2]: continue
        return n,save_pom(key,raw,url)
    return None,None
def classify(ls):
    text=' '.join(x['name']+' '+x['url'] for x in ls).lower()
    if not text: return 'unresolved-license'
    if re.search(r'\b(?:agpl|lgpl|gpl|mpl|epl|cddl|copyleft)\b|general public license|mozilla public license|eclipse public license|common development and distribution',text): return 'source-obligation-review'
    if re.search(r'apache|\bmit\b|\bbsd\b|isc license|public domain|unlicense|zlib|universal permissive license|unicode|bouncy castle licence|\bcc0\b',text): return 'permissive-declaration-review'
    return 'other-license-review'
# Pin previously missing JitPack repositories to the exact resolved revisions.
git_pins={
 'com.github.Aliucord:axml:ed26565eb0':('Aliucord/axml','ed26565eb04b3ee99589901e6f379280f0a7a911',{}),
 'com.github.Suwayomi:exposed-migrations:3.11.0':('Suwayomi/exposed-migrations','6a05b7bae3d29dd231efed681a5a050055f39131',{'LICENSE':'bb6a909618d905c1ad9bb6f47f6b2ec5f56e65d2','README.md':'a5f245fdf7df458638525fb706dbcbe6e54b9e9e'}),
 'com.github.gpanther:java-nat-sort:natural-comparator-1.1':('gpanther/java-nat-sort','21c83ae2e03bf9c85bcbfaf8ecd6933110824d77',{'LICENSE':'8f71f43fee3f78649d238238cbde51e6d7055c82'}),
 'com.github.null2264:injekt-koin:ee267b2e27':('null2264/injekt-koin','ee267b2e2763bf18abdc60de42c95b8ffc4ae3c9',{'LICENSE':'0e72b905f435d10e24f88b2d35f65e8962e7623a'})
}
def inspect_git(coord):
    repo,revision,files=git_pins[coord]
    evidence=[]
    for name,blob in files.items():
        url='https://raw.githubusercontent.com/'+repo+'/'+revision+'/'+name
        raw=fetch(url)
        assert raw is not None and hashlib.sha1(b'blob '+str(len(raw)).encode()+b'\0'+raw).hexdigest()==blob,(coord,name)
        target=out/('git-'+repo.replace('/','-')+'-'+name.replace('/','-'))
        target.write_bytes(raw)
        evidence.append(dict(file=name,url=url,git_blob=blob,sha256=hashlib.sha256(raw).hexdigest()))
    return dict(repository=repo,revision=revision,license_files=evidence,
                note='No root license located in pinned AXML source; inspect original provenance and file headers, do not infer rights.' if not files else 'Exact root texts retained; exposed-migrations README specifies mixed MIT/MPL-2.0 for fork additions. Not binary correspondence or blanket approval.')
def inspect(row):
    coord=row['coordinate']
    key=tuple(coord.split(':'))
    result=dict(coordinate=coord,prior_status=row['status'],licenses=row['licenses'],chain=[],status=classify(row['licenses']))
    if not result['licenses']:
        node,entry=pom(key,row.get('pom_url'))
        seen=set()
        for _ in range(12):
            if node is None or entry is None or entry['coordinate'] in seen: break
            seen.add(entry['coordinate']);result['chain'].append(entry)
            ls=licenses(node)
            if ls:
                result['licenses']=ls
                result['status']=classify(ls)
                result['license_declared_by']=entry['coordinate']
                break
            parent=node.find('{*}parent')
            if parent is None: break
            parent_key=tuple(field(parent,k) for k in ('groupId','artifactId','version'))
            if not all(parent_key) or any('$' in k for k in parent_key): break
            node,entry=pom(parent_key)
    else:
        result['license_declared_by']=coord
    if coord in git_pins:
        result['git_evidence']=inspect_git(coord)
        # JitPack POM metadata alone cannot override the source license.
        if coord.startswith('com.github.Aliucord:'):
            result['status']='unresolved-license'
        elif coord.startswith('com.github.Suwayomi:'):
            result['licenses']=[dict(name='MIT / MPL-2.0 (file-level)',url='https://github.com/Suwayomi/exposed-migrations/blob/6a05b7bae3d29dd231efed681a5a050055f39131/README.md')]
            result['status']='source-obligation-review'
        else:
            result['licenses']=[dict(name='Apache-2.0' if 'gpanther' in coord else 'MIT',url=result['git_evidence']['license_files'][0]['url'])]
            result['status']='permissive-declaration-review'
    if result['status']=='source-obligation-review':
        # Check the publisher's exact version sources, not a current main branch.
        # A Maven source archive is a candidate, not proof of complete source
        # or LGPL relinkability. Store source only, not runtime class archives.
        urls=[row.get('source_jar_candidate')]+[b+'/'+rel(key)+'-sources.jar' for b in repos]
        for url in dict.fromkeys(u for u in urls if u):
            if not url.startswith(tuple(b+'/' for b in repos)): continue
            raw=fetch(url,40*1024*1024)
            if raw is None: continue
            try:
                with zipfile.ZipFile(io.BytesIO(raw)) as z:
                    if z.testzip() is not None: continue
                    names=z.namelist()
                    if not any(n.endswith(('.java','.kt','.scala','.groovy','.c','.cpp','.h')) for n in names): continue
                    if any(pathlib.PurePosixPath(n).is_absolute() or '..' in pathlib.PurePosixPath(n).parts or n.lower().endswith(('.class','.exe','.dll','.jar','.so','.lib')) for n in names): continue
            except (zipfile.BadZipFile,RuntimeError): continue
            h=hashlib.sha256(raw).hexdigest()
            target=sources/('-'.join(key)+'-sources.zip')
            target.write_bytes(raw)
            result['source_candidate']=dict(url=url,sha256=h,bytes=len(raw),archive=target.name,note='Exact version publisher sources; completeness/relink rights still require verification.')
            break
    return result
with concurrent.futures.ThreadPoolExecutor(max_workers=16) as pool:
    results=list(pool.map(inspect,prior['components']))
counts=collections.Counter(r['status'] for r in results)
report=dict(input_artifact=16237804479,full_portable_review_artifact=16192306773,counts=dict(counts),components=results,
    note='Inherited declarations and source candidates; not full corresponding source or approval. LGPL shaded relinkability, AXML rights, nested native dependencies, WebView and generated declaration licensing still require concrete disposition.')
(out/'source-closure-review.json').write_text(json.dumps(report,indent=2))
for r in results:
    if r['prior_status']!=r['status'] or r['status']!='permissive-declaration-review':
        print(r['prior_status'],'=>',r['status'],r['coordinate'],'declared by',r.get('license_declared_by','-'),'source candidate',bool(r.get('source_candidate')))
print('Resolved declaration counts:',dict(counts))
print('Exact version source candidates retained:',sum('source_candidate' in r for r in results))
files=sorted(p for p in out.rglob('*') if p.is_file())
(out/'SHA256SUMS.txt').write_text(''.join(hashlib.sha256(p.read_bytes()).hexdigest()+'  '+p.relative_to(out).as_posix()+'\n' for p in files))
