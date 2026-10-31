#!/usr/bin/env python3
"""Build and verify the curated TripDump catalog from Wikimedia's public APIs.

Usage: python3 scripts/build_destination_library.py [--refresh]
Network is required. No credentials or paid APIs are used. Author/license data comes
from each image's CommonsMetadata record, not Wikipedia's article-text license.
"""
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from html import unescape
from pathlib import Path
import hashlib, json, re, sys, time, unicodedata, urllib.parse, urllib.request
from destination_seeds import COUNTRIES, seeds

ROOT=Path(__file__).resolve().parents[1]
CACHE=Path('/tmp/tripdump-destination-metadata-cache')
CACHE.mkdir(exist_ok=True)
UA='TripDumpEducationalCatalog/1.0 (ELEC5619 educational travel planner; Wikimedia photo attribution)'
API='https://en.wikipedia.org/w/api.php'
COMMONS='https://commons.wikimedia.org/w/api.php'
REFRESH='--refresh' in sys.argv
# Explicit real photographs selected from the named article's image list.
# Several lead images are flags, logos or maps and are unsuitable as travel covers.
PHOTO_OVERRIDES = {
    'Hong Kong': ('Hong Kong Skyline view from the peak 2017.jpg', 'Hong Kong'),
    'Singapore': ('Marina Bay, Financial District and Singapore River (35622190292).jpg', 'Singapore'),
    'Petronas Towers': ('Petronas Towers at sunset.JPG', 'Petronas Towers'),
    'Van Gogh Museum': ('Van Gogh Museum in Amsterdam am Abend.jpg', 'Van Gogh Museum'),
    'Acropolis Museum': ('Athens Acropolis Museum (28337763772).jpg', 'Acropolis Museum'),
    'Stanley Park': ('Stanley Park Lagoon.jpg', 'Stanley Park'),
    'CN Tower': ('CN Tower from Puente de Luz, Toronto, Ontario, 2025-08-25 01.jpg', 'CN Tower'),
    'Santorini caldera': ('Santorini cruise ships in caldera.jpg', 'Santorini'),
    'Kuranda Scenic Railway': ('Kuranda Scenic Rail Train Passing Rocky Lookout Bridge.jpg', 'Kuranda Scenic Railway'),
    'Borobudur': ('Borobudur-Nothwest-view.jpg', 'Borobudur'),
}
COORDINATE_ENTITIES={'Itsukushima Shrine':'Q191763','Promenade des Anglais':'Q1849491'}
LONGER_VISITS={'Kuranda Scenic Railway':240,'Barron Falls':180,'Itsukushima Shrine':240,'Terracotta Army':240,'Borobudur':240,'Prambanan':180,'Chichen Itza':480,'Tulum':360,'Statue of Liberty':240,'Alcatraz Island':180,'Great Pyramid of Giza':240,'Akrotiri (prehistoric city)':180}

def request_json(base, params):
    url=base+'?'+urllib.parse.urlencode(params)
    file=CACHE/(hashlib.sha256(url.encode()).hexdigest()+'.json')
    if file.exists() and not REFRESH:return json.loads(file.read_text())
    for retry in range(4):
        try:
            request=urllib.request.Request(url,headers={'User-Agent':UA})
            with urllib.request.urlopen(request,timeout=45) as r: data=json.load(r)
            if 'error' in data: raise ValueError(data['error'])
            file.write_text(json.dumps(data,ensure_ascii=False))
            return data
        except Exception:
            if retry==3:raise
            time.sleep(2*(retry+1))

def batches(items,n=35):
    for i in range(0,len(items),n):yield items[i:i+n]

def pages_for(titles):
    result={}
    for batch in batches(list(dict.fromkeys(titles))):
        data=request_json(API,dict(action='query',format='json',formatversion=2,redirects=1,prop='pageimages|coordinates',piprop='name|original|thumbnail',pithumbsize=960,pilicense='free',colimit='max',titles='|'.join(batch)))
        q=data['query']; pages={p['title']:p for p in q['pages']}
        redirects={p['from']:p['to'] for key in ('normalized','redirects') for p in q.get(key,[])}
        for title in batch:
            canonical=title
            for _ in range(5):canonical=redirects.get(canonical,canonical)
            result[title]=pages.get(canonical,{})
        print(f'Resolved {len(result)} article records',flush=True)
    return result

def plain(value):
    text=re.sub('<[^>]+>',' ',value or '')
    return re.sub(r'\s+',' ',unescape(text)).strip()

def slug(value):
    return re.sub(r'[^a-z0-9]+','-',unicodedata.normalize('NFKD',value).encode('ascii','ignore').decode().lower()).strip('-')

def article(title):return 'https://en.wikipedia.org/wiki/'+urllib.parse.quote(title.replace(' ','_'))

def main():
    selected=seeds()
    titles=[t for city in selected for t in [city['title']]+[a['title'] for a in city['attractions']]]
    pages=pages_for(titles)
    for title,(file,source) in PHOTO_OVERRIDES.items():
        pages[title]['pageimage']=file
        pages[title]['photoSourceTitle']=source
    entities=request_json('https://www.wikidata.org/w/api.php',dict(action='wbgetentities',format='json',ids='|'.join(COORDINATE_ENTITIES.values()),props='claims'))
    for title,entity in COORDINATE_ENTITIES.items():
        coordinate=entities['entities'][entity]['claims']['P625'][0]['mainsnak']['datavalue']['value']
        pages[title]['coordinates']=[dict(lat=coordinate['latitude'],lon=coordinate['longitude'])]
        pages[title]['coordinateSourceUrl']='https://www.wikidata.org/wiki/'+entity
    missing={title:{'image':bool(p.get('pageimage')),'coordinates':bool(p.get('coordinates')),'resolved':p.get('title')} for title,p in pages.items() if not p.get('pageimage') or not p.get('coordinates') or p.get('pageimage','').lower().endswith(('.svg','.gif','.png'))}
    print('CHECK ARTICLE SELECTION:',json.dumps(missing,ensure_ascii=False,indent=2),flush=True)
    (CACHE/'pages.json').write_text(json.dumps(pages,ensure_ascii=False,indent=2))
    if '--inspect' in sys.argv:return
    files=list(dict.fromkeys('File:'+p['pageimage'] for p in pages.values() if p.get('pageimage')))
    infos={}
    for batch in batches(files,40):
        data=request_json(COMMONS,dict(action='query',format='json',formatversion=2,prop='imageinfo',iiprop='url|extmetadata',iiurlwidth=960,titles='|'.join(batch)))
        for page in data['query']['pages']:
            if page.get('imageinfo'):infos[page['title'].replace(' ','_')]=page['imageinfo'][0]
        print(f'Resolved {len(infos)} photo credits',flush=True)
    missing_files=[f for f in files if f.replace(' ','_') not in infos]
    if missing_files:
        data=request_json(API,dict(action='query',format='json',formatversion=2,prop='imageinfo',iiprop='url|extmetadata',iiurlwidth=960,titles='|'.join(missing_files)))
        for page in data['query']['pages']:
            if page.get('imageinfo'):infos[page['title'].replace(' ','_')]=page['imageinfo'][0]
        print(f'Resolved {len(infos)} photos including licensed English Wikipedia files',flush=True)
    (CACHE/'infos.json').write_text(json.dumps(infos,ensure_ascii=False,indent=2))
    issues=[]
    def photo(title,display):
        page=pages[title]; name=page.get('pageimage','')
        info=infos.get(('File:'+name).replace(' ','_'))
        if not info:
            issues.append(f'{title}: missing licensed Wikimedia image: {name}');return None
        meta=info.get('extmetadata',{})
        get=lambda k:plain(meta.get(k,{}).get('value',''))
        license=get('LicenseShortName');author=get('Attribution') or get('Artist')
        if not license or not author:issues.append(f'{title}: missing author/license')
        return dict(url=info.get('thumburl') or info['url'],sourceUrl=info['descriptionurl'],credit=author,license=license,licenseUrl=get('LicenseUrl'),caption=f'{display} — photograph from Wikimedia',fileName=name,sourceArticleUrl=article(page.get('photoSourceTitle',page.get('title',title))))
    def coord(title):
        item=pages[title].get('coordinates',[])
        if not item:
            issues.append(f'{title}: missing coordinates');return dict(latitude=None,longitude=None)
        return dict(latitude=item[0]['lat'],longitude=item[0]['lon'],coordinateSourceUrl=pages[title].get('coordinateSourceUrl',article(title)))
    country_map={c[0]:c[1] for c in COUNTRIES}
    cities=[]
    for seed in selected:
        c=dict(id=slug(seed['name']),name=seed['name'],countryCode=seed['code'],country=country_map[seed['code']],aliases=seed['aliases'],region=seed['region'],description=seed['description'],**coord(seed['title']),photo=photo(seed['title'],seed['name']),sourceArticleUrl=article(seed['title']),attractions=[])
        for attr in seed['attractions']:
            a=dict(id=c['id']+'-'+slug(attr['name']),name=attr['name'],aliases=attr['aliases'],category='ACTIVITY',duration=LONGER_VISITS.get(attr['title'],90),description=attr['description'],**coord(attr['title']),photo=photo(attr['title'],attr['name']),sourceArticleUrl=article(attr['title']))
            c['attractions'].append(a)
        cities.append(c)
    if issues:
        print('ISSUES:',json.dumps(issues,indent=2),flush=True)
        (CACHE/'draft.json').write_text(json.dumps(cities,ensure_ascii=False,indent=2))
        raise SystemExit('Resolve article/photo issues before publishing the catalog.')
    # HEAD validates availability and content type without downloading user-facing media.
    unique={p['url']:p for c in cities for p in [c['photo']]+[a['photo'] for a in c['attractions']]}
    def check(url):
        request=urllib.request.Request(url,headers={'User-Agent':UA},method='HEAD')
        for retry in range(3):
            try:
                with urllib.request.urlopen(request,timeout=30) as r:
                    mime=r.headers.get('Content-Type','')
                    return dict(url=url,status=r.status,contentType=mime,ok=r.status==200 and mime.startswith('image/'))
            except Exception as e:
                if retry==2:return dict(url=url,ok=False,error=str(e))
                time.sleep(1+retry)
    verified=[]
    with ThreadPoolExecutor(max_workers=6) as pool:
        jobs={pool.submit(check,url):url for url in unique}
        for job in as_completed(jobs):
            verified.append(job.result())
            if len(verified)%25==0:print(f'Checked {len(verified)}/{len(unique)} image URLs',flush=True)
    failed=[p for p in verified if not p['ok']]
    (CACHE/'verification.json').write_text(json.dumps(verified,ensure_ascii=False,indent=2))
    if failed:
        print('FAILED PHOTO URLS',json.dumps(failed,indent=2),flush=True)
        (CACHE/'draft.json').write_text(json.dumps(cities,ensure_ascii=False,indent=2))
        raise SystemExit('Resolve failed photo URLs before publishing the catalog.')
    now=datetime.now(timezone.utc).isoformat(timespec='seconds')
    catalog=dict(version=1,countries=[dict(code=code,name=name,aliases=aliases.split('|')) for code,name,aliases in COUNTRIES],cities=cities,metadata=dict(updatedAt=now,cityCount=len(cities),attractionCount=sum(len(c['attractions']) for c in cities),photoCount=len(unique),photoProvider='Wikimedia Commons and English Wikipedia',method='Each photograph is a lead or explicitly selected image from the corresponding Wikipedia article. Flags, logos, maps and satellite pictures are replaced with real photographs. Per-file photographer attribution and license come from Wikimedia imageinfo extmetadata; eight images are hosted on English Wikipedia. Two coordinate records use Wikidata P625.',photoHttpVerifiedAt=now,limitations='Images are remotely hosted and availability can change. Coordinates mark places, not entrances. Descriptions and durations are editorial suggestions, not opening hours, prices or accessibility guarantees. Nearby excursions are identified in descriptions.'))
    output=ROOT/'src/main/resources/static/data/destinations.json'
    output.parent.mkdir(parents=True,exist_ok=True)
    output.write_text(json.dumps(catalog,ensure_ascii=False,indent=2)+'\n')
    report=dict(verifiedAt=now,countryCount=len(COUNTRIES),cityCount=len(cities),attractionCount=sum(len(c['attractions']) for c in cities),uniquePhotos=len(unique),passed=len(verified)-len(failed),failed=len(failed),checks=sorted(verified,key=lambda p:p['url']))
    (ROOT/'docs/destination-photo-verification.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    print(f'Published {len(cities)} cities, {sum(len(c["attractions"]) for c in cities)} attractions; {len(verified)} image URLs verified.',flush=True)

if __name__=='__main__':main()
