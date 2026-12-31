#!/usr/bin/env python3
"""Tests des calculs : python3 -m unittest discover -s scripts -p 'test_*.py'"""
import csv,datetime as dt,pathlib,sys,unittest
sys.path.insert(0,str(pathlib.Path(__file__).parent))
from metrics import calculate,date
from canary import stats

ROOT=pathlib.Path(__file__).resolve().parent.parent

class MetricsTest(unittest.TestCase):
    def setUp(self):
        with open(ROOT/'examples/events-exemple-reconstitue.csv') as f:self.rows=list(csv.DictReader(f))
    def test_exemple_de_l_enonce_13_minutes(self):
        r=calculate(self.rows,date('2026-01-01T00:00:00Z'),date('2026-01-02T00:00:00Z'))
        self.assertEqual(r['deliveries'],1)
        self.assertEqual(r['frequencyPerDay'],1)
        self.assertEqual([(d['revision'],d['minutes']) for d in r['delays']],[('V2',13.0)])
    def test_livraison_hors_periode_exclue(self):
        r=calculate(self.rows,date('2026-01-02T00:00:00Z'),date('2026-01-03T00:00:00Z'))
        self.assertEqual((r['deliveries'],r['delays']),(0,[]))

class CanaryTest(unittest.TestCase):
    def test_p95_et_succes(self):
        rows=[['v',i,float(i),200,'ok'] for i in range(1,21)]
        rows[0][3:]=[503,'unhealthy']
        s=stats(rows,8)
        self.assertEqual((s['requests'],s['p95ms'],s['successes']),(20,19.0,19))

if __name__=='__main__':unittest.main()
