output "address" {
  description = "Host name of the database."
  value       = aws_db_instance.this.address
}

output "port" {
  description = "Port of the database."
  value       = aws_db_instance.this.port
}

output "database_name" {
  description = "Database of MS-01."
  value       = aws_db_instance.this.db_name
}

output "master_secret_arn" {
  description = "Secret of Secrets Manager that holds the administrator credentials."
  value       = aws_db_instance.this.master_user_secret[0].secret_arn
}
