locals {
  environment = "qa"
  name        = "meditrack-${local.environment}"
}

module "network" {
  source = "../../modules/network"

  name     = local.name
  vpc_cidr = var.vpc_cidr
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

module "database" {
  source = "../../modules/database"

  name                     = local.name
  vpc_id                   = module.network.vpc_id
  subnet_ids               = module.network.private_subnet_ids
  client_security_group_id = module.app_host.security_group_id

  # QA is disposable: no snapshot is kept when it is destroyed
  skip_final_snapshot = true
}
