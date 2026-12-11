output "website_endpoint" {
  description = "Host name of the website; the domain of the environment points here."
  value       = aws_s3_bucket_website_configuration.this.website_endpoint
}
