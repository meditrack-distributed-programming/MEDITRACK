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

output "database_address" {
  description = "Host name of the MS-01 database."
  value       = module.database.address
}

output "database_secret_arn" {
  description = "Secret with the administrator credentials of the database."
  value       = module.database.master_secret_arn
}
