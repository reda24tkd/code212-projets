#!/usr/bin/env python3
"""Client HTTP. Jetons via variables d'environnement, jamais affichés."""
import argparse, json, os, urllib.request, urllib.error, sys
ROLES={'submit':'TEAM_TOKEN','build':'CI_TOKEN','attest':'CI_TOKEN','approve':'REVIEW_TOKEN','recipe':'RECIPE_TOKEN','label':'LABEL_TOKEN'}
def call(action, ident=None, **data):
    root=os.environ.get('TRACKER_URL','http://127.0.0.1:8080').rstrip('/')
    path='/events' if action=='events' else '/submissions'+(f'/{ident}' if ident else '')+(f'/{action}' if action in ROLES and action!='submit' else '')
    method='POST' if action in ROLES else 'GET'
    headers={'Content-Type':'application/json'}
    if action in ROLES:
        token=os.environ.get(ROLES[action])
        if not token: raise SystemExit(f'Variable {ROLES[action]} requise pour {action}')
        headers['Authorization']='Bearer '+token
    req=urllib.request.Request(root+path, data=json.dumps(data).encode() if method=='POST' else None,headers=headers,method=method)
    with urllib.request.urlopen(req,timeout=10) as r:return json.load(r)
def main():
    p=argparse.ArgumentParser()
    p.add_argument('action',choices=['submit','build','attest','approve','recipe','label','list','get','events'])
    p.add_argument('--id',type=int); p.add_argument('--project'); p.add_argument('--commit'); p.add_argument('--build')
    p.add_argument('--digest');p.add_argument('--passed',choices=['true','false']);p.add_argument('--healthy',choices=['true','false'])
    a=p.parse_args()
    payload={k:v for k,v in {'project':a.project,'commit':a.commit,'buildNumber':a.build,'digest':a.digest,'passed':None if a.passed is None else a.passed=='true','healthy':None if a.healthy is None else a.healthy=='true'}.items() if v is not None}
    try: print(json.dumps(call(a.action,a.id,**payload),indent=2,ensure_ascii=False))
    except urllib.error.HTTPError as e: print('HTTP',e.code,e.read().decode(),file=sys.stderr);sys.exit(1)
    except urllib.error.URLError as e: print('Tracker injoignable :',e.reason,file=sys.stderr);sys.exit(1)
if __name__=='__main__':main()
