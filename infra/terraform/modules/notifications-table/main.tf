# Notices of MS-06. Same layout as NoticeTable.java: one partition per recipient, and the notices
# and their duplicate guards told apart by the prefix of item_key.
resource "aws_dynamodb_table" "this" {
  name         = var.table_name
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "recipient_id"
  range_key    = "item_key"

  attribute {
    name = "recipient_id"
    type = "S"
  }

  attribute {
    name = "item_key"
    type = "S"
  }

  # Encrypted at rest with a key managed by AWS
  server_side_encryption {
    enabled = true
  }

  point_in_time_recovery {
    enabled = var.point_in_time_recovery
  }

  deletion_protection_enabled = var.deletion_protection

  tags = {
    Name    = var.table_name
    Service = "ms06-notifications"
  }
}
