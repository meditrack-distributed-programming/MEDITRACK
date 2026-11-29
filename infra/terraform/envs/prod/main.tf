locals {
  environment = "prod"
  name        = "meditrack-${local.environment}"
}

module "network" {
  source = "../../modules/network"

  name     = local.name
  vpc_cidr = var.vpc_cidr
}

module "ecr" {
  source = "../../modules/ecr"
}
