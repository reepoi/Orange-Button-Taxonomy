#!/usr/bin/env bb

(ns convert-to-openapi-3-2
  "Converts Master-OB-OpenAPI.json (OpenAPI 3.0.0) into Master-OB-OpenAPI.yaml
  (OpenAPI 3.2.1), following OPENAPI-3.2-DESIGN.md.

  Run `bb convert-to-openapi-3.2.clj --help` for its usage."
  (:require
    [babashka.cli :as cli]
    [babashka.fs :as fs]
    [clj-yaml.core :as yaml]
    [clojure.string :as str]
    [flatland.ordered.map :refer [ordered-map]]))

;;;; Helpers

(def schema-prefix "#/components/schemas/")

(defn om
  "Returns an ordered map of the key-value pairs `kvs`, leaving out the pairs
  whose value is nil."
  [& kvs]
  (reduce (fn [m [k v]]
            (if (nil? v)
              m
              (assoc m k v)))
          (ordered-map)
          (partition 2 kvs)))

(defn ref-to
  "Returns a `$ref` to the schema named `schema-name`."
  [schema-name]
  (om "$ref" (str schema-prefix schema-name)))

(defn ref-name
  "Returns the schema name that `ref` points to, or nil if `ref` does not
  point into `components/schemas`."
  [ref]
  (when (and ref (str/starts-with? ref schema-prefix))
    (subs ref (count schema-prefix))))

(defn blank->nil
  "Returns `s`, or nil if `s` is blank."
  [s]
  (when-not (str/blank? s)
    s))

;;;; Item Types written by hand (design guide sections 4.1, 4.8 and 4.9)

(defn value-item-type
  "Returns a basic Item Type whose required `Value` has `value-schema`."
  [description value-schema]
  (om "description" description
      "type" "object"
      "properties" (om "Value" value-schema)
      "required" ["Value"]))

(defn number-item-type
  "Returns a basic Item Type whose required `Value` has `value-schema`, with
  optional `Decimals` and `Precision`."
  [description value-schema]
  (om "description" description
      "type" "object"
      "properties" (om "Value" value-schema
                       "Decimals" (om "type" "integer")
                       "Precision" (om "type" "integer"))
      "required" ["Value"]))

(defn array-of
  "Returns the schema of an array whose items have the OpenAPI type `type`."
  [type]
  (om "type" "array"
      "items" (om "type" type)))

(def date-time
  (om "type" "string"
      "format" "date-time"))

(def handwritten-item-types
  (ordered-map
    "StringItemType"
    (value-item-type "A string value."
                     (om "type" "string"))

    "NumberItemType"
    (number-item-type "A number, with optional Decimals and Precision."
                      (om "type" "number"))

    "IntegerItemType"
    (value-item-type "An integer value."
                     (om "type" "integer"))

    "BooleanItemType"
    (value-item-type "A boolean value."
                     (om "type" "boolean"))

    "StringArrayItemType"
    (value-item-type "A list of string values."
                     (array-of "string"))

    "NumberArrayItemType"
    (number-item-type (str "A list of numbers, with optional Decimals and "
                           "Precision that apply to every number.")
                      (array-of "number"))

    "IntegerArrayItemType"
    (value-item-type "A list of integer values."
                     (array-of "integer"))

    "BooleanArrayItemType"
    (value-item-type "A list of boolean values."
                     (array-of "boolean"))

    "DateItemType"
    (value-item-type "A calendar date, such as 2022-03-18."
                     (om "type" "string"
                         "format" "date"))

    "DateTimeItemType"
    (value-item-type (str "A date and time with a time zone offset, such as "
                          "2025-06-02T12:00:00-08:00.")
                     date-time)

    "TimeIntervalItemType"
    (om "description" (str "The period of time that a value represents, from "
                           "StartTime to EndTime, or the instant StartTime "
                           "when EndTime is left out.")
        "type" "object"
        "properties" (om "StartTime" date-time
                         "EndTime" date-time))))

;;;; Design decisions about the current file

(def basic-item-type-of
  "The basic Item Type that replaces each TaxonomyElement schema."
  {"TaxonomyElementString" "StringItemType"
   "TaxonomyElementNumber" "NumberItemType"
   "TaxonomyElementInteger" "IntegerItemType"
   "TaxonomyElementBoolean" "BooleanItemType"
   "TaxonomyElementArrayString" "StringArrayItemType"
   "TaxonomyElementArrayNumber" "NumberArrayItemType"
   "TaxonomyElementArrayInteger" "IntegerArrayItemType"
   "TaxonomyElementArrayBoolean" "BooleanArrayItemType"})

(def basic-item-types
  (set (vals basic-item-type-of)))

(def renamed-item-types
  "Item Types whose name changes in the new design."
  {"DecimalItemType" "NumberItemType"})

(def identifier-patterns
  "The `Value` validators of IdentifierTypeItemType schemes (design guide
  section 4.4)."
  {"UUID" (str "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}"
               "-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
   "LEI" "^[0-9A-Za-z]{20}$"
   "DUNS" "^[0-9]{9}$"})

(def element-overrides
  "OB Elements whose Item Type changes (design guide section 4.9)."
  {"YearBuilt" {:base "IntegerItemType"
                :item nil}})

(def removed-primitive-schemas
  #{"ValueString" "ValueNumber" "ValueInteger" "ValueBoolean"
    "ValueArrayString" "ValueArrayNumber" "ValueArrayInteger"
    "ValueArrayBoolean" "Unit" "Decimals" "Precision" "StartTime" "EndTime"})

(defn taxonomy-element?
  "Returns true if `schema-name` names a TaxonomyElement schema."
  [schema-name]
  (str/starts-with? schema-name "TaxonomyElement"))

(defn removed-schema?
  "Returns true if the new design removes the schema `schema-name`: the
  TaxonomyElement schemas and the primitives."
  [schema-name]
  (or (taxonomy-element? schema-name)
      (contains? removed-primitive-schemas schema-name)))

(defn array-taxonomy-element?
  "Returns true if `schema-name` names a TaxonomyElement with an array
  `Value`."
  [schema-name]
  (str/starts-with? schema-name "TaxonomyElementArray"))

;;;; Renaming Item Types in the current file

(defn rename-item-type
  "Returns the new name of the Item Type `item-type-name`."
  [item-type-name]
  (get renamed-item-types item-type-name item-type-name))

(defn rename-group-parent
  "Renames the Item Type that the Item Type Group `group` restricts."
  [group]
  (update group "type" #(str/replace % #"[^/]+$" rename-item-type)))

(defn rename-element-item-type
  "Renames the `x-ob-item-type` of the OB Element `schema`."
  [schema]
  (if (contains? schema "allOf")
    (update schema "allOf"
            (fn [all-of]
              (mapv #(cond-> %
                       (contains? % "x-ob-item-type")
                       (update "x-ob-item-type" rename-item-type))
                    all-of)))
    schema))

(defn rename-item-types
  "Applies `renamed-item-types` to the Item Types of `doc`, the Item Types
  that its Item Type Groups restrict, and its OB Elements' `x-ob-item-type`."
  [doc]
  (-> doc
      (update "x-ob-item-types" update-keys rename-item-type)
      (update "x-ob-item-type-groups" update-vals rename-group-parent)
      (update-in ["components" "schemas"]
                 update-vals rename-element-item-type)))

;;;; Item Types from x-ob-item-types (design guide 4.2, 4.4, 4.6, 4.8)

(defn value-entry
  "Returns the `const`, `title` and `description` of one enumeration value
  or unit."
  [id {:strs [label description]}]
  (om "const" id
      "title" (blank->nil label)
      "description" (blank->nil description)))

(defn enum-item-type
  "Returns an Item Type whose `Value` is one of `enums`."
  [description enums]
  (om "description" description
      "type" "object"
      "properties" (om "Value" (om "type" "string"))
      "required" ["Value"]
      "oneOf" (vec (for [[id e] enums]
                     (om "properties" (om "Value" (value-entry id e)))))))

(defn array-enum-item-type
  "Returns an Item Type whose `Value` is a list of distinct `enums`."
  [description enums]
  (let [items (om "type" "string"
                  "oneOf" (vec (for [[id e] enums]
                                 (value-entry id e))))]
    (om "description" description
        "type" "object"
        "properties" (om "Value" (om "type" "array"
                                     "items" items
                                     "uniqueItems" true))
        "required" ["Value"])))

(defn unit-entry
  "Returns the `oneOf` entry of the unit `id`. For an identifier scheme, it
  also gives the scheme's `Value` validator."
  [identifier? id unit]
  (let [pattern (when identifier?
                  (identifier-patterns id))]
    (om "properties" (om "Unit" (value-entry id unit)
                         "Value" (when pattern
                                   (om "pattern" pattern))))))

(defn unit-item-type
  "Returns an Item Type whose `Unit` is one of `units`."
  [item-type-name description units]
  (let [identifier? (= item-type-name "IdentifierTypeItemType")]
    (om "description" description
        "type" "object"
        "properties" (om "Unit" (om "type" "string")
                         "Value" (when identifier?
                                   (om "type" "string")))
        "required" ["Unit"]
        "oneOf" (vec (for [[id u] units]
                       (unit-entry identifier? id u))))))

(defn convert-item-type
  "Returns the schema of the Item Type `item-type-name`. An enumeration used
  by array OB Elements constrains the items of `Value`."
  [item-type-name {:strs [description enums units]} array-use?]
  (let [description (blank->nil description)]
    (cond
      (and enums units)
      (throw (ex-info "Item Type with both enums and units"
                      {:item-type item-type-name}))

      (and enums array-use?)
      (array-enum-item-type description enums)

      enums
      (enum-item-type description enums)

      units
      (unit-item-type item-type-name description units)

      :else
      (om "description" description
          "type" "object"))))

(defn check-group!
  "Throws if the Item Type Group `group-name` restricts an unknown Item Type,
  or names a unit that its Item Type does not have."
  [group-name parent group item-types]
  (when-not (contains? item-types parent)
    (throw (ex-info "Item Type Group of an unknown Item Type"
                    {:group group-name
                     :item-type parent})))
  (let [parent-units (set (keys (get-in item-types [parent "units"])))]
    (doseq [u group
            :when (not (parent-units u))]
      (throw (ex-info "Item Type Group unit is not a unit of its Item Type"
                      {:group group-name
                       :unit u
                       :item-type parent})))))

(defn convert-group
  "Returns the Item Type of the Item Type Group `group-name`: its parent Item
  Type, narrowed to the group's units."
  [group-name {:strs [type description group]} item-types]
  (let [parent (last (str/split type #"/"))]
    (check-group! group-name parent group item-types)
    (om "description" (or (blank->nil description)
                          (str "Restriction of " parent " to the units "
                               (str/join ", " group) "."))
        "allOf" [(ref-to parent)
                 (om "properties" (om "Unit" (om "type" "string"))
                     "oneOf" (vec (for [u group]
                                    (om "properties"
                                        (om "Unit" (om "const" u))))))])))

;;;; OB Elements (design guide section 5)

(defn element-parts
  "Returns the TaxonomyElement name and the inline schema of `schema`, or nil
  if `schema` is not an OB Element."
  [schema]
  (let [all-of (get schema "allOf")
        te (some #(let [n (ref-name (get % "$ref"))]
                    (when (and n (taxonomy-element? n))
                      n))
                 all-of)]
    (when te
      (when (not= 2 (count all-of))
        (throw (ex-info "OB Element with an unexpected allOf"
                        {:schema schema})))
      [te (first (remove #(contains? % "$ref") all-of))])))

(defn base-item-type
  "Returns the basic Item Type of the OB Element `element-name`."
  [element-name te]
  (or (:base (element-overrides element-name))
      (basic-item-type-of te)
      (throw (ex-info "No basic Item Type for this TaxonomyElement"
                      {:element element-name
                       :taxonomy-element te}))))

(defn specific-item-type
  "Returns the Item Type that the OB Element `element-name` composes next to
  its basic Item Type `base`, or nil if it has none."
  [element-name te inline base]
  (let [override (element-overrides element-name)
        item (if override
               (:item override)
               (get inline "x-ob-item-type"))
        group (blank->nil (get inline "x-ob-item-type-group"))]
    (when (and (basic-item-types item) (not= item base))
      (throw (ex-info "Item Type does not match the TaxonomyElement"
                      {:element element-name
                       :item-type item
                       :taxonomy-element te})))
    (cond
      group group
      (not= item base) item)))

(defn convert-element
  "Returns the new schema of the OB Element `element-name`."
  [element-name te inline time-interval?]
  (let [base (base-item-type element-name te)
        specific (specific-item-type element-name te inline base)
        sample (get inline "x-ob-sample-value")]
    (om "description" (get inline "description")
        "x-ob-usage-tips" (or (get inline "x-ob-usage-tips") "")
        "examples" (when (seq sample)
                     [sample])
        "allOf" (cond-> [(ref-to base)]
                  specific (conj (ref-to specific))
                  time-interval? (conj (ref-to "TimeIntervalItemType"))))))

;;;; Other schemas: OB Objects and arrays

(defn convert-object
  "Returns `schema` without the Item Type keywords. An object always has
  `x-ob-usage-tips` (design guide section 4.10)."
  [schema]
  (cond-> (dissoc schema "x-ob-item-type" "x-ob-item-type-group")
    (= "object" (get schema "type"))
    (update "x-ob-usage-tips" #(or % ""))))

(defn convert-other-schema
  "Returns the new schema of an OB Object or array. An OB Object that extends
  another one keeps its `x-ob-usage-tips` in its inline `allOf` entry."
  [schema]
  (if (contains? schema "allOf")
    (update schema "allOf"
            (fn [all-of]
              (mapv #(if (contains? % "$ref")
                       %
                       (convert-object %))
                    all-of)))
    (convert-object schema)))

;;;; Checks

(defn all-refs
  "Returns every `$ref` in `x`."
  [x]
  (->> (tree-seq coll? seq x)
       (keep #(when (map? %)
                (get % "$ref")))))

(defn check-refs!
  "Throws if a `$ref` in `schemas` points to a schema that does not exist."
  [schemas]
  (let [missing (->> (all-refs schemas)
                     (remove #(contains? schemas (ref-name %)))
                     distinct)]
    (when (seq missing)
      (throw (ex-info "References to schemas that do not exist"
                      {:refs (vec missing)})))))

(defn check-time-interval-elements!
  "Throws if `names` lists something that is not an OB Element."
  [names elements]
  (when-let [unknown (seq (remove #(contains? elements %) names))]
    (throw (ex-info "Unknown OB Elements in the TimeIntervalItemType list"
                    {:names (vec unknown)}))))

(defn item-type-uses
  "Returns the Item Types of the OB Elements whose TaxonomyElement satisfies
  `pred`."
  [elements pred]
  (set (for [[_ [te inline]] elements
             :when (pred te)]
         (get inline "x-ob-item-type"))))

(defn check-enum-uses!
  "Throws if an enumeration is used by both single and array OB Elements
  (design guide section 4.8)."
  [item-types array-uses single-uses]
  (when-let [both (seq (filter (every-pred array-uses
                                           single-uses
                                           #(get-in item-types [% "enums"]))
                               (keys item-types)))]
    (throw (ex-info "Enumeration used for both single and array Values"
                    {:item-types (vec both)}))))

;;;; Converting the document

(defn convert-item-types
  "Returns the handwritten Item Types and the other converted Item Types. A
  handwritten Item Type replaces the Item Type of the same name."
  [item-types array-uses]
  (reduce (fn [m [n v]]
            (if (contains? m n)
              m
              (assoc m n (convert-item-type n v (contains? array-uses n)))))
          handwritten-item-types
          item-types))

(defn convert-groups
  "Returns the Item Types of the Item Type Groups."
  [groups item-types]
  (reduce-kv (fn [m n g]
               (assoc m n (convert-group n g item-types)))
             {}
             groups))

(defn convert-schemas
  "Returns the new schemas of the OB Elements, OB Objects and arrays."
  [schemas elements time-interval-elements]
  (reduce (fn [m [n s]]
            (cond
              (removed-schema? n)
              m

              (contains? elements n)
              (let [[te inline] (elements n)
                    time-interval? (contains? time-interval-elements n)]
                (assoc m n (convert-element n te inline time-interval?)))

              :else
              (assoc m n (convert-other-schema s))))
          (ordered-map)
          schemas))

(defn merge-schemas
  "Merges the ordered maps of schemas `ms`, throwing if a name is used
  twice."
  [& ms]
  (reduce (fn [m [n s]]
            (when (contains? m n)
              (throw (ex-info "Schema name used twice" {:name n})))
            (assoc m n s))
          (ordered-map)
          (apply concat ms)))

;;;; Format normalization

(def last-keywords
  "The keywords that end a schema, in this order."
  ["x-ob-usage-tips" "examples"])

(defn move-last-keywords
  "Returns the ordered map `m` with `last-keywords` moved to its end."
  [m]
  (reduce (fn [m k]
            (if (contains? m k)
              (assoc (dissoc m k) k (get m k))
              m))
          m
          last-keywords))

(defn sort-properties
  "Returns `x` with the keys of every `properties` map in it sorted
  lexicographically, and `last-keywords` at the end of every schema. Sample
  instances in `examples` are left as they are."
  [x]
  (cond
    (map? x)
    (move-last-keywords
      (reduce (fn [m [k v]]
                (assoc m k (cond
                             (= "examples" k) v
                             (= "properties" k) (into (sorted-map)
                                                      (sort-properties v))
                             :else (sort-properties v))))
              (ordered-map)
              x))

    (sequential? x)
    (mapv sort-properties x)

    :else
    x))

(defn normalize-schemas
  "Returns `schemas` sorted by name, each with its properties sorted by
  name."
  [schemas]
  (into (sorted-map) (update-vals schemas sort-properties)))

(defn convert
  "Returns `doc` converted to the new design."
  [doc time-interval-elements]
  (let [schemas (get-in doc ["components" "schemas"])
        item-types (get doc "x-ob-item-types")
        groups (get doc "x-ob-item-type-groups")
        elements (into (ordered-map)
                       (keep (fn [[n s]]
                               (some->> (element-parts s) (vector n))))
                       schemas)
        array-uses (item-type-uses elements array-taxonomy-element?)
        single-uses (item-type-uses elements
                                    (complement array-taxonomy-element?))
        all-schemas (normalize-schemas
                      (merge-schemas
                        (convert-item-types item-types array-uses)
                        (convert-groups groups item-types)
                        (convert-schemas schemas
                                         elements
                                         time-interval-elements)))]
    (check-time-interval-elements! time-interval-elements elements)
    (check-enum-uses! item-types array-uses single-uses)
    (check-refs! all-schemas)
    (reduce (fn [m [k v]]
              (case k
                "openapi" (assoc m k "3.2.1")
                "components" (assoc m k (assoc v "schemas" all-schemas))
                ("x-ob-item-types" "x-ob-item-type-groups") m
                (assoc m k v)))
            (ordered-map)
            doc)))

;;;; Main

(def cli-spec
  "The command line options. `input` and `output` can also be given as the
  first and second positional arguments."
  {:input {:desc "The OpenAPI 3.0.0 JSON file to convert."
           :ref "<file>"
           :default "Master-OB-OpenAPI.json"}
   :output {:desc "The OpenAPI 3.2.1 YAML file to write."
            :ref "<file>"
            :default "Master-OB-OpenAPI.yaml"}
   :time-interval-elements {:desc (str "A file that lists the OB Elements "
                                       "that compose TimeIntervalItemType, "
                                       "one per line.")
                            :ref "<file>"}
   :help {:desc "Print this help."
          :alias :h
          :coerce :boolean}})

(def cli-order
  [:input :output :time-interval-elements :help])

(defn usage
  "Returns the usage text."
  []
  (str "Usage: bb convert-to-openapi-3.2.clj [input] [output] [options]\n"
       "\n"
       "Converts Master-OB-OpenAPI.json into Master-OB-OpenAPI.yaml, "
       "following OPENAPI-3.2-DESIGN.md.\n"
       "\n"
       "Options:\n"
       (cli/format-opts {:spec cli-spec
                         :order cli-order})))

(defn cli-error
  "Prints the error of an invalid command line and the usage, then exits."
  [{:keys [msg]}]
  (binding [*out* *err*]
    (println msg)
    (println)
    (println (usage)))
  (System/exit 1))

(defn parse-args
  "Returns the options of the command line `args`."
  [args]
  (cli/parse-opts args {:spec cli-spec
                        :args->opts [:input :output]
                        :restrict true
                        :error-fn cli-error}))

(defn read-name-list
  "Returns the set of names in `file`, one per line. Blank lines and lines
  that start with # are left out."
  [file]
  (->> (fs/read-all-lines file)
       (map str/trim)
       (remove #(or (str/blank? %) (str/starts-with? % "#")))
       set))

(defn convert-file
  "Converts the file `input` and writes the result to the file `output`."
  [{:keys [input output time-interval-elements]}]
  (let [time-interval-elements (if time-interval-elements
                                 (read-name-list time-interval-elements)
                                 #{})
        ;; JSON is YAML, and clj-yaml keeps the key order of the file.
        doc (yaml/parse-string (slurp input) :keywords false)
        result (convert (rename-item-types doc) time-interval-elements)]
    (spit output (yaml/generate-string result
                                       :dumper-options {:flow-style :block
                                                        :split-lines false}))
    (println "Wrote" output)))

(defn -main
  "Converts the input file and writes the output file. Run with `--help`
  for the options."
  [& args]
  (let [opts (parse-args args)]
    (if (:help opts)
      (println (usage))
      (convert-file opts))))

(when (= *file* (System/getProperty "babashka.file"))
  (apply -main *command-line-args*))
