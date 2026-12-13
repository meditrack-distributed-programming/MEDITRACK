/*
 * PostgreSQL on Amazon RDS, private to the task groups of MS-01, MS-02 and MS-03 and to the
 * bastion. The server was created for MS-01 (its name and its first database keep that name, so
 * the instance is not replaced); MS-02 and MS-03 get their own database and user on it from
 * infra/scripts/create-service-databases.sh. The administrator password is generated and kept by
 * Secrets Manager, so it is never written in the code or in the Terraform state.
 */
resource "aws_db_subnet_group" "this" {
  name       = "${var.name}-database"
  subnet_ids = var.subnet_ids
}

resource "aws_security_group" "database" {
  name        = "${var.name}-database"
  description = "PostgreSQL of MS-01."
  vpc_id      = var.vpc_id

  tags = { Name = "${var.name}-database" }
}

resource "aws_vpc_security_group_ingress_rule" "postgres" {
  for_each = var.client_security_group_ids

  security_group_id            = aws_security_group.database.id
  description                  = "PostgreSQL from ${each.key}."
  referenced_security_group_id = each.value
  ip_protocol                  = "tcp"
  from_port                    = 5432
  to_port                      = 5432
}

resource "aws_db_instance" "this" {
  identifier     = "${var.name}-ms01"
  engine         = "postgres"
  engine_version = var.engine_version
  instance_class = var.instance_class

  allocated_storage = var.allocated_storage
  storage_type      = "gp2"
  storage_encrypted = true

  db_name                     = var.database_name
  username                    = var.master_username
  manage_master_user_password = true

  db_subnet_group_name   = aws_db_subnet_group.this.name
  vpc_security_group_ids = [aws_security_group.database.id]
  publicly_accessible    = false

  # A standby in another availability zone takes over if the primary fails
  multi_az = var.multi_az

  backup_retention_period = var.backup_retention_days
  copy_tags_to_snapshot   = true

  # Enhanced monitoring is not supported by the Learner Lab
  monitoring_interval          = 0
  performance_insights_enabled = false

  skip_final_snapshot       = var.skip_final_snapshot
  final_snapshot_identifier = var.skip_final_snapshot ? null : "${var.name}-ms01-final"

  deletion_protection = var.deletion_protection
  apply_immediately   = true
}
