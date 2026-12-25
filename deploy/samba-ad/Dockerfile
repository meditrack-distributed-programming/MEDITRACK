# Samba Active Directory domain controller. The same image runs locally, in CI and on the
# directory host of the AWS environments (deploy/aws/directory).
FROM debian:trixie-slim

# ldb-tools writes directory attributes while the domain controller is still stopped
RUN apt-get update \
    && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
        ca-certificates \
        ldap-utils \
        ldb-tools \
        openssl \
        samba-ad-dc \
        samba-ad-provision \
        samba-dsdb-modules \
        samba-vfs-modules \
        winbind \
    && rm -rf /var/lib/apt/lists/*

ENV SAMBA_REALM=MEDITRACK.LOCAL \
    SAMBA_DOMAIN=MEDITRACK

COPY scripts/ /opt/meditrack/

# Only LDAPS is offered to other containers and to the host
EXPOSE 636

# The long start period covers the first start, when the domain is created
HEALTHCHECK --interval=10s --timeout=5s --start-period=600s --retries=6 \
    CMD ["bash", "/opt/meditrack/healthcheck.sh"]

# A domain controller has to run as root, unlike the application containers
ENTRYPOINT ["bash", "/opt/meditrack/entrypoint.sh"]
