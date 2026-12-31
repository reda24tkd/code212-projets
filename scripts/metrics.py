#!/usr/bin/env python3
"""Calcul uniquement sur READY et sur une fenêtre explicite (UTC)."""
import argparse,csv,datetime as dt,json,pathlib,subprocess
def date(s):return dt.datetime.fromisoformat(s.replace('Z','+00:00'))
def calculate(rows,start,end):
    ready=[r for r in rows if r['status']=='READY' and r['ready_at'] and start<=date(r['ready_at'])<end]
    return {'periodStart':start.isoformat(),'periodEnd':end.isoformat(),'deliveries':len(ready),'frequencyPerDay':len(ready)/((end-start).total_seconds()/86400),
            'delays':[{'revision':r['revision'],'build':r['build'],'digest':r['digest'],'minutes':round((date(r['ready_at'])-date(r['commit_at'])).total_seconds()/60,3)} for r in ready]}
def main():
    p=argparse.ArgumentParser();p.add_argument('csv');p.add_argument('--start',required=True);p.add_argument('--end',required=True);a=p.parse_args()
    start,end=date(a.start),date(a.end)
    if end<=start:raise ValueError('fenêtre invalide')
    with open(a.csv) as f:print(json.dumps(calculate(list(csv.DictReader(f)),start,end),indent=2))
if __name__=='__main__':main()
