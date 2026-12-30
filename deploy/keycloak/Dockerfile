# Keycloak of MediTrack on AWS. The realm and the sign-in theme travel inside the image, so ECS
# runs it without mounted folders. No secret is here: the realm keeps its placeholders
# (${KC_LDAP_BIND_PASSWORD}, ${KC_N8N_CLIENT_SECRET}...) and Keycloak fills them from the
# environment of the task when it imports the realm.
# The local environment and the CI system keep the official image with these folders mounted
# (deploy/compose/compose.yml, deploy/ci/compose.directory.yml).
#
# Build: docker build -t meditrack/keycloak deploy/keycloak
FROM quay.io/keycloak/keycloak:26.8.4 AS build

# Options fixed at build time, so the server does not rebuild itself on every start
ENV KC_DB=postgres \
    KC_HEALTH_ENABLED=true
RUN /opt/keycloak/bin/kc.sh build

FROM quay.io/keycloak/keycloak:26.8.4

# An ENV does not pass from one stage to the next: without these lines the final image has no
# KC_DB, a plain start rebuilds Keycloak with the default database (H2) and the PostgreSQL URL is
# refused ("Driver does not support the provided URL")
ENV KC_DB=postgres \
    KC_HEALTH_ENABLED=true

COPY --from=build /opt/keycloak/ /opt/keycloak/
COPY themes/meditrack /opt/keycloak/themes/meditrack
COPY realm /opt/keycloak/data/import

# Production mode with the realm of the folder above. --optimized uses the build above as it is
# and never rebuilds on start. The ECS task adds the certificate of the directory before this
# command (see infra/terraform/modules/stack)
CMD ["start", "--optimized", "--import-realm"]
