output "bucket_name" {
  description = "Name of the state bucket."
  value       = aws_s3_bucket_versioning.state.bucket
}
