(ns noSuperclassFieldShadowing
  (:require [clojure.string :as str]
            [ob.validator :as ob]))

(defn superclass-properties
  "The fields of the nearest ancestor that defines any."
  [{:keys [properties allOf]}]
  (or properties
      (let [own-properties (get-in allOf [1 :properties])]
        (if (seq own-properties)
          own-properties
          (recur (first allOf))))))

(def default
  (ob/rule
   (fn [[superclass subclass] _options _context]
     (let [superclass-fields (set (keys (superclass-properties superclass)))
           shadowed-fields (sort (filter superclass-fields (keys (:properties subclass))))]
       (when (seq shadowed-fields)
         [(str "OB Object defines fields that shadow fields defined by its superclass: "
               (str/join ", " shadowed-fields))])))))
