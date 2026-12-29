# Production of MediTrack. The architecture is in modules/stack; the values below are what make
# production different: zones, sizes, replicas, protections and cost.
module "stack" {
  source = "../../modules/stack"

  environment = "prod"
  region      = var.region
  vpc_cidr    = "10.20.0.0/16"

  availability_zone_count = 3
  nat_gateway_count       = 3

  bastion_elastic_ip       = true
  bastion_instance_count   = var.bastion_instance_count
  directory_instance_type  = "t3.medium"
  automation_instance_type = "t3.medium"
  broker_instance_type     = "t3.large"

  database = {
    instance_class        = "db.t3.medium"
    allocated_storage     = 50
    multi_az              = true
    backup_retention_days = 7
  }

  task = {
    cpu                 = 1024
    memory              = 2048
    min_count           = 2
    max_count           = 6
    requests_per_minute = 1500
  }

  # Two copies in different zones, one cluster: people keep signing in if one copy stops
  keycloak = {
    cpu    = 1024
    memory = 2048
    count  = 2
  }

  api_throttling = {
    rate  = 1000
    burst = 500
  }

  protect_data       = var.protect_data
  container_insights = true
  log_retention_days = 30

  web_bucket_name   = var.web_bucket_name
  web_domain        = var.web_domain
  admin_cidr_blocks = var.admin_cidr_blocks
  ssh_public_key    = var.ssh_public_key
  image_tags        = var.image_tags
  deploy_services   = var.deploy_services
}
