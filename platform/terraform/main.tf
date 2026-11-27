locals {
  name = "bank-${var.environment}"
}

resource "aws_security_group" "data" {
  name        = "${local.name}-data"
  description = "Acceso a datos y brokers solo desde los nodos del clúster"
  vpc_id      = var.vpc_id

  dynamic "ingress" {
    for_each = { postgres = 5432, redis = 6379, kafka = 9094, amqps = 5671 }
    content {
      description     = ingress.key
      from_port       = ingress.value
      to_port         = ingress.value
      protocol        = "tcp"
      security_groups = var.allowed_security_group_ids
    }
  }
}

resource "aws_db_subnet_group" "this" {
  name       = local.name
  subnet_ids = var.private_subnet_ids
}

# Una base de datos por servicio: cada servicio es dueño de sus datos (sin tablas compartidas).
resource "aws_db_parameter_group" "pg_logical" {
  name   = "${local.name}-pg16-logical"
  family = "postgres16"
  parameter {
    name         = "rds.logical_replication"   # necesario para que Debezium lea el WAL
    value        = "1"
    apply_method = "pending-reboot"
  }
}

resource "aws_db_instance" "service_db" {
  for_each = toset(["accounts", "payments"])

  identifier                  = "${local.name}-${each.key}"
  engine                      = "postgres"
  engine_version              = "16.4"
  instance_class              = "db.t4g.medium"
  allocated_storage           = 50
  db_name                     = each.key
  username                    = each.key
  manage_master_user_password = true
  parameter_group_name        = each.key == "payments" ? aws_db_parameter_group.pg_logical.name : null
  db_subnet_group_name        = aws_db_subnet_group.this.name
  vpc_security_group_ids      = [aws_security_group.data.id]
  storage_encrypted           = true
  multi_az                    = var.environment == "prod"
  backup_retention_period     = 14
  deletion_protection         = var.environment == "prod"
  skip_final_snapshot         = var.environment != "prod"
}

resource "aws_elasticache_subnet_group" "this" {
  name       = local.name
  subnet_ids = var.private_subnet_ids
}

resource "aws_elasticache_replication_group" "redis" {
  replication_group_id       = "${local.name}-redis"
  description                = "Limitación de uso (gateway) e idempotencia (notificaciones)"
  engine                     = "redis"
  node_type                  = "cache.t4g.small"
  num_cache_clusters         = 2
  automatic_failover_enabled = true
  at_rest_encryption_enabled = true
  transit_encryption_enabled = true
  subnet_group_name          = aws_elasticache_subnet_group.this.name
  security_group_ids         = [aws_security_group.data.id]
}

resource "aws_msk_cluster" "kafka" {
  cluster_name           = "${local.name}-kafka"
  kafka_version          = "3.8.x"
  number_of_broker_nodes = 3

  broker_node_group_info {
    instance_type   = "kafka.m7g.large"
    client_subnets  = slice(var.private_subnet_ids, 0, 3)
    security_groups = [aws_security_group.data.id]
    storage_info {
      ebs_storage_info {
        volume_size = 100
      }
    }
  }

  encryption_info {
    encryption_in_transit {
      client_broker = "TLS"
      in_cluster    = true
    }
  }

  configuration_info {
    arn      = aws_msk_configuration.this.arn
    revision = aws_msk_configuration.this.latest_revision
  }
}

resource "aws_msk_configuration" "this" {
  name              = "${local.name}-kafka"
  kafka_versions    = ["3.8.x"]
  server_properties = <<-PROPS
    default.replication.factor=3
    min.insync.replicas=2
    auto.create.topics.enable=false
  PROPS
}

resource "aws_mq_broker" "rabbit" {
  broker_name         = "${local.name}-rabbit"
  engine_type         = "RabbitMQ"
  engine_version      = "3.13"
  host_instance_type  = "mq.m5.large"
  deployment_mode     = var.environment == "prod" ? "CLUSTER_MULTI_AZ" : "SINGLE_INSTANCE"
  publicly_accessible = false
  subnet_ids          = var.environment == "prod" ? var.private_subnet_ids : [var.private_subnet_ids[0]]
  security_groups     = [aws_security_group.data.id]

  user {
    username = "bank"
    password = data.aws_secretsmanager_secret_version.db.secret_string
  }
}

data "aws_secretsmanager_secret_version" "db" {
  secret_id = var.db_password_secret_arn
}

# Alternativa nativa de nube para colas de trabajo: SNS (difusión) + SQS (cola) con cola de mensajes muertos.
resource "aws_sqs_queue" "notifications_dlq" {
  name                      = "${local.name}-notifications-dlq"
  message_retention_seconds = 1209600
  sqs_managed_sse_enabled   = true
}

resource "aws_sqs_queue" "notifications" {
  name                       = "${local.name}-notifications"
  visibility_timeout_seconds = 60
  sqs_managed_sse_enabled    = true
  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.notifications_dlq.arn
    maxReceiveCount     = 4
  })
}

resource "aws_sns_topic" "payment_events" {
  name              = "${local.name}-payment-events"
  kms_master_key_id = "alias/aws/sns"
}

resource "aws_sns_topic_subscription" "notifications" {
  topic_arn = aws_sns_topic.payment_events.arn
  protocol  = "sqs"
  endpoint  = aws_sqs_queue.notifications.arn
}
