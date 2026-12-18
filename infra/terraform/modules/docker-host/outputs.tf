output "instance_id" {
  description = "Identifier of the host, used by Systems Manager."
  value       = aws_instance.this.id
}

output "security_group_id" {
  description = "Security group of the host."
  value       = aws_security_group.this.id
}

output "private_ip" {
  description = "Address of the host inside the network."
  value       = aws_instance.this.private_ip
}
