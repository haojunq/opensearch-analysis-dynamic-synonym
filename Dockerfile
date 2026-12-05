ARG OS_VERSION=3.10.1
FROM maven:3.9.9-eclipse-temurin-21-alpine AS build
ARG OS_VERSION

RUN apk add --no-cache unzip
WORKDIR /app
COPY pom.xml LICENSE NOTICE ./
COPY src ./src
RUN mvn --batch-mode -Drevision=${OS_VERSION} clean verify \
    && unzip target/releases/opensearch-analysis-dynamic-synonym-*.zip -d target/extracted

FROM opensearchproject/opensearch:${OS_VERSION}
COPY --from=build --chown=1000:0 /app/target/extracted /usr/share/opensearch/plugins/analysis-dynamic-synonym/
