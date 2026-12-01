output "instance_id" {
  description = "Identifier of the host, used by Session Manager and the load balancer."
  value       = aws_instance.app.id
}

output "security_group_id" {
  description = "Security group of the host."
  value       = aws_security_group.app.id
}

output "private_ip" {
  description = "Address of the host inside the network."
  value       = aws_instance.app.private_ip
}
