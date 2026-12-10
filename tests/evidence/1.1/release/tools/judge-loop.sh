#!/bin/bash
# Judges every finished group, again every five minutes, until judge-stop.txt exists.
cd /home/user/work/release
while [ ! -f judge-stop.txt ]; do
  python3 tables.py --judge > eval/tables.md 2> eval/judge.err
  sleep 300
done
