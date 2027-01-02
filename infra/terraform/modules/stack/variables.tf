variable "environment" {
  description = "Environment: qa or prod."
  type        = string
}

variable "region" {
  description = "AWS region."
  type        = string
}

variable "vpc_cidr" {
  description = "IPv4 range of the network. QA and production do not overlap."
  type        = string
}

variable "availability_zone_count" {
  description = "Availability zones (2 or 3)."
  type        = number
}

variable "nat_gateway_count" {
  description = "NAT gateways."
  type        = number
}

variable "web_bucket_name" {
  description = "Bucket of the website, already created with the AWS CLI."
  type        = string
}

variable "web_domain" {
  description = "Domain of the website, or empty while it has none."
  type        = string
  default     = ""
}

variable "admin_cidr_blocks" {
  description = "Addresses allowed to open SSH to the bastion."
  type        = list(string)
  default     = []
}

variable "ssh_public_key" {
  description = "Public SSH key of the administrator."
  type        = string
  default     = ""
}

variable "bastion_elastic_ip" {
  description = "Fixed address for the bastion."
  type        = bool
}

variable "bastion_instance_count" {
  description = "Bastion instances."
  type        = number
  default     = 1
}

variable "directory_instance_type" {
  description = "Size of the directory host."
  type        = string
}

variable "automation_instance_type" {
  description = "Size of the n8n host."
  type        = string
}

variable "broker_instance_type" {
  description = "Size of the host of the message brokers (Kafka, RabbitMQ) and OpenSearch."
  type        = string
}

variable "deadlines" {
  description = "How long a referral may wait in each stage before MS-05 raises the alert: 72 hours in production (IESS GCA-P03); QA shortens them so the alert can be shown."
  type = object({
    submitted = string
    received  = string
  })
  default = {
    submitted = "72h"
    received  = "72h"
  }
}

variable "database" {
  description = "Size and resilience of the database."
  type = object({
    instance_class        = string
    allocated_storage     = number
    multi_az              = bool
    backup_retention_days = number
  })
}

variable "task" {
  description = "Size of one task of each microservice and the limits of auto scaling."
  type = object({
    cpu                 = number
    memory              = number
    min_count           = number
    max_count           = number
    requests_per_minute = number
  })
}

variable "keycloak" {
  description = "Size and fixed number of the Keycloak tasks. Two or more form one cluster spread over the zones."
  type = object({
    cpu    = number
    memory = number
    count  = number
  })
}

variable "api_throttling" {
  description = "Requests per second and burst accepted by API Gateway."
  type = object({
    rate  = number
    burst = number
  })
}

variable "protect_data" {
  description = "Keep backups and refuse to delete the data."
  type        = bool
}

variable "container_insights" {
  description = "Detailed metrics of the cluster."
  type        = bool
}

variable "log_retention_days" {
  description = "Days that the logs are kept."
  type        = number
}

variable "image_tags" {
  description = "Image tag of each microservice, as the pipeline built it."
  type        = map(string)
  default     = {}
}

variable "deploy_services" {
  description = "False creates everything except the ECS services (first deployment of an environment)."
  type        = bool
  default     = true
}
