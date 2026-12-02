(ns refPathExists
  (:require [clojure.string :as str]))

(defn resolve-ref-path
  "Follows a JSON reference like '#/a/b' through data. Returns nil if any key is missing."
  [data ref-path]
  (get-in data (remove #{"#"} (str/split ref-path #"/"))))

(defn default [input _options context]
  (if (resolve-ref-path (get-in context [:document :data]) input)
    []
    [{:message input}]))
