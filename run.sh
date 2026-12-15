#!/bin/sh
set -eu
rm -rf out
mkdir -p out
javac -d out src/LogisticsSnapshotService.java test/LogisticsSnapshotDecisionTest.java
if [ "${1:-test}" = "service" ]; then
  java -cp out LogisticsSnapshotService
else
  java -cp out LogisticsSnapshotDecisionTest
fi
