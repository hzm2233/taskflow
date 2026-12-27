# syntax=docker/dockerfile:1.7

# ---------- build ----------
FROM maven:3.9.9-eclipse-temurin-17 AS build
ARG MODULE
WORKDIR /build

# Maven 阿里云镜像；本地仓库单独 mount，避免 settings.xml 被缓存目录遮挡
COPY docker/maven-settings.xml /root/.m2/settings.xml

# 先复制 POM，最大化依赖缓存
COPY pom.xml ./
COPY task-common/pom.xml    task-common/pom.xml
COPY task-api/pom.xml       task-api/pom.xml
COPY task-dao/pom.xml       task-dao/pom.xml
COPY task-admin/pom.xml     task-admin/pom.xml
COPY task-scheduler/pom.xml task-scheduler/pom.xml
COPY task-worker/pom.xml    task-worker/pom.xml

RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -q -pl "${MODULE}" -am -DskipTests dependency:go-offline

COPY . .
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -q -pl "${MODULE}" -am -DskipTests package

RUN mkdir -p /out && cp "${MODULE}"/target/*.jar /out/app.jar

# ---------- runtime ----------
FROM eclipse-temurin:17-jre-jammy

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && groupadd -r taskflow \
 && useradd -r -g taskflow -u 1001 taskflow

WORKDIR /app
COPY --from=build /out/app.jar /app/app.jar
RUN chown -R taskflow:taskflow /app
USER taskflow

ENV JAVA_OPTS="-XX:MaxRAMPercentage=70.0 -Duser.timezone=Asia/Shanghai"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
