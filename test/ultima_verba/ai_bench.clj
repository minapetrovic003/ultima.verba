(ns ultima-verba.ai-bench
  (:require [ultima-verba.ai :as ai]
            [ultima-verba.local-llm :as llm]
            [ultima-verba.case-file :as case-file]))

(defn measure [label f]
  (let [start (System/nanoTime)
        result (try
                 (f)
                 (catch Exception e
                   (println "Error:" (.getMessage e))
                   nil))
        ms (/ (- (System/nanoTime) start) 1000000.0)]
    (println label (if result "OK" "FAILED") (format "%.2f ms" ms))
    result))

(defn run-bench []
  (let [mystery (case-file/find-case 4)
        clues (take 1 (:public-clues mystery))
        action "Inspect the library door for fingerprints."]

    (when-not (measure "Model loading" llm/get-model)
      (throw (ex-info "Cannot load model" {})))

    (dotimes [i 3]
      (println "Run" (inc i))

      (measure "Case generation" ai/generate-case)

      (measure "Clue generation"
               #(ai/new-clue mystery clues action)))))

(defn compare-temperatures []
  (let [mystery (case-file/find-case 4)
        clues (take 1 (:public-clues mystery))
        action "Inspect the library door for fingerprints."
        generate #(ai/new-clue mystery clues action)]

    (llm/get-model)
    (measure "Warm-up" generate)

    (doseq [temperatures [[0.2 0.5 0.8]
                          [0.5 0.8 0.2]
                          [0.8 0.2 0.5]]
            temp temperatures]

      (binding [llm/*temperature* temp]
        (when-let [clue (measure (str "Temperature " temp) generate)]
          (println clue))))))

(defn -main [& [mode]]
  (let [status (try
                 (if (= mode "temperature")
                   (compare-temperatures)
                   (run-bench))
                 0
                 (catch Throwable e
                   (println (.getMessage e))
                   1)
                 (finally (llm/close!)))]
    (flush)
    (System/exit status)))