(ns spellcheckSubstrings
  (:require ["typo-js$default" :as Typo]
            [clojure.string :as str]))

;; Dictionaries load on the first call only, because loading them is slow.
(def dictionaries (atom nil))

(defn load-dictionaries [{:keys [dictionaries]}]
  (mapv (fn [{:keys [name path]}]
          (Typo. name false false {:dictionaryPath path}))
        dictionaries))

(defn in-any-dictionary? [word]
  (some #(.check % word) @dictionaries))

(defn default [input options _context]
  (swap! dictionaries #(or % (load-dictionaries options)))
  (let [misspellings (->> (re-seq (re-pattern (:substringMatch options)) input)
                          (remove parse-double) ; numbers are not words
                          (remove in-any-dictionary?))]
    (if (and (not (in-any-dictionary? input)) (seq misspellings))
      [{:message (str/join ", " misspellings)}]
      [])))
