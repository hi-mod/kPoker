# --- BUILD STAGE ---
# The Kotlin Toolchain wrapper downloads its own pinned JDK and CLI, so the
# build image only needs a shell plus curl and unzip to bootstrap it.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /project

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl unzip \
    && rm -rf /var/lib/apt/lists/*

# 1. Copy the wrapper and project model first, then warm the toolchain download
#    into a cached layer before the sources change.
COPY kotlin kotlin.bat project.yaml libs.versions.toml ./
RUN chmod +x ./kotlin && ./kotlin --help > /dev/null 2>&1 || true

# 2. Copy the sources and build the deployment artifacts.
#    - The server as an executable (fat) jar.
#    - The web client as an optimised Wasm release bundle.
COPY . .
RUN ./kotlin package -m server -f executable-jar
RUN ./kotlin build -m webApp -v release

# --- RUNTIME STAGE ---
FROM eclipse-temurin:25-jre AS runtime
EXPOSE 8080
WORKDIR /app

# Production Wasm frontend, served by Ktor from the working-directory `static` folder.
COPY --from=build /project/build/tasks/_webApp_buildWasmJsAppWasmJsRelease /app/static

# Ktor server executable jar.
COPY --from=build /project/build/tasks/_server_executableJarJvm/server-jvm-executable.jar /app/ktor-server.jar

ENTRYPOINT ["java", "-jar", "/app/ktor-server.jar"]
