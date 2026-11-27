terraform {
  required_version = ">= 1.9"
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.80"
    }
  }
  # El estado vive en un bucket remoto con bloqueo: nunca en el portátil de alguien.
  backend "s3" {
    bucket         = "bank-terraform-state"
    key            = "api-platform/terraform.tfstate"
    region         = "eu-west-1"
    dynamodb_table = "bank-terraform-locks"
    encrypt        = true
  }
}

provider "aws" {
  region = var.region
  default_tags {
    tags = {
      project    = "bank-api-platform"
      managed-by = "terraform"
    }
  }
}
