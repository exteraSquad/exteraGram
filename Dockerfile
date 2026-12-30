FROM python:3.11-bookworm

RUN apt-get update && \
    apt-get install -y --no-install-recommends openjdk-17-jdk-headless unzip && \
    rm -rf /var/lib/apt/lists/*

ENV HOME=/home/gradle
ENV GRADLE_USER_HOME=/home/gradle/.gradle
ENV BUILD_PYTHON=/usr/local/bin/python3.11
WORKDIR /home/gradle

ENV ANDROID_CMDLINE_TOOLS_VERSION=15859902
ENV ANDROID_SDK_URL=https://dl.google.com/android/repository/commandlinetools-linux-${ANDROID_CMDLINE_TOOLS_VERSION}_latest.zip

ENV ANDROID_HOME=/usr/local/android-sdk-linux

ENV ANDROID_API_LEVEL=android-37.0
ENV ANDROID_BUILD_TOOLS_VERSION=36.0.0

ENV ANDROID_NDK_VERSION=29.0.14206865
ENV ANDROID_NDK_HOME=${ANDROID_HOME}/ndk/${ANDROID_NDK_VERSION}

ENV PATH=${PATH}:${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools
ENV PATH=${PATH}:${ANDROID_NDK_HOME}
ENV PATH=${PATH}:${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64/bin

RUN mkdir -p "${ANDROID_HOME}/cmdline-tools" /home/gradle/.android && \
    cd /tmp && \
    curl -fL "${ANDROID_SDK_URL}" -o commandlinetools.zip && \
    unzip commandlinetools.zip && \
    mv cmdline-tools "${ANDROID_HOME}/cmdline-tools/latest" && \
    rm commandlinetools.zip

RUN yes | sdkmanager --sdk_root="${ANDROID_HOME}" --licenses
RUN sdkmanager \
    --sdk_root="${ANDROID_HOME}" \
    "build-tools;${ANDROID_BUILD_TOOLS_VERSION}" \
    "platforms;${ANDROID_API_LEVEL}" \
    "platform-tools" \
    "ndk;${ANDROID_NDK_VERSION}" \
    "cmake;4.1.2"

SHELL ["/bin/bash", "-c"]
CMD set -eo pipefail; \
    mkdir -p /home/source/TMessagesProj/build/outputs && \
    tar -C /home/source \
        --exclude=./.git --exclude=.cxx --exclude=build --exclude=.gradle --exclude=./local.properties \
        -cf - . | tar -C /home/gradle -xf - && \
    cd /home/gradle && \
    sh ./gradlew --parallel \
        assembleLiteAndFullAfatRelease \
        :TMessagesProj:bundleFullAfatRelease --stacktrace && \
    cp -R /home/gradle/TMessagesProj/build/outputs/. /home/source/TMessagesProj/build/outputs/
