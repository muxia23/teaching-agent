# Keep the Dockerfile compatible with standard server-side docker builds.
# Avoid BuildKit-only frontend/cache directives so `docker compose up --build`
# behaves like a normal multi-stage build on deployment hosts.
ARG MAVEN_IMAGE=maven:3.9-eclipse-temurin-17
ARG TEMURIN_IMAGE=eclipse-temurin:17-jre-jammy
ARG UBUNTU_PORTS_MIRROR=https://mirrors.tuna.tsinghua.edu.cn/ubuntu-ports

FROM ${MAVEN_IMAGE} AS builder

ENV MAVEN_OPTS="-Xmx768m -XX:MaxMetaspaceSize=256m"

WORKDIR /build
COPY pom.xml ./
RUN mvn -q -Dmaven.test.skip=true dependency:go-offline
COPY src ./src
RUN mvn -q -Dmaven.test.skip=true package

FROM ${TEMURIN_IMAGE} AS runtime-base

ARG DEBIAN_FRONTEND=noninteractive
ARG UBUNTU_PORTS_MIRROR
ARG PADDLE_OCR_VENV=/opt/paddle-ocr-venv
ARG PADDLEPADDLE_PACKAGE=paddlepaddle
ARG PADDLEOCR_PACKAGE=paddleocr==3.4.0
ARG PIP_INDEX_URL=
ARG PIP_EXTRA_INDEX_URL=

ENV APP_HOME=/app \
    PADDLE_OCR_VENV=${PADDLE_OCR_VENV} \
    PADDLE_OCR_PYTHON_COMMAND=${PADDLE_OCR_VENV}/bin/python \
    PADDLE_PDX_CACHE_HOME=/opt/paddle-ocr-cache \
    PADDLE_PDX_DISABLE_MODEL_SOURCE_CHECK=true \
    PYTHONUNBUFFERED=1 \
    COURSEWARE_RENDERER_PROVIDER=pptmaster \
    PPTMASTER_BASE_URL=http://pptmaster:8000 \
    FFMPEG_COMMAND=ffmpeg \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=40.0 -XX:InitialRAMPercentage=20.0 -XX:+UseG1GC -XX:+UseContainerSupport -XX:MaxDirectMemorySize=96M -XX:ReservedCodeCacheSize=64M -Xss512k"

WORKDIR ${APP_HOME}

RUN sed -i "s|http://ports.ubuntu.com/ubuntu-ports|${UBUNTU_PORTS_MIRROR}|g" /etc/apt/sources.list \
    && printf 'Acquire::Retries "5";\nAcquire::http::Timeout "30";\nAcquire::https::Timeout "30";\n' >/etc/apt/apt.conf.d/99-network-retries \
    && apt-get update \
    && apt-get install -y --fix-missing --no-install-recommends \
      ca-certificates \
      curl \
      ffmpeg \
      fonts-wqy-zenhei \
      libgl1 \
      libglib2.0-0 \
      libgomp1 \
      python3 \
      python3-pip \
      python3-venv \
      tini \
    && python3 -m venv "${PADDLE_OCR_VENV}" \
    && if [ -n "${PIP_INDEX_URL}" ]; then export PIP_INDEX_URL="${PIP_INDEX_URL}"; fi; \
       if [ -n "${PIP_EXTRA_INDEX_URL}" ]; then export PIP_EXTRA_INDEX_URL="${PIP_EXTRA_INDEX_URL}"; fi; \
       "${PADDLE_OCR_VENV}/bin/python" -m pip install --no-cache-dir --upgrade pip setuptools wheel \
       && "${PADDLE_OCR_VENV}/bin/python" -m pip install --no-cache-dir "${PADDLEPADDLE_PACKAGE}" "${PADDLEOCR_PACKAGE}" \
    && "${PADDLE_OCR_VENV}/bin/python" -c "import paddle, paddleocr; print('PaddleOCR runtime ready')" \
    && mkdir -p /app/config ${PADDLE_PDX_CACHE_HOME} \
    && apt-get clean \
    && rm -rf /var/lib/apt/lists/* /tmp/* /var/tmp/*

FROM runtime-base

WORKDIR ${APP_HOME}

COPY --from=builder /build/target/*.jar ${APP_HOME}/app.jar

EXPOSE 8080

ENTRYPOINT ["tini", "--", "java", "-jar", "/app/app.jar"]
