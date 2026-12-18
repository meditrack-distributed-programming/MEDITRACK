/*
 * API Gateway HTTP API: the only public entry of one environment. It reaches the internal
 * load balancer through a VPC Link. Only the listed routes exist, so the internal ones
 * (/internal, /actuator) are never published. CORS is answered by the services.
 */
resource "aws_security_group" "link" {
  name        = "${var.name}-vpc-link"
  description = "VPC Link of API Gateway."
  vpc_id      = var.vpc_id

  tags = { Name = "${var.name}-vpc-link" }
}

resource "aws_vpc_security_group_egress_rule" "link_to_load_balancer" {
  security_group_id            = aws_security_group.link.id
  description                  = "HTTP to the internal load balancer."
  referenced_security_group_id = var.load_balancer_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80
}

resource "aws_apigatewayv2_vpc_link" "this" {
  name               = var.name
  subnet_ids         = var.subnet_ids
  security_group_ids = [aws_security_group.link.id]
}

resource "aws_apigatewayv2_api" "this" {
  name          = var.name
  protocol_type = "HTTP"
}

resource "aws_apigatewayv2_integration" "load_balancer" {
  api_id             = aws_apigatewayv2_api.this.id
  integration_type   = "HTTP_PROXY"
  integration_method = "ANY"
  connection_type    = "VPC_LINK"
  connection_id      = aws_apigatewayv2_vpc_link.this.id
  integration_uri    = var.listener_arn

  timeout_milliseconds = var.integration_timeout_ms
}

resource "aws_apigatewayv2_route" "public" {
  for_each = var.routes

  api_id    = aws_apigatewayv2_api.this.id
  route_key = each.value
  target    = "integrations/${aws_apigatewayv2_integration.load_balancer.id}"
}

resource "aws_cloudwatch_log_group" "access" {
  name              = "/aws/apigateway/${var.name}"
  retention_in_days = var.log_retention_days
}

resource "aws_apigatewayv2_stage" "default" {
  api_id      = aws_apigatewayv2_api.this.id
  name        = "$default"
  auto_deploy = true

  default_route_settings {
    throttling_rate_limit  = var.throttling_rate_limit
    throttling_burst_limit = var.throttling_burst_limit
  }

  access_log_settings {
    destination_arn = aws_cloudwatch_log_group.access.arn
    format = jsonencode({
      requestId = "$context.requestId"
      time      = "$context.requestTime"
      route     = "$context.routeKey"
      status    = "$context.status"
      latencyMs = "$context.responseLatency"
    })
  }

  depends_on = [aws_apigatewayv2_route.public]
}
