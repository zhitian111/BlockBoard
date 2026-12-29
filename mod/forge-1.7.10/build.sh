#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
p=${PRISM_HOME:-$HOME/.local/share/PrismLauncher}
lib=$p/libraries
j=${JDK_HOME:-/usr/lib/jvm/java-11-openjdk}/bin
version=1.7.10-10.13.4.1614-1.7.10
forge=$lib/net/minecraftforge/forge/$version/forge-$version-universal.jar
client=$lib/com/mojang/minecraft/1.7.10/minecraft-1.7.10-client.jar
asm=$(find "$lib/org/ow2/asm" -name '*-9.3.jar' | paste -sd:)
mkdir -p build
if [ ! -f build/srg.zip ]; then
  curl -fsSL https://maven.minecraftforge.net/de/oceanlabs/mcp/mcp/1.7.10/mcp-1.7.10-srg.zip -o build/srg.zip
fi
echo 'd49df5c445dcf00ada532ab3b0e4283bf4b05ac13f210647658dfd3cec8b34c2  build/srg.zip' | sha256sum -c -
if [[ ! -s build/api.jar || tools/CompileApi.java -nt build/api.jar || "$forge" -nt build/api.jar ]]; then
  unzip -p build/srg.zip joined.srg > build/joined.srg
  "$j/javac" -cp "$asm" -d build tools/CompileApi.java
  "$j/java" -cp "$asm:build" CompileApi "$client" "$forge"
fi
cp="build/api.jar:$lib/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar:$lib/org/lwjgl/lwjgl-opengl/3.3.3/lwjgl-opengl-3.3.3.jar:$lib/org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3.jar"
classes=$(mktemp -d build/classes.XXXXXX)
"$j/javac" -encoding UTF-8 --release 8 -proc:none -cp "$cp" -d "$classes" ../core/src/board/*.java src/board/*.java
"$j/jar" cf build/BlockBoard-1.7.10.jar -C "$classes" .
