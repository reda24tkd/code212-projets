#!/usr/bin/env python3
"""Recette réelle Docker, ou JVM locale extraite de l'image par digest (pas un conteneur)."""
import argparse,contextlib,hashlib,json,os,pathlib,subprocess,tarfile,tempfile,time,urllib.request,urllib.error
from image_proof import digest,sha

def health(port):
    try:
        with urllib.request.urlopen(f'http://127.0.0.1:{port}/health',timeout=3) as r:
            return r.status,r.read().decode().strip()
    except urllib.error.HTTPError as e:return e.code,e.read().decode().strip()
    except (OSError,TimeoutError):return 0,'indisponible'

def image_jar(ref, output):
    # crane export vérifie les blobs de l'image dans le registre.
    cmd=[os.getenv('CRANE_BIN','crane'),'export',ref,'-']
    with subprocess.Popen(cmd,stdout=subprocess.PIPE) as p:
        found=False
        with tarfile.open(fileobj=p.stdout,mode='r|*') as tar:
            for member in tar:
                if member.name.lstrip('./')=='app/code212-projets.jar':
                    pathlib.Path(output).write_bytes(tar.extractfile(member).read());found=True
        if p.wait()!=0 or not found:raise RuntimeError('JAR introuvable dans image')

@contextlib.contextmanager
def launch(ref, proof, port, mode='docker', delay=0, unhealthy=False):
    expected=proof['digest']
    actual=digest(ref)
    if expected!=actual:raise ValueError(f'digest refusé : {actual} != {expected}')
    name=f'code212-recipe-{port}'
    with tempfile.TemporaryDirectory() as td:
        jar=pathlib.Path(td)/'image.jar'
        image_jar(ref,jar)
        if sha(jar)!=proof['jarSha256']:raise ValueError('JAR de image différent du JAR testé')
        env={**os.environ,'PORT':str(port),'DEMO_DELAY_MS':str(delay),'DEMO_UNHEALTHY':str(unhealthy).lower()}
        print(f'mode={mode} image={ref} digest={actual} jar={sha(jar)}',flush=True)
        if mode=='docker':
            subprocess.run(['docker','pull',ref],check=True)
            args=['docker','run','-d','--rm','--name',name,'-p',f'127.0.0.1:{port}:8080',
                  '-e','PORT=8080','-e','BIND_ADDRESS=0.0.0.0','-e','DEMO_DELAY_MS','-e','DEMO_UNHEALTHY']
            for key in ('DB_URL','DB_USER','DB_PASSWORD','DB_SCHEMA','TEAM_TOKEN','CI_TOKEN','REVIEW_TOKEN','RECIPE_TOKEN','LABEL_TOKEN'):
                if key in env:args+=['-e',key]
            subprocess.run(args+[ref],env=env,check=True)
            proc=None
        else:
            log=open(pathlib.Path(td)/'app.log','w')
            proc=subprocess.Popen(['java','-jar',str(jar),str(port)],env=env,stdout=log,stderr=subprocess.STDOUT)
        try:
            code,body=0,'indisponible'
            for _ in range(40):
                code,body=health(port)
                if code!=0:break
                if proc is not None and proc.poll() is not None:break
                time.sleep(.25)
            print(f'GET /health : HTTP {code} {body}',flush=True)
            yield {'digest':actual,'jarSha256':sha(jar),'mode':mode,'status':code,'body':body,'healthy':code==200 and body=='ok'}
        finally:
            if proc is None:subprocess.run(['docker','rm','-f',name],check=False,stdout=subprocess.DEVNULL)
            else:
                proc.terminate()
                try:proc.wait(timeout=5)
                except subprocess.TimeoutExpired:proc.kill();proc.wait()
                log.close()
                if code==0:print((pathlib.Path(td)/'app.log').read_text()[-2000:])
def main():
    p=argparse.ArgumentParser();p.add_argument('--proof',required=True);p.add_argument('--image',required=True);p.add_argument('--port',type=int,default=18081);p.add_argument('--mode',choices=['docker','jvm'],default='docker');p.add_argument('--delay',type=int,default=0);p.add_argument('--unhealthy',action='store_true');p.add_argument('--out',required=True);a=p.parse_args()
    proof=json.loads(pathlib.Path(a.proof).read_text())
    with launch(a.image,proof,a.port,a.mode,a.delay,a.unhealthy) as result:
        pathlib.Path(a.out).write_text(json.dumps(result,indent=2)+'\n')
        if not result['healthy']:raise SystemExit(1)
if __name__=='__main__':main()
