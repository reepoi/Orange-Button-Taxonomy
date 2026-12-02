(ns noSuperclassFieldShadowing
  (:require [clojure.string :as str]))

(defn superclass-properties
  "The fields of the nearest ancestor that defines any."
  [{:keys [properties allOf]}]
  (or properties
      (let [own-properties (get-in allOf [1 :properties])]
        (if (seq own-properties)
          own-properties
          (recur (first allOf))))))

(defn default [input _options _context]
  (let [[superclass subclass] input
        superclass-fields (set (keys (superclass-properties superclass)))
        shadowed-fields (sort (filter superclass-fields (keys (:properties subclass))))]
    (if (seq shadowed-fields)
      [{:message (str "OB Object defines fields that shadow fields defined by its superclass: "
                      (str/join ", " shadowed-fields))}]
      [])))
