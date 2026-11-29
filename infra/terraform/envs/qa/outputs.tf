output "vpc_id" {
  description = "Identifier of the QA network."
  value       = module.network.vpc_id
}

output "public_subnet_ids" {
  description = "Public subnets of the QA network."
  value       = module.network.public_subnet_ids
}

output "private_subnet_ids" {
  description = "Private subnets of the QA network."
  value       = module.network.private_subnet_ids
}

output "ecr_repository_urls" {
  description = "Container repositories of the microservices."
  value       = module.ecr.repository_urls
}
