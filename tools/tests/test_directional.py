"""Workbook contract for the reviewed Tehran source. No network or development DB."""
import unittest
from metro_tools.brt.directional import read, meters, project, valid


class DirectionalSourceTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.ref,cls.points,cls.routes,cls.groups,cls.shapes,cls.totals=read()

    def test_population(self):
        self.assertEqual(self.totals,[4817,452,9369])
        self.assertEqual((len(self.ref),len(self.routes),sum(map(len,self.groups.values()))),(435,20,438))

    def test_patterns(self):
        expected=[(27,217),(26,212),(28,266),(27,263),(18,397),(18,435),(23,699),(23,604),
                  (10,121),(10,101),(18,364),(19,435),(30,409),(31,491),(6,264),(6,175),
                  (34,1114),(34,1076),(25,827),(25,721)]
        ordered=sorted(self.routes,key=lambda k:self.routes[k][1:3])
        self.assertEqual([(len(self.groups[k]),len(self.shapes[k])) for k in ordered],expected)

    def test_order_and_end(self):
        self.assertFalse(valid((35.7,51.4)))
        for key,rows in self.groups.items():
            shape=self.shapes[key]
            hits=[project(self.points[str(r[6])],shape) for r in rows]
            self.assertLess(max(h[0] for h in hits),15)
            self.assertEqual(sorted(h[1:] for h in hits),[h[1:] for h in hits])
            if str(self.routes[key][1])=='105' and self.routes[key][2]=='R':
                self.assertAlmostEqual(meters(shape[-1],self.points[str(rows[-1][6])]),112.51,delta=.1)
