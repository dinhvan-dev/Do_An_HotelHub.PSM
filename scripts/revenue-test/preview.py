"""Serve an existing test scenario using HotelHub's Spring and React projects."""
import argparse
import os
import re
import shutil
import subprocess
import time
from getpass import getpass
from pathlib import Path

from run_test import APP, HERE, configure

parser = argparse.ArgumentParser()
parser.add_argument("database")
args = parser.parse_args()
db = args.database
if not re.fullmatch("hh_revenue_[a-f0-9]{12}", db):
    parser.error("Expected a revenue test database")
out = HERE / "results" / db
if not (out / "report.json").is_file():
    parser.error("Missing scenario")
signal = out / "preview.running"
if signal.exists():
    parser.error("Preview already running")
password = os.environ.pop("HH_PREVIEW_PASSWORD", None) or getpass("Password for test user rev_acc: ")
if len(password) < 12:
    parser.error("Choose a test password of at least 12 characters")
frontend = APP.parents[1] / "hotelhub-frontend"
env_web = dict(os.environ, HH_PREVIEW_SIGNAL=str(signal), VITE_API_BASE_URL="/hotelhub")
configure()
os.environ.update(HH_PREVIEW_DB=db, HH_PREVIEW_PASSWORD=password, HH_PREVIEW_SIGNAL=str(signal),
                  SPRING_DATASOURCE_USERNAME=os.environ["PGUSER"],
                  SPRING_DATASOURCE_PASSWORD=os.environ["PGPASSWORD"])
mvn = os.getenv("HH_MVN") or shutil.which("mvn") or str(APP / ("mvnw.cmd" if os.name == "nt" else "mvnw"))
command = [mvn, "-Dtest=RevenuePreviewIT", "-Duser.timezone=Asia/Ho_Chi_Minh", "test"]
if os.getenv("HH_M2"):
    command[1:1] = ["-o", "-Dmaven.repo.local=" + os.environ["HH_M2"]]
signal.touch(exist_ok=False)
try:
    with (out / "spring-preview.log").open("wb") as api, (out / "vite-preview.log").open("wb") as web:
        backend = subprocess.Popen(command, cwd=APP, stdout=api, stderr=subprocess.STDOUT)
        vite = subprocess.Popen(["node", str(HERE / "preview.mjs")], cwd=frontend,
                                env=env_web, stdout=web, stderr=subprocess.STDOUT)
        while signal.exists() and backend.poll() is None and vite.poll() is None:
            time.sleep(2)
finally:
    signal.unlink(missing_ok=True)
