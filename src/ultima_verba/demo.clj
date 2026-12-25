(ns ultima-verba.demo
  (:require [ultima-verba.ai :as ai]
            [ultima-verba.local-llm :as llm]))

(defn run-demo []
  (println "Generating detective case...")
  (let [mystery (time (ai/generate-case))
        clues (take 1 (:clues mystery))
        action "Inspect the scene for fingerprints."]
    (prn mystery)
    (println "Generating new clue...")
    (prn (time (ai/new-clue mystery clues action)))))

(defn -main [& args]
  (try
    (run-demo)
    (finally
      (llm/close!)))
  (System/exit 0))