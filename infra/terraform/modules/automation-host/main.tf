/*
 * Separate host for n8n. It reuses the application host module (Docker, Docker Compose,
 * Session Manager, no SSH, no inbound rule) and adds the only traffic allowed between the
 * two hosts: the application host calls the n8n webhook, and n8n calls MS-01 and MS-06.
 */
module "host" {
  source = "../app-host"

  name             = var.name
  environment      = "${var.environment} automation"
  vpc_id           = var.vpc_id
  subnet_id        = var.subnet_id
  instance_type    = var.instance_type
  instance_profile = var.instance_profile
}

resource "aws_vpc_security_group_ingress_rule" "webhook" {
  security_group_id            = module.host.security_group_id
  description                  = "The application host sends the outbox events to the n8n webhook."
  referenced_security_group_id = var.app_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = var.n8n_port
  to_port                      = var.n8n_port
}

resource "aws_vpc_security_group_ingress_rule" "ms01" {
  security_group_id            = var.app_security_group_id
  description                  = "n8n requests service tokens and verifies accounts in MS-01."
  referenced_security_group_id = module.host.security_group_id
  ip_protocol                  = "tcp"
  from_port                    = var.ms01_port
  to_port                      = var.ms01_port
}

resource "aws_vpc_security_group_ingress_rule" "ms06" {
  security_group_id            = var.app_security_group_id
  description                  = "n8n creates notices in MS-06."
  referenced_security_group_id = module.host.security_group_id
  ip_protocol                  = "tcp"
  from_port                    = var.ms06_port
  to_port                      = var.ms06_port
}
