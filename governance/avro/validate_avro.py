#!/usr/bin/env python3
"""Valida que los esquemas Avro son correctos y cumplen las reglas del banco.

Reglas comprobadas:
  - el esquema se puede parsear;
  - todo registro tiene namespace versionado (sufijo .vN) y documentación;
  - todo evento incluye eventId y occurredAt (idempotencia y trazabilidad);
  - todo campo opcional declara valor por defecto (evolución compatible hacia atrás).
"""
import json
import pathlib
import re
import sys

from fastavro import parse_schema

ROOT = pathlib.Path(__file__).resolve().parents[2] / "contracts" / "avro"
errors = []

for path in sorted(ROOT.glob("*.avsc")):
    schema = json.loads(path.read_text(encoding="utf-8"))
    try:
        parse_schema(schema)
    except Exception as exc:  # noqa: BLE001 - se informa y se sigue con el resto
        errors.append(f"{path.name}: no se puede parsear ({exc})")
        continue

    if not re.search(r"\.v[0-9]+$", schema.get("namespace", "")):
        errors.append(f"{path.name}: el namespace debe terminar en .vN")
    if not schema.get("doc"):
        errors.append(f"{path.name}: falta doc en el registro")

    fields = {f["name"]: f for f in schema["fields"]}
    for required in ("eventId", "occurredAt"):
        if required not in fields:
            errors.append(f"{path.name}: falta el campo obligatorio {required}")

    for name, field in fields.items():
        ftype = field["type"]
        if isinstance(ftype, list) and "null" in ftype and "default" not in field:
            errors.append(f"{path.name}: el campo opcional {name} necesita default")
        if not field.get("doc"):
            errors.append(f"{path.name}: el campo {name} necesita doc")

if errors:
    print("\n".join(errors))
    sys.exit(1)
print(f"OK: {len(list(ROOT.glob('*.avsc')))} esquemas Avro válidos")
