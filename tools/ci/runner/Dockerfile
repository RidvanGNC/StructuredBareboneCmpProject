# Local CI runner image (tools/ci/README.md): act's ubuntu-24.04 image plus the native libraries GitHub's ubuntu-24.04
# runner already has and the Compose desktop UI tests load through Skiko (libGL, libEGL and the X extensions).
# `./gradlew :tools:ci:run --args="local"` builds it on first use and again whenever this file changes.
FROM catthehacker/ubuntu@sha256:ff299bad5405fdd19a8246375a7818db4d19d2487b6c91147ec629338aece732
RUN apt-get update \
 && apt-get install -y --no-install-recommends libgl1 libegl1 libxi6 libxtst6 libxrandr2 \
 && rm -rf /var/lib/apt/lists/*
