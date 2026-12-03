# Exploration: Writing the OB Item Types in TypeSpec

This note explores writing the Orange Button taxonomy in [TypeSpec](https://typespec.io) and generating `Master-OB-OpenAPI.json` from it.
It uses the same examples as `OPENAPI-3.2-DESIGN.md`, so the two can be compared side by side.

> **Status.**
> The TypeSpec below has not been compiled yet.
> See [Compiling the example](#compiling-the-example) to check it and to see the OpenAPI it generates.

---

## 1. Motivation

OpenAPI (JSON Schema) has defaults that work against a strict taxonomy:

| | Elm-style types | OpenAPI / JSON Schema |
|---|---|---|
| Record fields | required | optional unless listed in `required` |
| Extra fields | not allowed | allowed unless closed with `additionalProperties` or `unevaluatedProperties` |
| Sum types | built in (`type Id = UUID String \| LEI String`) | written by hand with `oneOf` |
| Meaning | checked by the compiler | checked against data at runtime; tools only check the document's structure |

TypeSpec is closer to the Elm column:

- Fields are required unless marked optional with `?`.
- Unions are sum types.
- Enum member references let the compiler check subsets, such as Item Type Groups.

`Master-OB-OpenAPI.json` would stay the published file, generated from the TypeSpec source.

---

## 2. The example

### 2.1 Basic Item Types

Fields are required by default, so `required: [Value]` is not written.

```typespec
@doc("A string value.")
model StringItemType {
  Value: string;
}

@doc("A decimal number, with optional Decimals and Precision.")
model DecimalItemType {
  Value: numeric;
  Decimals?: integer;
  Precision?: integer;
}
```

### 2.2 `IdentifierTypeItemType` as a sum type

Each identifier scheme is a variant that fixes its `Unit` as a literal and validates its own `Value`.

```typespec
@summary("UUID")
model UUIDIdentifier {
  Unit: "UUID";

  @pattern("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
  Value: string;
}

@summary("Legal Entity Identifier")
@doc("A Legal Entity Identifier (LEI) is a 20-character alphanumeric code ...")
model LEIIdentifier {
  Unit: "LEI";

  @pattern("^[0-9A-Za-z]{20}$")
  Value: string;
}

@summary("DUNS")
@doc("The Data Universal Numbering System (DUNS) ...")
model DUNSIdentifier {
  Unit: "DUNS";

  @pattern("^[0-9]{9}$")
  Value: string;
}

@summary("ProdCode")
model ProdCodeIdentifier {
  Unit: "ProdCode";
  Value: string;
}

@doc("An identifier, where Unit names the identifier scheme and Value is the identifier in that scheme.")
@oneOf
union IdentifierTypeItemType {
  UUIDIdentifier,
  LEIIdentifier,
  DUNSIdentifier,
  ProdCodeIdentifier,
}
```

The same type in Elm, without the patterns:

```elm
type Identifier
    = UUID String
    | LEI String
    | DUNS String
    | ProdCode String
```

Compared with section 4.4 of `OPENAPI-3.2-DESIGN.md`, there is no hand-written `required` and no separate `type` for `Unit`.
`@summary` is intended to become the schema's `title`, and `@doc` its `description`.

### 2.3 `MassItemType` and the `SmallMassItemType` group

```typespec
enum MassUnit {
  @doc("Gram") g,
  @doc("Kilogram") kg,
  @doc("Pound of Mass, as Used in Commerce") lb,
}

@doc("The mass item type represents the mass of an object which can be measured.")
model MassItemType {
  Unit: MassUnit;
}

@doc("Restriction of MassItemType to units for small masses, such as grams.")
model SmallMassItemType {
  Unit: MassUnit.g;   // more units: MassUnit.g | MassUnit.kg
}
```

The group names members of `MassUnit`, so a unit that is not in `MassUnit` is a compile error.
This replaces the Spectral rule `item-type-group-valid-entries`.

### 2.4 OB Elements

```typespec
@doc("...")
model SmallMass {
  ...DecimalItemType;
  ...SmallMassItemType;
}

model Product {
  @doc("The identifier of the product")
  ProdID: IdentifierTypeItemType;
}
```

---

## 3. Where it does not map neatly onto the OpenAPI design

- **Unit and enumeration labels.**
  `@doc` on enum members stays in the TypeSpec source, but the OpenAPI output is expected to be a plain `enum: [g, kg, lb]` list without each value's label and description.
  Keeping `title` and `description` per unit would mean one model per unit, as for identifiers, or a custom emitter.
- **`allOf` composition.**
  `...` copies the fields, so `SmallMass` comes out as one flat object rather than an `allOf` of `$ref`s.
  Validation is the same, but the published file loses the visible "this element is built from these Item Types" structure.
  `model SmallMass extends DecimalItemType` gives an `allOf`, but only with one base.
- **Elements built on a union.**
  A `model` cannot spread a union, so `ProdID` cannot be "`StringItemType` plus `IdentifierTypeItemType`" as in section 4.5 of the design guide.
  Here it is a field of an OB Object (`Product`).
  Every variant already has `Value: string`, so nothing is lost, but it is not a standalone named element schema.
- **OpenAPI version.**
  Check which OpenAPI versions the current `@typespec/openapi3` emitter supports, and whether it can emit 3.2.

---

## 4. Open questions

- Can per-value labels and descriptions (`title`, `description` on each unit and enumeration value) be emitted, for example with `@extension` or a custom emitter?
- Is a flat object acceptable for OB Elements, or must the published file show `allOf` composition?
- How should standalone OB Elements built on a union, such as `ProdID`, be named and published?
- Which current Spectral rules become compile errors, and which still need Spectral?
- How much work is moving roughly 950 schemas, and can it be scripted from the current JSON?

---

## Compiling the example

Save the code from section 2 in `main.tsp`, with this header at the top:

```typespec
import "@typespec/openapi3";

using TypeSpec.OpenAPI;

namespace OrangeButton;
```

Then, in the same folder:

```sh
npm init -y
npm install -D @typespec/compiler @typespec/openapi3
npx tsp compile main.tsp --emit @typespec/openapi3
cat tsp-output/@typespec/openapi3/openapi.yaml
```
