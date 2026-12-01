output "state_bucket_name" {
  description = "Write this value in the backend.hcl file of each environment."
  value       = module.state_backend.bucket_name
}
