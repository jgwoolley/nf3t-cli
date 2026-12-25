#!/usr/bin/env bash

# See https://www.youtube.com/watch?v=9fSkygQ-ZjI
set -euxo pipefail

cd ./nf2t-cli

repoUrl=https://repo1.maven.org/maven2/
groupId=com.yelloowstone.nf2t
artifactId=nf2t-cli
version=0.1.1
packaging=jar

mvn help:evaluate -Dexpression=settings.localRepository -Doutput=localRepository.mvnhelp
localRepository=$(cat localRepository.mvnhelp)
rm *.mvnhelp

artifact_path="${localRepository}/${groupId//.//}/${artifactId}/${version}"

if [ -z "$localRepository" ]; then
  echo "Error: Could not determine the local Maven repository"
  exit 1
fi

# Only delete the version being downloaded, so that it is downloaded again.
rm -rf "$artifact_path"

mvn org.apache.maven.plugins:maven-dependency-plugin:2.1:get \
    -DrepoUrl=${repoUrl} \
    -Dartifact=${groupId}:${artifactId}:${version}:${packaging}

java -jar "${artifact_path}/${artifactId}-${version}.jar" flowfiles gen-schema
