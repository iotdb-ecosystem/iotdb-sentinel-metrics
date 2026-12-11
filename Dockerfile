# iotdb-jdbc 2.0.11 is compiled for Java 17 (class file major 61), so the runtime must be 17+.
FROM eclipse-temurin:17-jre-alpine

WORKDIR /opt

RUN adduser -S sentinel && \
    apk add --no-cache tzdata && \
    cp /usr/share/zoneinfo/Asia/Shanghai /etc/localtime && \
    echo "Asia/Shanghai" >  /etc/timezone && \
    rm -rf /var/cache/apk/* && \
    sed -i "s/dl-cdn.alpinelinux.org/mirrors.aliyun.com/g" /etc/apk/repositories

COPY target/sentinel-dashboard-iotdb.jar /opt/sentinel-dashboard-iotdb.jar

USER sentinel

EXPOSE 8080
CMD java ${JAVA_OPTS} -Djava.security.egd=file:/dev/./urandom -jar "/opt/sentinel-dashboard-iotdb.jar"
