#!/usr/bin/env python3
import argparse,json,pathlib
from image_proof import verify
p=argparse.ArgumentParser()
p.add_argument('--proof',required=True);p.add_argument('--sbom',required=True);p.add_argument('--commit',required=True);p.add_argument('--build',required=True)
p.add_argument('--image',required=True);p.add_argument('--delay',type=int,default=0);p.add_argument('--unhealthy',choices=['true','false'],default='false')
a=p.parse_args()
manifest=json.loads(pathlib.Path(a.proof).read_text())
digest=verify(manifest,a.commit,a.build,a.image,a.sbom)
base=a.image.split('@')[0];base=base.rsplit(':',1)[0] if ':' in base.rsplit('/',1)[-1] else base
image=base+'@'+digest
for path in ('gitops/recipe/deployment.yaml','gitops/rollouts/rollout.yaml'):
    template=pathlib.Path(path+'.tpl').read_text()
    for key,val in {'IMAGE':image,'COMMIT':a.commit,'BUILD':a.build,'DELAY':str(a.delay),'UNHEALTHY':a.unhealthy}.items():template=template.replace('@'+key+'@',val)
    pathlib.Path(path).write_text(template)
print('Manifeste préparé (commit Git après revue/approbation):',image)
