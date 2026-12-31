"""Run the report fixture on port 8083 with the existing local admin session."""
import argparse
import os
import re
import shutil
import subprocess
from run_test import APP, HERE, configure

parser = argparse.ArgumentParser()
parser.add_argument("database")
db = parser.parse_args().database
if not re.fullmatch("hh_revenue_[a-f0-9]{12}", db):
    parser.error("Expected a revenue scenario")
out = HERE / "results" / db
signal = out / "admin-preview.running"
if not (out / "report.json").is_file() or signal.exists():
    parser.error("Missing scenario or already running")
configure()
os.environ.update(HH_ADMIN_PREVIEW_DB=db, HH_PREVIEW_SIGNAL=str(signal),
                  SPRING_DATASOURCE_USERNAME=os.environ["PGUSER"],
                  SPRING_DATASOURCE_PASSWORD=os.environ["PGPASSWORD"])
mvn = os.getenv("HH_MVN") or shutil.which("mvn") or str(APP / ("mvnw.cmd" if os.name == "nt" else "mvnw"))
command = [mvn, "-Dtest=AdminRevenuePreviewIT", "-Duser.timezone=Asia/Ho_Chi_Minh", "test"]
if os.getenv("HH_M2"):
    command[1:1] = ["-o", "-Dmaven.repo.local=" + os.environ["HH_M2"]]
signal.touch(exist_ok=False)
try:
    with (out / "admin-preview.log").open("wb") as log:
        subprocess.run(command, cwd=APP, stdout=log, stderr=subprocess.STDOUT, check=True)
finally:
    signal.unlink(missing_ok=True)
