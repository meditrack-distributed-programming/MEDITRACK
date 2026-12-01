output "vpc_id" {
  description = "Identifier of the production network."
  value       = module.network.vpc_id
}

output "public_subnet_ids" {
  description = "Public subnets of the production network."
  value       = module.network.public_subnet_ids
}

output "private_subnet_ids" {
  description = "Private subnets of the production network."
  value       = module.network.private_subnet_ids
}

output "ecr_repository_urls" {
  description = "Container repositories of the microservices."
  value       = module.ecr.repository_urls
}

output "app_instance_id" {
  description = "Application host of production."
  value       = module.app_host.instance_id
}

output "n8n_instance_id" {
  description = "n8n host of production, reached with Session Manager."
  value       = module.automation_host.instance_id
}

output "database_address" {
  description = "Host name of the MS-01 database."
  value       = module.database.address
}

output "database_secret_arn" {
  description = "Secret with the administrator credentials of the database."
  value       = module.database.master_secret_arn
}

output "load_balancer_dns_name" {
  description = "Public load balancer of production, to be registered for the domains."
  value       = module.public_load_balancer.dns_name
}

output "api_endpoint" {
  description = "HTTPS address of the API Gateway of production."
  value       = module.api_gateway.endpoint
}

output "notifications_table_name" {
  description = "DynamoDB table of MS-06, for NOTICES_TABLE."
  value       = module.notifications_table.table_name
}
