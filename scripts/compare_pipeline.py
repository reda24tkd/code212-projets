#!/usr/bin/env python3
"""Calcule le gain observé sur les exécutions comparables du journal Jenkins exporté."""
import argparse,json,statistics
p=argparse.ArgumentParser();p.add_argument('runs');a=p.parse_args()
runs=json.load(open(a.runs))
before=[r for r in runs if r['name'].startswith('baseline-')]
after=[r for r in runs if r['name'].startswith('optimise-')]
selected=before+after
if not before or not after or len({r['commit'] for r in selected})!=1 or any(r['result']!='SUCCESS' or r['publish'] for r in selected):
    raise SystemExit('Comparer des builds réussis sans publication et de même SHA')
mb=statistics.mean(r['durationSeconds'] for r in before);ma=statistics.mean(r['durationSeconds'] for r in after)
print(json.dumps({'commit':selected[0]['commit'],'before':{'n':len(before),'seconds':[r['durationSeconds'] for r in before],'mean':round(mb,3)},'after':{'n':len(after),'seconds':[r['durationSeconds'] for r in after],'mean':round(ma,3)},'changePercent':round((ma-mb)/mb*100,3)},indent=2))
