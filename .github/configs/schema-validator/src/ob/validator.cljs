(ns ob.validator
  "Helpers shared by the Spectral functions."
  (:require [clojure.string :as str]))

(defn- ->result [r]
  (if (string? r) {:message r} r))

(defn rule
  "Adapts f to a Spectral function. f takes Spectral's (input options context)
  and returns nil or a seq of messages (strings) or results ({:message :path})."
  [f]
  (fn [input options context]
    ;; Spectral cannot handle null results, so nil becomes []
    (mapv ->result (f input options context))))

(defn taxonomy [context]
  (get-in context [:document :data]))

(defn item-type-def [taxonomy item-type]
  (get-in taxonomy [:x-ob-item-types item-type]))

(defn item-type-group-def [taxonomy item-type-group]
  (get-in taxonomy [:x-ob-item-type-groups item-type-group]))

(defn resolve-ref-path
  "Follows a JSON reference like '#/a/b' through data. Returns nil if any key is missing."
  [data ref-path]
  (get-in data (remove #{"#"} (str/split ref-path #"/"))))

(defn ref-name
  "The last key of a JSON reference, e.g. 'b' for '#/a/b'."
  [ref-path]
  (last (str/split ref-path #"/")))

(defn value-openapi-type
  "The OpenAPI type of an element's Value primitive, or of its items if Value is an array.
  element is the element definition's allOf."
  [[{{value :Value} :properties}]]
  (let [array? (= "array" (:type value))]
    {:array? array?
     :type (if array? (get-in value [:items :type]) (:type value))}))
