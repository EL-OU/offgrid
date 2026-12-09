#!/usr/bin/env python3
"""Checks store/listing.md against Play's character limits."""
import re, sys
text = open(sys.argv[1] if len(sys.argv) > 1 else "store/listing.md", encoding="utf-8").read()
limits = {"App name": 30, "Nom de l'application": 30, "اسم التطبيق": 30,
          "Short description": 80, "Description courte": 80, "الوصف المختصر": 80,
          "Full description": 4000, "Description complète": 4000, "الوصف الكامل": 4000}
ok = True
for head, body in re.findall(r"^### (.+?)\n(.*?)(?=\n### |\n---|\Z)", text, re.S | re.M):
    head = head.strip()
    if head in limits:
        n = len(body.strip())
        flag = "OK " if n <= limits[head] else "TOO LONG"
        ok &= n <= limits[head]
        print(f"{flag} {head}: {n}/{limits[head]}")
sys.exit(0 if ok else 1)
