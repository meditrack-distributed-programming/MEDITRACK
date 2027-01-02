/*
 * One complete MediTrack environment. QA and production call this module with different
 * sizes, zones, addresses and protections (see envs/qa and envs/prod).
 *
 * Internet -> API Gateway -> VPC Link -> internal load balancer -> ECS Fargate (private)
 *                                                                 -> RDS / DynamoDB
 * The microservices (MS-01, MS-02, MS-03, MS-05, MS-06, MS-09 and MS-11) run as ECS services.
 * MS-01, MS-02, MS-03, MS-05, MS-09 and MS-11 share one RDS instance with one database and one
 * user for each service (see infra/scripts/create-service-databases.sh); MS-06 uses DynamoDB.
 * MS-03 asks MS-02 for the facilities through the internal load balancer. MS-09 reads the events
 * of MS-03 from Kafka and keeps the audit trail. MS-05 reads them too, finds the referrals past
 * their deadline and publishes the alert to Kafka and to the MQTT plugin of RabbitMQ.
 * Keycloak signs people in and issues the tokens: one more ECS service, with its own database on
 * the same RDS instance, published by API Gateway on /realms and /resources. The services read
 * its keys inside the network, through the load balancer.
 * Web client: Amazon S3. Directory (Samba AD) and n8n: private hosts. SSH: only the bastion.
 * Kafka, RabbitMQ and OpenSearch: containers on one private host (the Learner Lab does not allow
 * Amazon MSK or Amazon OpenSearch Service).
 */
data "aws_caller_identity" "current" {}

locals {
  name     = "meditrack-${var.environment}"
  lab_role = "arn:aws:iam::${data.aws_caller_identity.current.account_id}:role/LabRole"
  zone     = "meditrack.local"

  # Origins from which a browser may call the API: the website, its domain and the desktop client
  cors_origins = join(",", concat(
    ["http://${module.web.website_endpoint}", "app://meditrack"],
    var.web_domain == "" ? [] : ["https://${var.web_domain}", "http://${var.web_domain}"],
  ))

  # Address of the web client, where Keycloak sends the browser back after the sign-in
  web_url = var.web_domain == "" ? "http://${module.web.website_endpoint}" : "https://${var.web_domain}"

  # Keycloak issues every token with the public address (iss); the services check that issuer and
  # read the keys inside the network, through the load balancer
  keycloak_issuer   = "${module.api_gateway.endpoint}/realms/meditrack"
  keycloak_jwks_uri = "http://${module.load_balancer.dns_name}/realms/meditrack/protocol/openid-connect/certs"

  # The services of the environment. A new one is one more entry here and in `settings`
  services = {
    ms01 = {
      repository  = "ms01-identity"
      port        = 8081
      priority    = 10
      paths       = ["/api/v1/auth/*"]
      health_path = "/actuator/health"
    }
    ms06 = {
      repository = "ms06-notifications"
      port       = 8086
      priority   = 20
      # /internal is used by n8n inside the network; API Gateway does not publish it
      paths       = ["/api/v1/notifications", "/api/v1/notifications/*", "/internal/v1/notices"]
      health_path = "/actuator/health"
    }
    ms02 = {
      repository  = "ms02-facilities"
      port        = 8082
      priority    = 30
      paths       = ["/api/v1/facilities", "/api/v1/facilities/*"]
      health_path = "/actuator/health"
    }
    ms03 = {
      repository  = "ms03-referrals"
      port        = 8083
      priority    = 40
      paths       = ["/api/v1/referrals", "/api/v1/referrals/*"]
      health_path = "/actuator/health"
    }
    # Administrative profile of the patients; only one patient at a time, so no list route.
    # /internal is used by MS-01 inside the network when a patient registers (US-63); API Gateway
    # does not publish it
    ms11 = {
      repository  = "ms11-patients"
      port        = 8091
      priority    = 60
      paths       = ["/api/v1/patients/*", "/internal/v1/patients/*"]
      health_path = "/actuator/health"
    }
    # Audit trail (US-67, US-68): one read route, searched by referral or by request
    ms09 = {
      repository  = "ms09-audit"
      port        = 8089
      priority    = 70
      paths       = ["/api/v1/audit"]
      health_path = "/actuator/health"
    }
    # Tracking and deadlines (US-65, US-66): the list of the receiving coordinators. /internal is
    # asked by RabbitMQ on the broker host about the live alerts (MQTT); API Gateway does not
    # publish it
    ms05 = {
      repository  = "ms05-tracking"
      port        = 8085
      priority    = 80
      paths       = ["/api/v1/tracking/*", "/internal/v1/mqtt/*"]
      health_path = "/actuator/health"
    }
    # The sign-in pages and the token endpoints of the realm, and the styles of those pages. The
    # administration console (/admin) is not routed
    keycloak = {
      repository  = "keycloak"
      port        = 8080
      priority    = 50
      paths       = ["/realms/*", "/resources/*"]
      health_path = "/realms/meditrack"
    }
  }

  # Seconds a new task has before the health checks count; a service not listed has 120. The
  # first start of Keycloak creates its tables and imports the realm: several minutes with
  # 0.5 vCPU, during which the realm answers 503
  startup_seconds = {
    keycloak = 900
  }

  # Size and number of tasks of each service. Keycloak keeps a fixed number: its copies form one
  # cluster, so auto scaling does not add or remove them
  sizes = merge(
    { for name in keys(local.services) : name => var.task },
    {
      keycloak = merge(var.task, {
        cpu       = var.keycloak.cpu
        memory    = var.keycloak.memory
        min_count = var.keycloak.count
        max_count = var.keycloak.count
      })
    },
  )

  public_routes = [
    "ANY /api/v1/auth/{proxy+}",
    "ANY /realms/{proxy+}",
    "ANY /resources/{proxy+}",
    "ANY /api/v1/notifications",
    "ANY /api/v1/notifications/{proxy+}",
    "ANY /api/v1/facilities",
    "ANY /api/v1/facilities/{proxy+}",
    "ANY /api/v1/referrals",
    "ANY /api/v1/referrals/{proxy+}",
    "ANY /api/v1/patients/{proxy+}",
    "ANY /api/v1/audit",
    "ANY /api/v1/tracking/{proxy+}",
  ]

  settings = {
    ms01 = {
      environment = {
        DB_URL           = "jdbc:postgresql://${module.database.address}:${module.database.port}/${module.database.database_name}"
        FLYWAY_LOCATIONS = "classpath:db/migration,classpath:db/seed"
        LDAP_URL         = "ldaps://dc1.${local.zone}:636"
        # Written by the entry point from the secret of the directory
        LDAP_CA_CERTIFICATE                   = "/tmp/ldap-ca.crt"
        REGISTRATION_VERIFICATION_URL         = "${module.api_gateway.endpoint}/api/v1/auth/verify"
        N8N_WEBHOOK_URL                       = "http://n8n.${local.zone}:5678/webhook/meditrack"
        MEDITRACK_OUTBOX_WEBHOOK_READ_TIMEOUT = "90s"
        MEDITRACK_CORS_ALLOWED_ORIGINS        = local.cors_origins
        # The website and the API are different sites, so the session cookie must travel across them
        MEDITRACK_SESSION_COOKIE_SAME_SITE = "None"
        # The registration saga creates the profile of the patient in MS-11 through the internal
        # load balancer (US-63)
        MS11_URL = "http://${module.load_balancer.dns_name}"
      }
      secrets = {
        DB_USERNAME             = "${module.database.master_secret_arn}:username::"
        DB_PASSWORD             = "${module.database.master_secret_arn}:password::"
        LDAP_CA_PEM             = "${aws_secretsmanager_secret.this["directory"].arn}:ca_certificate::"
        LDAP_REGISTRAR_PASSWORD = "${aws_secretsmanager_secret.this["directory"].arn}:registrar_password::"
        N8N_WEBHOOK_TOKEN       = "${aws_secretsmanager_secret.this["automation"].arn}:webhook_token::"
        MS11_INTERNAL_TOKEN     = "${aws_secretsmanager_secret.this["ms11-internal"].arn}:token::"
      }
      entry_point = ["sh", "-c", "printf '%s\\n' \"$LDAP_CA_PEM\" > /tmp/ldap-ca.crt && exec java -jar /app/app.jar"]
    }
    ms06 = {
      environment = {
        AWS_REGION                     = var.region
        NOTICES_TABLE                  = module.notifications_table.table_name
        KEYCLOAK_ISSUER                = local.keycloak_issuer
        KEYCLOAK_JWKS_URI              = local.keycloak_jwks_uri
        MEDITRACK_CORS_ALLOWED_ORIGINS = local.cors_origins
      }
      secrets     = {}
      entry_point = null
    }
    ms02 = {
      environment = {
        DB_URL = "jdbc:postgresql://${module.database.address}:${module.database.port}/ms02"
        # The synthetic facilities, like the synthetic accounts of MS-01
        FLYWAY_LOCATIONS  = "classpath:db/migration,classpath:db/seed"
        KEYCLOAK_ISSUER   = local.keycloak_issuer
        KEYCLOAK_JWKS_URI = local.keycloak_jwks_uri
        # The web client reads the catalog from the browser to show the names of the facilities
        MEDITRACK_CORS_ALLOWED_ORIGINS = local.cors_origins
      }
      secrets = {
        DB_USERNAME = "${aws_secretsmanager_secret.this["ms02-database"].arn}:username::"
        DB_PASSWORD = "${aws_secretsmanager_secret.this["ms02-database"].arn}:password::"
      }
      entry_point = null
    }
    ms03 = {
      environment = {
        DB_URL            = "jdbc:postgresql://${module.database.address}:${module.database.port}/ms03"
        KEYCLOAK_ISSUER   = local.keycloak_issuer
        KEYCLOAK_JWKS_URI = local.keycloak_jwks_uri
        # MS-03 asks MS-02 for the facility of every referral through the internal load balancer
        MS02_BASE_URL                  = "http://${module.load_balancer.dns_name}"
        MEDITRACK_CORS_ALLOWED_ORIGINS = local.cors_origins
        # The outbox relay publishes the events to Kafka on the private broker host
        KAFKA_BOOTSTRAP_SERVERS = "broker.${local.zone}:9092"
        # MS-05 finds the overdue referrals now; the old detector of MS-03 stays off, so the
        # physician never gets the warning twice
        RECEIPT_OVERDUE_ENABLED = "false"
        # The read model of the queries: OpenSearch on the same private host
        OPENSEARCH_URL = "http://broker.${local.zone}:9200"
      }
      secrets = {
        DB_USERNAME = "${aws_secretsmanager_secret.this["ms03-database"].arn}:username::"
        DB_PASSWORD = "${aws_secretsmanager_secret.this["ms03-database"].arn}:password::"
      }
      entry_point = null
    }
    ms11 = {
      environment = {
        DB_URL = "jdbc:postgresql://${module.database.address}:${module.database.port}/ms11"
        # The synthetic patients, whose ids match the patient_id of the synthetic accounts
        FLYWAY_LOCATIONS  = "classpath:db/migration,classpath:db/seed"
        KEYCLOAK_ISSUER   = local.keycloak_issuer
        KEYCLOAK_JWKS_URI = local.keycloak_jwks_uri
        # The "My profile" screen of the web client calls MS-11 from the browser
        MEDITRACK_CORS_ALLOWED_ORIGINS = local.cors_origins
      }
      secrets = {
        DB_USERNAME = "${aws_secretsmanager_secret.this["ms11-database"].arn}:username::"
        DB_PASSWORD = "${aws_secretsmanager_secret.this["ms11-database"].arn}:password::"
        # The same value as MS-01: only MS-01 may create or remove a profile
        MS11_INTERNAL_TOKEN = "${aws_secretsmanager_secret.this["ms11-internal"].arn}:token::"
      }
      entry_point = null
    }
    ms09 = {
      environment = {
        DB_URL            = "jdbc:postgresql://${module.database.address}:${module.database.port}/ms09"
        KEYCLOAK_ISSUER   = local.keycloak_issuer
        KEYCLOAK_JWKS_URI = local.keycloak_jwks_uri
        # The "Audit trail" screen of the web client calls MS-09 from the browser
        MEDITRACK_CORS_ALLOWED_ORIGINS = local.cors_origins
        # Reads the events of MS-03 on the private broker host, with its own consumer group
        KAFKA_BOOTSTRAP_SERVERS = "broker.${local.zone}:9092"
      }
      secrets = {
        DB_USERNAME = "${aws_secretsmanager_secret.this["ms09-database"].arn}:username::"
        DB_PASSWORD = "${aws_secretsmanager_secret.this["ms09-database"].arn}:password::"
      }
      entry_point = null
    }
    ms05 = {
      environment = {
        DB_URL            = "jdbc:postgresql://${module.database.address}:${module.database.port}/ms05"
        KEYCLOAK_ISSUER   = local.keycloak_issuer
        KEYCLOAK_JWKS_URI = local.keycloak_jwks_uri
        # The "Pending and overdue" screen of the web client calls MS-05 from the browser
        MEDITRACK_CORS_ALLOWED_ORIGINS = local.cors_origins
        # Reads the events of MS-03 with its own consumer group and publishes DeadlineExceeded
        KAFKA_BOOTSTRAP_SERVERS = "broker.${local.zone}:9092"
        DEADLINE_SUBMITTED      = var.deadlines.submitted
        DEADLINE_RECEIVED       = var.deadlines.received
        # The live alerts on the MQTT plugin of RabbitMQ, with the own user of MS-05
        MQTT_URL = "tcp://broker.${local.zone}:1883"
      }
      secrets = {
        DB_USERNAME   = "${aws_secretsmanager_secret.this["ms05-database"].arn}:username::"
        DB_PASSWORD   = "${aws_secretsmanager_secret.this["ms05-database"].arn}:password::"
        MQTT_USERNAME = "${aws_secretsmanager_secret.this["ms05-mqtt"].arn}:username::"
        MQTT_PASSWORD = "${aws_secretsmanager_secret.this["ms05-mqtt"].arn}:password::"
      }
      entry_point = null
    }
    keycloak = {
      environment = {
        KC_DB_URL = "jdbc:postgresql://${module.database.address}:${module.database.port}/keycloak"
        # Public address: the issuer of the tokens and the address of the sign-in pages. The
        # services and n8n call Keycloak inside the network, so the back channel follows the request
        KC_HOSTNAME                     = module.api_gateway.endpoint
        KC_HOSTNAME_BACKCHANNEL_DYNAMIC = "true"
        # API Gateway ends HTTPS; inside the network the load balancer talks plain HTTP
        KC_HTTP_ENABLED             = "true"
        KC_BOOTSTRAP_ADMIN_USERNAME = "admin"
        # Values of the placeholders of the realm (deploy/keycloak/realm)
        KC_LDAP_URL = "ldaps://dc1.${local.zone}:636"
        KC_WEB_URL  = local.web_url
        # Written by the entry point from the secret of the directory, for LDAPS
        KC_TRUSTSTORE_PATHS = "/tmp/directory-ca.crt"
      }
      secrets = {
        KC_DB_USERNAME              = "${aws_secretsmanager_secret.this["keycloak-database"].arn}:username::"
        KC_DB_PASSWORD              = "${aws_secretsmanager_secret.this["keycloak-database"].arn}:password::"
        KC_BOOTSTRAP_ADMIN_PASSWORD = "${aws_secretsmanager_secret.this["keycloak"].arn}:admin_password::"
        KC_LDAP_BIND_PASSWORD       = "${aws_secretsmanager_secret.this["directory"].arn}:keycloak_reader_password::"
        KC_N8N_CLIENT_SECRET        = "${aws_secretsmanager_secret.this["automation"].arn}:client_secret::"
        LDAP_CA_PEM                 = "${aws_secretsmanager_secret.this["directory"].arn}:ca_certificate::"
      }
      # --optimized: start with the PostgreSQL build of the image, never rebuild (deploy/keycloak/Dockerfile)
      entry_point = ["/bin/bash", "-c", "printf '%s\\n' \"$LDAP_CA_PEM\" > /tmp/directory-ca.crt && exec /opt/keycloak/bin/kc.sh start --optimized --import-realm"]
    }
  }
}

module "network" {
  source = "../network"

  name                    = local.name
  vpc_cidr                = var.vpc_cidr
  availability_zone_count = var.availability_zone_count
  nat_gateway_count       = var.nat_gateway_count
}

module "bastion" {
  source = "../bastion"

  name              = local.name
  vpc_id            = module.network.vpc_id
  public_subnet_ids = module.network.public_subnet_ids
  admin_cidr_blocks = var.admin_cidr_blocks
  ssh_public_key    = var.ssh_public_key
  elastic_ip        = var.bastion_elastic_ip
  instance_count    = var.bastion_instance_count
}

module "ecr" {
  source = "../ecr"

  force_delete = !var.protect_data
}

# Secrets are created empty; the pipeline and the directory host write their values, so no
# secret is ever in Git or in the Terraform state. ms02-database, ms03-database, ms05-database,
# ms09-database, ms11-database and keycloak-database hold the user name and the password that each
# of those services uses on the shared RDS instance, broker the user and the password of RabbitMQ,
# ms05-mqtt the RabbitMQ user with which MS-05 publishes the live alerts, keycloak
# the password of its administrator, synthetic-users the secret from which the directory derives
# the fixed passwords of the synthetic users, and ms11-internal the token that MS-01 sends to the
# internal routes of MS-11
resource "aws_secretsmanager_secret" "this" {
  for_each = toset([
    "automation", "directory", "broker", "keycloak", "synthetic-users",
    "ms02-database", "ms03-database", "ms05-database", "ms09-database", "ms11-database",
    "keycloak-database", "ms11-internal", "ms05-mqtt",
  ])

  name                    = "${local.name}/${each.value}"
  recovery_window_in_days = 0
}

# One security group per microservice, so the databases and hosts can admit each one by name
resource "aws_security_group" "task" {
  for_each = local.services

  name        = "${local.name}-${each.key}-task"
  description = "Tasks of ${each.key}."
  vpc_id      = module.network.vpc_id

  tags = { Name = "${local.name}-${each.key}-task" }
}

resource "aws_vpc_security_group_ingress_rule" "task_from_alb" {
  for_each = local.services

  security_group_id            = aws_security_group.task[each.key].id
  description                  = "Requests of the load balancer."
  referenced_security_group_id = module.load_balancer.security_group_id
  ip_protocol                  = "tcp"
  from_port                    = each.value.port
  to_port                      = each.value.port
}

resource "aws_vpc_security_group_ingress_rule" "task_from_bastion" {
  for_each = local.services

  security_group_id            = aws_security_group.task[each.key].id
  description                  = "Diagnosis through the bastion."
  referenced_security_group_id = module.bastion.security_group_id
  ip_protocol                  = "tcp"
  from_port                    = each.value.port
  to_port                      = each.value.port
}

resource "aws_vpc_security_group_egress_rule" "task" {
  for_each = local.services

  security_group_id = aws_security_group.task[each.key].id
  description       = "Images, secrets, databases and the other services."
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

# The copies of Keycloak talk to each other to share the sessions (JGroups); they find each other
# through the database
resource "aws_vpc_security_group_ingress_rule" "keycloak_cluster" {
  for_each = { jgroups = 7800, failure_detection = 57800 }

  security_group_id            = aws_security_group.task["keycloak"].id
  description                  = "Keycloak cluster: ${each.key}."
  referenced_security_group_id = aws_security_group.task["keycloak"].id
  ip_protocol                  = "tcp"
  from_port                    = each.value
  to_port                      = each.value
}

module "database" {
  source = "../database"

  name       = local.name
  vpc_id     = module.network.vpc_id
  subnet_ids = module.network.private_subnet_ids
  # Each service reaches the database server; what each one may open inside it is decided by its
  # own user (create-service-databases.sh). The bastion creates the databases and diagnoses
  client_security_group_ids = {
    ms01     = aws_security_group.task["ms01"].id
    ms02     = aws_security_group.task["ms02"].id
    ms03     = aws_security_group.task["ms03"].id
    ms05     = aws_security_group.task["ms05"].id
    ms09     = aws_security_group.task["ms09"].id
    ms11     = aws_security_group.task["ms11"].id
    keycloak = aws_security_group.task["keycloak"].id
    bastion  = module.bastion.security_group_id
  }

  instance_class        = var.database.instance_class
  allocated_storage     = var.database.allocated_storage
  multi_az              = var.database.multi_az
  backup_retention_days = var.database.backup_retention_days
  skip_final_snapshot   = !var.protect_data
  deletion_protection   = var.protect_data
}

module "notifications_table" {
  source = "../notifications-table"

  table_name             = "${local.name}-notifications"
  point_in_time_recovery = var.protect_data
  deletion_protection    = var.protect_data
}

module "directory_host" {
  source = "../docker-host"

  name                      = "${local.name}-directory"
  vpc_id                    = module.network.vpc_id
  subnet_id                 = module.network.private_subnet_ids[0]
  instance_type             = var.directory_instance_type
  key_name                  = module.bastion.key_name
  bastion_security_group_id = module.bastion.security_group_id
  service_port              = 636
  # MS-01 creates the accounts of the patients; Keycloak reads the directory to sign people in
  client_security_group_ids = {
    ms01     = aws_security_group.task["ms01"].id
    keycloak = aws_security_group.task["keycloak"].id
  }
}

module "automation_host" {
  source = "../docker-host"

  name                      = "${local.name}-n8n"
  vpc_id                    = module.network.vpc_id
  subnet_id                 = module.network.private_subnet_ids[1]
  instance_type             = var.automation_instance_type
  key_name                  = module.bastion.key_name
  bastion_security_group_id = module.bastion.security_group_id
  service_port              = 5678
  client_security_group_ids = { ms01 = aws_security_group.task["ms01"].id }
}

# Kafka (events of MS-03, read by MS-05 and MS-09; alerts of MS-05), RabbitMQ (work queue of n8n
# and MQTT of the live alerts of MS-05) and OpenSearch (read model of MS-03). One host, no high availability: the size is chosen for the budget of the lab. The port
# of the module is Kafka; the rules below open the other two only to the service that uses each one
module "broker_host" {
  source = "../docker-host"

  name                      = "${local.name}-broker"
  vpc_id                    = module.network.vpc_id
  subnet_id                 = module.network.private_subnet_ids[0]
  instance_type             = var.broker_instance_type
  key_name                  = module.bastion.key_name
  bastion_security_group_id = module.bastion.security_group_id
  service_port              = 9092
  client_security_group_ids = {
    ms03 = aws_security_group.task["ms03"].id
    ms05 = aws_security_group.task["ms05"].id
    ms09 = aws_security_group.task["ms09"].id
    n8n  = module.automation_host.security_group_id
  }
}

resource "aws_vpc_security_group_ingress_rule" "broker" {
  for_each = {
    rabbitmq   = { port = 5672, client = module.automation_host.security_group_id, from = "n8n" }
    opensearch = { port = 9200, client = aws_security_group.task["ms03"].id, from = "ms03" }
    mqtt       = { port = 1883, client = aws_security_group.task["ms05"].id, from = "ms05" }
  }

  security_group_id            = module.broker_host.security_group_id
  description                  = "${each.key} from ${each.value.from}."
  referenced_security_group_id = each.value.client
  ip_protocol                  = "tcp"
  from_port                    = each.value.port
  to_port                      = each.value.port
}

# Names inside the network. The certificate of the directory is issued for dc1.meditrack.local
resource "aws_route53_zone" "internal" {
  name          = local.zone
  force_destroy = true

  vpc {
    vpc_id = module.network.vpc_id
  }
}

resource "aws_route53_record" "host" {
  for_each = {
    dc1    = module.directory_host.private_ip
    n8n    = module.automation_host.private_ip
    broker = module.broker_host.private_ip
  }

  zone_id = aws_route53_zone.internal.zone_id
  name    = "${each.key}.${local.zone}"
  type    = "A"
  ttl     = 60
  records = [each.value]
}

module "load_balancer" {
  source = "../load-balancer"

  name       = local.name
  vpc_id     = module.network.vpc_id
  vpc_cidr   = module.network.vpc_cidr
  subnet_ids = module.network.private_subnet_ids
  services = {
    for name, service in local.services : name => {
      port        = service.port
      priority    = service.priority
      paths       = service.paths
      health_path = service.health_path
    }
  }
}

module "api_gateway" {
  source = "../api-gateway"

  name                            = local.name
  vpc_id                          = module.network.vpc_id
  subnet_ids                      = module.network.private_subnet_ids
  listener_arn                    = module.load_balancer.listener_arn
  load_balancer_security_group_id = module.load_balancer.security_group_id
  routes                          = toset(local.public_routes)
  throttling_rate_limit           = var.api_throttling.rate
  throttling_burst_limit          = var.api_throttling.burst
  log_retention_days              = var.log_retention_days
}

module "web" {
  source = "../static-web"

  bucket_name = var.web_bucket_name
}

resource "aws_ecs_cluster" "this" {
  name = local.name

  setting {
    name  = "containerInsights"
    value = var.container_insights ? "enabled" : "disabled"
  }
}

module "service" {
  source   = "../ecs-service"
  for_each = var.deploy_services ? local.services : {}

  name              = "${local.name}-${each.key}"
  region            = var.region
  cluster_arn       = aws_ecs_cluster.this.arn
  cluster_name      = aws_ecs_cluster.this.name
  role_arn          = local.lab_role
  subnet_ids        = module.network.private_subnet_ids
  security_group_id = aws_security_group.task[each.key].id

  container_name = each.value.repository
  image          = "${module.ecr.repository_urls[each.value.repository]}:${lookup(var.image_tags, each.key, "bootstrap")}"
  port           = each.value.port

  cpu                  = local.sizes[each.key].cpu
  memory               = local.sizes[each.key].memory
  min_count            = local.sizes[each.key].min_count
  max_count            = local.sizes[each.key].max_count
  requests_per_task    = local.sizes[each.key].requests_per_minute
  target_group_arn     = module.load_balancer.target_group_arns[each.key]
  request_metric_label = "${module.load_balancer.arn_suffix}/${module.load_balancer.target_group_arn_suffixes[each.key]}"

  environment        = local.settings[each.key].environment
  secrets            = local.settings[each.key].secrets
  entry_point        = local.settings[each.key].entry_point
  log_retention_days = var.log_retention_days

  health_check_grace_period_seconds = lookup(local.startup_seconds, each.key, 120)

  # The target group must be attached to the load balancer before the service uses it
  depends_on = [module.load_balancer, aws_vpc_security_group_egress_rule.task, aws_route53_record.host]
}
