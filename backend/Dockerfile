FROM --platform=$BUILDPLATFORM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml ./
RUN mvn -q -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
ENV TZ=Asia/Shanghai
RUN apt-get update && apt-get install -y --no-install-recommends curl ffmpeg && rm -rf /var/lib/apt/lists/*
RUN groupadd -g 1001 growthclub && useradd -u 1001 -g growthclub -m -s /usr/sbin/nologin growthclub     && mkdir -p /upload && chown -R growthclub:growthclub /upload
WORKDIR /app
COPY --from=build /workspace/target/growth-club-workbuddy-api-*.jar /app/app.jar
RUN chown growthclub:growthclub /app/app.jar
USER growthclub
EXPOSE 8080
ENV JAVA_OPTS="-Xms512m -Xmx1024m -XX:+UseG1GC -XX:+UseContainerSupport"
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
