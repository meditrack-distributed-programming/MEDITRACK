/*
 * Host that runs the containers of one environment with Docker Compose.
 * It has no inbound rule and no SSH key: it is administered with AWS Systems
 * Manager Session Manager, and the load balancer adds its own inbound rule.
 */
data "aws_ssm_parameter" "amazon_linux" {
  name = "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64"
}

resource "aws_security_group" "app" {
  name        = "${var.name}-app"
  description = "Application host. Inbound rules are added by the load balancer."
  vpc_id      = var.vpc_id

  tags = { Name = "${var.name}-app" }
}

resource "aws_vpc_security_group_egress_rule" "app" {
  security_group_id = aws_security_group.app.id
  description       = "Pull images and reach AWS services."
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

resource "aws_instance" "app" {
  ami                    = data.aws_ssm_parameter.amazon_linux.insecure_value
  instance_type          = var.instance_type
  subnet_id              = var.subnet_id
  vpc_security_group_ids = [aws_security_group.app.id]
  iam_instance_profile   = var.instance_profile

  # Needed for outbound traffic, because there is no NAT gateway
  associate_public_ip_address = true

  user_data = templatefile("${path.module}/user_data.sh.tftpl", {
    environment       = var.environment
    compose_version   = var.compose_version
    compose_sha256    = var.compose_sha256
    placeholder_image = var.placeholder_image
  })
  user_data_replace_on_change = true

  metadata_options {
    http_endpoint = "enabled"
    http_tokens   = "required"
    # A second hop lets the containers obtain the credentials of the role
    http_put_response_hop_limit = 2
  }

  root_block_device {
    volume_type = "gp3"
    volume_size = var.root_volume_size
    encrypted   = true
  }

  tags = { Name = "${var.name}-app" }

  lifecycle {
    # A newer image must not replace a running host
    ignore_changes = [ami]
  }

  depends_on = [aws_vpc_security_group_egress_rule.app]
}
