#!/usr/bin/env python3
"""Exporte les observations du tracker et joint l'horodatage des commits du dépôt Git."""
import argparse,csv,json,pathlib,subprocess
from tracker import call
p=argparse.ArgumentParser();p.add_argument('--out',required=True);a=p.parse_args()
out=pathlib.Path(a.out);out.mkdir(parents=True,exist_ok=True)
rows=call('list');events=call('events')
(out/'submissions-finales.json').write_text(json.dumps(rows,indent=2,ensure_ascii=False)+'\n')
(out/'events.json').write_text(json.dumps(events,indent=2,ensure_ascii=False)+'\n')
with (out/'delivery-events.csv').open('w',newline='') as f:
    w=csv.DictWriter(f,fieldnames=['revision','build','digest','status','commit_at','ready_at']);w.writeheader()
    for r in rows:
        commit_time=subprocess.check_output(['git','show','-s','--format=%cI',r['commit']],text=True).strip()
        w.writerow({'revision':r['commit'],'build':r['buildNumber'],'digest':r['approvedDigest'],'status':r['status'],'commit_at':commit_time,'ready_at':r['readyAt'] or ''})
print(f'{len(rows)} soumissions, {len(events)} événements exportés dans {out}')
