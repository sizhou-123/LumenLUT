"""Validate versioned exchange documents using local schemas."""

import argparse
import json
import math
from pathlib import Path

from jsonschema import Draft202012Validator, FormatChecker, ValidationError
from referencing import Registry, Resource


CONTRACTS = (
    "recipe",
    "calibration_session",
    "surrogate_model",
    "camera_capability",
)


def reject_non_json(token):
    raise ValueError(f"Invalid JSON number: {token}")


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"Duplicate JSON key: {key}")
        result[key] = value
    return result


def read_json(path):
    return json.loads(
        path.read_text(encoding="utf-8"),
        parse_constant=reject_non_json,
        object_pairs_hook=unique_object,
    )


def check_finite(value):
    # A large exponent such as 1e400 can overflow even with parse_constant set.
    if isinstance(value, float) and not math.isfinite(value):
        raise ValidationError("Non-finite JSON number")
    if isinstance(value, dict):
        for child in value.values():
            check_finite(child)
    elif isinstance(value, list):
        for child in value:
            check_finite(child)


class Contracts:
    def __init__(self, shared):
        self.schemas = {
            name: read_json(shared / "schemas" / f"{name}.v1.json")
            for name in CONTRACTS
        }
        profile = read_json(shared / "camera_profiles" / "ilce_7cm2.json")
        documents = [profile, *self.schemas.values()]
        for document in documents:
            Draft202012Validator.check_schema(document)
        registry = Registry().with_resources(
            (document["$id"], Resource.from_contents(document)) for document in documents
        )
        self.validators = {
            name: Draft202012Validator(
                schema, registry=registry, format_checker=FormatChecker()
            )
            for name, schema in self.schemas.items()
        }

    def validate(self, kind, document):
        check_finite(document)
        self.validators[kind].validate(document)
        if kind == "surrogate_model":
            validate_model_shape(document)
        elif kind == "calibration_session":
            ids = [sample["sample_id"] for sample in document["samples"]]
            if len(ids) != len(set(ids)):
                raise ValidationError("Lab sample IDs must be unique")


def validate_model_shape(model):
    features = model["features"]
    outputs = model["outputs"]
    for entries in (features, outputs):
        names = [entry["name"] for entry in entries]
        if len(set(names)) != len(names):
            raise ValidationError("Model feature/output names must be unique within their list")
    for feature in features:
        if feature["minimum"] > feature["maximum"]:
            raise ValidationError("Model feature bounds are reversed")
    centers = model["centers"]
    weights = model["weights"]
    if any(len(center) != len(features) for center in centers):
        raise ValidationError("Every RBF center needs one coordinate per feature")
    if len(weights) != len(centers) or any(len(row) != len(outputs) for row in weights):
        raise ValidationError("Weights must be shaped as centers by outputs")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("kind", choices=CONTRACTS)
    parser.add_argument("document", type=Path)
    parser.add_argument("--shared", type=Path, default=Path("shared"))
    args = parser.parse_args(argv)
    try:
        Contracts(args.shared).validate(args.kind, read_json(args.document))
    except (OSError, ValueError, ValidationError) as error:
        parser.exit(1, f"Invalid {args.kind}: {getattr(error, 'message', str(error))}\n")
    print(f"Valid {args.kind}.v1: {args.document}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
