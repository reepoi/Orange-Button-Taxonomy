(ns validateXOBFields
  (:require [ob.validator :as ob]))

(def default
  (ob/rule
   (fn [input options context]
     (let [names (set (keys (get (ob/taxonomy context) (:objectPath options))))]
       (when (and (seq input) (not (contains? names input)))
         [input])))))
