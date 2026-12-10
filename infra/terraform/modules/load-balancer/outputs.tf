output "dns_name" {
  description = "Host name of the load balancer, resolvable inside the network."
  value       = aws_lb.this.dns_name
}

output "arn_suffix" {
  description = "Identifier of the load balancer in the auto scaling metrics."
  value       = aws_lb.this.arn_suffix
}

output "listener_arn" {
  description = "HTTP listener, used by the private integration of API Gateway."
  value       = aws_lb_listener.http.arn
}

output "security_group_id" {
  description = "Security group of the load balancer."
  value       = aws_security_group.this.id
}

output "target_group_arns" {
  description = "Target group of each microservice."
  value       = { for name, group in aws_lb_target_group.service : name => group.arn }
}

output "target_group_arn_suffixes" {
  description = "Identifier of each target group in the auto scaling metrics."
  value       = { for name, group in aws_lb_target_group.service : name => group.arn_suffix }
}
