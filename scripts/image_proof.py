#!/usr/bin/env python3
"""Manifeste de confiance : le job CI archive le manifeste et le SBOM, sans auto-attestation par le groupe."""
import argparse,hashlib,json,os,pathlib,re,subprocess,sys
def sha(path):return 'sha256:'+hashlib.sha256(pathlib.Path(path).read_bytes()).hexdigest()
def digest(ref):
    return subprocess.check_output([os.getenv('CRANE_BIN','crane'),'digest',ref],text=True).strip()
def verify(proof,commit,build,ref,sbom):
    expected=proof['digest']
    actual=digest(ref)
    if not re.fullmatch('sha256:[0-9a-f]{64}',expected):raise ValueError('digest invalide')
    if proof['commit']!=commit or proof['buildNumber']!=build or expected!=actual or proof['sbomSha256']!=sha(sbom):
        raise ValueError(f'REFUS : attendu {expected}; observé {actual}; contrôle commit/build/SBOM')
    print(f'ACCEPTE commit={commit} build={build} digest={actual}')
    return actual
def main():
    p=argparse.ArgumentParser();p.add_argument('action',choices=['create','verify']);p.add_argument('--commit',required=True);p.add_argument('--build',required=True);p.add_argument('--image',required=True);p.add_argument('--sbom',required=True);p.add_argument('--file',required=True);p.add_argument('--jar',default='target/code212-projets-1.0.0.jar');a=p.parse_args()
    path=pathlib.Path(a.file)
    if a.action=='create':
        data={'commit':a.commit,'buildNumber':a.build,'image':a.image,'digest':digest(a.image),'jarSha256':sha(a.jar),'sbomSha256':sha(a.sbom),'scope':'Maven runtime dependencies / JAR','trust':'trusted CI artifact'}
        path.parent.mkdir(parents=True,exist_ok=True);path.write_text(json.dumps(data,indent=2)+'\n')
        print(json.dumps(data,indent=2));return
    try: verify(json.loads(path.read_text()),a.commit,a.build,a.image,a.sbom)
    except (ValueError,subprocess.CalledProcessError) as e:print(e,file=sys.stderr);sys.exit(1)
if __name__=='__main__':main()
