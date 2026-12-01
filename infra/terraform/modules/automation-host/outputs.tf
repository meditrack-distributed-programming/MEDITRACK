output "instance_id" {
  description = "Identifier of the n8n host, used by Session Manager."
  value       = module.host.instance_id
}

output "security_group_id" {
  description = "Security group of the n8n host."
  value       = module.host.security_group_id
}

output "private_ip" {
  description = "Address of the n8n host inside the network."
  value       = module.host.private_ip
}
