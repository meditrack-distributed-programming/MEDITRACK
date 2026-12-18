output "vpc_id" {
  description = "Network of the environment."
  value       = module.network.vpc_id
}

output "public_subnet_ids" {
  description = "Public subnets (NAT gateways and bastion)."
  value       = module.network.public_subnet_ids
}

output "private_subnet_ids" {
  description = "Private subnets (services, hosts and databases)."
  value       = module.network.private_subnet_ids
}

output "load_balancer_dns_name" {
  description = "Internal load balancer."
  value       = module.load_balancer.dns_name
}

output "target_group_arns" {
  description = "Target group of each microservice."
  value       = module.load_balancer.target_group_arns
}

output "security_group_ids" {
  description = "Security groups of the environment."
  value = merge(
    {
      load_balancer = module.load_balancer.security_group_id
      bastion       = module.bastion.security_group_id
      directory     = module.directory_host.security_group_id
      n8n           = module.automation_host.security_group_id
    },
    { for name, group in aws_security_group.task : "task_${name}" => group.id },
  )
}

output "instance_ips" {
  description = "IP addresses of the EC2 instances."
  value = {
    bastion_public    = module.bastion.public_ips
    directory_private = module.directory_host.private_ip
    n8n_private       = module.automation_host.private_ip
    nat_public        = module.network.nat_public_ips
  }
}

output "instance_count" {
  description = "Number of EC2 instances (Fargate tasks are not instances)."
  value       = length(module.bastion.instance_ids) + 3
}

output "directory_instance_id" {
  description = "Directory host, for Systems Manager."
  value       = module.directory_host.instance_id
}

output "n8n_instance_id" {
  description = "n8n host, for Systems Manager."
  value       = module.automation_host.instance_id
}

output "broker_instance_id" {
  description = "Host of Kafka, RabbitMQ and OpenSearch, for Systems Manager."
  value       = module.broker_host.instance_id
}

output "broker_address" {
  description = "Name of the broker host inside the network: Kafka 9092, RabbitMQ 5672, OpenSearch 9200."
  value       = "broker.${local.zone}"
}

output "api_endpoint" {
  description = "Public HTTPS address of the API."
  value       = module.api_gateway.endpoint
}

output "web_website_endpoint" {
  description = "Website of the web client; the domain points here."
  value       = module.web.website_endpoint
}

output "ecr_repository_urls" {
  description = "Container repositories."
  value       = module.ecr.repository_urls
}

output "ecs_cluster_name" {
  description = "ECS cluster."
  value       = aws_ecs_cluster.this.name
}

output "ecs_service_names" {
  description = "ECS service of each microservice."
  value       = { for name, service in module.service : name => service.service_name }
}

output "database_address" {
  description = "Host name of the MS-01 database."
  value       = module.database.address
}

output "database_secret_arn" {
  description = "Secret with the administrator of the database."
  value       = module.database.master_secret_arn
}

output "notifications_table_name" {
  description = "DynamoDB table of MS-06."
  value       = module.notifications_table.table_name
}
