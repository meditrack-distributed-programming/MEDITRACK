output "endpoint" {
  description = "HTTPS address of the API."
  value       = aws_apigatewayv2_api.this.api_endpoint
}
