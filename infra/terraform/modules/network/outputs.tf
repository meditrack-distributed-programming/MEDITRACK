output "vpc_id" {
  description = "Identifier of the VPC."
  value       = aws_vpc.this.id
}

output "vpc_cidr" {
  description = "IPv4 range of the VPC."
  value       = aws_vpc.this.cidr_block
}

output "public_subnet_ids" {
  description = "Subnets with a route to the internet gateway."
  value       = aws_subnet.public[*].id
}

# The consumers wait for the outbound route, because hosts and tasks need it to start
output "private_subnet_ids" {
  description = "Subnets that reach the internet only through a NAT gateway."
  value       = aws_subnet.private[*].id
  depends_on  = [aws_route_table_association.private]
}

output "nat_public_ips" {
  description = "Addresses seen by the internet when the private subnets go out."
  value       = aws_eip.nat[*].public_ip
}
