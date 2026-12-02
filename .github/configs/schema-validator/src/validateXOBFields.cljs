(ns validateXOBFields)

(defn default [input options context]
  (let [names (set (keys (get-in context [:document :data (:objectPath options)])))]
    (if (and (seq input) (not (contains? names input)))
      [{:message input}]
      [])))
