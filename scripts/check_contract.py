"""Check the initial OpenAPI response examples with the Python standard library."""

import argparse
import json
import re
from datetime import datetime
from pathlib import Path

CONTRACT = Path(__file__).resolve().parents[1] / "docs" / "openapi.yaml"
FIELD_TYPES = {"integer": (int,), "number": (int, float), "boolean": (bool,), "string": (str,)}


def check_example(schema, example):
    properties = schema["properties"]
    if not isinstance(example, dict) or not set(schema["required"]) <= example.keys() <= properties.keys():
        raise ValueError("example fields must satisfy required and declared properties")

    for name, value in example.items():
        field = properties[name]
        if value is None and field.get("nullable"):
            continue
        if field["type"] == "array" and isinstance(value, list):
            for item in value:
                check_example(field["items"], item)
            continue
        if type(value) not in FIELD_TYPES.get(field["type"], ()):
            raise ValueError(f"{name}: unexpected type")
        if "minimum" in field and value < field["minimum"]:
            raise ValueError(f"{name}: below minimum")
        if "enum" in field and value not in field["enum"]:
            raise ValueError(f"{name}: unexpected value")
        if field.get("format") == "date-time":
            timestamp = datetime.fromisoformat(value.replace("Z", "+00:00"))
            if timestamp.utcoffset() is None:
                raise ValueError(f"{name}: missing UTC offset")

    if "from" in example and "to" in example:
        start = datetime.fromisoformat(example["from"].replace("Z", "+00:00"))
        end = datetime.fromisoformat(example["to"].replace("Z", "+00:00"))
        if start >= end:
            raise ValueError("from must precede to")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--examples", action="store_true", help="Print verified examples as JSON")
    args = parser.parse_args()
    examples = {}
    spec = json.loads(CONTRACT.read_text(encoding="utf-8"))
    operation_ids = set()
    for path, operations in spec["paths"].items():
        for method, operation in operations.items():
            try:
                operation_id = operation["operationId"]
                if operation_id in operation_ids:
                    raise ValueError(f"duplicate operationId {operation_id}")
                operation_ids.add(operation_id)
                parameters = {
                    item["name"] for item in operation.get("parameters", [])
                    if item["in"] == "path" and item["required"] is True
                }
                if parameters != set(re.findall(r"\{([^{}]+)\}", path)):
                    raise ValueError("invalid path parameters")
                body = operation["responses"]["200"]["content"]["application/json"]
                check_example(body["schema"], body["example"])
                examples[operation_id] = body["example"]
            except (KeyError, TypeError, ValueError) as error:
                raise SystemExit(f"{method.upper()} {path}: {error}") from error

    if not operation_ids:
        raise SystemExit("No operations in contract")
    if args.examples:
        print(json.dumps(examples, ensure_ascii=False, indent=2))
    else:
        print(f"Verified {len(operation_ids)} API response examples")


if __name__ == "__main__":
    main()
