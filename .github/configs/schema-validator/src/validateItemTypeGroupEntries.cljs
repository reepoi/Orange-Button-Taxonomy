(ns validateItemTypeGroupEntries
  (:require [clojure.string :as str]
            [ob.validator :as ob]))

(def default
  (ob/rule
   (fn [input _options context]
     (let [taxonomy (ob/taxonomy context)
           {item-type-ref :type entries :group} (ob/item-type-group-def taxonomy input)]
       ;; ignore if the item type reference is not resolved, this is checked separately
       (when-let [{:keys [enums units]} (ob/resolve-ref-path taxonomy item-type-ref)]
         (let [missing-entries (remove (set (keys (or enums units))) entries)]
           (when (seq missing-entries)
             [(str "These entries of item type group '" input
                   "' are not units or enums of item type '" (ob/ref-name item-type-ref)
                   "': " (str/join ", " missing-entries))])))))))
