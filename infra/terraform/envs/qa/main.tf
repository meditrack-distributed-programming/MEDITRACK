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
