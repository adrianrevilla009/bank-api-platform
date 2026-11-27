variable "region" {
  type    = string
  default = "eu-west-1"
}
variable "environment" {
  type    = string
  default = "dev"
}
variable "vpc_id" {
  type = string
}
variable "private_subnet_ids" {
  type = list(string)
}
variable "allowed_security_group_ids" {
  type        = list(string)
  description = "Grupos de seguridad de los nodos del clúster que pueden llegar a las bases de datos y brokers"
}
variable "db_password_secret_arn" {
  type        = string
  description = "ARN del secreto (Secrets Manager) con la contraseña; nunca se escribe en el código"
}
