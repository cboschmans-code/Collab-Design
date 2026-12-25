# Base of the collab-app image. Jib cannot install packages, so vips (thumbnails) and fonts (PDF
# rendering) are added here. Take the tag from docs/platform/versions.md.
FROM eclipse-temurin:25.0.5.1_2-jre

RUN apt-get update \
  && apt-get install -y --no-install-recommends fontconfig fonts-dejavu-core fonts-liberation libvips-tools \
  && rm -rf /var/lib/apt/lists/* \
  && useradd --system --uid 10001 --no-create-home collab
