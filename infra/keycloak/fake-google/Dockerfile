# The fake Google for the local stack: WireMock + one extension that signs ID tokens. Dev only.
FROM wiremock/wiremock:3.13.1 AS wiremock

# No Maven: the extension's only dependency is the WireMock jar in that image, so nothing is downloaded (BUG-438).
FROM eclipse-temurin:21-jdk AS build
COPY --from=wiremock /var/wiremock/lib/wiremock-standalone.jar /lib/
COPY extension /src
RUN mkdir /out && javac --release 11 -encoding UTF-8 -cp /lib/wiremock-standalone.jar -d /out $(find /src -name '*.java') && jar --create --file /fake-google-extension.jar -C /out .

FROM wiremock
COPY --from=build /fake-google-extension.jar /var/wiremock/extensions/
