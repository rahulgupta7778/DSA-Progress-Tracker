#!/usr/bin/env python3
"""
Generates the idempotent Supabase PostgreSQL seed migration (003_seed_master_problems.sql)
directly from the authentic bundled roadmap dataset (app/src/main/assets/dsa_roadmap.json).

- Preserves all 502 authentic records verbatim (including NULL problem_url values).
- Uses ON CONFLICT (problem_id) DO UPDATE so re-running never duplicates records or
  overwrites public.user_progress.
- Never embeds any credentials or service-role keys.
"""

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSET_JSON = ROOT / "app" / "src" / "main" / "assets" / "dsa_roadmap.json"
OUTPUT_SQL = ROOT / "supabase" / "migrations" / "003_seed_master_problems.sql"


def sql_text(value):
    if value is None:
        return "NULL"
    escaped = str(value).replace("'", "''")
    return f"'{escaped}'"


def main() -> None:
    data = json.loads(ASSET_JSON.read_text(encoding="utf-8"))
    problems = data["problems"]
    if len(problems) != 502:
        raise ValueError(f"Expected exactly 502 authentic problems, found {len(problems)}")

    lines = [
        "-- Phase 8: Idempotent Seed for public.master_problems",
        "-- Generated directly from app/src/main/assets/dsa_roadmap.json (502 authentic workbook records).",
        "-- Safe to re-run: upserts by problem_id without modifying public.user_progress.",
        "-- Run in Supabase SQL Editor or via Supabase CLI migrations (privileged context).",
        "",
        "BEGIN;",
        "",
        "INSERT INTO public.master_problems (",
        "    problem_id,",
        "    order_index,",
        "    serial_no,",
        "    sub_serial_no,",
        "    phase,",
        "    topic,",
        "    subtopic,",
        "    problem_name,",
        "    problem_url,",
        "    platform,",
        "    difficulty",
        ") VALUES",
    ]

    value_rows = []
    for p in problems:
        row = (
            f"    ({int(p['problemId'])}, "
            f"{int(p['orderIndex'])}, "
            f"{int(p['serialNo'])}, "
            f"{sql_text(p['subSerialNo'])}, "
            f"{sql_text(p['phase'])}, "
            f"{sql_text(p['topic'])}, "
            f"{sql_text(p['subtopic'])}, "
            f"{sql_text(p['problemName'])}, "
            f"{sql_text(p.get('problemUrl'))}, "
            f"{sql_text(p['platform'])}, "
            f"{sql_text(p['difficulty'])})"
        )
        value_rows.append(row)

    lines.append(",\n".join(value_rows))
    lines.extend([
        "ON CONFLICT (problem_id) DO UPDATE SET",
        "    order_index = EXCLUDED.order_index,",
        "    serial_no = EXCLUDED.serial_no,",
        "    sub_serial_no = EXCLUDED.sub_serial_no,",
        "    phase = EXCLUDED.phase,",
        "    topic = EXCLUDED.topic,",
        "    subtopic = EXCLUDED.subtopic,",
        "    problem_name = EXCLUDED.problem_name,",
        "    problem_url = EXCLUDED.problem_url,",
        "    platform = EXCLUDED.platform,",
        "    difficulty = EXCLUDED.difficulty,",
        "    updated_at = now();",
        "",
        "COMMIT;",
        "",
    ])

    OUTPUT_SQL.write_text("\n".join(lines), encoding="utf-8")
    null_urls = sum(1 for p in problems if p.get("problemUrl") is None)
    print(f"Generated {OUTPUT_SQL} with {len(problems)} authentic problems ({null_urls} NULL URLs).")


if __name__ == "__main__":
    main()
