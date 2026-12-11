#!/bin/sh

set -e
set -x

JAVA_OPTS=${JAVA_OPTS:-}

SENTINEL_OPTS=${SENTINEL_OPTS:-"-Dproject.name=sentinel-dashboard -Dcsp.sentinel.log.output.type=console"}

exex java ${JAVA_OPTS} ${SENTINEL_OPTS} -jar /opt/sentinel-dashboard.jar
