"""Read-only Anvil/NBT palette search on the closed, task-owned natural probe save."""
import argparse,gzip,io,json,math,struct,zlib
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('--evidence',type=Path,required=True);a=p.parse_args()
root=Path(__file__).resolve().parents[2]/'build/nether-g11f-snapshot-v1/build/nether-g11-run/saves/nether_g11f/DIM-1/region'
class NBT:
    def __init__(self,b):self.f=io.BytesIO(b)
    def take(self,n):return self.f.read(n)
    def num(self,fmt):return struct.unpack('>'+fmt,self.take(struct.calcsize('>'+fmt)))[0]
    def string(self):return self.take(self.num('H')).decode('utf-8')
    def tag(self,t):
        if t in [1,2,3,4,5,6]:return self.num({1:'b',2:'h',3:'i',4:'q',5:'f',6:'d'}[t])
        if t==7:return self.take(self.num('i'))
        if t==8:return self.string()
        if t==9:
            kind=self.num('b');return [self.tag(kind) for _ in range(self.num('i'))]
        if t==10:
            d={}
            while True:
                kind=self.num('b')
                if kind==0:return d
                name=self.string();d[name]=self.tag(kind)
        if t in [11,12]:return [self.num('i' if t==11 else 'q') for _ in range(self.num('i'))]
        raise ValueError(t)
    def read(self):t=self.num('b');self.string();return self.tag(t)
def value(container,index,minbits):
    palette=container['palette']
    if len(palette)==1:return palette[0]
    bits=max(minbits,(len(palette)-1).bit_length());per=64//bits
    return palette[((container['data'][index//per] & ((1<<64)-1)) >> ((index%per)*bits))&((1<<bits)-1)]
results={};chunks=0;dark_candidates=[]
for file in sorted(root.glob('r.*.mca')):
    with file.open('rb') as f:
        locations=f.read(4096)
        for i in range(1024):
            location=int.from_bytes(locations[i*4:i*4+4],'big');sector=location>>8
            if not sector:continue
            f.seek(sector*4096);size=int.from_bytes(f.read(4),'big');compression=f.read(1)[0];payload=f.read(size-1)
            if compression==2:raw=zlib.decompress(payload)
            elif compression==1:raw=gzip.decompress(payload)
            elif compression==3:raw=payload
            else:raise ValueError(compression)
            chunk=NBT(raw).read()
            if chunk.get('Status') not in ['full','minecraft:full']:continue
            chunks+=1;sections={s['Y']:s for s in chunk['sections'] if 'block_states' in s}
            def local_state(lx,ly,lz):
                if not 0<=lx<16 or not 0<=lz<16 or ly//16 not in sections:return None
                return value(sections[ly//16]['block_states'],(ly%16)*256+lz*16+lx,4)
            for sy,s in sections.items():
                palette=s['block_states']['palette']
                if not any('weathered_root_remains' in v['Name'] or 'scree_rubble' in v['Name'] or 'cinder_scrub' in v['Name'] or 'ash_star_flower' in v['Name'] for v in palette):continue
                for index in range(4096):
                    state=value(s['block_states'],index,4);name=state['Name'];y=sy*16+index//256
                    key=None
                    if 'ash_star_flower' in name:key='lower_flower' if y<123 else 'ash_star_flower'
                    if 'weathered_root_remains' in name and y<123:key='lower_root'
                    elif 'cinder_scrub' in name and y<123:key='lower_scrub'
                    elif 'scree_rubble' in name:
                        lowerindex=(index-256)%4096;below=sections.get((y-1)//16)
                        if below and 'obsidian_scree' in value(below['block_states'],lowerindex,4)['Name']:key='dark_host_rubble'
                    if key and key not in results:
                        lx=index&15;lz=(index>>4)&15
                        if key=='dark_host_rubble':
                            dark_candidates.append({'x':chunk['xPos']*16+lx,'y':y,'z':chunk['zPos']*16+lz,
                                'adjacent_at_plant_y':{label:(local_state(lx+dx,y,lz+dz) or {}).get('Name') for label,dx,dz in [('n',0,-1),('s',0,1),('e',1,0),('w',-1,0)]}})
                        air={'minecraft:air','minecraft:cave_air','minecraft:void_air'}
                        clear=True
                        for dz,dy in [(0,1),(0,2),(1,0),(1,1),(1,2),(2,0),(2,1),(2,2)]:
                            around=local_state(lx,y+dy,lz+dz)
                            if around is None or around['Name'] not in air:clear=False;break
                        if not clear:continue
                        biome=value(s['biomes'],((index//256)//4)*16+(((index>>4)&15)//4)*4+(index&15)//4,1)
                        if key=='lower_root' and 'rootbound_caves' not in biome:continue
                        if key=='lower_flower' and 'ash_caverns' not in biome:continue
                        results[key]={'x':chunk['xPos']*16+(index&15),'y':y,'z':chunk['zPos']*16+((index>>4)&15),'state':state,'biome':biome,'source':str(file),'chunk_status':chunk['Status']}
            if len(results)==5:break
    if len(results)==5:break
result={'status':'read_only_samples','full_chunks_read':chunks,'samples':results,'dark_host_candidates':dark_candidates}
(a.evidence/'offline-natural-samples.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8');print(json.dumps(result,ensure_ascii=False))
