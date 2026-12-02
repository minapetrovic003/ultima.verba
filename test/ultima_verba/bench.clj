(ns ultima-verba.bench
  (:require [criterium.core :refer [quick-bench]]
            [ultima-verba.case-file :as case-file]))

(defn run-load-bench []
  (println "time, load-case first call:")
  (time (case-file/load-case "blackwood.edn"))
  (println "time, load-case second call:")
  (time (case-file/load-case "blackwood.edn"))
  (println "quick-bench, load-case:")
  (quick-bench (case-file/load-case "blackwood.edn")))
