#!/usr/bin/env python3
import argparse,concurrent.futures,csv,json,math,pathlib,time
from recipe import launch,health
def measure(port,label,n=20,period=.4):
    rows=[]; start=time.monotonic()
    for i in range(n):
        time.sleep(max(0,start+i*period-time.monotonic()))
        t=time.monotonic(); code,body=health(port)
        rows.append([label,i+1,round((time.monotonic()-t)*1000,3),code,body])
    return rows,round(time.monotonic()-start,3)
def stats(rows,duration):
    ms=sorted(r[2] for r in rows);return {'requests':len(rows),'durationSeconds':duration,'p95ms':ms[math.ceil(.95*len(ms))-1],'successes':sum(r[3]==200 and r[4]=='ok' for r in rows)}
def main():
    p=argparse.ArgumentParser()
    for k in ('stable','candidate','stable-proof','candidate-proof','out'):p.add_argument('--'+k,required=True)
    p.add_argument('--mode',choices=['docker','jvm'],default='docker');p.add_argument('--delay',type=int,default=350);a=p.parse_args()
    stable=json.loads(pathlib.Path(a.stable_proof).read_text());candidate=json.loads(pathlib.Path(a.candidate_proof).read_text())
    dest=pathlib.Path(a.out);dest.mkdir(parents=True,exist_ok=True)
    with launch(a.stable,stable,18081,a.mode) as st:
        with launch(a.candidate,candidate,18082,a.mode,a.delay) as ca:
            with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
                fs=pool.submit(measure,18081,'stable');fc=pool.submit(measure,18082,'candidate')
                sr,sd=fs.result();cr,cd=fc.result()
            sampled=[]
            # 20% candidate sur 25 requêtes : 5 candidates et 20 stables.
            for i in range(25):
                port=18082 if i%5==0 else 18081
                t=time.monotonic();code,body=health(port)
                sampled.append(['candidate-20pct' if port==18082 else 'stable-80pct',i+1,round((time.monotonic()-t)*1000,3),code,body])
            s,c=stats(sr,sd),stats(cr,cd)
            decision='HALT' if c['requests']<20 or c['p95ms']>150 or c['successes']!=c['requests'] else 'CONTINUE'
        # La candidate a été arrêtée ; l'ancienne reste active.
        code,body=health(18081)
    summary={'mode':a.mode,'decisionMode':'simulation de la décision progressive','thresholdP95Ms':150,'minimumRequests':20,'scheduledObservationSeconds':8,'stable':s,'candidate':c,'sampleTraffic':{'stable':20,'candidate':5},'decision':decision,'stableAfterCandidateStopped':{'status':code,'body':body}}
    with (dest/'latency.csv').open('w') as f:
        writer=csv.writer(f);writer.writerow(['variant','request','latency_ms','http_status','body']);writer.writerows(sr+cr+sampled)
    (dest/'summary.json').write_text(json.dumps(summary,indent=2)+'\n');print(json.dumps(summary,indent=2))
if __name__=='__main__':main()
