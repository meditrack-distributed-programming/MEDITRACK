# QA of MediTrack. The architecture is in modules/stack; the values below are what make
# qa different: zones, sizes, replicas, protections and cost.
module "stack" {
  source = "../../modules/stack"

  environment = "qa"
  region      = var.region
  vpc_cidr    = "10.10.0.0/16"

  availability_zone_count = 2
  nat_gateway_count       = 1

  bastion_elastic_ip       = false
  bastion_instance_count   = var.bastion_instance_count
  directory_instance_type  = "t3.small"
  automation_instance_type = "t3.small"
  broker_instance_type     = "t3.medium"

  # A referral that nobody receives in 2 minutes raises the alert of MS-05, so QA can show it
  # live; the review gets 5 minutes, enough to review one during a demonstration
  deadlines = {
    submitted = "2m"
    received  = "5m"
  }

  database = {
    instance_class        = "db.t3.micro"
    allocated_storage     = 20
    multi_az              = false
    backup_retention_days = 1
  }

  task = {
    cpu                 = 512
    memory              = 1024
    min_count           = 1
    max_count           = 2
    requests_per_minute = 600
  }

  # One copy is enough to test the sign-in
  keycloak = {
    cpu    = 512
    memory = 1024
    count  = 1
  }

  api_throttling = {
    rate  = 200
    burst = 100
  }

  protect_data       = false
  container_insights = false
  log_retention_days = 3

  web_bucket_name   = var.web_bucket_name
  web_domain        = var.web_domain
  admin_cidr_blocks = var.admin_cidr_blocks
  ssh_public_key    = var.ssh_public_key
  image_tags        = var.image_tags
  deploy_services   = var.deploy_services
}
