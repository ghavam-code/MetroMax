# -*- coding: utf-8 -*-
import sys
import phone_qa as q

x, y, name = int(sys.argv[1]), int(sys.argv[2]), sys.argv[3]
q.tap(x, y, 0.8)
q.shot(name)
