FROM eclipse-temurin:21-jdk-jammy
RUN apt-get update -qq && apt-get install -y --no-install-recommends curl unzip ca-certificates && rm -rf /var/lib/apt/lists/*
ENV ANDROID_HOME=/opt/android-sdk
ENV PATH="${PATH}:/opt/gradle/gradle-8.11.1/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools"
RUN mkdir -p /opt/android-sdk/cmdline-tools /opt/gradle && curl -fsSL https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -o /opt/tools.zip && unzip -q /opt/tools.zip -d /opt/android-sdk/cmdline-tools && mv /opt/android-sdk/cmdline-tools/cmdline-tools /opt/android-sdk/cmdline-tools/latest && rm /opt/tools.zip && yes | sdkmanager --licenses >/dev/null && sdkmanager 'platforms;android-35' 'build-tools;35.0.0' 'platform-tools' && curl -fsSL https://services.gradle.org/distributions/gradle-8.11.1-bin.zip -o /opt/gradle.zip && unzip -q /opt/gradle.zip -d /opt/gradle && rm /opt/gradle.zip
ENV ANDROID_USER_HOME=/root/.gradle/android-user-home
WORKDIR /workspace
CMD ["gradle", "--no-daemon", "testDebugUnitTest", "assembleDebug"]
