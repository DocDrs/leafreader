#!/usr/bin/env python3
"""Namespace only the two hash-verified public HTML jars. Never run jar code/scripts.
Upstream source stays byte-identical under vendor; generated imports match shaded classes.
"""
from pathlib import Path
import argparse,hashlib,json,struct,zipfile,io
PREFIX=b'app/leafreader/legadoshadow/jsoup';DOTTED=b'app.leafreader.legadoshadow.jsoup'
EXPECTED={'jsoup-1.23.2.jar':'e9d8c856856680427f096d156f02a414289985c930998fcb519ce5be39b42003','JsoupXpath-2.5.3.jar':'1bcd0643910663a6eb0e506803011b9145b5192b8905b1522ab07d0702ce394a'}
def rewrite_utf(b):return b.replace(b'org/jsoup',PREFIX).replace(b'org.jsoup',DOTTED)
def rewrite_class(data):
 assert data[:4]==b'\xca\xfe\xba\xbe';count=struct.unpack_from('>H',data,8)[0];at=10;out=bytearray(data[:10]);i=1
 sizes={3:4,4:4,5:8,6:8,7:2,8:2,9:4,10:4,11:4,12:4,15:3,16:2,17:4,18:4,19:2,20:2}
 while i<count:
  tag=data[at];at+=1;out.append(tag)
  if tag==1:
   n=struct.unpack_from('>H',data,at)[0];at+=2;v=rewrite_utf(data[at:at+n]);at+=n;assert len(v)<=65535;out.extend(struct.pack('>H',len(v)));out.extend(v)
  else:
   assert tag in sizes;size=sizes[tag];out.extend(data[at:at+size]);at+=size
   if tag in (5,6):i+=1
  i+=1
 out.extend(data[at:]);return bytes(out)
def main():
 a=argparse.ArgumentParser();a.add_argument('--jsoup',type=Path,required=True);a.add_argument('--xpath',type=Path,required=True);a.add_argument('--module',type=Path,required=True);a.add_argument('--out',type=Path,required=True);a.add_argument('--sources',type=Path,required=True);o=a.parse_args();o.out.mkdir(parents=True,exist_ok=True);o.sources.mkdir(parents=True,exist_ok=True);report=[]
 for f in [o.jsoup,o.xpath]:
  raw=f.read_bytes();h=hashlib.sha256(raw).hexdigest();assert h==EXPECTED[f.name],'Pinned artifact hash differs';dest=o.out/('scoped-'+f.name);classes=0
  with zipfile.ZipFile(io.BytesIO(raw))as source,zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED)as z:
   for e in sorted(source.infolist(),key=lambda x:x.filename):
    n=e.filename
    if e.is_dir()or n.upper().endswith(('.SF','.RSA','.DSA'))or n.endswith('module-info.class')or n.startswith('META-INF/versions/'):continue
    data=source.read(e);name=n.replace('org/jsoup',PREFIX.decode())
    if n.endswith('.class'):data=rewrite_class(data);classes+=1
    elif n.startswith('META-INF/services/'):name=name.replace('org.jsoup',DOTTED.decode());data=rewrite_utf(data)
    info=zipfile.ZipInfo(name,(2026,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;info.external_attr=0o644<<16;z.writestr(info,data)
  report.append({'artifact':f.name,'originalSha256':h,'scopedSha256':hashlib.sha256(dest.read_bytes()).hexdigest(),'classes':classes,'change':'constant-pool namespace references and entry names only; signatures/module descriptors/non-Android multi-release variants dropped, notices retained'})
 manifest=json.loads((o.module/'provenance.json').read_text());generated=[]
 for row in manifest['files']:
  f=o.module/row['file'];raw=f.read_bytes();assert hashlib.sha256(raw).hexdigest()==row['sha256'];relative=f.relative_to(o.module/'vendor');dest=o.sources/relative;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text('// Generated namespace-only adaptation; original GPL source under vendor.\n'+raw.decode().replace('org.jsoup','app.leafreader.legadoshadow.jsoup'));generated.append(str(relative))
 (o.out/'scoped-manifest.json').write_text(json.dumps({'artifacts':report,'generatedSources':generated,'originalSourceModified':False},indent=2)+'\n');print('Verified and scoped pinned HTML dependencies; no runtime or scripts executed')
if __name__=='__main__':main()
