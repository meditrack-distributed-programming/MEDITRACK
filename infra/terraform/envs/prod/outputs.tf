output "vpc_id" {
  description = "Network of the environment."
  value       = module.stack.vpc_id
}

output "public_subnet_ids" {
  description = "Public subnets (NAT gateways and bastion)."
  value       = module.stack.public_subnet_ids
}

output "private_subnet_ids" {
  description = "Private subnets (services, hosts and databases)."
  value       = module.stack.private_subnet_ids
}

output "load_balancer_dns_name" {
  description = "Internal load balancer."
  value       = module.stack.load_balancer_dns_name
}

output "target_group_arns" {
  description = "Target group of each microservice."
  value       = module.stack.target_group_arns
}

output "security_group_ids" {
  description = "Security groups of the environment."
  value       = module.stack.security_group_ids
}

output "instance_ips" {
  description = "IP addresses of the EC2 instances."
  value       = module.stack.instance_ips
}

output "instance_count" {
  description = "Number of EC2 instances (Fargate tasks are not instances)."
  value       = module.stack.instance_count
}

output "directory_instance_id" {
  description = "Directory host, for Systems Manager."
  value       = module.stack.directory_instance_id
}

output "n8n_instance_id" {
  description = "n8n host, for Systems Manager."
  value       = module.stack.n8n_instance_id
}

output "broker_instance_id" {
  description = "Host of Kafka, RabbitMQ and OpenSearch, for Systems Manager."
  value       = module.stack.broker_instance_id
}

output "broker_address" {
  description = "Name of the broker host inside the network."
  value       = module.stack.broker_address
}

output "api_endpoint" {
  description = "Public HTTPS address of the API."
  value       = module.stack.api_endpoint
}

output "web_website_endpoint" {
  description = "Website of the web client; the domain points here."
  value       = module.stack.web_website_endpoint
}

output "ecr_repository_urls" {
  description = "Container repositories."
  value       = module.stack.ecr_repository_urls
}

output "ecs_cluster_name" {
  description = "ECS cluster."
  value       = module.stack.ecs_cluster_name
}

output "ecs_service_names" {
  description = "ECS service of each microservice."
  value       = module.stack.ecs_service_names
}

output "database_address" {
  description = "Host name of the MS-01 database."
  value       = module.stack.database_address
}

output "database_secret_arn" {
  description = "Secret with the administrator of the database."
  value       = module.stack.database_secret_arn
}

output "notifications_table_name" {
  description = "DynamoDB table of MS-06."
  value       = module.stack.notifications_table_name
}
