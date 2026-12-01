locals {
  environment = "prod"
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
}

module "app_host" {
  source = "../../modules/app-host"

  name        = local.name
  environment = local.environment
  vpc_id      = module.network.vpc_id
  subnet_id   = module.network.public_subnet_ids[0]

  # The largest size the Learner Lab allows, with room for the images and logs
  instance_type    = "t3.large"
  root_volume_size = 50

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

  # Moderate size: MS-01 stores a few small tables
  instance_class    = "db.t3.small"
  allocated_storage = 30

  # A standby in the second zone and a week of backups
  multi_az              = true
  backup_retention_days = 7

  # A last snapshot is kept if production is destroyed
  skip_final_snapshot = false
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

  # Production keeps continuous backups and cannot be deleted by mistake
  point_in_time_recovery = true
  deletion_protection    = true
}
