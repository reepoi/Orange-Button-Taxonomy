(ns refPathExists
  (:require [ob.validator :as ob]))

(def default
  (ob/rule
   (fn [input _options context]
     (when-not (ob/resolve-ref-path (ob/taxonomy context) input)
       [input]))))
