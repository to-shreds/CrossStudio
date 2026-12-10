#!/usr/bin/env python3
"""Start or resume an exact-revision milestone on CrossStudio's verified CircleCI project."""
import argparse
import json
import os
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request

REPO = "to-shreds/CrossStudio"
PILOT_WORKFLOW = "e21ef1f5-6bf0-4672-b2eb-e0b768d38254"
API = "https://circleci.com/api/v2"


def request(path, body=None):
    headers = {"Circle-Token": os.environ["CIRCLE_TOKEN"], "Accept": "application/json"}
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    req = urllib.request.Request(API + path, headers=headers, data=data)
    with urllib.request.urlopen(req, timeout=25) as response:
        return json.load(response)


def watch(pipeline, workflow, revision):
    print(f"Watching CircleCI pipeline {pipeline} for {revision}", flush=True)
    deadline = time.monotonic() + 4 * 3600
    while time.monotonic() < deadline:
        info = request("/pipeline/" + pipeline)
        if info.get("errors"):
            raise SystemExit("CircleCI configuration failed: " + str(info["errors"]))
        actual = info.get("vcs", {}).get("revision")
        if actual and actual != revision:
            raise SystemExit("CircleCI checked out a different revision")
        runs = request("/pipeline/" + pipeline + "/workflow")["items"]
        run = next((item for item in runs if item["name"] == workflow), None)
        if run:
            if run["status"] == "success" and actual == revision:
                print("Verified https://app.circleci.com/workflow/" + run["id"])
                return
            if run["status"] not in ("running", "pending", "on_hold", "created"):
                raise SystemExit(f"Workflow {run['id']} ended with {run['status']}")
        time.sleep(20)
    raise SystemExit("Workflow is still pending. Reuse --resume with its pipeline ID.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("branch")
    parser.add_argument("--release", action="store_true")
    parser.add_argument("--resume", metavar="PIPELINE_ID")
    args = parser.parse_args()
    if not os.environ.get("CIRCLE_TOKEN"):
        parser.exit(1, "An authenticated CircleCI connection is required.\n")
    if args.release and args.branch != "main":
        parser.error("Releases use the private repository's main branch.")
    ref = "refs/heads/" + args.branch
    result = subprocess.check_output(["git", "ls-remote", "https://github.com/" + REPO + ".git", ref], text=True)
    if not result.strip() or result.split()[1] != ref:
        parser.error("GitHub branch is unavailable.")
    revision = result.split()[0]
    name = "release" if args.release else "milestone"
    if args.resume:
        watch(args.resume, name, revision)
        return
    slug = request("/workflow/" + PILOT_WORKFLOW)["project_slug"]
    project = request("/project/" + slug)
    candidates = request("/projects/" + project["id"] + "/pipeline-definitions")["items"]
    def matches(item):
        config, checkout = item.get("config_source") or {}, item.get("checkout_source") or {}
        return (config.get("provider") == "github_app" and config.get("file_path", "").lstrip("/") == ".circleci/config.yml"
                and all((source.get("repo") or {}).get("full_name", "").lower() == REPO.lower()
                        for source in (config, checkout)))
    definitions = [item for item in candidates if matches(item)]
    if len(definitions) != 1:
        raise SystemExit("A unique CrossStudio GitHub App pipeline definition is required.")
    latest = request("/project/" + slug + "/pipeline?" + urllib.parse.urlencode({"branch": args.branch}))
    for run in latest["items"]:
        if (run.get("vcs") or {}).get("revision") != revision:
            continue
        workflows = request("/pipeline/" + run["id"] + "/workflow")["items"]
        if any(w["name"] == name and w["status"] in ("running", "on_hold", "success", "created") for w in workflows):
            watch(run["id"], name, revision)
            return
    body = {"definition_id": definitions[0]["id"], "config": {"branch": args.branch},
            "checkout": {"branch": args.branch}, "parameters": {"release": args.release,
            "run_verification": not args.release, "expected_revision": revision}}
    created = request("/project/" + slug + "/pipeline/run", body)
    if not created.get("id"):
        raise SystemExit("CircleCI returned no pipeline ID. Check pipeline history before retrying.")
    watch(created["id"], name, revision)


if __name__ == "__main__":
    try:
        main()
    except urllib.error.HTTPError as error:
        raise SystemExit(f"CircleCI HTTP {error.code} for {error.filename.split('?')[0]}") from None
