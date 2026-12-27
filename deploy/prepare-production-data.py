#!/usr/bin/env python3
"""One-time unpublishing of bundled demonstration content in a fresh database."""
import argparse
import json
from pathlib import Path
import subprocess


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project-directory", type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument("--env-file", default=".env")
    parser.add_argument("--file", default="docker-compose.yml")
    parser.add_argument("--database-service", default="growth-club-mysql")
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    root = args.project_directory.resolve()
    compose = ["docker", "compose", "--project-directory", str(root), "--env-file", str(root / args.env_file), "-f", str(root / args.file)]
    resolved = subprocess.run(compose + ["config", "--format", "json"], capture_output=True, text=True, encoding="utf-8")
    if resolved.returncode:
        raise RuntimeError("Compose configuration rejected; resolved credentials are not logged")
    config = json.loads(resolved.stdout)
    database = config["services"][args.database_service]["environment"]["MYSQL_DATABASE"]
    if not database.replace("_", "").isalnum():
        raise ValueError("Unexpected database name")
    client = compose + ["exec", "-T", args.database_service, "sh", "-c",
        'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql -uroot -N --default-character-set=utf8mb4 "$1"',
        'production-data', database]
    def query(sql):
        result = subprocess.run(client, input=sql, text=True, capture_output=True, encoding="utf-8")
        if result.returncode:
            raise RuntimeError("Database operation failed; no credentials are logged")
        return result.stdout.strip()
    profiles = int(query("SELECT COUNT(*) FROM gcw_profiles;"))
    if profiles:
        raise ValueError("Refusing initialization: member profiles already exist")
    predicate = "year=2027 AND month=1 AND video_url='https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4'"
    counts = query("SELECT COUNT(*),SUM(published) FROM gcw_courses WHERE " + predicate + ";")
    print(json.dumps({"freshProfiles": profiles, "bundledCourseCounts": counts, "apply": args.apply}))
    if args.apply:
        # Phone binding uses the same guard. Recheck inside the transaction so a
        # concurrent first member cannot turn this into a live-database update.
        applied = query("START TRANSACTION; SELECT id FROM gcw_identity_guard WHERE id=1 FOR UPDATE; SET @fresh=(SELECT COUNT(*)=0 FROM gcw_profiles); UPDATE gcw_courses SET published=0,published_at=NULL WHERE " + predicate + " AND @fresh; UPDATE gcw_announcements SET published=0,published_at=NULL WHERE title='本周成长答疑开放提问' AND body='欢迎提交本周的成长困惑，助教会统一回应。' AND @fresh; COMMIT; SELECT @fresh;")
        if applied.splitlines()[-1] != "1":
            raise ValueError("Refusing initialization: member profiles were created during preparation")
        print("Bundled demonstration content unpublished; records retained")


if __name__ == "__main__":
    main()
