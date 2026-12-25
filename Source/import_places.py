import sys,collections,re,gzip,pathlib
sys.path.insert(0,'.maptools')
import osmium as o
root=pathlib.Path('app/src/main/assets/osm')
root.mkdir(exist_ok=True)
out=collections.defaultdict(dict)
fp=o.FileProcessor('south.osm.pbf',o.osm.NODE|o.osm.WAY).with_locations('sparse_mem_array').with_filter(o.filter.KeyFilter('name','name:en','brand')).with_filter(o.filter.KeyFilter('shop','amenity','tourism','highway','public_transport','railway','leisure','office','aeroway'))
for item in fp:
 t=item.tags
 name=t.get('name:en') or t.get('name') or t.get('brand')
 if not name:continue
 key=re.sub('[^a-z0-9]','',name.lower())[:2]
 if len(key)<2:continue
 if item.is_node():loc=item.location
 elif len(item.nodes):loc=item.nodes[len(item.nodes)//2].location
 else:continue
 if not loc.valid():continue
 lat,lon=loc.lat,loc.lon
 if not (6<=lat<=38 and 68<=lon<=98):continue
 kind=next((t.get(k) for k in ('shop','amenity','tourism','railway','public_transport','leisure','office','aeroway') if t.get(k)),'road')
 if kind in ('yes','no'):kind='Shop' if t.get('shop') else 'Landmark'
 label=kind.replace('_',' ').capitalize()
 where=[t.get(k) for k in ('addr:street','addr:suburb','addr:city','addr:district')]
 if 12.8<lat<13.28 and 80.02<lon<80.34 and not where[2]:where[2]='Chennai'
 desc=', '.join(dict.fromkeys(filter(None,[label]+where)))
 ident=(name.lower(),round(lat,2 if kind=='road' else 3),round(lon,2 if kind=='road' else 3))
 out[key][ident]=f'{name}\t{desc}\t{lat:.6f}\t{lon:.6f}'
for k,v in out.items():(root/(k+'.bin')).write_bytes(gzip.compress(('\n'.join(sorted(v.values()))).encode(),compresslevel=4,mtime=0))
print(sum(len(v) for v in out.values()),sum(p.stat().st_size for p in root.iterdir()))
print([x for x in out['dm'].values() if 'Chennai' in x][:6])
print([x for x in out['ex'].values() if x.lower().startswith('express avenue')][:3])
