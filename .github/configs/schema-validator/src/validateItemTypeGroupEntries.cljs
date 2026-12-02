(ns validateItemTypeGroupEntries
  (:require [clojure.string :as str]
            [refPathExists :refer [resolve-ref-path]]))

(defn default [input _options context]
  (let [taxonomy (get-in context [:document :data])
        {item-type-ref :type entries :group} (get-in taxonomy [:x-ob-item-type-groups input])]
    ;; ignore if the item type reference is not resolved, this is checked separately
    (if-let [{:keys [enums units]} (resolve-ref-path taxonomy item-type-ref)]
      (let [missing-entries (remove (set (keys (or enums units))) entries)]
        (if (seq missing-entries)
          [{:message (str "These entries of item type group '" input
                          "' are not units or enums of item type '" (last (str/split item-type-ref #"/"))
                          "': " (str/join ", " missing-entries))}]
          []))
      [])))
