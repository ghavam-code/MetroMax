# -*- coding: utf-8 -*-
import sys
import phone_qa as q

x1, y1, x2, y2, name = int(sys.argv[1]), int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]), sys.argv[5]
q.require_app()
q.adb("shell", "input", "swipe", str(x1), str(y1), str(x2), str(y2), "400")
q.shot(name)
