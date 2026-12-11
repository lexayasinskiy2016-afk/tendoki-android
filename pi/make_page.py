#!/usr/bin/env python3
"""Builds ~/tendoki/www/index.html from the PC page plus the Orange Pi bridge."""
import re
import sys

src, bridge, out = sys.argv[1:4]
page = open(src, encoding="utf-8").read()
shim = open(bridge, encoding="utf-8").read()
i = page.index("<head>") + len("<head>")
page = page[:i] + "\n" + shim + page[i:]
page = re.sub(r"(версия \d+)</b>", r"\1 · Orange Pi</b>", page, count=1)
open(out, "w", encoding="utf-8").write(page)
print("Страница TENDOKI готова:", out)
