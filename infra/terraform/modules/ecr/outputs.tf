output "repository_urls" {
  description = "Address of each repository, used to tag and push images."
  value       = { for name, repository in aws_ecr_repository.this : name => repository.repository_url }
}
