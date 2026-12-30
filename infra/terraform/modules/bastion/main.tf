/*
 * Bastion of one environment: the only machine with SSH open to the administrator. It is the
 * jump host to the private hosts, the databases and the tasks. An Auto Scaling group replaces
 * it if it fails. Production gives it a fixed (Elastic) address; QA does not pay for one.
 * The group is never refreshed and the image never changes after creation (the Learner Lab denies
 * StartInstanceRefresh), so a deploy does not replace the bastion.
 */
data "aws_ssm_parameter" "amazon_linux" {
  name = "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64"
}

resource "aws_security_group" "bastion" {
  name        = "${var.name}-bastion"
  description = "SSH from the administrator only."
  vpc_id      = var.vpc_id

  tags = { Name = "${var.name}-bastion" }
}

resource "aws_vpc_security_group_ingress_rule" "ssh" {
  for_each = toset(var.admin_cidr_blocks)

  security_group_id = aws_security_group.bastion.id
  description       = "SSH of the administrator."
  cidr_ipv4         = each.value
  ip_protocol       = "tcp"
  from_port         = 22
  to_port           = 22
}

resource "aws_vpc_security_group_egress_rule" "all" {
  security_group_id = aws_security_group.bastion.id
  description       = "Tunnels to the private resources and calls to AWS."
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

# Only the public half of the administrator's key reaches AWS
resource "aws_key_pair" "admin" {
  count = var.ssh_public_key == "" ? 0 : 1

  key_name   = "${var.name}-admin"
  public_key = var.ssh_public_key
}

resource "aws_eip" "bastion" {
  count = var.elastic_ip ? 1 : 0

  domain = "vpc"
  tags   = { Name = "${var.name}-bastion" }
}

resource "aws_launch_template" "bastion" {
  name_prefix            = "${var.name}-bastion-"
  image_id               = data.aws_ssm_parameter.amazon_linux.insecure_value
  instance_type          = var.instance_type
  key_name               = one(aws_key_pair.admin[*].key_name)
  update_default_version = true

  iam_instance_profile {
    name = var.instance_profile
  }

  network_interfaces {
    associate_public_ip_address = true
    security_groups             = [aws_security_group.bastion.id]
  }

  metadata_options {
    http_tokens = "required"
  }

  block_device_mappings {
    device_name = "/dev/xvda"

    ebs {
      volume_type = "gp3"
      volume_size = 8
      encrypted   = true
    }
  }

  # With an Elastic IP, each new bastion takes the address when it starts
  user_data = var.elastic_ip ? base64encode(<<-SCRIPT
    #!/bin/bash
    set -euo pipefail
    token=$(curl -sf -X PUT http://169.254.169.254/latest/api/token -H 'X-aws-ec2-metadata-token-ttl-seconds: 300')
    meta() { curl -sf -H "X-aws-ec2-metadata-token: $token" "http://169.254.169.254/latest/meta-data/$1"; }
    aws ec2 associate-address --region "$(meta placement/region)" \
      --instance-id "$(meta instance-id)" --allocation-id ${aws_eip.bastion[0].id}
  SCRIPT
  ) : null

  tag_specifications {
    resource_type = "instance"
    tags          = { Name = "${var.name}-bastion" }
  }

  # The image is chosen when the template is created. A newer Amazon Linux image must not change
  # the plan: the bastion keeps the image it started with, like the Docker hosts.
  lifecycle {
    ignore_changes = [image_id]
  }
}

resource "aws_autoscaling_group" "bastion" {
  name                = "${var.name}-bastion"
  min_size            = 1
  max_size            = 2
  desired_capacity    = var.instance_count
  vpc_zone_identifier = var.public_subnet_ids
  health_check_type   = "EC2"

  # On a new account the first launch can fail ("Authentication Failure") while AWS is still
  # creating the service-linked role of Auto Scaling; the group retries by itself a minute later.
  # Terraform keeps waiting for that retry (up to wait_for_capacity_timeout, 10 minutes) instead
  # of failing on the first attempt. A launch that never works still fails at the timeout.
  ignore_failed_scaling_activities = true

  launch_template {
    id      = aws_launch_template.bastion.id
    version = aws_launch_template.bastion.latest_version
  }

  # No instance_refresh block: the Learner Lab denies autoscaling:StartInstanceRefresh. A new
  # launch template version is used when the group launches a machine, for example after a failure.

  tag {
    key                 = "Name"
    value               = "${var.name}-bastion"
    propagate_at_launch = true
  }
}

data "aws_instances" "bastion" {
  filter {
    name   = "tag:aws:autoscaling:groupName"
    values = [aws_autoscaling_group.bastion.name]
  }
  instance_state_names = ["pending", "running"]
}
