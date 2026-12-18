/*
 * Website of the web client on Amazon S3. The bucket is created before with the AWS CLI
 * (infra/scripts/ensure-buckets.sh), because the Learner Lab denies a call that Terraform
 * needs to manage the bucket itself; here only its website settings are managed.
 */
resource "aws_s3_bucket_public_access_block" "this" {
  bucket = var.bucket_name

  block_public_acls       = true
  ignore_public_acls      = true
  block_public_policy     = false
  restrict_public_buckets = false
}

resource "aws_s3_bucket_website_configuration" "this" {
  bucket = var.bucket_name

  index_document {
    suffix = "index.html"
  }

  # The single-page application decides what to show for any path
  error_document {
    key = "index.html"
  }
}

resource "aws_s3_bucket_policy" "public_read" {
  bucket = var.bucket_name

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "PublicReadOfTheWebsite"
      Effect    = "Allow"
      Principal = "*"
      Action    = "s3:GetObject"
      Resource  = "arn:aws:s3:::${var.bucket_name}/*"
    }]
  })

  depends_on = [aws_s3_bucket_public_access_block.this]
}
