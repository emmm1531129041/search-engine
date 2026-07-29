#!/bin/sh

set -e

basedir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
wrapper_dir="$basedir/.mvn/wrapper"
wrapper_jar="$wrapper_dir/maven-wrapper.jar"
wrapper_properties="$wrapper_dir/maven-wrapper.properties"

if [ ! -r "$wrapper_jar" ]; then
  wrapper_url=$(sed -n 's/^wrapperUrl=//p' "$wrapper_properties")
  : "${wrapper_url:=https://repo.maven.apache.org/maven2/io/takari/maven-wrapper/0.5.6/maven-wrapper-0.5.6.jar}"
  mkdir -p "$wrapper_dir"
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL "$wrapper_url" -o "$wrapper_jar"
  else
    wget -q "$wrapper_url" -O "$wrapper_jar"
  fi
fi

exec java ${JAVA_OPTS:-} -classpath "$wrapper_jar" -Dmaven.multiModuleProjectDirectory="$basedir" org.apache.maven.wrapper.MavenWrapperMain "$@"
