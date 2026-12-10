# Overview

## What the converter does {#overview}

`convert-to-openapi-3.2.clj` is a Babashka script that turns `Master-OB-OpenAPI.json` (OpenAPI 3.0.0) into `Master-OB-OpenAPI.yaml` (OpenAPI 3.2.1).
The output follows `OPENAPI-3.2-DESIGN.md`: Item Types become schemas, and OB Elements are built from them with `allOf`.

@code convert-to-openapi-3.2.clj:1-13

The namespace requires only libraries that ship with Babashka: `babashka.cli`, `babashka.fs`, clj-yaml and its ordered maps.
Run it from the repository root with `bb convert-to-openapi-3.2.clj`, or `--help` for the options.

## The entry point {#entry-point}

@code convert-to-openapi-3.2.clj::-main

`-main` parses the command line and either prints the usage or calls `convert-file`.

@code convert-to-openapi-3.2.clj::convert-file

`convert-file` reads the time interval list, if there is one, and the JSON.
clj-yaml parses the JSON, because JSON is YAML and clj-yaml keeps the key order of the file.
It renames the old Item Types (slide #renaming), converts the document, and writes the YAML.

@code convert-to-openapi-3.2.clj:668-669

The last form runs `-main` only when Babashka runs the file as a script, so the file can be loaded in a REPL without converting anything.

## The pipeline {#convert}

@code convert-to-openapi-3.2.clj::convert

`convert` is the whole conversion in one place.
The anchors below step through it.

@code convert-to-openapi-3.2.clj:556-562

It first finds the OB Elements: the schemas that `element-parts` recognizes (slide #element-parts).

@code convert-to-openapi-3.2.clj:563-565

It then collects which Item Types array and single OB Elements use, because an enumeration's form depends on it (slide #enums).

@code convert-to-openapi-3.2.clj:566-572

It converts the Item Types, the Item Type Groups and the other schemas, merges them, and normalizes the format.

@code convert-to-openapi-3.2.clj:573-575

It checks the result before writing anything (slide #checks).

@code convert-to-openapi-3.2.clj:576-583

Finally it rebuilds the document with `openapi: 3.2.1` and the new schemas, and without `x-ob-item-types` and `x-ob-item-type-groups`.

# Building blocks

## Ordered maps without nils {#om}

@code convert-to-openapi-3.2.clj::om

`om` builds an ordered map from key-value pairs and leaves out the pairs whose value is nil.
Every schema is built with it, so optional keywords are written as `(when ... value)`, and the keyword order in the YAML is the order in the code.

@code convert-to-openapi-3.2.clj::ref-to

`ref-to` turns a schema name into a `#/components/schemas/...` reference.

@code convert-to-openapi-3.2.clj::ref-name

`ref-name` turns a reference back into the schema name.

@code convert-to-openapi-3.2.clj::blank->nil

`blank->nil` turns empty descriptions and labels into nil, so `om` leaves them out.

# Item Types

## Item Types written by hand {#handwritten}

The basic Item Types and the date, time and interval Item Types come from the design guide (sections 4.1, 4.8 and 4.9), not from the JSON.

@code convert-to-openapi-3.2.clj::value-item-type

`value-item-type` is the common shape: an object with a required `Value`.

@code convert-to-openapi-3.2.clj::number-item-type

`number-item-type` adds the optional `Decimals` and `Precision`.

@code convert-to-openapi-3.2.clj::array-of

`array-of` is the `Value` schema that the array Item Types share.

@code convert-to-openapi-3.2.clj::date-time

`date-time` is the time schema shared by `DateTimeItemType` and `TimeIntervalItemType`.

@code convert-to-openapi-3.2.clj::handwritten-item-types

`handwritten-item-types` lists them all by name.
A handwritten Item Type replaces the JSON's Item Type of the same name (slide #assembling).

## Design decisions as data {#decisions}

The choices the design guide makes about the current file are plain data, so they are easy to find and change.

@code convert-to-openapi-3.2.clj::basic-item-type-of

`basic-item-type-of` gives the basic Item Type that replaces each `TaxonomyElement*` schema.

@code convert-to-openapi-3.2.clj::basic-item-types

`basic-item-types` is the set of those basic Item Types.

@code convert-to-openapi-3.2.clj::renamed-item-types

`renamed-item-types` renames `DecimalItemType` to `NumberItemType`.

@code convert-to-openapi-3.2.clj::identifier-patterns

`identifier-patterns` gives the `Value` validators of the identifier schemes (section 4.4).

@code convert-to-openapi-3.2.clj::element-overrides

`element-overrides` makes `YearBuilt` an `IntegerItemType` (section 4.9).

@code convert-to-openapi-3.2.clj::removed-primitive-schemas

`removed-primitive-schemas` names the schemas that the new design drops.

@code convert-to-openapi-3.2.clj::taxonomy-element?

`taxonomy-element?` recognizes a `TaxonomyElement*` schema name.

@code convert-to-openapi-3.2.clj::removed-schema?

`removed-schema?` is true for every schema the new design drops.

@code convert-to-openapi-3.2.clj::array-taxonomy-element?

`array-taxonomy-element?` tells the array `TaxonomyElement*` schemas apart.

## Renaming Item Types {#renaming}

The JSON still says `DecimalItemType` in three places, so they are renamed before the conversion, and the rest of the code only sees the new names.

@code convert-to-openapi-3.2.clj::rename-item-type

`rename-item-type` looks a name up in `renamed-item-types`.

@code convert-to-openapi-3.2.clj::rename-group-parent

`rename-group-parent` renames the Item Type at the end of a group's `type` reference.

@code convert-to-openapi-3.2.clj::rename-element-item-type

`rename-element-item-type` renames an OB Element's `x-ob-item-type`, which sits in its inline `allOf` entry.

@code convert-to-openapi-3.2.clj::rename-item-types

`rename-item-types` applies the three: `update-keys` on the Item Types, and `update-vals` on the groups and the schemas.

## Enumerations {#enums}

@code convert-to-openapi-3.2.clj::value-entry

`value-entry` gives one enumeration value or unit its `const`, label (`title`) and `description`.

@code convert-to-openapi-3.2.clj::enum-item-type

`enum-item-type` puts one entry per value in a `oneOf` on `Value` (design guide section 4.2).

@code convert-to-openapi-3.2.clj::array-enum-item-type

An enumeration used by an array OB Element puts the `oneOf` on the array's `items` instead, and adds `uniqueItems` (section 4.8).

## Units and identifiers {#units}

@code convert-to-openapi-3.2.clj::unit-item-type

A unit Item Type has the same `oneOf` form on `Unit` (section 4.6).
`IdentifierTypeItemType` also declares `Value`.

@code convert-to-openapi-3.2.clj::unit-entry

`unit-entry` adds a `Value` validator to the entry of each identifier scheme that has one in `identifier-patterns` (section 4.4).

## Choosing the form {#convert-item-type}

@code convert-to-openapi-3.2.clj::convert-item-type

`convert-item-type` picks the form from what the JSON Item Type has: enumerations, units, or neither.
An Item Type with both is an error, because the design has no form for it.

## Item Type Groups {#groups}

@code convert-to-openapi-3.2.clj::convert-group

A group becomes an Item Type that composes its parent with `allOf` and narrows `Unit` with its own `oneOf` (section 4.6).
A group with no description gets one, such as "Restriction of MonetaryItemType to the units CAD, EUR, USD."

@code convert-to-openapi-3.2.clj::check-group!

`check-group!` first stops the conversion if the parent is unknown, or if a unit is not one of the parent's.

# OB Elements

## Finding OB Elements {#element-parts}

@code convert-to-openapi-3.2.clj::element-parts

An OB Element in the current file is an `allOf` of a `TaxonomyElement*` reference and one inline schema.
`element-parts` returns those two parts, or nil for anything else, and stops on an `allOf` of another shape.

## Choosing the Item Types {#element-item-types}

@code convert-to-openapi-3.2.clj::base-item-type

`base-item-type` is the basic Item Type: from `element-overrides`, or from the `TaxonomyElement*` schema.

@code convert-to-openapi-3.2.clj::specific-item-type

`specific-item-type` is the Item Type composed next to it: the group if there is one, otherwise `x-ob-item-type` unless it is just the basic Item Type.
A basic Item Type that does not match the `TaxonomyElement*` schema is an error.

## Writing an OB Element {#convert-element}

`convert-element` follows the checklist in section 5 of the design guide.

@code convert-to-openapi-3.2.clj:382-383

`description` and `x-ob-usage-tips` move next to `allOf`, with empty usage tips when there are none.

@code convert-to-openapi-3.2.clj:384-385

A nonempty `x-ob-sample-value` becomes the only item of `examples`.

@code convert-to-openapi-3.2.clj:386-388

`allOf` lists the basic Item Type, the specific Item Type, and `TimeIntervalItemType` for the elements in the `--time-interval-elements` list.

## OB Objects and arrays {#other-schemas}

Everything that is not an OB Element keeps its shape.

@code convert-to-openapi-3.2.clj::convert-object

`convert-object` removes the Item Type keywords, and gives every object `x-ob-usage-tips` (section 4.10).

@code convert-to-openapi-3.2.clj::convert-other-schema

An OB Object that extends another one, such as `ProdInverter`, gets them in its inline `allOf` entry.

# Checks

## Checks {#checks}

The checks stop the conversion with `ex-info` rather than write a wrong file.

@code convert-to-openapi-3.2.clj::check-refs!

`check-refs!` makes sure every `$ref` points to a schema that exists.

@code convert-to-openapi-3.2.clj::all-refs

`all-refs` finds the references with `tree-seq`.

@code convert-to-openapi-3.2.clj::check-time-interval-elements!

`check-time-interval-elements!` makes sure every name in the time interval list is an OB Element.

@code convert-to-openapi-3.2.clj::check-enum-uses!

`check-enum-uses!` makes sure no enumeration is used by both single and array OB Elements (section 4.8).

@code convert-to-openapi-3.2.clj::item-type-uses

`item-type-uses` collects the Item Types of either kind of OB Element.

# Assembling the output

## Converting and merging {#assembling}

@code convert-to-openapi-3.2.clj::convert-item-types

`convert-item-types` starts from the handwritten Item Types, so they win over the JSON Item Types of the same name.

@code convert-to-openapi-3.2.clj::convert-groups

`convert-groups` converts the Item Type Groups.

@code convert-to-openapi-3.2.clj::convert-schemas

`convert-schemas` converts the remaining schemas, leaving out the removed ones.

@code convert-to-openapi-3.2.clj::merge-schemas

`merge-schemas` puts them all together, and stops if a name is used twice.

## Normalizing the format {#normalization}

@code convert-to-openapi-3.2.clj::last-keywords

Every schema ends with `x-ob-usage-tips` and then `examples`, as `last-keywords` lists them.

@code convert-to-openapi-3.2.clj::move-last-keywords

`move-last-keywords` moves them to the end.

@code convert-to-openapi-3.2.clj::sort-properties

`sort-properties` sorts every `properties` map by name with `sorted-map`, and leaves sample instances in `examples` as they are.

@code convert-to-openapi-3.2.clj::normalize-schemas

`normalize-schemas` sorts the schemas by name.
Because everything is sorted here, the earlier steps don't need to keep any order between schemas.

# Command line

## Options {#cli}

@code convert-to-openapi-3.2.clj::cli-spec

`cli-spec` declares the options for `babashka.cli`: input and output files with defaults, the time interval list, and `--help`.

@code convert-to-openapi-3.2.clj::cli-order

`cli-order` is the order in which the help lists them.

@code convert-to-openapi-3.2.clj::parse-args

`:args->opts` lets the input and output also be given as positional arguments.
`:restrict` makes an unknown option an error.

@code convert-to-openapi-3.2.clj::usage

`usage` builds the help text from the spec with `cli/format-opts`.

@code convert-to-openapi-3.2.clj::cli-error

`cli-error` prints an error with the usage, then exits.

## The time interval list {#time-interval-list}

@code convert-to-openapi-3.2.clj::read-name-list

`read-name-list` reads the `--time-interval-elements` file: one OB Element per line, skipping blank lines and lines that start with `#`.
Without the option, no OB Element composes `TimeIntervalItemType`.
