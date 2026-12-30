#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
j=${JDK_HOME:-/usr/lib/jvm/java-11-openjdk}/bin
lib=${PRISM_HOME:-$HOME/.local/share/PrismLauncher}/libraries
cp=$lib/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar
"$j/javac" --release 8 -proc:none -encoding UTF-8 -cp "$cp" -d "$tmp" src/board/*.java test/board/*.java
"$j/java" -cp "$tmp:$cp" board.ActivityTest
"$j/java" -cp "$tmp:$cp" board.AwardsTest
"$j/java" -cp "$tmp:$cp" board.BindingStoreTest "$tmp"
if [[ ${1:-} == --live ]]; then
  "$j/java" -cp "$tmp:$cp" board.ActivityLiveTest ../../server/target/release/blockboard "$tmp/live.sqlite"
fi
