output "security_group_id" {
  description = "Security group of the bastion, admitted by the private resources."
  value       = aws_security_group.bastion.id
}

output "key_name" {
  description = "Key pair of the administrator, also installed on the private hosts."
  value       = one(aws_key_pair.admin[*].key_name)
}

output "public_ips" {
  description = "Addresses to open SSH to."
  value       = var.elastic_ip ? aws_eip.bastion[*].public_ip : data.aws_instances.bastion.public_ips
}

output "instance_ids" {
  description = "Running bastion instances."
  value       = data.aws_instances.bastion.ids
}
