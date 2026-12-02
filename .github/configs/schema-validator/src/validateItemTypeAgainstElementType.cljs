(ns validateItemTypeAgainstElementType
  (:require [ob.validator :as ob]))

(def numeric-openapi-types #{"number" "integer"})

;; Item type -> {:openapi-type ..., :first-use ...} for item types without enums or units.
;; Spectral calls this function once per element, so this remembers earlier elements.
(def item-type-usage-history (atom {}))

(def default
  (ob/rule
   (fn [input _options context]
     (let [{item-type :x-ob-item-type} (second input)
           {:keys [array?] element-type :type} (ob/value-openapi-type input)
           {:keys [enums units] :as item-type-def} (ob/item-type-def (ob/taxonomy context) item-type)
           first-part (str "This element's Value primitive " (if array? "has items of" "is an")
                           " OpenAPI type '" element-type "'")
           history (get @item-type-usage-history item-type)]
       (cond
         ;; ignore if item type does not exist, this is checked separately
         (nil? item-type-def)
         nil

         (and (numeric-openapi-types element-type) enums)
         [(str first-part ", but the item type '" item-type "' defines 'string' type enumerations.")]

         (and (= "boolean" element-type) (not= "BooleanItemType" item-type))
         [(str first-part ", so its item type must be 'BooleanItemType', not '" item-type "'.")]

         (or enums units)
         nil

         (nil? history)
         (do (swap! item-type-usage-history assoc item-type
                    {:openapi-type element-type :first-use (nth (:path context) 2)})
             nil)

         (not= element-type (:openapi-type history))
         [(str first-part ", but the item type '" item-type
               "' is used with other OpenAPI types, for example '" (:openapi-type history)
               "' for '" (:first-use history) "'.")])))))
