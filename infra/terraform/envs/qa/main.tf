locals {
  environment = "qa"
  name        = "meditrack-${local.environment}"
}

module "network" {
  source = "../../modules/network"

  name     = local.name
  vpc_cidr = var.vpc_cidr

  # Two zones are the minimum that the load balancers and the database accept
  availability_zone_count = 2
}

module "ecr" {
  source = "../../modules/ecr"

  # QA is destroyed after each demo session, images included
  force_delete = true
}

module "app_host" {
  source = "../../modules/app-host"

  name        = local.name
  environment = local.environment
  vpc_id      = module.network.vpc_id
  subnet_id   = module.network.public_subnet_ids[0]

  # The host installs packages at its first start, so the routes must exist
  depends_on = [module.network]
}

module "automation_host" {
  source = "../../modules/automation-host"

  name                  = "${local.name}-n8n"
  environment           = local.environment
  vpc_id                = module.network.vpc_id
  subnet_id             = module.network.public_subnet_ids[0]
  app_security_group_id = module.app_host.security_group_id

  # The host installs packages at its first start, so the routes must exist
  depends_on = [module.network]
}

module "database" {
  source = "../../modules/database"

  name                     = local.name
  vpc_id                   = module.network.vpc_id
  subnet_ids               = module.network.private_subnet_ids
  client_security_group_id = module.app_host.security_group_id

  # QA is disposable: no snapshot is kept when it is destroyed
  skip_final_snapshot = true
}

module "public_load_balancer" {
  source = "../../modules/load-balancer"

  name       = "${local.name}-public"
  internal   = false
  vpc_id     = module.network.vpc_id
  subnet_ids = module.network.public_subnet_ids

  # Entry point of the domains, to be narrowed to the Cloudflare addresses
  ingress_cidr_blocks = ["0.0.0.0/0"]

  target_instance_id       = module.app_host.instance_id
  target_security_group_id = module.app_host.security_group_id

  # An internet-facing load balancer needs the internet gateway
  depends_on = [module.network]
}

module "internal_load_balancer" {
  source = "../../modules/load-balancer"

  name       = "${local.name}-internal"
  internal   = true
  vpc_id     = module.network.vpc_id
  subnet_ids = module.network.private_subnet_ids

  target_instance_id       = module.app_host.instance_id
  target_security_group_id = module.app_host.security_group_id
}

module "api_gateway" {
  source = "../../modules/api-gateway"

  name       = local.name
  vpc_id     = module.network.vpc_id
  subnet_ids = module.network.private_subnet_ids

  listener_arn                    = module.internal_load_balancer.listener_arn
  load_balancer_security_group_id = module.internal_load_balancer.security_group_id
}

module "notifications_table" {
  source = "../../modules/notifications-table"

  table_name = "${local.name}-notifications"

  # QA is disposable: the table is removed with the environment
  point_in_time_recovery = false
  deletion_protection    = false
}
