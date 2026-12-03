#!/usr/bin/env python3
"""Run a migration file (or any .sql) on the Supabase project, through the Management API.

Usage: python3 scripts/apply-migration.py supabase/migrations/<file>.sql
Needs SUPABASE_ACCESS_TOKEN (personal access token, sbp_...) and NEXT_PUBLIC_SUPABASE_URL in .env.local.
Migrations here are written to be safe to re-run (IF NOT EXISTS), but check before running one twice.
"""
import json, sys, urllib.error, urllib.request
from pathlib import Path

ENV = dict(l.split("=", 1) for l in Path(".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
TOKEN = ENV.get("SUPABASE_ACCESS_TOKEN", "").strip().strip("'\"")
REF = ENV["NEXT_PUBLIC_SUPABASE_URL"].split("//")[1].split(".")[0]
if len(sys.argv) != 2 or not TOKEN:
    sys.exit(__doc__)
req = urllib.request.Request(f"https://api.supabase.com/v1/projects/{REF}/database/query",
    data=json.dumps({"query": Path(sys.argv[1]).read_text()}).encode(),
    headers={"Authorization": f"Bearer {TOKEN}", "Content-Type": "application/json", "User-Agent": "mikva-migrate"},
    method="POST")
try:
    print(json.load(urllib.request.urlopen(req, timeout=120)) or "ok")
except urllib.error.HTTPError as e:
    sys.exit(f"failed {e.code}: {e.read().decode()[:600]}")
