"""Read-only repository metadata inventory. No APKs, source-site access or trust changes.

Wire fields follow TachiyomiX index/index.proto, c49ed3584f1f48fc6dfd03efe5e36b868476a0ed.
Independent audit parser, not production engine compatibility proof. JSON numbers stay exact.
"""
import collections, concurrent.futures, gzip, hashlib, io, json, os, pathlib, re, urllib.error, urllib.parse, urllib.request
ROOT=pathlib.Path(__file__).parent
CONFIG=json.loads((ROOT/'repositories.json').read_text())
MAX=24*1024*1024
# Restrict traffic to public catalog endpoints. No redirects to content servers.
HOSTS={'api.github.com','raw.githubusercontent.com','github.com','afanjurl.github.io'}
class Restricted(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,req,fp,code,msg,headers,newurl):
        check_url(newurl)
        if urllib.parse.urlsplit(newurl).hostname!=urllib.parse.urlsplit(req.full_url).hostname and req.has_header('Authorization'):
            raise ValueError('cross-host authenticated redirect')
        return super().redirect_request(req,fp,code,msg,headers,newurl)
def check_url(url):
    p=urllib.parse.urlsplit(url)
    if p.scheme!='https' or p.hostname not in HOSTS or p.username or p.password or p.port not in (None,443):
        raise ValueError('unapproved catalog host')
    if p.path.lower().endswith(('.apk','.jar','.exe','.zip')):
        raise ValueError('binary package prohibited')
    return url
opener=urllib.request.build_opener(Restricted())
def get(url, api=False):
    check_url(url)
    if urllib.parse.urlsplit(url).hostname=='api.github.com' and not api:
        raise ValueError('catalog cannot redirect metadata request to authenticated API')
    headers={'User-Agent':'Nooir-compatibility-audit/1.0'}
    if urllib.parse.urlsplit(url).hostname=='api.github.com' and os.getenv('GH_TOKEN'):
        headers['Authorization']='Bearer '+os.environ['GH_TOKEN']
    with opener.open(urllib.request.Request(url,headers=headers),timeout=15) as f:
        check_url(f.geturl())
        b=f.read(MAX+1)
    if not b or len(b)>MAX: raise ValueError('empty or oversized metadata')
    return b
def varint(b,i):
    n=0
    for shift in range(0,70,7):
        if i>=len(b): raise ValueError('truncated varint')
        x=b[i]; i+=1
        if shift==63 and x>1: raise ValueError('uint64 overflow')
        n|=(x&127)<<shift
        if x<128:return n,i
    raise ValueError('bad varint')
def wire(b):
    out=collections.defaultdict(list);i=0;count=0
    while i<len(b):
        tag,i=varint(b,i);n=tag>>3;t=tag&7;count+=1
        if not n or count>500000:raise ValueError('invalid or excessive fields')
        if t==0:v,i=varint(b,i)
        elif t==2:
            size,i=varint(b,i);end=i+size
            if end>len(b):raise ValueError('truncated field')
            v=b[i:end];i=end
        elif t in (1,5):
            end=i+(8 if t==1 else 4)
            if end>len(b):raise ValueError('truncated fixed field')
            v=b[i:end];i=end
        else:raise ValueError('unsupported wire type')
        out[n].append(v)
    return out
def first(w,n,default=None):return w.get(n,[default])[0]
def string(w,n):return first(w,n,b'').decode('utf-8')
def signed(n):return n-(1<<64) if n>=1<<63 else n
def pb_list(b):
    return [dict(packageName=string(e,2),extensionLib=string(e,4),versionCode=first(e,5,0),versionName=string(e,6),
       sources=[dict(id=signed(first(s,1,0)),language=string(s,3)) for s in map(wire,e.get(8,[]))])
       for e in map(wire,wire(b).get(1,[]))]
def rows_from_json(obj):
    if isinstance(obj,list):return obj
    if isinstance(obj,dict) and isinstance(obj.get('extensions'),list):return obj['extensions']
    raise ValueError('not an extension list')
def sourceid(v):
    if type(v) is int:n=v
    elif isinstance(v,str) and re.fullmatch(r'-?\d+',v):n=int(v)
    else:raise ValueError('non-integer source ID')
    if not -(1<<63)<=n<(1<<63):raise ValueError('source ID outside signed int64')
    return n
def unpack(b):
    if b.startswith(b'\x1f\x8b'):
        with gzip.GzipFile(fileobj=io.BytesIO(b)) as stream:
            b=stream.read(MAX+1)
        if not b or len(b)>MAX:raise ValueError('oversized expanded index')
    return b
def parse(url,b):
    b=unpack(b)
    raw=b.lstrip()
    if raw[:1] in (b'{',b'['):
        obj=json.loads(raw)
        if isinstance(obj,list):return 'legacy-json',obj,{}
        if not isinstance(obj,dict):raise ValueError('unexpected JSON')
        legacy_meta=obj.get('meta') if isinstance(obj.get('meta'),dict) else {}
        key=obj.get('signingKey') or obj.get('signingFingerprint') or legacy_meta.get('signingKeyFingerprint')
        meta={'key_present':bool(key),'key_hash':hashlib.sha256(str(key).encode()).hexdigest() if key else None}
        if 'extensionList' in obj and obj['extensionList'] is not None:return 'modern-json',rows_from_json(obj['extensionList']),meta
        if obj.get('extensionListUrl'):
            u=urllib.parse.urljoin(url,obj['extensionListUrl']);raw2=get(u); decoded=unpack(raw2)
            meta.update(list_url=u,list_sha256=hashlib.sha256(raw2).hexdigest())
            return 'modern-json-external-list',rows_from_json(json.loads(decoded)) if decoded.lstrip()[:1] in (b'{',b'[') else pb_list(decoded),meta
        if isinstance(obj.get('extensions'),list):return 'modern-list-json',obj['extensions'],meta
        if obj.get('index_v2') or obj.get('indexV2'):meta['index_v2']=obj.get('index_v2') or obj.get('indexV2')
        return 'repo-metadata',None,meta
    w=wire(b);key=string(w,3)
    if not string(w,1) or not key:raise ValueError('not a modern store protobuf')
    meta={'key_present':True,'key_hash':hashlib.sha256(key.encode()).hexdigest()}
    if w.get(101):return 'modern-protobuf',pb_list(first(w,101)),meta
    if w.get(102):
        u=urllib.parse.urljoin(url,string(w,102));raw2=get(u); decoded=unpack(raw2)
        meta.update(list_url=u,list_sha256=hashlib.sha256(raw2).hexdigest())
        return 'modern-protobuf-external-list',rows_from_json(json.loads(decoded)) if decoded.lstrip()[:1] in (b'{',b'[') else pb_list(decoded),meta
    raise ValueError('store has no extension list')
def inventory(rows):
    if len(rows)>20000:raise ValueError('too many packages')
    pkgs=collections.Counter(); ids=collections.defaultdict(set);versions=collections.Counter();langs=set();missing=0; invalid=0
    for r in rows:
        if not isinstance(r,dict):raise ValueError('bad package row')
        pkg=r.get('packageName') or r.get('pkg')
        if not isinstance(pkg,str) or not re.fullmatch(r'[A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+',pkg):invalid+=1;continue
        pkgs[pkg]+=1
        version=r.get('extensionLib') or str(r.get('version','')).rsplit('.',1)[0] or 'unknown'
        versions[str(version)]+=1
        if r.get('lang'):langs.add(str(r['lang']))
        ss=r.get('sources') or []
        if not isinstance(ss,list) or len(ss)>20000:raise ValueError('bad source list')
        if not ss:missing+=1
        for s in ss:
            ident=sourceid(s.get('id',0))
            if ident:ids[ident].add(pkg)
            lang=s.get('language') or s.get('lang')
            if lang:langs.add(str(lang))
    return dict(package_count=len(pkgs),source_count=len(ids),languages=sorted(langs),api_versions=dict(versions),unknown_source_packages=missing,invalid_package_rows=invalid,duplicate_packages=sum(n>1 for n in pkgs.values()),conflicting_source_ids=sum(len(p)>1 for p in ids.values())),set(pkgs),ids
def audit(c):
    result=dict(repo=c['repo'],publisher=c['publisher'],advertised=c['advertised'],android='UNTESTED',windows='UNTESTED',runtime_operations={},checks=[])
    try:
        m=json.loads(get('https://api.github.com/repos/'+c['repo'],api=True))
        result.update(archived=m['archived'],last_push=m['pushed_at'],canonical_repo=m['full_name'],maintenance='archived' if m['archived'] else 'not archived; see last push')
        # Resolve branch to immutable SHA so hashes refer to consistent bytes.
        ref=urllib.parse.quote(c['ref'],safe='')
        branch=json.loads(get('https://api.github.com/repos/'+c['publisher']+'/commits/'+ref,api=True))['sha']
        result['catalog_commit']=branch
    except Exception as e:
        result['metadata_error']=str(e);return result,set(),{}
    base='https://raw.githubusercontent.com/'+c['publisher']+'/'+branch+'/'+c['prefix']
    primary=None;pkgs=set();ids={};parsed_candidates=[]
    candidates=list(dict.fromkeys(c['files']+['index.pb','index.min.json','index.json','repo.json']))
    for name in candidates:
        url=base+name
        try:
            raw=get(url);fmt,rows,meta=parse(url,raw)
            # Report immutable evidence URL and actual mutable branch URL separately.
            evidence=dict(filename=name,format=fmt,evidence_url=url,index_url='https://raw.githubusercontent.com/'+c['publisher']+'/'+c['ref']+'/'+c['prefix']+name,sha256=hashlib.sha256(raw).hexdigest(),**meta)
            if rows is not None:
                stats,p,i=inventory(rows);evidence.update(stats)
                parsed_candidates.append((evidence,p,i))
            result['checks'].append(evidence)
        except Exception as e:result['checks'].append(dict(filename=name,status='unavailable-or-unparsed',error=str(e)[:300]))
    # Advertised path is not necessarily equivalent to the pinned raw file.
    try:
        b=get(c['advertised']);fmt,rows,meta=parse(c['advertised'],b)
        result['advertised_result']=dict(format=fmt,sha256=hashlib.sha256(b).hexdigest(),**meta)
        if rows is not None:
            stats,p,i=inventory(rows)
            result['advertised_result'].update(stats)
            primary=dict(result['advertised_result'],index_url=c['advertised'],evidence_url=c['advertised'],filename=urllib.parse.urlsplit(c['advertised']).path.rsplit('/',1)[-1],selection='advertised-index')
            pkgs=p;ids=i
    except Exception as e:result['advertised_result']=dict(status='unavailable-or-unparsed',error=str(e)[:300])
    if primary is None and parsed_candidates:
        # If repo.json is the advertised URL, associate its catalog on the same
        # pinned branch; other fallback indices are marked as alternatives only.
        evidence,p,i=max(parsed_candidates,key=lambda item:item[0]['package_count'])
        primary=dict(evidence,selection='catalog-alternative-not-advertised-endpoint')
        pkgs=p;ids=i
    # Trace the same entrypoint semantics as pinned Mihon/Suwayomi:
    # legacy array requires /index.min.json + adjacent repo.json; legacy
    # metadata may advertise index_v2, whose modern content is authoritative
    # for that path. Limit traversal; do not auto-trust signing key changes.
    try:
        url=c['advertised'];chain=[];visited=set()
        for step in range(4):
            if url in visited:raise ValueError('cyclic index metadata')
            visited.add(url)
            raw=get(url);fmt,rows,meta=parse(url,raw)
            item=dict(url=url,format=fmt,sha256=hashlib.sha256(raw).hexdigest(),**meta)
            chain.append(item)
            if fmt=='legacy-json':
                if not url.endswith('/index.min.json'):raise ValueError('direct legacy array requires /index.min.json')
                legacy_url=url.rsplit('/',1)[0]+'/repo.json'
                legacy=get(legacy_url);lf,lr,lm=parse(legacy_url,legacy)
                chain.append(dict(url=legacy_url,format=lf,sha256=hashlib.sha256(legacy).hexdigest(),**lm))
                if not lm.get('key_present'):raise ValueError('legacy repo metadata lacks key')
                if lm.get('index_v2'):
                    url=urllib.parse.urljoin(legacy_url,lm['index_v2']);continue
                stats,p,i=inventory(rows);item.update(stats)
                primary=dict(item,index_url=url,evidence_url=url,selection='legacy-store-with-metadata');pkgs=p;ids=i;break
            if fmt=='repo-metadata':
                if not meta.get('key_present'):raise ValueError('legacy repo metadata lacks key')
                if meta.get('index_v2'):
                    url=urllib.parse.urljoin(url,meta['index_v2']);continue
                legacy_url=url.rsplit('/',1)[0]+'/index.min.json'
                legacy=get(legacy_url);lf,lr,lm=parse(legacy_url,legacy)
                if lf!='legacy-json':raise ValueError('expected legacy array catalog')
                stats,p,i=inventory(lr);chain.append(dict(url=legacy_url,format=lf,sha256=hashlib.sha256(legacy).hexdigest(),**stats))
                primary=dict(chain[-1],index_url=legacy_url,evidence_url=legacy_url,selection='legacy-store-with-metadata');pkgs=p;ids=i;break
            if rows is None or not meta.get('key_present'):raise ValueError('no modern store key/catalog')
            stats,p,i=inventory(rows);item.update(stats)
            primary=dict(item,index_url=url,evidence_url=url,selection='resolved-modern-store');pkgs=p;ids=i;break
        else:raise ValueError('repository metadata hop limit')
        result['entrypoint_status']='metadata-route-parsed'
    except Exception as e:result['entrypoint_status']='needs-review';result['entrypoint_error']=str(e)[:300]
    result['entrypoint_chain']=chain
    result['primary']=primary
    result['catalog_count_disagreement']=len({e['package_count'] for e,_,_ in parsed_candidates})>1
    return result,pkgs,ids
def selftest():
    assert sourceid('-9223372036854775808')==-(1<<63)
    assert signed((1<<64)-1)==-1
    rows=[dict(pkg='test.one',version='1.4.1',sources=[dict(id='9223372036854775807',lang='en')]),dict(pkg='test.two',version='1.6.2',sources=[dict(id=9223372036854775807,lang='pt-BR')])]
    a,p,i=inventory(rows);assert a['package_count']==2 and a['source_count']==1 and a['conflicting_source_ids']==1
    assert wire(b'\x08\x96\x01')[1]==[150]
    assert unpack(gzip.compress(b'\x08\x96\x01'))==b'\x08\x96\x01'
    assert parse('https://raw.githubusercontent.com/example/example/main/repo.json',b'{"meta":{"signingKeyFingerprint":"synthetic"},"index_v2":"index.pb"}')[2]['key_present']
    for b in (b'\x80',b'\x0a\x05a',b'\x00'):
        try:wire(b)
        except ValueError:continue
        raise AssertionError('malformed protobuf accepted')
    try:check_url('http://localhost/index.json')
    except ValueError:pass
    else:raise AssertionError('unsafe URL accepted')
selftest()
with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:audits=list(pool.map(audit,CONFIG))
packages=collections.defaultdict(set);sources=collections.defaultdict(set)
for row,p,ids in audits:
    for k in p:packages[k].add(row['repo'])
    for k in ids:sources[k].add(row['repo'])
for row,p,ids in audits:
    row['cross_repo_overlapping_packages']=sum(len(packages[k])>1 for k in p)
    row['cross_repo_overlapping_source_ids']=sum(len(sources[k])>1 for k in ids)
    print(row['repo'], 'ARCHIVED' if row.get('archived') else row.get('last_push','unknown'), json.dumps({k:row['primary'][k] for k in ('format','package_count','source_count','api_versions','languages','unknown_source_packages')} if row.get('primary') else {}), 'overlap',row['cross_repo_overlapping_packages'],row['cross_repo_overlapping_source_ids'])
out=pathlib.Path('extension-audit-results');out.mkdir(exist_ok=True)
report={'schema_source':'https://github.com/mihonapp/tachiyomix/blob/c49ed3584f1f48fc6dfd03efe5e36b868476a0ed/index/index.proto','warning':'Declared catalog metadata only, not APK trust or runtime proof. Unknown source counts are lower bounds; overlapping IDs/packages are not necessarily harmful conflicts. No APKs fetched or installed.','repositories':[r for r,p,i in audits],'global_unique_declared_packages':len(packages),'global_unique_nonzero_source_ids':len(sources)}
(out/'inventory.json').write_text(json.dumps(report,indent=2))
print('Catalogs with parsed index:',sum(r.get('primary') is not None for r,_,_ in audits),'of',len(audits))
