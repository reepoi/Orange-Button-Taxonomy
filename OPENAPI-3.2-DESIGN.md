# Design Guide: OB Elements through Item Type Composition (OpenAPI 3.2.1)

This guide describes how `Master-OB-OpenAPI.json` will be restructured when it moves from OpenAPI 3.0.0 to OpenAPI 3.2.1.

---

## 1. What is an OB Element?

An **OB Element** is one datum made up of (up to) six **primitives**:

| Primitive   | Purpose                                                    |
|-------------|------------------------------------------------------------|
| `Value`     | The datum itself                                           |
| `Unit`      | Unit of the value (or identifier scheme, e.g. `UUID`)      |
| `Decimals`  | Number of meaningful digits relative to the decimal point  |
| `Precision` | Number of significant figures                              |
| `StartTime` | Start of the period (or the instant) the value represents  |
| `EndTime`   | End of the period the value represents                     |

Examples of OB Elements: `ProdName`, `ProdType`, `FileFolderURL`.

Each OB Element has an **OpenAPI type**, which is the data type of its `Value`: `string`, `number`, `integer`, `boolean`, or an array of one of these.

## 2. The current design (OpenAPI 3.0.0)

Today, the data type of `Value` is determined by two things:

1. The **Taxonomy Element** of the OB Element (`TaxonomyElementString`, `TaxonomyElementNumber`, `TaxonomyElementArrayString`, ...).
   It defines the OpenAPI type and which primitives are used.
2. The **Item Type** of the OB Element, named in the custom `x-ob-item-type` keyword.

Current JSON:

```json
"ProdName": {
  "allOf": [
    { "$ref": "#/components/schemas/TaxonomyElementString" },
    { "type": "object",
      "description": "...",
      "x-ob-item-type": "StringItemType",
      ...
    }
  ]
}
```

The same in YAML:

```yaml
ProdName:
  allOf:
    - $ref: '#/components/schemas/TaxonomyElementString'
    - type: object
      description: '...'
      x-ob-item-type: StringItemType
      ...
```

In the current file, Item Types and Item Type Groups are not schemas.
They live in the top-level extension objects `x-ob-item-types` (enums and units) and `x-ob-item-type-groups` (unit subsets), so standard OpenAPI tooling cannot validate against them.

## 3. The new design: Item Type composition

The core rules:

1. **Item Types are OpenAPI schema definitions** whose fields are the primitives (`Value`, `Unit`, `Decimals`, ...).
   - The custom `x-ob-item-type` and `x-ob-item-type-group` keywords are **removed**.
2. **Item Types compose OB Elements through `allOf`.**
3. The `TaxonomyElement*` schemas are **no longer needed** and are removed.

The OB Element's type and constraints now come entirely from standard JSON Schema, so any OpenAPI 3.2 / JSON Schema 2020-12 validator enforces them.

---

## 4. Examples

### 4.1 Basic Item Types

```yaml
StringItemType:
  description: A string value.
  type: object
  properties:
    Value:
      type: string
  required: [Value]
```

`IntegerItemType` and `BooleanItemType` are defined in the same way (with `type: integer` and `type: boolean` for `Value`).

```yaml
NumberItemType:
  description: A number, with optional Decimals and Precision.
  type: object
  properties:
    Value:
      type: number
    Decimals:
      type: integer
    Precision:
      type: integer
  required: [Value]
```

Every basic Item Type requires `Value`, because nothing is communicated without it.

### 4.2 Enumerations from Item Types

Enumerated values are written as a `oneOf` list.
Each entry of the list is one enumeration value, and gives its `const`, label (`title`) and `description` on the primitive it constrains:

```yaml
ProdTypeItemType:
  description: The type of a product, such as a cell, module, or inverter.
  type: object
  properties:
    Value:
      type: string
  required: [Value]
  oneOf:
    - properties:
        Value:
          const: ProdCell        # ID
          title: Cell            # label
          description: '...'     # description
    ...
```

The types of the primitives are set once in the `properties` next to the `oneOf`, and apply to every entry.
Every `const` must have that OpenAPI type.

Mapping from the current `x-ob-item-types` entries:

| Current (`x-ob-item-types.<Name>.enums.<ID>`) | New (`oneOf` entry)            |
|-----------------------------------------------|--------------------------------|
| key `<ID>`                                    | `properties.Value.const`       |
| `label`                                       | `properties.Value.title`       |
| `description`                                 | `properties.Value.description` |


### 4.3 An enumerated OB Element: `ProdType`

```yaml
ProdType:
  description: '...'
  allOf:
    - $ref: '#/components/schemas/StringItemType'
    - $ref: '#/components/schemas/ProdTypeItemType'
  x-ob-usage-tips: ''
  examples:
    - Value: ProdModule
```

### 4.4 A validated Item Type: `IdentifierTypeItemType`

Identifiers use the same `oneOf` form as enumerations (section 4.2), with the entries on `Unit` instead of `Value`.
The `Unit` names the identifier scheme, and each scheme's entry can also give a validator for `Value`:

```yaml
IdentifierTypeItemType:
  description: An identifier, where Unit names the identifier scheme and Value is the identifier in that scheme.
  type: object
  properties:
    Unit:
      type: string
    Value:
      type: string
  required: [Unit]
  oneOf:
    - properties:
        Unit:
          const: UUID
          title: UUID
        Value:
          pattern: '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$'
    - properties:
        Unit:
          const: LEI
          title: Legal Entity Identifier
          description: 'A Legal Entity Identifier (LEI) is a 20-character alphanumeric code ...'
        Value:
          pattern: '^[0-9A-Za-z]{20}$'
    - properties:
        Unit:
          const: DUNS
          title: DUNS
          description: 'The Data Universal Numbering System (DUNS) ...'
        Value:
          pattern: '^[0-9]{9}$'
    - properties:
        Unit:
          const: ProdCode
          title: ProdCode
    ...
```

The `Unit` of an instance selects its entry, and its `Value` must pass that entry's validator.
Schemes without a fixed format (such as `ProdCode` and `Other`) define only `Unit`, so any string is accepted as their `Value`.

### 4.5 A validated OB Element: `ProdID`

```yaml
ProdID:
  description: '...'
  allOf:
    - $ref: '#/components/schemas/StringItemType'
    - $ref: '#/components/schemas/IdentifierTypeItemType'
  x-ob-usage-tips: ''
  examples:
    - Unit: UUID
      Value: d522ff95-43c2-41e5-83e1-911c1f3ad81f
```

More `Value` validators are possible (`pattern`, `format`, `minimum`/`maximum`, `minLength`/`maxLength`, ...).
The slides point to <https://swagger.io/docs/specification/v3_0/data-models/data-types/>.
Note that OpenAPI 3.2 uses JSON Schema 2020-12, which also allows keywords that 3.0 did not, such as `const`, used above.

### 4.6 Item Type Groups are Item Types

A unit Item Type uses the same `oneOf` form, with one entry per unit on `Unit`:

```yaml
MassItemType:
  description: The mass item type represents the mass of an object which can be measured.
  type: object
  properties:
    Unit:
      type: string
  required: [Unit]
  oneOf:
    - properties:
        Unit:
          const: g
          title: Gram
          description: Gram
    - properties:
        Unit:
          const: kg
          title: Kilogram
          description: Kilogram
    ...
```

An **Item Type Group** (a subset of an Item Type's units) is just another Item Type that composes the parent with `allOf` and narrows `Unit` with its own `oneOf`:

```yaml
SmallMassItemType:
  description: Restriction of MassItemType to units for small masses, such as grams.
  allOf:
    - $ref: '#/components/schemas/MassItemType'
    - properties:
        Unit:
          type: string
      oneOf:
        - properties:
            Unit:
              const: g
        ...
```

Because `allOf` requires both schemas to hold, a `Unit` must match an entry of `MassItemType` *and* an entry of `SmallMassItemType`, so only the narrowed set is accepted.
The group's entries do not repeat `title` and `description`, because `MassItemType` already gives them.
The second `allOf` entry does not repeat `type: object` or `required: [Unit]`, because `MassItemType` already sets them.

Mapping from the current file:

| Current                                               | New                                   |
|-------------------------------------------------------|---------------------------------------|
| `x-ob-item-types.<Name>.units.<ID>` (`label`, `description`) | `oneOf` entry with `properties.Unit` (`const`, `title`, `description`) |
| `x-ob-item-type-groups.<Group>` (`type`, `group`)     | Item Type schema: `allOf` of parent Item Type + `oneOf` of the group's units |

### 4.7 A decimal OB Element: `SmallMass`

```yaml
SmallMass:
  description: '...'
  allOf:
    - $ref: '#/components/schemas/NumberItemType'
    - $ref: '#/components/schemas/SmallMassItemType'
  x-ob-usage-tips: ''
  examples:
    - Value: 1.5
      Unit: g
```

### 4.8 Array Item Types

A basic array Item Type defines `Value` as an array of one OpenAPI type:

```yaml
StringArrayItemType:
  description: A list of string values.
  type: object
  properties:
    Value:
      type: array
      items:
        type: string
  required: [Value]
```

An empty array is a meaningful `Value`, for example that there are no displays.
`IntegerArrayItemType` and `BooleanArrayItemType` are defined in the same way, with `type: integer` and `type: boolean` for the items.
`NumberArrayItemType` also has `Decimals` and `Precision`, as `NumberItemType` does, and they apply to every number in the array:

```yaml
NumberArrayItemType:
  description: A list of numbers, with optional Decimals and Precision that apply to every number.
  type: object
  properties:
    Value:
      type: array
      items:
        type: number
    Decimals:
      type: integer
    Precision:
      type: integer
  required: [Value]
```

Array OB Elements represent a multiselect from an enumeration.
The `oneOf` form of section 4.2 cannot be used for their values, because its entries describe an object, and array items are bare values.
Instead, the enumeration is written directly on `items`, with `type` next to the `oneOf`:

```yaml
DisplayTypeItemType:
  description: The types of display, such as LCD or web.
  type: object
  properties:
    Value:
      type: array
      items:
        type: string
        oneOf:
          - const: LCD
            title: LCD
          - const: RemoteDisplay
            title: Remote Display
            description: Display attached to meter via cable.
          ...
      uniqueItems: true
  required: [Value]
```

`uniqueItems: true` rejects a value that is selected more than once.

```yaml
DisplayTypes:
  description: '...'
  allOf:
    - $ref: '#/components/schemas/StringArrayItemType'
    - $ref: '#/components/schemas/DisplayTypeItemType'
  x-ob-usage-tips: ''
  examples:
    - Value: [LCD, Web]
    - Value: []
```

An enumeration Item Type is written for the use it has: either a single `Value` (section 4.2) or an array `Value` (this section).
If the same enumeration is ever needed for both, the value list will have to be duplicated or moved into a shared schema.

### 4.9 Date and time Item Types

`DateItemType` and `DateTimeItemType` give the format of a string `Value` with the standard `format` keyword:

```yaml
DateItemType:
  description: A calendar date, such as 2022-03-18.
  type: object
  properties:
    Value:
      type: string
      format: date
  required: [Value]
```

```yaml
DateTimeItemType:
  description: A date and time with a time zone offset, such as 2025-06-02T12:00:00-08:00.
  type: object
  properties:
    Value:
      type: string
      format: date-time
  required: [Value]
```

`format: date` and `format: date-time` are the RFC 3339 formats `full-date` and `date-time`, which are profiles of ISO 8601.
A date-time must include a time zone offset, written as `Z` or `±hh:mm`.
In JSON Schema 2020-12, `format` is an annotation by default, so a validator only rejects a badly formatted value when it is configured to check formats.

`StartTime` and `EndTime` are declared by their own Item Type, `TimeIntervalItemType`, and are date-times:

```yaml
TimeIntervalItemType:
  description: The period of time that a value represents, from StartTime to EndTime, or the instant StartTime when EndTime is left out.
  type: object
  properties:
    StartTime:
      type: string
      format: date-time
    EndTime:
      type: string
      format: date-time
```

Neither primitive is required, as in the current `TaxonomyElement*` schemas.
An OB Element that can be given for a period of time composes `TimeIntervalItemType` with `allOf`, next to its other Item Types:

```yaml
EnergyAC:
  description: '...'
  allOf:
    - $ref: '#/components/schemas/NumberItemType'
    - $ref: '#/components/schemas/EnergyItemType'
    - $ref: '#/components/schemas/TimeIntervalItemType'
  x-ob-usage-tips: ''
  examples:
    - Value: 50.1
      Unit: kWh
      Decimals: 1
      StartTime: '2020-02-08T09:00:00+07:00'
      EndTime: '2020-02-08T09:59:59+07:00'
```

An OB Element that holds only a year, such as `YearBuilt`, uses `IntegerItemType` instead of `DateItemType`.

### 4.10 Documentation fields of OB Elements

An OB Element carries three documentation fields next to its `allOf`:

```yaml
ProdID:
  description: The identifier of the product
  allOf:
    ...
  x-ob-usage-tips: ''
  examples:
    - Unit: UUID
      Value: d522ff95-43c2-41e5-83e1-911c1f3ad81f
```

| Field             | Purpose                                      | Required |
|-------------------|----------------------------------------------|----------|
| `description`     | What the OB Element is                       | yes      |
| `x-ob-usage-tips` | How to use the OB Element; may be empty      | yes      |
| `examples`        | Sample instances of the whole OB Element     | no       |

`examples` is the standard JSON Schema 2020-12 keyword, and replaces the custom `x-ob-sample-value`.
It holds a list of sample instances, so an OB Element can show more than one.
Documentation tools display `examples`, and Spectral's built-in rule `oas3-valid-schema-example` checks each example against the OB Element's schema, including its enumerations, units, patterns and `required` fields.
An OB Element with no sample value has no `examples`, because an empty sample `{}` is not a valid instance.

`x-ob-usage-tips` has no standard equivalent, so it stays an extension.
It is always present, even when it is empty, so that every OB Element has the same fields.
OB Objects, such as `Product`, also always have `x-ob-usage-tips`.

In the published file, `x-ob-usage-tips` and `examples` are the last keywords of a schema, in that order.
The schemas, and the fields in each `properties`, are sorted lexicographically.

---

## 5. Converting an OB Element (checklist)

For each OB Element in `components/schemas`:

1. Drop the `$ref` to `TaxonomyElement<Type>`.
2. Replace it with the **basic Item Type** that matches the old Taxonomy Element's `Value` type (`StringItemType`, `NumberItemType`, `IntegerItemType`, `BooleanItemType`, `StringArrayItemType`, `NumberArrayItemType`, `IntegerArrayItemType`, `BooleanArrayItemType`).
3. If the old `x-ob-item-type` is not just the basic type, add a `$ref` to that Item Type (now a schema).
   If it had an `x-ob-item-type-group`, reference the group's Item Type instead.
4. Move `description` and `x-ob-usage-tips` to the OB Element itself, next to `allOf`.
   Add `x-ob-usage-tips: ''` if it is missing.
5. Move a nonempty `x-ob-sample-value` to `examples` as the first item of the list, and delete `x-ob-sample-value`.
6. Delete `x-ob-item-type` and `x-ob-item-type-group`.

Before:

```yaml
ProdType:
  allOf:
    - $ref: '#/components/schemas/TaxonomyElementString'
    - type: object
      description: The type of product
      x-ob-item-type: ProdTypeItemType
      x-ob-usage-tips: ''
      x-ob-sample-value:
        Value: ProdModule
      x-ob-item-type-group: ''
```

After:

```yaml
ProdType:
  description: The type of product
  allOf:
    - $ref: '#/components/schemas/StringItemType'
    - $ref: '#/components/schemas/ProdTypeItemType'
  x-ob-usage-tips: ''
  examples:
    - Value: ProdModule
```

## 6. Summary of changes to `Master-OB-OpenAPI.json`


| Area                                | OpenAPI 3.0.0 (current)                         | OpenAPI 3.2.1 (new)                           |
|-------------------------------------|-------------------------------------------------|-----------------------------------------------|
| `openapi` version                   | `3.0.0`                                         | `3.2.1`                                       |
| Value type and primitives           | `TaxonomyElement*` schemas                      | Basic Item Type schemas                       |
| Item Types                          | `x-ob-item-types` extension (not validated)     | Schemas in `components/schemas`               |
| Enums                               | `enums` map with `label` / `description`        | `oneOf` entries with `Value` `const` / `title` / `description` |
| Units                               | `units` map with `label` / `description`        | `oneOf` entries with `Unit` `const` / `title` / `description` |
| Item Type Groups                    | `x-ob-item-type-groups` extension               | Item Types built with `allOf` + a narrowed `oneOf` |
| Array enums                         | `TaxonomyElementArray*` + enum Item Type         | `items` with `oneOf` of `const`, plus `uniqueItems: true` |
| Element → Item Type link            | `x-ob-item-type`, `x-ob-item-type-group`        | `allOf` of `$ref`s                            |
| Sample values                       | `x-ob-sample-value` (one, may be empty)         | `examples` (list; left out when there is none) |
| Usage tips                          | `x-ob-usage-tips` inside the second `allOf` entry | `x-ob-usage-tips` next to `allOf`, always present |
| Dates and times                     | `DateItemType`, `DateTimeItemType` described as ISO 8601 | `format: date` / `format: date-time` on `Value` |
| `StartTime`, `EndTime`              | In every `TaxonomyElement*` schema               | `TimeIntervalItemType`, `format: date-time`   |


## 7. Open questions (not covered by the slides)

- **Identifier validators**: which `IdentifierTypeItemType` schemes (`UUID`, `UPC`, `ProdCode`, `Other`, `LEI`, `PEN`, `DID`, `DUNS`, `DPP_EU`, `FEIN`, `UEI`) get a `Value` validator, and what is each pattern?
  The LEI and DUNS patterns in section 4.4 follow the formats in their current descriptions (20 alphanumeric characters, nine digits).

## 8. To do

- **OB Elements that compose `TimeIntervalItemType`**: only the OB Elements that need `StartTime` and `EndTime` compose `TimeIntervalItemType`, and a list of them will be provided later.
  When it is, add a step to the checklist in section 5 for them.
  In the current file, 21 sample values use `StartTime`, such as `EnergyAC`, `WindSpeed` and `ProjectedSavingsAmt`.
