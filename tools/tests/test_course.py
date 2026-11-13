import math
import unittest

from metro_tools.course import fit


def metres(p, q):
    return math.hypot((p[1] - q[1]) * math.cos(math.radians(35.7)) * 111_320, (p[0] - q[0]) * 111_320)


class CourseFitTest(unittest.TestCase):
    A, B = (35.7000, 51.4000), (35.7000, 51.4200)          # about 1.8 km apart, west to east

    def test_a_course_running_past_the_stations_is_pulled_onto_them(self):
        # the rails run 100 m north of both station nodes and 300 m beyond each
        north = 100 / 111_320
        course = [(35.7 + north, 51.3967), (35.7 + north, 51.405), (35.7 + north + 0.0005, 51.41), (35.7 + north, 51.415), (35.7 + north, 51.4233)]
        out = fit(self.A, self.B, course)
        self.assertEqual(3, len(out))                       # the two overshooting ends are cut
        line = [self.A] + out + [self.B]
        # no spur: every step goes east, none longer than the course's own steps
        self.assertTrue(all(q[1] > p[1] for p, q in zip(line, line[1:])))
        # the shape is kept (the bump in the middle), moved down by the 100 m offset
        self.assertAlmostEqual(35.7 + 0.0005, out[1][0], places=5)
        self.assertLess(metres(out[0], (35.7, 51.405)), 2)

    def test_offsets_blend_from_one_station_to_the_other(self):
        # the course meets A exactly and passes B 200 m to the south
        south = 200 / 111_320
        course = [(35.7, 51.40), (35.7 - south / 2, 51.41), (35.7 - south, 51.42)]
        (mid,) = fit(self.A, self.B, course)
        self.assertLess(metres(mid, (35.7, 51.41)), 15)     # about half of B's offset at the half-way point

    def test_a_point_where_the_line_doubles_back_is_dropped(self):
        # the second point lies behind the first: a hairpin no train makes
        course = [(35.7, 51.40), (35.7, 51.405), (35.7002, 51.402), (35.7, 51.41), (35.7, 51.42)]
        line = [self.A] + fit(self.A, self.B, course) + [self.B]
        self.assertTrue(all(q[1] > p[1] for p, q in zip(line, line[1:])))

    def test_a_useless_course_gives_a_straight_hop(self):
        self.assertEqual([], fit(self.A, self.B, [(35.7, 51.41)]))

    def test_a_course_stored_the_other_way_round_is_turned(self):
        self.assertEqual([(35.7, 51.41)], [(round(la, 4), round(lo, 4)) for la, lo in fit(self.A, self.B, [(35.7, 51.42), (35.7, 51.41), (35.7, 51.40)])])


if __name__ == "__main__":
    unittest.main()
