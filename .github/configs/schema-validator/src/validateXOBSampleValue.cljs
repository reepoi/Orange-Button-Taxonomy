(ns validateXOBSampleValue
  (:require [clojure.string :as str]
            [ob.validator :as ob]))

(defn fmt
  "Shows a sample value in a message the way JavaScript would, e.g. null as \"null\".
  `str` would show nil as \"\", which hides what the sample value contains."
  [x]
  (js/String x))

(defn includes? [coll x]
  (some #(= x %) coll))

(defn type-matches? [value openapi-type]
  (case openapi-type
    "number" (number? value)
    "string" (string? value)
    "boolean" (boolean? value)
    "integer" (int? value)
    false))

;; Each validator takes the element (see `describe-element`) and returns a seq of messages.

(defn unit-messages [{:keys [sample-value item-type item-type-def group group-def]}]
  (let [units (:units item-type-def)
        unit (:Unit sample-value)
        defines-unit? (contains? sample-value :Unit)]
    (cond
      (and units defines-unit?)
      (cond-> []
        (not (get units unit))
        (conj (str "The item type '" item-type "' does not define the unit '" (fmt unit) "'."))

        (and group-def (not (includes? (:group group-def) unit)))
        (conj (str "The item type group '" group "' does not define the unit '" (fmt unit) "'.")))

      units
      [(str "Must define 'Unit' because the item type '" item-type "' defines units.")]

      defines-unit?
      [(str "Cannot define 'Unit' because the item type '" item-type "' does not define units.")])))

(def uuid-regex "^([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})$")

;; Additional checks of a Value whose item type does not define enums.
;; Each returns a message, or nil if the value is valid.
(def value-checks
  [(fn percent [value item-type]
     (when (and (= "PercentItemType" item-type) (or (< value 0) (> value 100)))
       (str "(" item-type ") Must be between 0 and 100. Value: " (fmt value))))
   (fn uuid [value item-type]
     (when (and (= "UUIDItemType" item-type) (not (re-find (re-pattern uuid-regex) value)))
       (str "(" item-type ") Must match the regex " uuid-regex ". Value: " (fmt value) ".")))])

(defn single-value-messages
  "Validates a non-array Value, or one item of an array Value."
  [{:keys [item-type item-type-def group group-def value-type options]} value]
  (let [enums (:enums item-type-def)]
    (cond
      (not (type-matches? value value-type))
      [(str "Must be of type " (fmt value-type) ". Value: " (fmt value))]

      (= "" value)
      ["Must not be an empty string."]

      (and enums (not (includes? (:enumItemTypeIgnoreList options) item-type)))
      (cond-> []
        (not (get enums value))
        (conj (str "The item type '" item-type "' does not define the enum '" (fmt value) "'."))

        (and group-def (not (includes? (:group group-def) value)))
        (conj (str "The item type group '" group "' does not define the enum '" (fmt value) "'.")))

      :else
      (keep #(% value item-type) value-checks))))

(defn value-messages [{:keys [sample-value array? value-type] :as element}]
  (when (contains? sample-value :Value)
    (let [value (:Value sample-value)]
      (cond
        (not array?)
        (single-value-messages element value)

        (or (not (vector? value)) (empty? value))
        ;; JSON shows the value as written in the taxonomy
        [(str "Must be a nonempty array of type " (fmt value-type) ". Value: " (js/JSON.stringify value))]

        :else
        (apply concat
               (map-indexed (fn [i item]
                              (map #(str "Array item " i ": " %) (single-value-messages element item)))
                            value))))))

;; Validators of each primitive of a sample value, in the order they run
(def primitive-validators
  {:Decimals (constantly nil)
   :EndTime (constantly nil)
   :Precision (constantly nil)
   :StartTime (constantly nil)
   :Unit unit-messages
   :Value value-messages})

(defn invalid-primitives [sample-value]
  (remove #(contains? primitive-validators %) (keys sample-value)))

(defn describe-element
  "What the validators need to know about an element and its definitions in the taxonomy."
  [input taxonomy options]
  (let [{sample-value :x-ob-sample-value item-type :x-ob-item-type group :x-ob-item-type-group} (second input)
        {:keys [array?] value-type :type} (ob/value-openapi-type input)]
    {:sample-value sample-value
     :item-type item-type
     :item-type-def (ob/item-type-def taxonomy item-type)
     :group group
     :group-def (ob/item-type-group-def taxonomy group)
     :array? array?
     :value-type value-type
     :options options}))

(def default
  (ob/rule
   (fn [input options context]
     (let [{:keys [sample-value item-type item-type-def] :as element} (describe-element input (ob/taxonomy context) options)
           result (fn [primitive message]
                    {:message message
                     :path (into [] (concat (:path context) ["1" "x-ob-sample-value" primitive]))})]
       (cond
         (not (map? sample-value))
         [(result nil "Sample value must be an object.")]

         (empty? sample-value)
         (when (:requireAtLeastOneField options)
           [(result nil "Sample value's Value primitive must be defined.")])

         (seq (invalid-primitives sample-value))
         [(result nil (str "These fields are not valid primitives: " (str/join ", " (invalid-primitives sample-value))))]

         ;; ignore if item type does not exist, this is checked separately
         (not (and (seq item-type) item-type-def))
         nil

         :else
         (for [[primitive validate] primitive-validators
               message (validate element)]
           (result primitive message)))))))
