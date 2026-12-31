"""Run only against a freshly created PostgreSQL database on this machine."""
import json
import argparse
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import sys

HERE = Path(__file__).resolve().parent
APP = HERE.parents[1] / "HotelHub"


def configure():
    env = os.environ
    settings = {}
    for line in (APP / ".env").read_text(encoding="utf-8-sig").splitlines():
        if line.startswith("SPRING_DATASOURCE_"):
            key, value = line.partition("=")[::2]
            settings[key] = value.strip().strip("\"'")
    url = settings["SPRING_DATASOURCE_URL"]
    match = re.fullmatch(r"jdbc:postgresql://(?:localhost|127\.0\.0\.1):(\d+)/[^/]+", url)
    if not match:
        raise ValueError("Only local PostgreSQL is supported")
    psql = shutil.which("psql") or next(Path("C:/Program Files/PostgreSQL").glob("*/bin/psql.exe"))
    env.update(PGUSER=settings["SPRING_DATASOURCE_USERNAME"], PGPASSWORD=settings["SPRING_DATASOURCE_PASSWORD"],
               PGPORT=match[1], PGHOST="127.0.0.1", PGCLIENTENCODING="UTF8", PYTHONUTF8="1",
               HH_PSQL=str(psql), HH_PYTHON=sys.executable, HH_PASS=secrets.token_urlsafe(20))


def sql(statement, database=None):
    db = database or os.environ["HH_TEST_DB"]
    result = subprocess.run([os.environ["HH_PSQL"], "-X", "-w", "-Atq", "-v", "ON_ERROR_STOP=1",
                             "-h", "127.0.0.1", "-d", db], input=statement, encoding="utf-8",
                            stdout=subprocess.PIPE, check=True)
    return result.stdout.strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--verify", metavar="TEST_DB", help="Audit a saved run against PostgreSQL (read only)")
    args = parser.parse_args()
    configure()
    if args.verify:
        if not re.fullmatch(r"hh_revenue_[a-f0-9]{12}", args.verify):
            parser.error("Expected a revenue test database")
        os.environ["HH_TEST_DB"] = args.verify
        from verify import audit_saved
        audit_saved(HERE / "results" / args.verify)
        return
    db = "hh_revenue_" + secrets.token_hex(6)
    out = HERE / "results" / db
    out.mkdir(parents=True)
    os.environ.update(HH_TEST_DB=db, HH_OUT=str(out))
    print(db, flush=True)
    sql("CREATE DATABASE " + db + " TEMPLATE template0 ENCODING 'UTF8';", "postgres")
    mvn = os.getenv("HH_MVN") or shutil.which("mvn") or str(APP / ("mvnw.cmd" if os.name == "nt" else "mvnw"))
    args = [mvn, "-Dtest=RevenueHttpIT", "-Duser.timezone=Asia/Ho_Chi_Minh", "test"]
    if os.getenv("HH_M2"):
        args[1:1] = ["-o", "-Dmaven.repo.local=" + os.environ["HH_M2"]]
    with (out / "backend.log").open("wb") as log:
        result = subprocess.run(args, cwd=APP, stdout=log, stderr=subprocess.STDOUT)
    if (out / "workflow.log").exists():
        print((out / "workflow.log").read_text(encoding="utf8")[-1600:])
    if not (out / "report.json").exists() or not (out / "workflow.log").exists():
        # Only a newly allocated, incomplete run is disposable.
        sql("DROP DATABASE " + db + ";", "postgres")
        sys.exit("Incomplete run. Logs: " + str(out))
    print(out)
    if result.returncode or json.loads((out / "report.json").read_text("utf8"))["errors"]:
        sys.exit(1)


if __name__ == "__main__":
    main()
