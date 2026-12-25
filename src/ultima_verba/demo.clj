(ns ultima-verba.demo
  (:require [ultima-verba.ai :as ai]
            [ultima-verba.local-llm :as llm]))

(defn run-demo []
  (println "Generating detective case...")

  (let [mystery (time (ai/generate-case))
        clues (take 1 (:public-clues mystery))
        action "Inspect the scene for fingerprints."]

    (println "Title:" (:title mystery))
    (println "Description:" (:description mystery))
    (println "Suspects:" (:suspect mystery))
    (println "Public clues:" (:public-clues mystery))

    (println "Roles:")
    (doseq [role (:roles mystery)]
      (prn role))

    (println "Claims:")
    (doseq [claim (:claims mystery)]
      (prn claim))

    (println "Contradictions:" (:contradictions mystery))

    (println "Questions:")
    (doseq [question (:questions mystery)]
      (prn question))

    (println "Solution:" (:solution mystery))
    (println "Explanation:" (:explanation mystery))

    (println "Generating new clue...")
    (prn (time (ai/new-clue mystery clues action)))))

(defn -main [& args]
  (try
    (run-demo)
    (finally
      (llm/close!)))
  (System/exit 0))